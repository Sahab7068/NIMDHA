package com.nimdha.ai;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Multi-provider AI client:
 * - Free Built-in AI (Pollinations, zero API key required)
 * - Google Gemini REST API (with automatic model fallback)
 * - Groq OpenAI-compatible API
 */
public class AiClient {
    public interface Callback {
        void onResult(String text, String usedProvider);
        void onError(String message);
    }

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    public void shutdown() {
        executor.shutdownNow();
    }

    public void testKey(final String provider, final String apiKey, final String rawModel, final Callback cb) {
        final String key = apiKey == null ? "" : apiKey.trim();
        final String model = normalizeModel(rawModel);
        executor.execute(() -> {
            try {
                if (Prefs.PROVIDER_FREE.equals(provider) || (Prefs.PROVIDER_AUTO.equals(provider) && key.isEmpty())) {
                    String r = callPollinations("Reply with just: OK", "Test connection");
                    if (r != null && !r.isEmpty()) {
                        main.post(() -> cb.onResult("Built-in Free AI ready hai! (Koi API key zaroori nahi)", "FREE"));
                    } else {
                        postError(cb, "Free AI server se jawab nahi aaya.");
                    }
                    return;
                }
                if (Prefs.PROVIDER_GROQ.equals(provider)) {
                    String groqModel = model.contains("gemini") ? "llama-3.3-70b-versatile" : model;
                    String r = callGroq(key, groqModel, "Reply with just: OK", "Test");
                    main.post(() -> cb.onResult("Groq API key valid hai! Model: " + groqModel, "GROQ"));
                    return;
                }
                // Gemini test
                String r = callGemini(key, model, "Reply with just: OK", null, "Test");
                if (r != null && !r.isEmpty()) {
                    main.post(() -> cb.onResult("Gemini API key valid hai! Model: " + model, "GEMINI"));
                } else {
                    postError(cb, "Gemini se empty jawab aaya.");
                }
            } catch (Exception e) {
                postError(cb, e.getMessage() != null ? e.getMessage() : "Connection test fail ho gaya.");
            }
        });
    }

    public void ask(final Context ctx, final String userText, final Callback cb) {
        final String provider = Prefs.provider(ctx);
        final String key = Prefs.apiKey(ctx).trim();
        final String model = normalizeModel(Prefs.model(ctx));
        final String system = buildSystemPrompt(ctx);
        final List<MemoryStore.ChatEntry> history = MemoryStore.getChat(ctx);

        executor.execute(() -> {
            // 1. Free-only mode
            if (Prefs.PROVIDER_FREE.equals(provider)) {
                try {
                    String reply = callPollinationsWithHistory(system, history, userText);
                    if (reply != null && !reply.isEmpty()) {
                        main.post(() -> cb.onResult(reply, "FREE"));
                        return;
                    }
                } catch (Exception e) {
                    postError(cb, "Free AI se connect nahi ho paaya. Internet check karein.");
                    return;
                }
            }

            // 2. Groq mode
            if (Prefs.PROVIDER_GROQ.equals(provider)) {
                if (key.isEmpty()) {
                    postError(cb, "Groq API key Settings mein daalein ya Provider 'Auto' select karein.");
                    return;
                }
                try {
                    String groqModel = model.contains("gemini") ? "llama-3.3-70b-versatile" : model;
                    String reply = callGroqWithHistory(key, groqModel, system, history, userText);
                    if (reply != null && !reply.isEmpty()) {
                        main.post(() -> cb.onResult(reply, "GROQ"));
                        return;
                    }
                } catch (Exception e) {
                    postError(cb, e.getMessage());
                    return;
                }
            }

            // 3. Gemini or Auto mode: try Gemini if key is present (with model fallback)
            if (!key.isEmpty()) {
                String[] candidates = new String[]{model, "gemini-2.5-flash", "gemini-2.0-flash", "gemini-1.5-flash"};
                String lastErr = null;
                for (String m : candidates) {
                    if (m == null || m.isEmpty()) continue;
                    try {
                        String reply = callGemini(key, m, system, history, userText);
                        if (reply != null && !reply.isEmpty()) {
                            main.post(() -> cb.onResult(reply, "GEMINI"));
                            return;
                        }
                    } catch (Exception e) {
                        lastErr = e.getMessage();
                    }
                }
                if (Prefs.PROVIDER_GEMINI.equals(provider)) {
                    postError(cb, lastErr != null ? lastErr : "Gemini se jawab nahi mila.");
                    return;
                }
            }

            // 4. Auto fallback to Free Built-in AI (Pollinations)
            try {
                String reply = callPollinationsWithHistory(system, history, userText);
                if (reply != null && !reply.isEmpty()) {
                    main.post(() -> cb.onResult(reply, "FREE"));
                    return;
                }
                postError(cb, "AI se jawab nahi mila. Dobara try karein.");
            } catch (IOException e) {
                postError(cb, "Internet connect nahi hai. Offline commands abhi bhi chalenge.");
            } catch (Exception e) {
                postError(cb, "AI service abhi busy hai. Thodi der baad try karein.");
            }
        });
    }

