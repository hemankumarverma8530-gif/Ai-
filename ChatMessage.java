package com.myra.ai;

/** Ek chat message (user / ai / system). Gson se SharedPreferences me save hota hai. */
public class ChatMessage {
    public static final String USER = "user";
    public static final String AI = "ai";
    public static final String SYSTEM = "system";

    public String role;
    public String text;
    public long time;

    public ChatMessage(String role, String text) {
        this.role = role;
        this.text = text;
        this.time = System.currentTimeMillis();
    }
}
