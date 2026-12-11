package com.myra.ai;

import android.Manifest;
import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Assistant ka "dimaag": voice (offline), Gemini Live (online), commands, TTS, history sab yahin judte hain.
 * Singleton hai, isliye orientation change par bhi session nahi tootta. Sab methods main thread par.
 */
public class AIChatManager {

    public enum State { IDLE, WAKE_WAITING, CONNECTING, LISTENING, THINKING, SPEAKING }
    private enum Mode { NONE, ONLINE, OFFLINE }

    public interface Listener {
        void onStateChanged(State state);
        void onUserText(String text, boolean isFinal);
        void onAiText(String text, boolean isFinal);
        void onMessageAdded(ChatMessage message);
        void onAudioLevel(float level);
        void onNotice(String message);
        void onHistoryCleared();
    }

    private static final long IDLE_TIMEOUT_MS = 5 * 60 * 1000L;
    private static final int MAX_HISTORY = 100;

    private static AIChatManager instance;

    public static synchronized AIChatManager get(Context c) {
        if (instance == null) instance = new AIChatManager(c.getApplicationContext());
        return instance;
    }

    private final Context ctx;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AppPrefs prefs;
    private final PersonalityManager personality = new PersonalityManager();
    private final TTSManager tts;
    private final VoiceRecognizerManager voice;
    private final GeminiApiService gemini = new GeminiApiService();
    private final AudioStreamer audio = new AudioStreamer();
    private final CommandProcessor processor;
    private final ActionExecutor executor;
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private final List<ChatMessage> history;
    private final Random random = new Random();

    private State state = State.IDLE;
    private Mode mode = Mode.NONE;
    private boolean active;
    private volatile boolean geminiReady;
    private boolean micEnabled;
    private boolean fellBackOffline;
    private boolean wakeTriggered;
    private int reconnects;
    private String pendingText;
    private final StringBuilder userBuf = new StringBuilder();
    private final StringBuilder aiBuf = new StringBuilder();
    private long lastLevelPost;

    private AIChatManager(Context c) {
        ctx = c;
        prefs = new AppPrefs(c);
        tts = new TTSManager(c);
        voice = new VoiceRecognizerManager(c);
        processor = new CommandProcessor(c, prefs);
        executor = new ActionExecutor(c, prefs);
        history = prefs.loadHistory();
        audio.setOutputLevelListener(this::postLevel);
        applyVoiceParams();
        registerNetworkCallback();
    }

    // =====================================================================================
    //  Public API
    // =====================================================================================
    public void addListener(Listener l) { if (!listeners.contains(l)) listeners.add(l); }
    public void removeListener(Listener l) { listeners.remove(l); }
    public State getState() { return state; }
    public boolean isActive() { return active; }
    public List<ChatMessage> getHistory() { return new ArrayList<>(history); }
    public List<String> getSuggestions() { return processor.getSuggestions(); }

    public String getModeLabel() {
        if (state == State.IDLE || state == State.WAKE_WAITING) {
            if (prefs.isOfflineOnly()) return "Offline mode";
            if (canUseGemini()) return "Online • " + prefs.getVoiceModel().label;
            return "Offline • internet / API key nahi";
        }
        return mode == Mode.ONLINE ? "Online • " + prefs.getVoiceModel().label : "Offline";
    }

    /** Mic button: chalu ho to band, band ho to chalu. */
    public void toggleMic() {
        if (state == State.IDLE || state == State.WAKE_WAITING) startActive();
        else stopActive();
    }

    public void startActive() {
        if (!PermissionManager.hasPermission(ctx, Manifest.permission.RECORD_AUDIO)) {
            notice("Mic permission chahiye");
            return;
        }
        if (active) return;
        stopWake();
        active = true;
        fellBackOffline = false;
        reconnects = 0;
        ListeningService.start(ctx);
        resetIdleTimer();
        if (canUseGemini()) {
            startOnline(true);
        } else {
            if (!prefs.isOfflineOnly() && prefs.getApiKey().isEmpty()) {
                notice("Gemini API key set nahi hai, offline mode chal raha hai");
            }
            startOffline();
        }
    }

