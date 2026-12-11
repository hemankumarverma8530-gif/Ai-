package com.myra.ai;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;

import java.util.ArrayDeque;
import java.util.Locale;
import java.util.Set;

/** Android TextToSpeech wrapper (offline engine use hota hai). Emoji/markdown bolne se pehle hata diye jaate hain. */
public class TTSManager implements TextToSpeech.OnInitListener {

    private static class Pending {
        final String text;
        final Runnable done;
        Pending(String t, Runnable d) { text = t; done = d; }
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ArrayDeque<Pending> pending = new ArrayDeque<>();
    private TextToSpeech tts;
    private boolean ready;
    private float speed = 1f;
    private float pitch = 1f;
    private Locale locale = new Locale("en", "IN");
    private Runnable currentDone;
    private int counter;

    public TTSManager(Context ctx) {
        tts = new TextToSpeech(ctx.getApplicationContext(), this);
    }

    @Override
    public void onInit(int status) {
        ready = status == TextToSpeech.SUCCESS;
        if (!ready) {
            // sab pending callbacks ko aage badha do taaki UI atke nahi
            while (!pending.isEmpty()) {
                Pending p = pending.poll();
                if (p != null && p.done != null) main.post(p.done);
            }
            return;
        }
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override public void onStart(String utteranceId) { }
            @Override public void onDone(String utteranceId) { finish(); }
            @Override public void onError(String utteranceId) { finish(); }
        });
        applyLocale();
        applyParams();
        while (!pending.isEmpty()) {
            Pending p = pending.poll();
            if (p != null) speak(p.text, p.done);
        }
    }

    private void finish() {
        final Runnable r = currentDone;
        currentDone = null;
        if (r != null) main.post(r);
    }

    public void setLocale(Locale l) {
        locale = l;
        if (ready) applyLocale();
    }

    public void setSpeedPitch(float s, float p) {
        speed = s;
        pitch = p;
        if (ready) applyParams();
    }

    private void applyParams() {
        tts.setSpeechRate(speed);
        tts.setPitch(pitch);
    }

    private void applyLocale() {
        int r = tts.setLanguage(locale);
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            tts.setLanguage(Locale.getDefault());
        }
        // offline (network ki zaroorat na wali) voice prefer karo
        try {
            Set<Voice> voices = tts.getVoices();
            if (voices != null) {
                for (Voice v : voices) {
                    if (v.getLocale().equals(locale) && !v.isNetworkConnectionRequired()) {
                        tts.setVoice(v);
                        break;
                    }
                }
            }
        } catch (RuntimeException ignored) {
            // kuch engines getVoices() me crash karte hain
        }
    }

    private static String clean(String t) {
        if (t == null) return "";
        return t.replace("\n", ". ")
                .replaceAll("[*_`#~>]", "")
                .replaceAll("[^\\p{L}\\p{M}\\p{N}\\p{P}\\p{Z}]", "")
                .trim();
    }

    public void speak(String text, Runnable onDone) {
        String c = clean(text);
        if (c.isEmpty()) {
            if (onDone != null) main.post(onDone);
            return;
        }
        if (!ready) {
            pending.add(new Pending(text, onDone));
            return;
        }
        currentDone = onDone;
        int r = tts.speak(c, TextToSpeech.QUEUE_FLUSH, null, "u" + (++counter));
        if (r != TextToSpeech.SUCCESS) finish();
    }

    public void stop() {
        currentDone = null;
        pending.clear();
        if (tts != null && ready) tts.stop();
    }

    public void shutdown() {
        stop();
        if (tts != null) {
            tts.shutdown();
            tts = null;
        }
    }
}
