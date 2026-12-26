package com.nimdha.ai;

import android.content.Context;
import android.content.SharedPreferences;

public class Prefs {
    public static final String DEFAULT_MODEL = "gemini-2.5-flash";

    private static SharedPreferences p(Context c) {
        return c.getSharedPreferences("nimdha_prefs", Context.MODE_PRIVATE);
    }

    public static String apiKey(Context c) { return p(c).getString("api_key", ""); }
    public static boolean hasApiKey(Context c) { return !apiKey(c).trim().isEmpty(); }
    public static String model(Context c) { return p(c).getString("model", DEFAULT_MODEL); }
    public static String lang(Context c) { return p(c).getString("lang", "hi-IN"); }
    public static String mode(Context c) { return p(c).getString("mode", "Friendly"); }
    public static float speed(Context c) { return p(c).getFloat("speed", 1.0f); }
    public static float pitch(Context c) { return p(c).getFloat("pitch", 1.1f); }
    public static boolean speak(Context c) { return p(c).getBoolean("speak", true); }
    public static boolean continuous(Context c) { return p(c).getBoolean("continuous", false); }

    public static void save(Context c, String key, String model, String lang, String mode,
                            float speed, float pitch, boolean speak, boolean continuous) {
        String cleanModel = (model == null || model.trim().isEmpty()) ? DEFAULT_MODEL : model.trim();
        p(c).edit()
                .putString("api_key", key == null ? "" : key.trim())
                .putString("model", cleanModel)
                .putString("lang", lang)
                .putString("mode", mode)
                .putFloat("speed", speed)
                .putFloat("pitch", pitch)
                .putBoolean("speak", speak)
                .putBoolean("continuous", continuous)
                .apply();
    }
}
