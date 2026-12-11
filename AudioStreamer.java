package com.myra.ai;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.media.PlaybackParams;
import android.media.audiofx.AcousticEchoCanceler;
import android.media.audiofx.AutomaticGainControl;
import android.media.audiofx.NoiseSuppressor;

import java.util.Arrays;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Gemini Live ke liye raw PCM audio:
 *  - mic capture: 16 kHz, mono, 16-bit (noise suppressor + echo canceller ke saath)
 *  - playback  : 24 kHz, mono, 16-bit streaming
 */
public class AudioStreamer {
    public static final int IN_RATE = 16000;
    public static final int OUT_RATE = 24000;

    public interface MicListener {
        /** Recording thread par call hota hai. */
        void onAudio(byte[] pcm, float level);
    }

    public interface OutputLevelListener {
        /** Playback thread par call hota hai. */
        void onOutputLevel(float level);
    }

    private AudioRecord record;
    private NoiseSuppressor noiseSuppressor;
    private AcousticEchoCanceler echoCanceler;
    private AutomaticGainControl gainControl;
    private Thread recordThread;
    private volatile boolean capturing;

    private AudioTrack track;
    private Thread playThread;
    private volatile boolean playing;
    private final LinkedBlockingQueue<byte[]> queue = new LinkedBlockingQueue<>();
    private final Object trackLock = new Object();
    private OutputLevelListener outputListener;

    public void setOutputLevelListener(OutputLevelListener l) { outputListener = l; }

    // ---------------- capture ----------------
    public synchronized boolean startCapture(final MicListener listener) {
        if (capturing) return true;
        try {
            int min = AudioRecord.getMinBufferSize(IN_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            final int chunk = IN_RATE / 10 * 2; // 100 ms
            int bufSize = Math.max(min, chunk * 2);
            record = new AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, IN_RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufSize);
            if (record.getState() != AudioRecord.STATE_INITIALIZED) {
                releaseRecord();
                return false;
            }
            int sid = record.getAudioSessionId();
            if (NoiseSuppressor.isAvailable()) {
                noiseSuppressor = NoiseSuppressor.create(sid);
                if (noiseSuppressor != null) noiseSuppressor.setEnabled(true);
            }
            if (AcousticEchoCanceler.isAvailable()) {
                echoCanceler = AcousticEchoCanceler.create(sid);
                if (echoCanceler != null) echoCanceler.setEnabled(true);
            }
            if (AutomaticGainControl.isAvailable()) {
                gainControl = AutomaticGainControl.create(sid);
                if (gainControl != null) gainControl.setEnabled(true);
            }
            record.startRecording();
            capturing = true;
            final AudioRecord rec = record;
            recordThread = new Thread(() -> {
                byte[] buf = new byte[chunk];
                while (capturing) {
                    int n = rec.read(buf, 0, buf.length);
                    if (n > 0) {
                        byte[] copy = Arrays.copyOf(buf, n);
                        listener.onAudio(copy, rms(copy));
                    } else if (n < 0) {
                        break;
                    }
                }
            }, "myra-mic");
            recordThread.start();
            return true;
        } catch (SecurityException | IllegalStateException | IllegalArgumentException e) {
            capturing = false;
            releaseRecord();
            return false;
        }
    }

    public synchronized void stopCapture() {
        capturing = false;
        if (recordThread != null) {
            try {
                recordThread.join(300);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            recordThread = null;
        }
        releaseRecord();
    }

    private void releaseRecord() {
        if (noiseSuppressor != null) { noiseSuppressor.release(); noiseSuppressor = null; }
        if (echoCanceler != null) { echoCanceler.release(); echoCanceler = null; }
        if (gainControl != null) { gainControl.release(); gainControl = null; }
        if (record != null) {
            try {
                if (record.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING) record.stop();
            } catch (IllegalStateException ignored) {
                // already stopped
            }
            record.release();
            record = null;
        }
    }

    // ---------------- playback ----------------
    public synchronized void startPlayback(float speed, float pitch) {
        if (playing) {
            setPlaybackParams(speed, pitch);
            return;
        }
        int min = AudioTrack.getMinBufferSize(OUT_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
        track = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(new AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(OUT_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(Math.max(min, OUT_RATE))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build();
        track.play();
        setPlaybackParams(speed, pitch);
        playing = true;
        queue.clear();
        final AudioTrack t = track;
        playThread = new Thread(() -> {
            while (playing) {
                try {
                    byte[] data = queue.poll(200, TimeUnit.MILLISECONDS);
                    if (data == null) {
                        if (outputListener != null) outputListener.onOutputLevel(0f);
                        continue;
                    }
                    if (outputListener != null) outputListener.onOutputLevel(rms(data));
                    synchronized (trackLock) {
                        if (!playing) break;
                        t.write(data, 0, data.length);
                    }
                } catch (InterruptedException e) {
                    break;
                } catch (IllegalStateException e) {
                    break;
                }
            }
        }, "myra-speaker");
        playThread.start();
    }

    public void setPlaybackParams(float speed, float pitch) {
        AudioTrack t = track;
        if (t == null) return;
        try {
            PlaybackParams p = new PlaybackParams();
            p.setSpeed(Math.max(0.5f, Math.min(2.0f, speed)));
            p.setPitch(Math.max(0.5f, Math.min(2.0f, pitch)));
            t.setPlaybackParams(p);
        } catch (IllegalArgumentException | IllegalStateException ignored) {
            // kuch devices streaming track par speed/pitch support nahi karte
        }
    }

    public void enqueue(byte[] pcm) {
        if (playing) queue.offer(pcm);
    }

    /** User ne beech me bol diya (barge-in): bacha hua audio turant hata do. */
    public void flushPlayback() {
        queue.clear();
        AudioTrack t = track;
        if (t == null) return;
        try {
            t.pause();
            t.flush();
            t.play();
        } catch (IllegalStateException ignored) {
            // track release ho chuka hai
        }
    }

    public synchronized void stopPlayback() {
        playing = false;
        queue.clear();
        if (playThread != null) {
            playThread.interrupt();
            try {
                playThread.join(300);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            playThread = null;
        }
        synchronized (trackLock) {
            if (track != null) {
                try {
                    track.pause();
                    track.flush();
                    track.stop();
                } catch (IllegalStateException ignored) {
                    // already stopped
                }
                track.release();
                track = null;
            }
        }
    }

    /** PCM16 little-endian ka RMS level, 0..1 */
    private static float rms(byte[] pcm) {
        int samples = pcm.length / 2;
        if (samples == 0) return 0f;
        double sum = 0;
        for (int i = 0; i < samples; i++) {
            short s = (short) ((pcm[2 * i] & 0xff) | (pcm[2 * i + 1] << 8));
            sum += (double) s * s;
        }
        double r = Math.sqrt(sum / samples) / 32768.0;
        return (float) Math.min(1.0, r * 4.0);
    }
}
