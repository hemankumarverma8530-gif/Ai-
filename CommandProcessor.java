package com.myra.ai;

import android.content.Context;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Bole gaye text (English / Hinglish / Hindi) ko ek Command me badalta hai. Poori tarah offline. */
public class CommandProcessor {

    public enum Type {
        OPEN_CAMERA, OPEN_GALLERY, OPEN_APP, FLASH_ON, FLASH_OFF, BT_ON, BT_OFF, WIFI_ON, WIFI_OFF,
        BRIGHT_UP, BRIGHT_DOWN, MUTE, UNMUTE, PLAY_MUSIC, STOP_MUSIC, CALL, DIAL, MESSAGE,
        OPEN_CONTACTS, TIME, DATE, BATTERY, HELP, STOP_LISTENING, UNKNOWN
    }

    public static class Command {
        public final Type type;
        public final String arg;   // app name / contact name
        public final String body;  // message body

        Command(Type type, String arg, String body) {
            this.type = type;
            this.arg = arg == null ? "" : arg;
            this.body = body == null ? "" : body;
        }
    }

    private static final Set<String> ON = new HashSet<>(Arrays.asList(
            "on", "enable", "start", "chalu", "chaalu", "shuru", "jalao", "jala", "चालू", "ऑन"));
    private static final Set<String> OFF = new HashSet<>(Arrays.asList(
            "off", "disable", "stop", "band", "bandh", "bujha", "bujhao", "बंद", "ऑफ"));
    private static final Set<String> UP = new HashSet<>(Arrays.asList(
            "increase", "up", "badha", "badhao", "zyada", "jyada", "more", "high", "full", "max", "बढ़ाओ"));
    private static final Set<String> DOWN = new HashSet<>(Arrays.asList(
            "decrease", "down", "kam", "kamm", "ghata", "ghatao", "less", "low", "dim", "min", "कम"));

    private static final Pattern CALL1 = Pattern.compile("^(?:please |zara |ek )?(call|dial|phone)\\s+(?:to\\s+)?(.+)$");
    private static final Pattern CALL2 = Pattern.compile("^(.+?)\\s+ko\\s+(call|dial|phone)(?:\\s+.*)?$");
    private static final Pattern MSG1 = Pattern.compile("^(?:send\\s+(?:a\\s+)?)?(?:message|text|sms|msg)\\s+(?:to\\s+)?(.+)$");
    private static final Pattern MSG2 = Pattern.compile("^(.+?)\\s+ko\\s+(?:message|msg|text|sms)(?:\\s+(?:karo|kar do|bhejo|send))?(?:\\s+(?:ki|ke)?\\s*(.*))?$");
    private static final Pattern OPEN1 = Pattern.compile("^(?:please\\s+)?(?:open|launch|start|run)\\s+(?:the\\s+)?(.+?)(?:\\s+app)?$");
    private static final Pattern OPEN2 = Pattern.compile("^(.+?)\\s+(?:kholo|khol do|khol|kholna|open karo|open kar do|launch karo|chalu karo|chalao)$");
    private static final Pattern SPLIT_BODY = Pattern.compile("\\s+(?:saying|that says|that|ki|bolo|likho|with message)\\s+");

    private final AppPrefs prefs;
    private final Context ctx;

    public CommandProcessor(Context c, AppPrefs p) {
        ctx = c.getApplicationContext();
        prefs = p;
    }

    private static String norm(String s) {
        String t = s.toLowerCase(Locale.ROOT)
                .replace("wi-fi", "wifi").replace("wi fi", "wifi")
                .replace("blue tooth", "bluetooth")
                .replace("what's app", "whatsapp").replace("whats app", "whatsapp")
                .replace("insta gram", "instagram").replace("you tube", "youtube");
        t = t.replaceAll("[^\\p{L}\\p{M}\\p{N}\\s]", " ").replaceAll("\\s+", " ").trim();
        return t;
    }

    private static boolean anyIn(List<String> tokens, Set<String> set) {
        for (String t : tokens) if (set.contains(t)) return true;
        return false;
    }

