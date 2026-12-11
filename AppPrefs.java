package com.myra.ai;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.security.crypto.EncryptedSharedPreferences;
import androidx.security.crypto.MasterKey;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.io.IOException;
import java.lang.reflect.Type;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.List;

/** Saari settings ek jagah. API key EncryptedSharedPreferences me store hoti hai. */
public class AppPrefs {
    public static final String LANG_HINGLISH = "hinglish";
    public static final String LANG_ENGLISH = "english";
    public static final String LANG_HINDI = "hindi";

    public static final String STYLE_SHORT = "short";
    public static final String STYLE_BALANCED = "balanced";
    public static final String STYLE_DETAILED = "detailed";

    private static final String K_NAME = "assistant_name";
    private static final String K_PERSONALITY = "personality";
    private static final String K_LANGUAGE = "language";
    private static final String K_STYLE = "style";
    private static final String K_VOICE_MODEL = "voice_model";
    private static final String K_VOICE = "voice_name";
    private static final String K_SPEED = "speed";
    private static final String K_PITCH = "pitch";
    private static final String K_DARK = "dark";
    private static final String K_OFFLINE = "offline_only";
    private static final String K_AUTOSPEAK = "auto_speak";
    private static final String K_WAKE = "wake";
    private static final String K_CONT = "continuous";
    private static final String K_LISTEN_OPEN = "listen_on_open";
    private static final String K_HISTORY = "history";
    private static final String K_CMDS = "recent_commands";
    private static final String K_API = "gemini_key";

    private static final Gson GSON = new Gson();

    private final Context ctx;
    private final SharedPreferences sp;
    private SharedPreferences secure;

    public AppPrefs(Context c) {
        ctx = c.getApplicationContext();
        sp = ctx.getSharedPreferences("myra_prefs", Context.MODE_PRIVATE);
    }

    // ---------- simple settings ----------
    public String getAssistantName() { return sp.getString(K_NAME, "Myra"); }
    public void setAssistantName(String v) { sp.edit().putString(K_NAME, v).apply(); }

    public PersonalityManager.Mode getPersonality() {
        try {
            return PersonalityManager.Mode.valueOf(sp.getString(K_PERSONALITY, "NORMAL"));
        } catch (Exception e) {
            return PersonalityManager.Mode.NORMAL;
        }
    }
    public void setPersonality(PersonalityManager.Mode m) { sp.edit().putString(K_PERSONALITY, m.name()).apply(); }

    public String getLanguage() { return sp.getString(K_LANGUAGE, LANG_HINGLISH); }
    public void setLanguage(String v) { sp.edit().putString(K_LANGUAGE, v).apply(); }

    public String getStyle() { return sp.getString(K_STYLE, STYLE_BALANCED); }
    public void setStyle(String v) { sp.edit().putString(K_STYLE, v).apply(); }

    public VoiceModel getVoiceModel() {
        return VoiceModel.fromId(sp.getString(K_VOICE_MODEL, VoiceModel.GEMINI_2_5_NATIVE_AUDIO.modelId));
    }
    public void setVoiceModel(VoiceModel m) { sp.edit().putString(K_VOICE_MODEL, m.modelId).apply(); }

    public String getVoice() { return sp.getString(K_VOICE, "Auto"); }
    public void setVoice(String v) { sp.edit().putString(K_VOICE, v).apply(); }

    public float getSpeed() { return sp.getFloat(K_SPEED, 1.0f); }
    public void setSpeed(float v) { sp.edit().putFloat(K_SPEED, v).apply(); }

    public float getPitch() { return sp.getFloat(K_PITCH, 1.0f); }
    public void setPitch(float v) { sp.edit().putFloat(K_PITCH, v).apply(); }

    public boolean isDark() { return sp.getBoolean(K_DARK, true); }
    public void setDark(boolean v) { sp.edit().putBoolean(K_DARK, v).apply(); }

    public boolean isOfflineOnly() { return sp.getBoolean(K_OFFLINE, false); }
    public void setOfflineOnly(boolean v) { sp.edit().putBoolean(K_OFFLINE, v).apply(); }

    public boolean isAutoSpeak() { return sp.getBoolean(K_AUTOSPEAK, true); }
    public void setAutoSpeak(boolean v) { sp.edit().putBoolean(K_AUTOSPEAK, v).apply(); }

    public boolean isWakeEnabled() { return sp.getBoolean(K_WAKE, false); }
    public void setWakeEnabled(boolean v) { sp.edit().putBoolean(K_WAKE, v).apply(); }

    public boolean isContinuous() { return sp.getBoolean(K_CONT, false); }
    public void setContinuous(boolean v) { sp.edit().putBoolean(K_CONT, v).apply(); }

    public boolean isListenOnOpen() { return sp.getBoolean(K_LISTEN_OPEN, false); }
    public void setListenOnOpen(boolean v) { sp.edit().putBoolean(K_LISTEN_OPEN, v).apply(); }

    // ---------- API key (encrypted) ----------
    private synchronized SharedPreferences securePrefs() {
        if (secure != null) return secure;
        try {
            MasterKey key = new MasterKey.Builder(ctx)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build();
            secure = EncryptedSharedPreferences.create(ctx, "myra_secure", key,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM);
        } catch (GeneralSecurityException | IOException e) {
            secure = null;
        }
        return secure;
    }

    /** Pehle user ki saved key, nahi to local.properties se aayi BuildConfig key. */
    public String getApiKey() {
        String k = "";
        SharedPreferences s = securePrefs();
        if (s != null) k = s.getString(K_API, "");
        if (k == null || k.trim().isEmpty()) k = BuildConfig.GEMINI_API_KEY;
        return k == null ? "" : k.trim();
    }

    public boolean setApiKey(String key) {
        SharedPreferences s = securePrefs();
        if (s == null) return false;
        s.edit().putString(K_API, key == null ? "" : key.trim()).apply();
        return true;
    }

    // ---------- chat history + recent commands ----------
    public List<ChatMessage> loadHistory() {
        try {
            Type t = new TypeToken<List<ChatMessage>>() {}.getType();
            List<ChatMessage> l = GSON.fromJson(sp.getString(K_HISTORY, "[]"), t);
            return l == null ? new ArrayList<>() : l;
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    public void saveHistory(List<ChatMessage> list) {
        sp.edit().putString(K_HISTORY, GSON.toJson(list)).apply();
    }

    public List<String> getRecentCommands() {
        try {
            Type t = new TypeToken<List<String>>() {}.getType();
            List<String> l = GSON.fromJson(sp.getString(K_CMDS, "[]"), t);
            return l == null ? new ArrayList<>() : l;
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    public void addRecentCommand(String cmd) {
        List<String> l = getRecentCommands();
        l.remove(cmd);
        l.add(0, cmd);
        while (l.size() > 20) l.remove(l.size() - 1);
        sp.edit().putString(K_CMDS, GSON.toJson(l)).apply();
    }
}