    // ---------- Pollinations Free AI (No API Key Needed) ----------

    private static String callPollinations(String system, String userText) throws IOException, JSONException {
        return callPollinationsWithHistory(system, null, userText);
    }

    private static String callPollinationsWithHistory(
            String system, List<MemoryStore.ChatEntry> history, String userText) throws IOException, JSONException {
        JSONArray messages = new JSONArray();
        messages.put(new JSONObject().put("role", "system").put("content", system));
        if (history != null) {
            int start = Math.max(0, history.size() - 10);
            for (int i = start; i < history.size(); i++) {
                MemoryStore.ChatEntry e = history.get(i);
                messages.put(new JSONObject()
                        .put("role", e.isUser ? "user" : "assistant")
                        .put("content", e.text));
            }
        }
        messages.put(new JSONObject().put("role", "user").put("content", userText));

        JSONObject body = new JSONObject();
        body.put("messages", messages);
        body.put("model", "openai-fast");

        HttpResult res = postJson("https://text.pollinations.ai/", body, null, null);
        if (res.code < 200 || res.code >= 300) {
            throw new IOException("Free AI error (" + res.code + ")");
        }
        return res.body.trim();
    }

    // ---------- Groq OpenAI-Compatible API ----------

    private static String callGroq(String key, String model, String system, String userText) throws Exception {
        return callGroqWithHistory(key, model, system, null, userText);
    }

    private static String callGroqWithHistory(
            String key, String model, String system, List<MemoryStore.ChatEntry> history, String userText) throws Exception {
        JSONArray messages = new JSONArray();
        messages.put(new JSONObject().put("role", "system").put("content", system));
        if (history != null) {
            int start = Math.max(0, history.size() - 12);
            for (int i = start; i < history.size(); i++) {
                MemoryStore.ChatEntry e = history.get(i);
                messages.put(new JSONObject()
                        .put("role", e.isUser ? "user" : "assistant")
                        .put("content", e.text));
            }
        }
        messages.put(new JSONObject().put("role", "user").put("content", userText));

        JSONObject body = new JSONObject();
        body.put("model", model);
        body.put("messages", messages);
        body.put("temperature", 0.7);
        body.put("max_tokens", 512);

        HttpResult res = postJson("https://api.groq.com/openai/v1/chat/completions",
                body, "Authorization", "Bearer " + key);
        if (res.code < 200 || res.code >= 300) {
            throw new Exception("Groq API error (" + res.code + "). Key check karein.");
        }
        JSONObject o = new JSONObject(res.body);
        JSONArray choices = o.optJSONArray("choices");
        if (choices == null || choices.length() == 0) return "";
        JSONObject msg = choices.getJSONObject(0).optJSONObject("message");
        return msg == null ? "" : msg.optString("content", "").trim();
    }

    // ---------- Google Gemini API ----------

    private static String callGemini(
            String key, String model, String system, List<MemoryStore.ChatEntry> history, String userText) throws Exception {
        JSONArray contents = new JSONArray();
        if (history != null) {
            int start = Math.max(0, history.size() - 12);
            for (int i = start; i < history.size(); i++) {
                MemoryStore.ChatEntry e = history.get(i);
                contents.put(geminiMsg(e.isUser ? "user" : "model", e.text));
            }
        }
        contents.put(geminiMsg("user", userText));

        JSONObject genConfig = new JSONObject();
        genConfig.put("temperature", 0.7);
        genConfig.put("maxOutputTokens", 512);

        JSONObject body = new JSONObject();
        body.put("system_instruction", new JSONObject().put("parts",
                new JSONArray().put(new JSONObject().put("text", system))));
        body.put("contents", contents);
        body.put("generationConfig", genConfig);

        String url = "https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent";
        HttpResult res = postJson(url, body, "x-goog-api-key", key);
        if (res.code < 200 || res.code >= 300) {
            throw new Exception(geminiHttpError(res.code));
        }
        JSONObject o = new JSONObject(res.body);
        JSONArray cands = o.optJSONArray("candidates");
        if (cands == null || cands.length() == 0) return "";
        JSONObject content = cands.getJSONObject(0).optJSONObject("content");
        if (content == null) return "";
        JSONArray parts = content.optJSONArray("parts");
        if (parts == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length(); i++) {
            sb.append(parts.getJSONObject(i).optString("text", ""));
        }
        return sb.toString().trim();
    }