    private static boolean hasToken(List<String> tokens, String... words) {
        for (String w : words) if (tokens.contains(w)) return true;
        return false;
    }

    private static String stripFiller(String name) {
        String n = name.trim();
        for (int i = 0; i < 2; i++) {
            n = n.replaceAll("\\s+(karo|kar do|kardo|please|plz|abhi|now|ko)$", "").trim();
        }
        return n;
    }

    private static String canonicalApp(String a) {
        switch (a) {
            case "insta": return "instagram";
            case "yt": return "youtube";
            case "whats app": return "whatsapp";
            default: return a;
        }
    }

    public Command parse(String raw) {
        if (raw == null) return new Command(Type.UNKNOWN, "", "");
        String t = norm(raw);
        if (t.isEmpty()) return new Command(Type.UNKNOWN, "", "");
        List<String> tk = Arrays.asList(t.split(" "));
        boolean on = anyIn(tk, ON);
        boolean off = anyIn(tk, OFF);

        // stop listening
        if (t.contains("stop listening") || t.contains("sunna band") || t.contains("listening band")
                || t.equals("bye") || t.contains("goodbye") || t.contains("good bye")) {
            return new Command(Type.STOP_LISTENING, "", "");
        }

        // help
        if (t.contains("what can you do") || t.equals("help") || t.contains("kya kar sakti")
                || t.contains("kya kar sakte") || t.contains("kya kya kar")) {
            return new Command(Type.HELP, "", "");
        }

        Matcher m;
        // call / dial
        m = CALL1.matcher(t);
        if (m.matches()) {
            String name = stripFiller(m.group(2));
            if (!name.isEmpty()) {
                return new Command("dial".equals(m.group(1)) ? Type.DIAL : Type.CALL, name, "");
            }
        }
        m = CALL2.matcher(t);
        if (m.matches()) {
            return new Command("dial".equals(m.group(2)) ? Type.DIAL : Type.CALL, stripFiller(m.group(1)), "");
        }

        // message
        m = MSG2.matcher(t);
        if (m.matches() && tk.size() <= 14) {
            return new Command(Type.MESSAGE, stripFiller(m.group(1)), m.group(2) == null ? "" : m.group(2).trim());
        }
        m = MSG1.matcher(t);
        if (m.matches()) {
            String rest = m.group(1);
            String name = rest;
            String body = "";
            Matcher s = SPLIT_BODY.matcher(rest);
            if (s.find()) {
                name = rest.substring(0, s.start());
                body = rest.substring(s.end());
            }
            name = stripFiller(name);
            if (!name.isEmpty()) return new Command(Type.MESSAGE, name, body.trim());
        }

        // flashlight
        if (hasToken(tk, "flashlight", "torch", "flash", "टॉर्च", "फ्लैशलाइट")) {
            if (off && !on) return new Command(Type.FLASH_OFF, "", "");
            if (on) return new Command(Type.FLASH_ON, "", "");
        }
        // bluetooth
        if (hasToken(tk, "bluetooth", "ब्लूटूथ")) {
            if (off && !on) return new Command(Type.BT_OFF, "", "");
            if (on) return new Command(Type.BT_ON, "", "");
        }
        // wifi
        if (hasToken(tk, "wifi", "वाईफाई")) {
            if (off && !on) return new Command(Type.WIFI_OFF, "", "");
            if (on) return new Command(Type.WIFI_ON, "", "");
        }
        // brightness
        if (hasToken(tk, "brightness", "roshni", "brightnes")) {
            if (anyIn(tk, UP)) return new Command(Type.BRIGHT_UP, "", "");
            if (anyIn(tk, DOWN)) return new Command(Type.BRIGHT_DOWN, "", "");
        }
        // mute
        if (hasToken(tk, "unmute")) return new Command(Type.UNMUTE, "", "");
        if (hasToken(tk, "mute", "silent", "chup") && tk.size() <= 6) return new Command(Type.MUTE, "", "");

        // music
        if (hasToken(tk, "music", "song", "songs", "gaana", "gana", "gaane", "म्यूजिक", "गाना")) {
            if (hasToken(tk, "stop", "pause", "band", "bandh", "roko", "off")) return new Command(Type.STOP_MUSIC, "", "");
            return new Command(Type.PLAY_MUSIC, "", "");
        }

        // contacts / gallery / camera
        if (hasToken(tk, "contacts") || (hasToken(tk, "contact") && hasToken(tk, "open", "kholo", "khol", "show"))) {
            return new Command(Type.OPEN_CONTACTS, "", "");
        }
        if (hasToken(tk, "gallery", "photos", "गैलरी") && tk.size() <= 6) {
            return new Command(Type.OPEN_GALLERY, "", "");
        }
        if (hasToken(tk, "camera", "selfie", "कैमरा") && tk.size() <= 6) {
            return new Command(Type.OPEN_CAMERA, "", "");
        }

        // open app
        m = OPEN1.matcher(t);
        if (m.matches() && tk.size() <= 6) {
            return new Command(Type.OPEN_APP, canonicalApp(m.group(1).trim()), "");
        }
        m = OPEN2.matcher(t);
        if (m.matches() && tk.size() <= 6) {
            return new Command(Type.OPEN_APP, canonicalApp(m.group(1).trim()), "");
        }

        // info commands (sirf chhote sentences, taaki normal baat-cheet me galti se na chalein)
        if (tk.size() <= 6) {
            if (hasToken(tk, "battery", "charge", "बैटरी")) return new Command(Type.BATTERY, "", "");
            if (hasToken(tk, "date", "tarikh", "tareekh")) return new Command(Type.DATE, "", "");
            if (hasToken(tk, "time", "samay", "baje")) return new Command(Type.TIME, "", "");
        }
        return new Command(Type.UNKNOWN, "", "");
    }

