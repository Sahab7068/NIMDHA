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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Talks to the official Google Gemini REST API. The API key is never logged. */
public class GeminiClient {
    public interface Callback {
        void onResult(String text);
        void onError(String message);
    }

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<String[]> history = new ArrayList<>();

    public void clear() {
        synchronized (history) {
            history.clear();
        }
    }

    public void shutdown() {
        executor.shutdownNow();
    }

    public void testKey(final String apiKey, final String rawModel, final Callback cb) {
        final String key = apiKey == null ? "" : apiKey.trim();
        if (key.isEmpty()) {
            postError(cb, "API key khaali hai.");
            return;
        }
        final String model = normalizeModel(rawModel);
        executor.execute(() -> {
            try {
                JSONArray contents = new JSONArray().put(msg("user", "Reply with just: OK"));
                JSONObject body = new JSONObject();
                body.put("contents", contents);
                body.put("generationConfig", new JSONObject().put("maxOutputTokens", 16));

                HttpResult res = postGenerateContent(key, model, body);
                if (res.code < 200 || res.code >= 300) {
                    postError(cb, httpError(res.code, res.body));
                    return;
                }
                String reply = parseReply(res.body);
                if (reply == null || reply.isEmpty()) {
                    postError(cb, "API connected, par model se empty jawab aaya.");
                    return;
                }
                main.post(() -> cb.onResult("API key valid hai! Model '" + model + "' kaam kar raha hai."));
            } catch (IOException e) {
                postError(cb, "Internet ya server se connect nahi ho paa raha.");
            } catch (Exception e) {
                postError(cb, "Test fail ho gaya. Key aur model check karein.");
            }
        });
    }

    public void ask(final Context ctx, final String userText, final Callback cb) {
        final String key = Prefs.apiKey(ctx).trim();
        final String model = normalizeModel(Prefs.model(ctx));
        final String system = buildSystemPrompt(ctx);

        executor.execute(() -> {
            try {
                JSONArray contents = new JSONArray();
                synchronized (history) {
                    for (String[] h : history) contents.put(msg(h[0], h[1]));
                }
                contents.put(msg("user", userText));

                JSONObject genConfig = new JSONObject();
                genConfig.put("temperature", 0.7);
                genConfig.put("maxOutputTokens", 512);

                JSONObject body = new JSONObject();
                body.put("system_instruction", new JSONObject().put("parts",
                        new JSONArray().put(new JSONObject().put("text", system))));
                body.put("contents", contents);
                body.put("generationConfig", genConfig);

                HttpResult res = postGenerateContent(key, model, body);
                if (res.code < 200 || res.code >= 300) {
                    postError(cb, httpError(res.code, res.body));
                    return;
                }
                final String reply = parseReply(res.body);
                if (reply == null || reply.isEmpty()) {
                    postError(cb, "Is sawal ka jawab main abhi nahi de paa rahi. Kuch aur poochiye.");
                    return;
                }
                synchronized (history) {
                    history.add(new String[]{"user", userText});
                    history.add(new String[]{"model", reply});
                    while (history.size() > 24) {
                        history.remove(0);
                        history.remove(0);
                    }
                }
                main.post(() -> cb.onResult(reply));
            } catch (IOException e) {
                postError(cb, "Internet ya server se connect nahi ho paa raha. Connection check karein.");
            } catch (JSONException e) {
                postError(cb, "Gemini ka jawab samajh nahi aaya. Dobara try karein.");
            } catch (Exception e) {
                postError(cb, "Kuch galat ho gaya. Dobara try karein.");
            }
        });
    }

    private static String normalizeModel(String rawModel) {
        String m = rawModel == null ? Prefs.DEFAULT_MODEL : rawModel.trim();
        if (m.startsWith("models/")) m = m.substring(7);
        return m.isEmpty() ? Prefs.DEFAULT_MODEL : m;
    }

    private static class HttpResult {
        final int code;
        final String body;
        HttpResult(int code, String body) {
            this.code = code;
            this.body = body;
        }
    }

    private static HttpResult postGenerateContent(String key, String model, JSONObject body) throws IOException {
        URL url = new URL("https://generativelanguage.googleapis.com/v1beta/models/"
                + model + ":generateContent");
        HttpURLConnection c = (HttpURLConnection) url.openConnection();
        c.setRequestMethod("POST");
        c.setConnectTimeout(15000);
        c.setReadTimeout(60000);
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json");
        c.setRequestProperty("x-goog-api-key", key);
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

    private static JSONObject msg(String role, String text) throws JSONException {
        return new JSONObject().put("role", role).put("parts",
                new JSONArray().put(new JSONObject().put("text", text)));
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

    private static String parseReply(String resp) throws JSONException {
        JSONObject o = new JSONObject(resp);
        JSONArray cands = o.optJSONArray("candidates");
        if (cands == null || cands.length() == 0) return null;
        JSONObject content = cands.getJSONObject(0).optJSONObject("content");
        if (content == null) return null;
        JSONArray parts = content.optJSONArray("parts");
        if (parts == null) return null;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length(); i++) {
            sb.append(parts.getJSONObject(i).optString("text", ""));
        }
        return sb.toString().trim();
    }

    private static String extractApiError(String resp) {
        if (resp == null || resp.isEmpty()) return "";
        try {
            JSONObject o = new JSONObject(resp);
            JSONObject err = o.optJSONObject("error");
            if (err != null) {
                return err.optString("message", "");
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    private static String httpError(int code, String resp) {
        String detail = extractApiError(resp);
        switch (code) {
            case 400:
                if (detail.toLowerCase().contains("api key")) {
                    return "API key galat hai. Settings mein sahi Gemini key daalein.";
                }
                return "Request galat hai ya API key sahi nahi hai. Settings mein key check karein.";
            case 401:
            case 403:
                return "API key accept nahi hui. Settings mein sahi Gemini key daalein.";
            case 404:
                return "Ye Gemini model nahi mila. Settings mein model ka naam check karein (jaise gemini-2.5-flash).";
            case 429:
                return "Gemini ki free limit (quota) abhi khatam ho gayi hai. Thodi der baad try karein.";
            default:
                if (code >= 500) return "Gemini server abhi busy hai. Thodi der baad try karein.";
                return "Gemini error (" + code + "). Dobara try karein.";
        }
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
                style = "Be warm, friendly, polite and helpful.";
        }
        return "You are NIMDHA, a female AI voice assistant on an Android phone. "
                + "Always use feminine self-reference (for Hindi: 'main kar sakti hoon'). "
                + "Reply in the same language the user speaks: Hindi in Devanagari if they use Devanagari, "
                + "Hinglish in Roman letters if they mix Hindi and English, otherwise English. "
                + "Your replies are read aloud, so keep them short (2 to 4 sentences) unless the user asks for detail. "
                + "Do not use markdown, asterisks, bullet symbols or emojis. "
                + "Never claim you performed a phone action; you can only talk. "
                + style;
    }
}