    public void stopActive() {
        active = false;
        wakeTriggered = false;
        main.removeCallbacks(idleStop);
        voice.stop();
        tts.stop();
        stopOnlineSession();
        mode = Mode.NONE;
        pendingText = null;
        userBuf.setLength(0);
        aiBuf.setLength(0);
        setState(State.IDLE);
        if (prefs.isWakeEnabled()) startWakeIfEnabled();
        else ListeningService.stop(ctx);
    }

    /** Notification ke Stop button se: sab kuch band, wake word bhi. */
    public void stopEverything() {
        prefs.setWakeEnabled(false);
        stopWake();
        stopActive();
    }

    /** Typed message ya wake-word ke baad ka command. */
    public void sendText(String raw) {
        final String text = raw == null ? "" : raw.trim();
        if (text.isEmpty()) return;
        resetIdleTimer();
        CommandProcessor.Command c = processor.parse(text);

        // 1) Gemini session chal raha hai
        if (active && mode == Mode.ONLINE) {
            addMessage(ChatMessage.USER, text);
            notifyUser(text, true);
            if (c.type != CommandProcessor.Type.UNKNOWN) runLocalCommand(c, text);
            if (geminiReady) {
                gemini.sendText(text);
                setState(State.THINKING);
            } else {
                pendingText = text;
            }
            return;
        }

        // 2) Abhi session nahi hai, internet hai aur ye normal baat-cheet hai -> Gemini
        if (!active && c.type == CommandProcessor.Type.UNKNOWN && canUseGemini()) {
            stopWake();
            addMessage(ChatMessage.USER, text);
            notifyUser(text, true);
            pendingText = text;
            active = true;
            fellBackOffline = false;
            reconnects = 0;
            boolean hasMic = PermissionManager.hasPermission(ctx, Manifest.permission.RECORD_AUDIO);
            if (hasMic) ListeningService.start(ctx);
            resetIdleTimer();
            startOnline(hasMic);
            return;
        }

        // 3) Offline route
        voice.stop();
        tts.stop();
        if (state == State.WAKE_WAITING) setState(State.IDLE);
        handleOfflineUtterance(text);
    }

    public void clearHistory() {
        history.clear();
        prefs.saveHistory(history);
        for (Listener l : listeners) l.onHistoryCleared();
    }

    /** Settings badalne par call karo. */
    public void onSettingsChanged() {
        applyVoiceParams();
        audio.setPlaybackParams(prefs.getSpeed(), prefs.getPitch());
        if (state == State.WAKE_WAITING) {
            voice.stop();
            setState(State.IDLE);
        }
        if (state == State.IDLE && prefs.isWakeEnabled()) startWakeIfEnabled();
        else if (!prefs.isWakeEnabled() && state == State.IDLE) ListeningService.stop(ctx);
    }

    /** Voice model / voice / personality / language badalne par online session dobara shuru karo. */
    public void restartSession() {
        if (active && mode == Mode.ONLINE) {
            stopOnlineSession();
            startOnline(micEnabled);
        }
    }

    public void startWakeIfEnabled() {
        if (!prefs.isWakeEnabled() || active || state == State.WAKE_WAITING) return;
        if (!PermissionManager.hasPermission(ctx, Manifest.permission.RECORD_AUDIO)) return;
        if (!VoiceRecognizerManager.isAvailable(ctx)) return;
        voice.setWakeNames(wakeNames());
        ListeningService.start(ctx);
        voice.start(VoiceRecognizerManager.Mode.WAKE, true, true, recognizerLocale(), voiceListener);
        setState(State.WAKE_WAITING);
    }

    public void stopWake() {
        if (state == State.WAKE_WAITING) {
            voice.stop();
            setState(State.IDLE);
        }
    }

