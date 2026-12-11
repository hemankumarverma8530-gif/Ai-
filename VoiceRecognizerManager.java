package com.myra.ai;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Android SpeechRecognizer wrapper: offline-preferred recognition + wake word loop.
 * Saare methods main thread par chalao.
 */
public class VoiceRecognizerManager {

    public enum Mode { COMMAND, WAKE }

    public interface Listener {
        void onListening();
        void onPartial(String text);
        void onFinal(String text);
        void onRms(float level);
        void onWakeWord(String remainder);
        void onError(String message, boolean fatal);
    }

    private static final String[] PREFIXES = {"hey", "hay", "hi", "ok", "okay", "he"};
    private static final int MAX_RETRIES = 8;

    private final Context ctx;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<String> wakeNames = new ArrayList<>();

    private SpeechRecognizer recognizer;
    private Listener listener;
    private Mode mode = Mode.COMMAND;
    private boolean running;
    private boolean preferOffline = true;
    private boolean languageFallbackTried;
    private int retries;
    private Locale locale = new Locale("en", "IN");

    public VoiceRecognizerManager(Context c) {
        ctx = c.getApplicationContext();
    }

    public static boolean isAvailable(Context c) {
        return SpeechRecognizer.isRecognitionAvailable(c);
    }

    public void setWakeNames(List<String> names) {
        wakeNames.clear();
        for (String n : names) {
            if (n != null && !n.trim().isEmpty()) wakeNames.add(n.toLowerCase(Locale.ROOT).trim());
        }
    }

    public void start(Mode mode, boolean unusedContinuous, boolean preferOffline, Locale locale, Listener l) {
        stop();
        this.mode = mode;
        this.preferOffline = preferOffline;
        this.locale = locale;
        this.listener = l;
        this.running = true;
        this.retries = 0;
        this.languageFallbackTried = false;
        restartNow();
    }

    public void stop() {
        running = false;
        main.removeCallbacksAndMessages(null);
        destroyRecognizer();
    }

    public boolean isRunning() { return running; }

    // ---------- internals ----------
    private void createRecognizer() {
        destroyRecognizer();
        if (Build.VERSION.SDK_INT >= 33 && preferOffline
                && SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx)) {
            recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx);
        } else {
            recognizer = SpeechRecognizer.createSpeechRecognizer(ctx);
        }
        recognizer.setRecognitionListener(rl);
    }

    private void destroyRecognizer() {
        if (recognizer != null) {
            try {
                recognizer.setRecognitionListener(null);
                recognizer.cancel();
                recognizer.destroy();
            } catch (RuntimeException ignored) {
                // already released
            }
            recognizer = null;
        }
    }

    private void restartNow() {
        if (!running) return;
        try {
            createRecognizer();
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale.toLanguageTag());
            i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            i.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, preferOffline);
            i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
            i.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, ctx.getPackageName());
            recognizer.startListening(i);
        } catch (SecurityException e) {
            fail("Mic permission nahi mili", true);
        } catch (RuntimeException e) {
            fail("Speech recognizer start nahi hua", true);
        }
    }

    private void scheduleRestart(long delayMs) {
        if (!running) return;
        if (++retries > MAX_RETRIES) {
            fail("Speech recognizer chal nahi raha. Google app/offline speech pack check karo.", true);
            return;
        }
        main.postDelayed(this::restartNow, delayMs);
    }

    private void fail(String msg, boolean fatal) {
        Listener l = listener;
        if (fatal || mode == Mode.COMMAND) {
            running = false;
            destroyRecognizer();
        }
        if (l != null) l.onError(msg, fatal);
    }

    private static String first(Bundle b) {
        if (b == null) return null;
        ArrayList<String> r = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return (r == null || r.isEmpty()) ? null : r.get(0);
    }

    /** @return text jo wake phrase ke baad aaya (khali ho sakta hai), ya null agar wake word nahi mila. */
    private String detectWake(String raw) {
        String t = raw.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{M}\\p{N}\\s]", " ")
                .replaceAll("\\s+", " ").trim();
        for (String n : wakeNames) {
            for (String p : PREFIXES) {
                String phrase = p + " " + n;
                int idx = t.indexOf(phrase);
                if (idx >= 0) return t.substring(idx + phrase.length()).trim();
            }
        }
        return null;
    }

    private final RecognitionListener rl = new RecognitionListener() {
        @Override public void onReadyForSpeech(Bundle params) {
            if (running && listener != null) listener.onListening();
        }
        @Override public void onBeginningOfSpeech() { }
        @Override public void onRmsChanged(float rms) {
            if (running && listener != null) {
                listener.onRms(Math.max(0f, Math.min(1f, (rms + 2f) / 12f)));
            }
        }
        @Override public void onBufferReceived(byte[] buffer) { }
        @Override public void onEndOfSpeech() { }
        @Override public void onError(int error) { handleError(error); }
        @Override public void onResults(Bundle results) { handleResults(first(results)); }
        @Override public void onPartialResults(Bundle partial) {
            if (mode == Mode.COMMAND && running && listener != null) {
                String t = first(partial);
                if (t != null) listener.onPartial(t);
            }
        }
        @Override public void onEvent(int eventType, Bundle params) { }
    };

    private void handleResults(String text) {
        if (!running) return;
        retries = 0;
        if (mode == Mode.WAKE) {
            String rem = text == null ? null : detectWake(text);
            if (rem != null) {
                running = false;
                destroyRecognizer();
                if (listener != null) listener.onWakeWord(rem);
            } else {
                scheduleRestart(150);
            }
            return;
        }
        running = false;
        destroyRecognizer();
        if (text == null || text.trim().isEmpty()) {
            if (listener != null) listener.onError("Kuch sunai nahi diya", false);
        } else if (listener != null) {
            listener.onFinal(text);
        }
    }

    private void handleError(int error) {
        if (!running) return;
        switch (error) {
            case 7: // NO_MATCH
            case 6: // SPEECH_TIMEOUT
                if (mode == Mode.WAKE) {
                    retries = 0;
                    scheduleRestart(200);
                } else {
                    fail("Kuch sunai nahi diya", false);
                }
                break;
            case 8: // RECOGNIZER_BUSY
            case 5: // CLIENT
                scheduleRestart(500);
                break;
            case 3: // AUDIO
                if (mode == Mode.WAKE) scheduleRestart(800);
                else fail("Audio record me problem aayi", false);
                break;
            case 9: // INSUFFICIENT_PERMISSIONS
                fail("Mic permission nahi mili", true);
                break;
            case 10: // TOO_MANY_REQUESTS
                scheduleRestart(2000);
                break;
            case 12: // LANGUAGE_NOT_SUPPORTED
            case 13: // LANGUAGE_UNAVAILABLE
                if (!languageFallbackTried) {
                    languageFallbackTried = true;
                    locale = new Locale("en", "IN");
                    scheduleRestart(100);
                } else {
                    fail("Offline speech language pack install karo (Settings > Google > Offline speech).", true);
                }
                break;
            case 1: // NETWORK_TIMEOUT
            case 2: // NETWORK
            case 4: // SERVER
                if (preferOffline) {
                    fail("Offline speech pack nahi mila. Google app me offline speech download karo.", true);
                } else {
                    fail("Speech recognition network error", false);
                }
                break;
            default:
                fail("Speech error (" + error + ")", false);
                break;
        }
    }
}
