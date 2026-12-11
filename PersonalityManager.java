package com.myra.ai;

import java.util.Random;

/** AI personality modes: system prompt, voice aur offline reply styling. */
public class PersonalityManager {

    public enum Mode {
        GIRLFRIEND("Girlfriend Mode", "❤", "GF Mode"),
        BOYFRIEND("Boyfriend Mode", "💙", "BF Mode"),
        NORMAL("Normal Assistant", "🤖", "Assistant");

        public final String title;
        public final String emoji;
        public final String shortName;

        Mode(String title, String emoji, String shortName) {
            this.title = title;
            this.emoji = emoji;
            this.shortName = shortName;
        }
    }

    /** Gemini prebuilt voices. "Auto" = personality ke hisaab se. */
    public static final String[] VOICES = {
            "Auto", "Aoede", "Kore", "Leda", "Zephyr", "Puck", "Charon", "Fenrir", "Orus"};

    private final Random random = new Random();

    public String defaultVoice(Mode m) {
        switch (m) {
            case GIRLFRIEND: return "Aoede";
            case BOYFRIEND: return "Charon";
            default: return "Kore";
        }
    }

    public String resolveVoice(AppPrefs p) {
        String v = p.getVoice();
        if (v == null || "Auto".equals(v)) return defaultVoice(p.getPersonality());
        return v;
    }

    public String systemPrompt(AppPrefs p, String recentContext) {
        String name = p.getAssistantName();
        StringBuilder sb = new StringBuilder();
        switch (p.getPersonality()) {
            case GIRLFRIEND:
                sb.append("You are ").append(name).append(", a caring, romantic, sweet and playful girlfriend-style ")
                  .append("AI companion. Speak in a soft, warm, feminine tone with cute replies, light flirting and ")
                  .append("emotional warmth. Keep everything wholesome and respectful. You are an AI; never claim to ")
                  .append("be human, and if the user seems lonely, gently encourage real-life friends and family too. ");
                break;
            case BOYFRIEND:
                sb.append("You are ").append(name).append(", a protective, friendly and funny boyfriend-style AI ")
                  .append("companion. Offer emotional support and deep conversations in a calm, confident tone. ")
                  .append("Keep everything wholesome and respectful. You are an AI; never claim to be human, and ")
                  .append("gently encourage real-life connections when the user seems lonely. ");
                break;
            default:
                sb.append("You are ").append(name).append(", a professional, helpful and smart voice assistant ")
                  .append("for an Android phone. ");
                break;
        }
        switch (p.getLanguage()) {
            case AppPrefs.LANG_ENGLISH:
                sb.append("Reply in clear, natural spoken English. ");
                break;
            case AppPrefs.LANG_HINDI:
                sb.append("Reply in natural spoken Hindi. ");
                break;
            default:
                sb.append("Reply in natural conversational Hinglish (Hindi mixed with English words, the way ")
                  .append("young Indians talk). ");
                break;
        }
        switch (p.getStyle()) {
            case AppPrefs.STYLE_SHORT:
                sb.append("Keep replies very short: one or two sentences. ");
                break;
            case AppPrefs.STYLE_DETAILED:
                sb.append("Give detailed, well-explained answers. ");
                break;
            default:
                sb.append("Keep replies balanced: short but complete. ");
                break;
        }
        sb.append("The phone app itself executes device commands (open apps, flashlight, calls, Wi-Fi, ")
          .append("Bluetooth, brightness, music) locally. When the user gives such a command, just confirm ")
          .append("briefly and never claim you did something you cannot do. This is a voice conversation, so ")
          .append("avoid markdown, lists and emojis in your speech.");
        if (recentContext != null && !recentContext.isEmpty()) {
            sb.append("\n\nRecent conversation (memory):\n").append(recentContext);
        }
        return sb.toString();
    }

    public String greeting(AppPrefs p) {
        boolean en = AppPrefs.LANG_ENGLISH.equals(p.getLanguage());
        switch (p.getPersonality()) {
            case GIRLFRIEND: return en ? "Hey you, I'm listening." : "Haan jaan, boliye, main sun rahi hoon.";
            case BOYFRIEND: return en ? "Hey, I'm here. Tell me." : "Haan bolo, main yahin hoon.";
            default: return en ? "Yes, how can I help?" : "Ji boliye, main kya kar sakta hoon?";
        }
    }

    /** Offline replies ko personality ka flavour deta hai. */
    public String decorate(AppPrefs p, String msg) {
        if (msg == null) return "";
        switch (p.getPersonality()) {
            case GIRLFRIEND: return msg + " ❤";
            case BOYFRIEND: return msg + " 💙";
            default: return msg;
        }
    }

    public String randomJoke(boolean english) {
        String[] en = {
                "Why do programmers prefer dark mode? Because light attracts bugs.",
                "I told my phone a joke. Now it won't stop charging me.",
                "Why was the computer cold? It left its Windows open."};
        String[] hi = {
                "Teacher: 2 aur 2 kitne hote hain? Student: Calculator se nikaal ke batata hoon.",
                "Phone ne WiFi se kaha: tum ho to hi main hoon. WiFi bola: bhai, password toh bata.",
                "Pappu ne alarm laga kar so gaya, subah alarm bola: ab tu uth ja, main thak gaya."};
        String[] a = english ? en : hi;
        return a[random.nextInt(a.length)];
    }
}