    // ---------- recent commands / suggestions ----------
    public void recordCommand(String raw) {
        if (raw != null && !raw.trim().isEmpty()) prefs.addRecentCommand(raw.trim());
    }

    /** Voice command suggestions: recent commands + time-of-day based. */
    public List<String> getSuggestions() {
        List<String> out = new ArrayList<>();
        List<String> recent = prefs.getRecentCommands();
        for (int i = 0; i < recent.size() && out.size() < 3; i++) out.add(recent.get(i));

        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        if (h < 11) {
            addUnique(out, "What time is it?");
            addUnique(out, "Play music");
        } else if (h < 18) {
            addUnique(out, "Open WhatsApp");
            addUnique(out, "Battery status");
        } else {
            addUnique(out, "Open YouTube");
            addUnique(out, "Play music");
        }
        addUnique(out, "Open camera");
        addUnique(out, "Turn on flashlight");
        addUnique(out, "Call Mom");
        addUnique(out, "Tell me a joke");
        return out.size() > 8 ? out.subList(0, 8) : out;
    }

    private static void addUnique(List<String> l, String s) {
        for (String x : l) if (x.equalsIgnoreCase(s)) return;
        l.add(s);
    }

    /** Smart app recommendation (offline): kuch keywords se app suggest karta hai. */
    public String recommendApps(String raw) {
        if (raw == null) return null;
        String t = norm(raw);
        boolean en = AppPrefs.LANG_ENGLISH.equals(prefs.getLanguage());
        if (t.contains("photo") || t.contains("picture") || t.contains("pic ") || t.contains("tasveer")) {
            return en ? "Looks like you want a photo. Say 'open camera'." : "Lagta hai photo leni hai. Bolo 'open camera'.";
        }
        if (t.contains("video") || t.contains("watch") || t.contains("dekhna")) {
            return en ? "Want to watch something? Say 'open YouTube'." : "Kuch dekhna hai? Bolo 'open YouTube'.";
        }
        if (t.contains("chat") || t.contains("talk to") || t.contains("baat karni")) {
            return en ? "Say 'open WhatsApp' to chat." : "Chat ke liye bolo 'open WhatsApp'.";
        }
        if (t.contains("listen") || t.contains("sunna") || t.contains("mood")) {
            return en ? "How about some music? Say 'play music'." : "Music sunna hai? Bolo 'play music'.";
        }
        return null;
    }
}