    // =====================================================================================
    //  Online (Gemini Live)
    // =====================================================================================
    private boolean isNetworkAvailable() {
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            Network n = cm.getActiveNetwork();
            NetworkCapabilities nc = n == null ? null : cm.getNetworkCapabilities(n);
            return nc != null && nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    && nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private boolean canUseGemini() {
        return !prefs.isOfflineOnly() && isNetworkAvailable() && !prefs.getApiKey().isEmpty();
    }

    private void startOnline(boolean withMic) {
        mode = Mode.ONLINE;
        micEnabled = withMic;
        geminiReady = false;
        userBuf.setLength(0);
        aiBuf.setLength(0);
        setState(State.CONNECTING);
        gemini.connect(prefs.getApiKey(), prefs.getVoiceModel(), personality.resolveVoice(prefs),
                personality.systemPrompt(prefs, recentContext(10)), geminiCb);
    }

    private void stopOnlineSession() {
        geminiReady = false;
        audio.stopCapture();
        audio.stopPlayback();
        gemini.close();
    }

    private final GeminiApiService.Callback geminiCb = new GeminiApiService.Callback() {
        @Override public void onConnected() {
            geminiReady = true;
            audio.startPlayback(prefs.getSpeed(), prefs.getPitch());
            if (micEnabled) {
                boolean ok = audio.startCapture((pcm, level) -> {
                    if (geminiReady) gemini.sendAudio(pcm);
                    postLevel(level);
                });
                if (!ok) {
                    notice("Mic start nahi ho paya");
                    stopActive();
                    return;
                }
            }
            setState(State.LISTENING);
            if (pendingText != null) {
                gemini.sendText(pendingText);
                pendingText = null;
                setState(State.THINKING);
            }
        }

        @Override public void onAudio(byte[] pcm) {
            flushUserUtterance();
            if (prefs.isAutoSpeak()) audio.enqueue(pcm);
            setState(State.SPEAKING);
        }

        @Override public void onInputTranscript(String delta) {
            resetIdleTimer();
            userBuf.append(delta);
            notifyUser(userBuf.toString().trim(), false);
        }

        @Override public void onOutputTranscript(String delta) {
            flushUserUtterance();
            aiBuf.append(delta);
            for (Listener l : listeners) l.onAiText(aiBuf.toString().trim(), false);
        }

        @Override public void onTurnComplete() {
            flushUserUtterance();
            finishAiTurn();
            setState(State.LISTENING);
        }

        @Override public void onInterrupted() {
            audio.flushPlayback();
            finishAiTurn();
            setState(State.LISTENING);
        }

        @Override public void onError(String message) {
            fallbackToOffline(message);
        }

        @Override public void onClosed(String reason) {
            if (!active || mode != Mode.ONLINE) return;
            if (reconnects < 2) {
                reconnects++;
                notice("Reconnecting… (" + reason + ")");
                stopOnlineSession();
                startOnline(micEnabled);
            } else {
                fallbackToOffline(reason);
            }
        }
    };

    private void fallbackToOffline(String reason) {
        if (!active) return;
        notice("Online fail: " + reason + " → offline mode");
        stopOnlineSession();
        fellBackOffline = true;
        startOffline();
    }

    /** User ne jo bola uska text ek baar chat me daalo aur local command ho to chalao. */
    private void flushUserUtterance() {
        String text = userBuf.toString().trim();
        userBuf.setLength(0);
        if (text.isEmpty()) return;
        addMessage(ChatMessage.USER, text);
        notifyUser(text, true);
        CommandProcessor.Command c = processor.parse(text);
        if (c.type != CommandProcessor.Type.UNKNOWN) runLocalCommand(c, text);
    }

    private void finishAiTurn() {
        String t = aiBuf.toString().trim();
        aiBuf.setLength(0);
        if (t.isEmpty()) return;
        addMessage(ChatMessage.AI, t);
        for (Listener l : listeners) l.onAiText(t, true);
    }

    private void runLocalCommand(CommandProcessor.Command c, String text) {
        ActionExecutor.Result r = executor.execute(c);
        processor.recordCommand(text);
        addMessage(ChatMessage.SYSTEM, (r.ok ? "✔ " : "⚠ ") + r.message);
        if (c.type == CommandProcessor.Type.STOP_LISTENING) main.post(this::stopActive);
    }

    // =====================================================================================
    //  Offline (SpeechRecognizer + local commands + TTS)
    // =====================================================================================
    private void startOffline() {
        mode = Mode.OFFLINE;
        setState(State.LISTENING);
        if (!VoiceRecognizerManager.isAvailable(ctx)) {
            notice("Is phone me speech recognition available nahi hai");
            stopActive();
            return;
        }
        if (wakeTriggered) {
            wakeTriggered = false;
            setState(State.SPEAKING);
            tts.speak(personality.greeting(prefs), () -> main.post(this::listenOffline));
        } else {
            listenOffline();
        }
    }

    private void listenOffline() {
        if (!active || mode != Mode.OFFLINE) return;
        tts.stop();
        voice.start(VoiceRecognizerManager.Mode.COMMAND, false, true, recognizerLocale(), voiceListener);
    }

    private final VoiceRecognizerManager.Listener voiceListener = new VoiceRecognizerManager.Listener() {
        @Override public void onListening() {
            if (state != State.WAKE_WAITING && active) setState(State.LISTENING);
        }

        @Override public void onPartial(String text) {
            notifyUser(text, false);
        }

        @Override public void onFinal(String text) {
            resetIdleTimer();
            handleOfflineUtterance(text);
        }

        @Override public void onRms(float level) {
            if (state != State.WAKE_WAITING) postLevel(level);
        }

        @Override public void onWakeWord(String remainder) {
            setState(State.IDLE);
            if (remainder == null || remainder.isEmpty()) {
                wakeTriggered = true;
                startActive();
            } else {
                sendText(remainder);
            }
        }

        @Override public void onError(String message, boolean fatal) {
            if (state == State.WAKE_WAITING) {
                setState(State.IDLE);
                notice(message);
                return;
            }
            if (!active) return;
            if (fatal) {
                notice(message);
                stopActive();
            } else if (prefs.isContinuous()) {
                main.postDelayed(AIChatManager.this::listenOffline, 400);
            } else {
                notice(message);
                stopActive();
            }
        }
    };

    private void handleOfflineUtterance(String raw) {
        final String text = raw == null ? "" : raw.trim();
        if (text.isEmpty()) {
            afterOfflineReply();
            return;
        }
        addMessage(ChatMessage.USER, text);
        notifyUser(text, true);
        setState(State.THINKING);

        CommandProcessor.Command c = processor.parse(text);
        String reply;
        boolean stopAfter = false;
        if (c.type == CommandProcessor.Type.STOP_LISTENING) {
            reply = tr("Okay, bye!", "Theek hai, bye!");
            stopAfter = true;
        } else if (c.type != CommandProcessor.Type.UNKNOWN) {
            ActionExecutor.Result r = executor.execute(c);
            processor.recordCommand(text);
            reply = r.message;
        } else {
            reply = offlineFallback(text);
        }
        reply = personality.decorate(prefs, reply);
        addMessage(ChatMessage.AI, reply);
        for (Listener l : listeners) l.onAiText(reply, true);
        speakThen(reply, stopAfter ? this::stopActive : this::afterOfflineReply);
    }

    private void speakThen(String reply, Runnable next) {
        if (prefs.isAutoSpeak()) {
            setState(State.SPEAKING);
            tts.speak(reply, () -> main.post(next));
        } else {
            next.run();
        }
    }

    private void afterOfflineReply() {
        if (active && mode == Mode.OFFLINE && prefs.isContinuous()) {
            listenOffline();
        } else if (active) {
            stopActive();
        } else {
            setState(State.IDLE);
            startWakeIfEnabled();
        }
    }

    private String offlineFallback(String raw) {
        String t = raw.toLowerCase(Locale.ROOT);
        boolean en = AppPrefs.LANG_ENGLISH.equals(prefs.getLanguage());
        if (t.matches(".*\\b(hi|hello|hey|namaste|hii)\\b.*")) return personality.greeting(prefs);
        if (t.contains("how are you") || t.contains("kaise ho") || t.contains("kaisi ho")) {
            return tr("I'm doing great, thanks for asking!", "Main bilkul theek hoon, poochne ke liye shukriya!");
        }
        if (t.contains("your name") || t.contains("tumhara naam") || t.contains("aapka naam")) {
            return tr("I'm " + prefs.getAssistantName() + ".", "Main " + prefs.getAssistantName() + " hoon.");
        }
        if (t.contains("thank") || t.contains("shukriya") || t.contains("dhanyavad")) {
            return tr("You're welcome!", "Koi baat nahi!");
        }
        if (t.contains("joke") || t.contains("chutkula")) return personality.randomJoke(en);
        if (t.contains("love you")) {
            return prefs.getPersonality() == PersonalityManager.Mode.NORMAL
                    ? tr("That's kind of you!", "Aap bahut acche ho!")
                    : tr("Love you too!", "Love you too!");
        }
        String rec = processor.recommendApps(raw);
        if (rec != null) return rec;
        String[] fallbacks = en ? new String[]{
                "I can't answer that offline. Turn on the internet and I'll chat with Gemini. Or try: open camera.",
                "That needs the internet. Offline I can open apps, call, and control your phone."
        } : new String[]{
                "Ye offline mujhe nahi aata. Internet on karo to Gemini se baat karungi. Ya bolo: open camera.",
                "Iske liye internet chahiye. Offline main apps kholna, call karna aur phone control kar sakti hoon."
        };
        return fallbacks[random.nextInt(fallbacks.length)];
    }

    // =====================================================================================
    //  Network changes -> automatic online/offline switching
    // =====================================================================================
    private void registerNetworkCallback() {
        try {
            ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
            cm.registerDefaultNetworkCallback(new ConnectivityManager.NetworkCallback() {
                @Override public void onLost(Network network) { main.post(AIChatManager.this::onNetworkLost); }
                @Override public void onAvailable(Network network) { main.postDelayed(AIChatManager.this::onNetworkBack, 1500); }
            });
        } catch (RuntimeException ignored) {
            // network callback optional hai
        }
    }

    private void onNetworkLost() {
        if (active && mode == Mode.ONLINE) {
            notice("Internet chala gaya, offline mode on");
            stopOnlineSession();
            fellBackOffline = true;
            startOffline();
        }
    }

    private void onNetworkBack() {
        if (active && mode == Mode.OFFLINE && fellBackOffline && canUseGemini()) {
            fellBackOffline = false;
            notice("Internet wapas aa gaya, online mode on");
            voice.stop();
            tts.stop();
            startOnline(true);
        }
    }

    // =====================================================================================
    //  Helpers
    // =====================================================================================
    private final Runnable idleStop = () -> {
        if (active) {
            notice("Kaafi der se koi awaaz nahi, listening band kar di");
            stopActive();
        }
    };

    private void resetIdleTimer() {
        main.removeCallbacks(idleStop);
        if (active && !(prefs.isContinuous() && mode == Mode.OFFLINE)) {
            main.postDelayed(idleStop, IDLE_TIMEOUT_MS);
        }
    }

    private String tr(String en, String hi) {
        return AppPrefs.LANG_ENGLISH.equals(prefs.getLanguage()) ? en : hi;
    }

    private Locale recognizerLocale() {
        return AppPrefs.LANG_ENGLISH.equals(prefs.getLanguage())
                ? new Locale("en", "IN") : new Locale("hi", "IN");
    }

    private void applyVoiceParams() {
        tts.setLocale(AppPrefs.LANG_HINDI.equals(prefs.getLanguage())
                ? new Locale("hi", "IN") : new Locale("en", "IN"));
        tts.setSpeedPitch(prefs.getSpeed(), prefs.getPitch());
    }

    private List<String> wakeNames() {
        List<String> names = new ArrayList<>(Arrays.asList("myra", "nova"));
        String n = prefs.getAssistantName().toLowerCase(Locale.ROOT).trim();
        if (!n.isEmpty() && !names.contains(n)) names.add(n);
        return names;
    }

    private String recentContext(int n) {
        StringBuilder sb = new StringBuilder();
        int count = 0;
        for (int i = history.size() - 1; i >= 0 && count < n; i--) {
            ChatMessage m = history.get(i);
            if (ChatMessage.SYSTEM.equals(m.role)) continue;
            String t = m.text.length() > 200 ? m.text.substring(0, 200) : m.text;
            sb.insert(0, (ChatMessage.USER.equals(m.role) ? "User: " : "Assistant: ") + t + "\n");
            count++;
        }
        return sb.toString().trim();
    }

    private void addMessage(String role, String text) {
        ChatMessage m = new ChatMessage(role, text);
        history.add(m);
        while (history.size() > MAX_HISTORY) history.remove(0);
        prefs.saveHistory(history);
        for (Listener l : listeners) l.onMessageAdded(m);
    }

    private void setState(State s) {
        if (state == s) return;
        state = s;
        for (Listener l : listeners) l.onStateChanged(s);
    }

    private void notifyUser(String text, boolean fin) {
        for (Listener l : listeners) l.onUserText(text, fin);
    }

    private void notice(String msg) {
        for (Listener l : listeners) l.onNotice(msg);
    }

    /** Kisi bhi thread se safe; UI updates ~25 fps tak limit. */
    private void postLevel(final float level) {
        long now = SystemClock.uptimeMillis();
        if (now - lastLevelPost < 40) return;
        lastLevelPost = now;
        main.post(() -> {
            for (Listener l : listeners) l.onAudioLevel(level);
        });
    }
}
