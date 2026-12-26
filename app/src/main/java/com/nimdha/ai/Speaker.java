package com.nimdha.ai;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Text-to-Speech wrapper that tries to pick a female voice. */
public class Speaker {
    public interface Listener {
        void onStart();
        void onDone();
    }

    private final Context ctx;
    private final Handler main = new Handler(Looper.getMainLooper());
    private TextToSpeech tts;
    private boolean ready = false;
    private String pendingText;
    private Listener pendingListener;
    private volatile Listener listener;

    public Speaker(Context context) {
        ctx = context.getApplicationContext();
        tts = new TextToSpeech(ctx, status -> {
            if (status == TextToSpeech.SUCCESS) {
                ready = true;
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String id) {
                        final Listener l = listener;
                        if (l != null) main.post(l::onStart);
                    }
                    @Override public void onDone(String id) {
                        if ("last".equals(id)) {
                            final Listener l = listener;
                            if (l != null) main.post(l::onDone);
                        }
                    }
                    @Override
                    @SuppressWarnings("deprecation")
                    public void onError(String id) {
                        if ("last".equals(id)) {
                            final Listener l = listener;
                            if (l != null) main.post(l::onDone);
                        }
                    }
                    @Override public void onError(String id, int errorCode) {
                        if ("last".equals(id)) {
                            final Listener l = listener;
                            if (l != null) main.post(l::onDone);
                        }
                    }
                });
                refresh();
                if (pendingText != null) {
                    String t = pendingText;
                    Listener l = pendingListener;
                    pendingText = null;
                    pendingListener = null;
                    speak(t, l);
                }
            }
        });
    }

    /** Re-apply language, voice, speed and pitch from settings. */
    public void refresh() {
        if (!ready || tts == null) return;
        if (!Prefs.speak(ctx)) {
            stop();
        }
        Locale loc = "en-IN".equals(Prefs.lang(ctx)) ? new Locale("en", "IN") : new Locale("hi", "IN");
        int r = tts.setLanguage(loc);
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            tts.setLanguage(Locale.ENGLISH);
        }
        try {
            Set<Voice> voices = tts.getVoices();
            if (voices != null) {
                Voice best = null;
                for (Voice v : voices) {
                    if (v.getLocale() == null) continue;
                    if (!v.getLocale().getLanguage().equals(loc.getLanguage())) continue;
                    if (!v.getLocale().getCountry().equalsIgnoreCase(loc.getCountry())) continue;
                    String n = v.getName().toLowerCase(Locale.ROOT);
                    boolean female = n.contains("female") || n.contains("-hia-") || n.contains("-ena-")
                            || n.contains("-hic-") || n.contains("-enc-");
                    if (female) {
                        if (best == null || !v.isNetworkConnectionRequired()) best = v;
                        if (!v.isNetworkConnectionRequired()) break;
                    }
                }
                if (best != null) tts.setVoice(best);
            }
        } catch (Exception ignored) {
        }
        tts.setSpeechRate(Prefs.speed(ctx));
        tts.setPitch(Prefs.pitch(ctx));
    }

    public void speak(String text, Listener l) {
        listener = l;
        if (!ready || tts == null) {
            pendingText = text;
            pendingListener = l;
            return;
        }
        String clean = text.replaceAll("[*#_`>~]", " ").replaceAll("\\s+", " ").trim();
        if (clean.isEmpty()) {
            if (l != null) main.post(l::onDone);
            return;
        }
        List<String> parts = split(clean, 3000);
        for (int i = 0; i < parts.size(); i++) {
            String id = (i == parts.size() - 1) ? "last" : "part" + i;
            tts.speak(parts.get(i), i == 0 ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD, null, id);
        }
    }

    public void stop() {
        listener = null;
        pendingText = null;
        pendingListener = null;
        if (ready && tts != null) tts.stop();
    }

    public void shutdown() {
        stop();
        if (tts != null) {
            tts.shutdown();
            tts = null;
            ready = false;
        }
    }

    private static List<String> split(String s, int max) {
        List<String> out = new ArrayList<>();
        while (s.length() > max) {
            int cut = s.lastIndexOf(". ", max);
            if (cut < max / 2) cut = s.lastIndexOf(' ', max);
            if (cut <= 0) cut = max;
            out.add(s.substring(0, cut + 1));
            s = s.substring(cut + 1).trim();
        }
        out.add(s);
        return out;
    }
}
