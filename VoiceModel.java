package com.myra.ai;

/** Voice model selector me dikhne wale teeno Gemini Live models. */
public enum VoiceModel {
    GEMINI_3_8_LIVE("Gemini 3.8 Live", "gemini-3.8-live"),
    GEMINI_3_1_FLASH_LIVE("Gemini 3.1 Flash Live (preview)", "gemini-3.1-flash-live-preview"),
    GEMINI_2_5_NATIVE_AUDIO("Gemini 2.5 Flash Native Audio (Dec 2025)",
            "gemini-2.5-flash-native-audio-preview-12-2025");

    public final String label;
    public final String modelId;

    VoiceModel(String label, String modelId) {
        this.label = label;
        this.modelId = modelId;
    }

    public static VoiceModel fromId(String id) {
        for (VoiceModel m : values()) {
            if (m.modelId.equals(id)) return m;
        }
        return GEMINI_2_5_NATIVE_AUDIO;
    }
}