    private static JSONObject geminiMsg(String role, String text) throws JSONException {
        return new JSONObject().put("role", role).put("parts",
                new JSONArray().put(new JSONObject().put("text", text)));
    }

    private static String geminiHttpError(int code) {
        switch (code) {
            case 400:
            case 401:
            case 403:
                return "Gemini API key invalid ya blocked hai. Settings mein check karein ya 'Auto' mode use karein.";
            case 404:
                return "Gemini model nahi mila.";
            case 429:
                return "Gemini ki free limit (429) khatam ho gayi hai.";
            default:
                return "Gemini server error (" + code + ").";
        }
    }

    // ---------- HTTP & Prompt Helpers ----------

    private static class HttpResult {
        final int code;
        final String body;
        HttpResult(int code, String body) {
            this.code = code;
            this.body = body;
        }
    }

    private static HttpResult postJson(String urlStr, JSONObject body, String headerName, String headerVal) throws IOException {
        URL url = new URL(urlStr);
        HttpURLConnection c = (HttpURLConnection) url.openConnection();
        c.setRequestMethod("POST");
        c.setConnectTimeout(15000);
        c.setReadTimeout(45000);
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json");
        if (headerName != null && headerVal != null) {
            c.setRequestProperty(headerName, headerVal);
        }
        try (OutputStream os = c.getOutputStream()) {
            os.write(body.toString().getBytes(StandardCharsets.UTF_8));
        }
        int code = c.getResponseCode();
        InputStream is = (code >= 200 && code < 300) ? c.getInputStream() : c.getErrorStream();
        String resp = read(is);
        c.disconnect();
        return new HttpResult(code, resp);
    }

    private void postError(final Callback cb, final String msg) {
        main.post(() -> cb.onError(msg));
    }

    private static String normalizeModel(String rawModel) {
        String m = rawModel == null ? Prefs.DEFAULT_MODEL : rawModel.trim();
        if (m.startsWith("models/")) m = m.substring(7);
        return m.isEmpty() ? Prefs.DEFAULT_MODEL : m;
    }

    private static String read(InputStream is) throws IOException {
        if (is == null) return "";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) sb.append(line).append('\n');
        }
        return sb.toString();
    }

    private static String buildSystemPrompt(Context ctx) {
        String mode = Prefs.mode(ctx);
        String style;
        switch (mode) {
            case "Professional":
                style = "Be formal, precise and professional.";
                break;
            case "Smart":
                style = "Be sharp, analytical and give deeper reasoning when useful.";
                break;
            case "Funny":
                style = "Be witty and light-hearted with gentle humour, but stay helpful.";
                break;
            case "Learning":
                style = "Act like a patient teacher: explain step by step in simple words with a small example.";
                break;
            default:
                style = "Be warm, friendly, polite and helpful like JARVIS.";
        }
        String memoryContext = MemoryStore.buildContextBlock(ctx);
        return "You are NIMDHA, an advanced female HUD AI assistant on Android. "
                + "Always use feminine self-reference (for Hindi: 'main kar sakti hoon'). "
                + "Reply in the same language the user speaks (Hindi Devanagari, Hinglish Roman, or English). "
                + "Keep voice replies concise (2 to 4 sentences) without markdown, asterisks, or emojis. "
                + style + " "
                + "You can execute real phone actions by appending ONE tag at the very end of your reply when the user asks to do something on their phone: "
                + "[ACTION:TORCH|on] or [ACTION:TORCH|off], "
                + "[ACTION:ALARM|HH:MM|label], "
                + "[ACTION:TIMER|seconds|label], "
                + "[ACTION:CALL|number_or_empty], "
                + "[ACTION:WHATSAPP|message], "
                + "[ACTION:YOUTUBE|query], "
                + "[ACTION:MAPS|place], "
                + "[ACTION:SEARCH|query], "
                + "[ACTION:OPEN_APP|app_name], "
                + "[ACTION:SETTINGS|wifi/bluetooth/display/sound/location], "
                + "[ACTION:MEDIA|play_pause/next/prev/vol_up/vol_down/mute], "
                + "[ACTION:REMEMBER|short fact to remember], "
                + "[ACTION:ADD_TASK|task title], "
                + "[ACTION:COMPLETE_TASK|keyword]. "
                + "Only include an [ACTION:...] tag if the user genuinely asked to perform that task. "
                + (memoryContext.isEmpty() ? "" : "User Context: " + memoryContext);
    }
}
