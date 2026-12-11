package com.myra.ai;

import android.os.Handler;
import android.os.Looper;
import android.util.Base64;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import okio.ByteString;

/**
 * Gemini Live API (WebSocket / BidiGenerateContent) client.
 * Audio in: 16 kHz PCM, audio out: 24 kHz PCM, streaming. Saare callbacks main thread par aate hain.
 */
public class GeminiApiService {

    public interface Callback {
        void onConnected();
        void onAudio(byte[] pcm24k);
        void onInputTranscript(String delta);
        void onOutputTranscript(String delta);
        void onTurnComplete();
        void onInterrupted();
        void onError(String message);
        void onClosed(String reason);
    }

    private static final String WS_URL =
            "wss://generativelanguage.googleapis.com/ws/"
                    + "google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent";

    private final Handler main = new Handler(Looper.getMainLooper());
    private final OkHttpClient client = new OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)      // streaming: kabhi timeout nahi
            .pingInterval(20, TimeUnit.SECONDS)
            .build();

    private WebSocket socket;
    private volatile boolean ready;
    private int generation;

    public boolean isReady() { return ready; }

    public synchronized void connect(String apiKey, VoiceModel model, String voiceName,
                                     String systemPrompt, Callback cb) {
        close();
        final int gen = ++generation;
        final String setupJson = buildSetup(model, voiceName, systemPrompt).toString();

        // API key sirf TLS (wss) par jaati hai; network_security_config cleartext band rakhta hai.
        Request req = new Request.Builder().url(WS_URL + "?key=" + apiKey).build();
        socket = client.newWebSocket(req, new WebSocketListener() {
            @Override
            public void onOpen(WebSocket ws, Response response) {
                ws.send(setupJson);
            }

            @Override
            public void onMessage(WebSocket ws, String text) {
                handle(gen, text, cb);
            }

            @Override
            public void onMessage(WebSocket ws, ByteString bytes) {
                handle(gen, bytes.utf8(), cb);
            }

            @Override
            public void onClosing(WebSocket ws, int code, String reason) {
                ws.close(code, reason);
            }

            @Override
            public void onClosed(WebSocket ws, int code, String reason) {
                post(gen, () -> {
                    ready = false;
                    cb.onClosed(code + (reason == null || reason.isEmpty() ? "" : " " + reason));
                });
            }

            @Override
            public void onFailure(WebSocket ws, Throwable t, Response response) {
                String msg = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
                if (response != null) {
                    int code = response.code();
                    if (code == 400 || code == 401 || code == 403) {
                        msg = "API key galat ya allowed nahi hai (HTTP " + code + ")";
                    } else {
                        msg = "HTTP " + code + " " + response.message();
                    }
                }
                final String m = msg;
                post(gen, () -> {
                    ready = false;
                    cb.onError(m);
                });
            }
        });
    }

    private void post(int gen, Runnable r) {
        main.post(() -> {
            if (gen == generation) r.run();
        });
    }

    private JsonObject buildSetup(VoiceModel model, String voiceName, String systemPrompt) {
        JsonObject setup = new JsonObject();
        setup.addProperty("model", "models/" + model.modelId);

        JsonObject gen = new JsonObject();
        JsonArray mods = new JsonArray();
        mods.add("AUDIO");
        gen.add("responseModalities", mods);
        JsonObject prebuilt = new JsonObject();
        prebuilt.addProperty("voiceName", voiceName);
        JsonObject voiceCfg = new JsonObject();
        voiceCfg.add("prebuiltVoiceConfig", prebuilt);
        JsonObject speech = new JsonObject();
        speech.add("voiceConfig", voiceCfg);
        gen.add("speechConfig", speech);
        setup.add("generationConfig", gen);

        JsonObject part = new JsonObject();
        part.addProperty("text", systemPrompt);
        JsonArray parts = new JsonArray();
        parts.add(part);
        JsonObject sys = new JsonObject();
        sys.add("parts", parts);
        setup.add("systemInstruction", sys);

        setup.add("inputAudioTranscription", new JsonObject());
        setup.add("outputAudioTranscription", new JsonObject());

        // lambi baat-cheet ke liye session compression
        JsonObject compression = new JsonObject();
        compression.add("slidingWindow", new JsonObject());
        setup.add("contextWindowCompression", compression);

        JsonObject root = new JsonObject();
        root.add("setup", setup);
        return root;
    }

    private void handle(int gen, String text, Callback cb) {
        final JsonObject o;
        try {
            JsonElement el = JsonParser.parseString(text);
            if (!el.isJsonObject()) return;
            o = el.getAsJsonObject();
        } catch (RuntimeException e) {
            return;
        }

        if (o.has("setupComplete")) {
            post(gen, () -> {
                ready = true;
                cb.onConnected();
            });
            return;
        }
        if (o.has("error")) {
            final String m = o.get("error").toString();
            post(gen, () -> cb.onError(m));
            return;
        }
        if (o.has("goAway")) {
            post(gen, () -> cb.onClosed("goAway"));
            return;
        }
        if (!o.has("serverContent") || !o.get("serverContent").isJsonObject()) return;
        JsonObject sc = o.getAsJsonObject("serverContent");

        if (sc.has("interrupted") && sc.get("interrupted").getAsBoolean()) {
            post(gen, cb::onInterrupted);
        }
        String in = transcript(sc, "inputTranscription");
        if (in != null) post(gen, () -> cb.onInputTranscript(in));

        if (sc.has("modelTurn") && sc.get("modelTurn").isJsonObject()) {
            JsonObject mt = sc.getAsJsonObject("modelTurn");
            if (mt.has("parts") && mt.get("parts").isJsonArray()) {
                for (JsonElement pe : mt.getAsJsonArray("parts")) {
                    if (!pe.isJsonObject()) continue;
                    JsonObject p = pe.getAsJsonObject();
                    if (p.has("inlineData") && p.get("inlineData").isJsonObject()) {
                        JsonObject idata = p.getAsJsonObject("inlineData");
                        if (idata.has("data")) {
                            try {
                                byte[] pcm = Base64.decode(idata.get("data").getAsString(), Base64.DEFAULT);
                                post(gen, () -> cb.onAudio(pcm));
                            } catch (IllegalArgumentException ignored) {
                                // kharab base64 chunk, skip
                            }
                        }
                    }
                }
            }
        }
        String out = transcript(sc, "outputTranscription");
        if (out != null) post(gen, () -> cb.onOutputTranscript(out));

        if (sc.has("turnComplete") && sc.get("turnComplete").getAsBoolean()) {
            post(gen, cb::onTurnComplete);
        }
    }

    private static String transcript(JsonObject sc, String key) {
        if (sc.has(key) && sc.get(key).isJsonObject()) {
            JsonObject t = sc.getAsJsonObject(key);
            if (t.has("text")) return t.get("text").getAsString();
        }
        return null;
    }

    // ---------------- sending ----------------
    public void sendAudio(byte[] pcm16k) {
        WebSocket ws = socket;
        if (ws == null || !ready) return;
        JsonObject audio = new JsonObject();
        audio.addProperty("data", Base64.encodeToString(pcm16k, Base64.NO_WRAP));
        audio.addProperty("mimeType", "audio/pcm;rate=16000");
        JsonObject rt = new JsonObject();
        rt.add("audio", audio);
        JsonObject root = new JsonObject();
        root.add("realtimeInput", rt);
        ws.send(root.toString());
    }

    public void sendText(String text) {
        WebSocket ws = socket;
        if (ws == null || !ready) return;
        JsonObject rt = new JsonObject();
        rt.addProperty("text", text);
        JsonObject root = new JsonObject();
        root.add("realtimeInput", rt);
        ws.send(root.toString());
    }

    public synchronized void close() {
        generation++;           // purane callbacks ignore ho jaayenge
        ready = false;
        if (socket != null) {
            socket.close(1000, "bye");
            socket = null;
        }
    }
}
