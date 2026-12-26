package com.nimdha.ai;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.net.Uri;
import android.os.BatteryManager;
import android.provider.AlarmClock;
import android.provider.Settings;
import android.view.KeyEvent;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Powerful device action & offline command engine.
 * Supports direct offline commands AND AI-generated [ACTION:TYPE|ARG1|ARG2] tags.
 */
public class CommandHandler {
    private static final Pattern ACTION_PATTERN = Pattern.compile("\\[ACTION:([A-Z_]+)(?:\\|([^\\]]*))?\\]");

    private final Context ctx;
    private boolean torchOn = false;
    private final Map<String, String> aliases = new HashMap<>();

    public CommandHandler(Context context) {
        ctx = context.getApplicationContext();
        aliases.put("यूट्यूब", "youtube");
        aliases.put("व्हाट्सएप", "whatsapp");
        aliases.put("व्हाट्सऐप", "whatsapp");
        aliases.put("वाट्सएप", "whatsapp");
        aliases.put("कैमरा", "camera");
        aliases.put("क्रोम", "chrome");
        aliases.put("गूगल", "google");
        aliases.put("सेटिंग", "settings");
        aliases.put("सेटिंग्स", "settings");
        aliases.put("गैलरी", "gallery");
        aliases.put("मैप्स", "maps");
        aliases.put("इंस्टाग्राम", "instagram");
        aliases.put("कैलकुलेटर", "calculator");
        aliases.put("घड़ी", "clock");
        aliases.put("जीमेल", "gmail");
        aliases.put("टेलीग्राम", "telegram");
        aliases.put("प्ले स्टोर", "play store");
        aliases.put("फ़ोन", "phone");
        aliases.put("फोन", "phone");
        aliases.put("मैसेज", "messages");
    }

    private static boolean has(String t, String... words) {
        for (String w : words) if (t.contains(w)) return true;
        return false;
    }

    private static int wordCount(String t) {
        return t.isEmpty() ? 0 : t.split("\\s+").length;
    }

    /** Executes [ACTION:...] embedded by AI and returns clean spoken text. */
    public String executeAiAction(String aiReply) {
        if (aiReply == null) return "";
        Matcher m = ACTION_PATTERN.matcher(aiReply);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String type = m.group(1);
            String args = m.group(2) != null ? m.group(2).trim() : "";
            runAction(type, args);
            m.appendReplacement(sb, "");
        }
        m.appendTail(sb);
        return sb.toString().trim();
    }

    private void runAction(String type, String args) {
        if (type == null) return;
        String[] parts = args.split("\\|", 2);
        String a1 = parts.length > 0 ? parts[0].trim() : "";
        String a2 = parts.length > 1 ? parts[1].trim() : "";
        switch (type) {
            case "TORCH":
                if ("off".equalsIgnoreCase(a1)) setTorch(false);
                else if ("on".equalsIgnoreCase(a1)) setTorch(true);
                else setTorch(!torchOn);
                break;
            case "ALARM":
                setAlarm(a1, a2.isEmpty() ? "NIMDHA Alarm" : a2);
                break;
            case "TIMER":
                setTimer(a1, a2.isEmpty() ? "NIMDHA Timer" : a2);
                break;
            case "CALL":
                openDialer(a1);
                break;
            case "WHATSAPP":
                sendWhatsApp(a1);
                break;
            case "YOUTUBE":
                openYouTubeSearch(a1);
                break;
            case "MAPS":
                openMaps(a1);
                break;
            case "SEARCH":
                openWebSearch(a1);
                break;
            case "OPEN_APP":
                openApp(a1.toLowerCase(Locale.ROOT));
                break;
            case "SETTINGS":
                openSettingsByKey(a1);
                break;
            case "MEDIA":
                controlMedia(a1);
                break;
            case "REMEMBER":
                MemoryStore.addMemory(ctx, args);
                break;
            case "ADD_TASK":
                MemoryStore.addTask(ctx, args);
                break;
            case "COMPLETE_TASK":
                MemoryStore.completeTaskByKeyword(ctx, args);
                break;
        }
    }

    /** Instant offline/local command handling. Returns reply or null to pass to AI. */
    public String tryHandle(String raw) {
        if (raw == null) return null;
        String trimmed = raw.trim();
        String t = trimmed.toLowerCase(Locale.ROOT);
        if (t.isEmpty()) return null;
        int words = wordCount(t);

        // Help
        if (words <= 4 && has(t, "help", "commands", "kya kar sakti ho", "madad", "मदद")) {
            return "Main aapke phone par torch, alarm, timer, call, WhatsApp, YouTube, Maps, media/volume, settings, apps launch, aur aapke tasks aur yaadein (memory) save kar sakti hoon.";
        }

        // Memory save: "yaad rakho ..." / "remember ..."
        if (t.startsWith("yaad rakho ") || t.startsWith("remember that ") || t.startsWith("remember ")) {
            String fact = trimmed.replaceFirst("(?i)^(yaad rakho|remember that|remember)\\s+", "").trim();
            if (!fact.isEmpty()) {
                MemoryStore.addMemory(ctx, fact);
                return "Samajh gayi! Maine yaad rakh liya hai: " + fact;
            }
        }

        // Task add: "task add karo ..." / "add task ..."
        if (t.startsWith("add task ") || t.startsWith("task add karo ") || t.startsWith("task add ")) {
            String task = trimmed.replaceFirst("(?i)^(add task|task add karo|task add)\\s+", "").trim();
            if (!task.isEmpty()) {
                MemoryStore.addTask(ctx, task);
                return "Task add kar diya hai: " + task;
            }
        }

        // List tasks
        if (words <= 5 && has(t, "tasks dikhao", "show tasks", "mere tasks", "my tasks", "task list")) {
            List<MemoryStore.TaskItem> tasks = MemoryStore.getTasks(ctx);
            if (tasks.isEmpty()) return "Abhi koi task save nahi hai.";
            StringBuilder sb = new StringBuilder("Aapke tasks: ");
            int shown = 0;
            for (MemoryStore.TaskItem item : tasks) {
                if (!item.done) {
                    if (shown > 0) sb.append(", ");
                    sb.append(item.title);
                    shown++;
                }
            }
            if (shown == 0) return "Saare tasks complete ho chuke hain!";
            return sb.toString() + ".";
        }

        // Time / Date / Battery
        if (words <= 6 && has(t, "time", "samay", "kitne baje", "टाइम", "समय", "कितने बजे")) {
            return "Abhi samay hai " + new SimpleDateFormat("hh:mm a", Locale.ENGLISH).format(new Date()) + ".";
        }
        if (words <= 6 && has(t, "date", "tareekh", "tarikh", "तारीख", "aaj kaun sa din", "aaj ka din")) {
            return "Aaj " + new SimpleDateFormat("EEEE, d MMMM yyyy", Locale.ENGLISH).format(new Date()) + " hai.";
        }
        if (words <= 6 && has(t, "battery", "बैटरी")) {
            return batteryStatus();
        }

        // Torch
        if (words <= 6 && has(t, "flashlight", "torch", "टॉर्च", "टार्च", "फ्लैशलाइट", "फ़्लैशलाइट")) {
            boolean explicitOff = has(t, " off", "band", "बंद", "बन्द");
            boolean explicitOn = has(t, " on", "chalu", "chalao", "jala", "चालू", "जलाओ");
            boolean target = !explicitOff && (explicitOn || !torchOn);
            return setTorch(target);
        }

        // Volume / Media quick commands
        if (words <= 5 && has(t, "volume up", "awaaz badhao", "sound badhao")) {
            controlMedia("vol_up");
            return "Volume badha diya hai.";
        }
        if (words <= 5 && has(t, "volume down", "awaaz kam", "sound kam")) {
            controlMedia("vol_down");
            return "Volume kam kar diya hai.";
        }
        if (words <= 5 && has(t, "mute", "silent", "awaaz band")) {
            controlMedia("mute");
            return "Media volume mute kar diya hai.";
        }
        if (words <= 4 && has(t, "pause music", "play music", "gaana roko", "gaana chalao")) {
            controlMedia("play_pause");
            return "Media toggle kar diya hai.";
        }
        if (words <= 4 && has(t, "next song", "agla gaana")) {
            controlMedia("next");
            return "Agla track chala rahi hoon.";
        }

        // Settings shortcuts
        if (words <= 6 && has(t, "wifi", "wi-fi", "वाईफाई", "वाई-फाई")) {
            return openSettings(Settings.ACTION_WIFI_SETTINGS, "Wi-Fi settings khol di hain.");
        }
        if (words <= 6 && has(t, "bluetooth", "ब्लूटूथ")) {
            return openSettings(Settings.ACTION_BLUETOOTH_SETTINGS, "Bluetooth settings khol di hain.");
        }
        if (words <= 6 && has(t, "brightness", "display settings")) {
            return openSettings(Settings.ACTION_DISPLAY_SETTINGS, "Display settings khol di hain.");
        }
        if (words <= 6 && has(t, "location settings", "gps settings")) {
            return openSettings(Settings.ACTION_LOCATION_SOURCE_SETTINGS, "Location settings khol di hain.");
        }
        if (words <= 6 && has(t, "sound settings", "volume settings")) {
            return openSettings(Settings.ACTION_SOUND_SETTINGS, "Sound settings khol di hain.");
        }

        // Dialer / Call
        if (t.startsWith("call ") && t.length() > 5) {
            return openDialer(trimmed.substring(5).trim());
        }

        // YouTube / Maps / Google Search
        if ((t.startsWith("youtube ") || t.startsWith("youtube par ")) && t.length() > 8) {
            String q = trimmed.replaceFirst("(?i)^youtube(\\s+par)?\\s+", "").trim();
            if (!q.equalsIgnoreCase("kholo") && !q.equalsIgnoreCase("open")) {
                return openYouTubeSearch(q);
            }
        }
        if ((t.startsWith("maps ") || t.startsWith("navigate ")) && t.length() > 5) {
            String place = trimmed.replaceFirst("(?i)^(maps|navigate)\\s+", "").trim();
            return openMaps(place);
        }
        if (t.startsWith("search ") && t.length() > 7) {
            return openWebSearch(trimmed.substring(7).trim());
        }

        // App Launcher
        String app = null;
        if (t.startsWith("open ")) app = t.substring(5);
        else if (t.startsWith("launch ")) app = t.substring(7);
        else {
            String[] suffixes = {" kholo", " khol do", " open karo", " open kar do", " chalu karo", " खोलो", " खोल दो", " खोलिए", " चालू करो"};
            for (String s : suffixes) {
                if (t.endsWith(s)) {
                    app = t.substring(0, t.length() - s.length());
                    break;
                }
            }
        }
        if (app != null && !app.trim().isEmpty() && wordCount(app.trim()) <= 3) {
            return openApp(app.trim());
        }
        return null;
    }

    public int getBatteryPercent() {
        BatteryManager bm = (BatteryManager) ctx.getSystemService(Context.BATTERY_SERVICE);
        if (bm == null) return -1;
        return bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
    }

    private String batteryStatus() {
        int pct = getBatteryPercent();
        if (pct < 0) return "Battery ki jankari abhi uplabdh nahi hai.";
        Intent st = ctx.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        boolean charging = false;
        if (st != null) {
            int s = st.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
            charging = s == BatteryManager.BATTERY_STATUS_CHARGING || s == BatteryManager.BATTERY_STATUS_FULL;
        }
        return "Battery " + pct + " percent hai" + (charging ? " aur charge ho rahi hai." : ".");
    }

    private String setTorch(boolean on) {
        try {
            CameraManager cm = (CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE);
            if (cm == null) return "Is phone mein flashlight nahi mili.";
            for (String id : cm.getCameraIdList()) {
                CameraCharacteristics cc = cm.getCameraCharacteristics(id);
                Boolean flash = cc.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                Integer facing = cc.get(CameraCharacteristics.LENS_FACING);
                if (Boolean.TRUE.equals(flash) && facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) {
                    cm.setTorchMode(id, on);
                    torchOn = on;
                    return on ? "Torch chalu kar di hai." : "Torch band kar di hai.";
                }
            }
            return "Is phone mein flashlight nahi mili.";
        } catch (Exception e) {
            return "Torch control nahi ho paaya.";
        }
    }

    private void setAlarm(String hhmm, String label) {
        try {
            String[] p = hhmm.split(":");
            int hour = p.length >= 1 ? Integer.parseInt(p[0].replaceAll("\\D", "")) : 7;
            int min = p.length >= 2 ? Integer.parseInt(p[1].replaceAll("\\D", "")) : 0;
            Intent i = new Intent(AlarmClock.ACTION_SET_ALARM)
                    .putExtra(AlarmClock.EXTRA_HOUR, Math.max(0, Math.min(23, hour)))
                    .putExtra(AlarmClock.EXTRA_MINUTES, Math.max(0, Math.min(59, min)))
                    .putExtra(AlarmClock.EXTRA_MESSAGE, label)
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
        } catch (Exception ignored) {
        }
    }

    private void setTimer(String secStr, String label) {
        try {
            int sec = Integer.parseInt(secStr.replaceAll("\\D", ""));
            Intent i = new Intent(AlarmClock.ACTION_SET_TIMER)
                    .putExtra(AlarmClock.EXTRA_LENGTH, Math.max(1, sec))
                    .putExtra(AlarmClock.EXTRA_MESSAGE, label)
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
        } catch (Exception ignored) {
        }
    }

    private String openDialer(String numberOrName) {
        try {
            String digits = numberOrName.replaceAll("[^0-9+*#]", "");
            Uri uri = digits.length() >= 3 ? Uri.parse("tel:" + digits) : Uri.parse("tel:");
            Intent i = new Intent(Intent.ACTION_DIAL, uri);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
            return "Phone dialer khol rahi hoon.";
        } catch (Exception e) {
            return "Dialer nahi khul paaya.";
        }
    }

    private void sendWhatsApp(String message) {
        try {
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("text/plain");
            i.setPackage("com.whatsapp");
            i.putExtra(Intent.EXTRA_TEXT, message);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
        } catch (Exception e) {
            try {
                Intent fallback = new Intent(Intent.ACTION_SEND);
                fallback.setType("text/plain");
                fallback.putExtra(Intent.EXTRA_TEXT, message);
                Intent chooser = Intent.createChooser(fallback, "Share via");
                chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(chooser);
            } catch (Exception ignored) {
            }
        }
    }

    private void controlMedia(String cmd) {
        try {
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return;
            switch (cmd) {
                case "vol_up":
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI);
                    break;
                case "vol_down":
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI);
                    break;
                case "mute":
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI);
                    break;
                case "play_pause":
                    sendMediaKey(am, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
                    break;
                case "next":
                    sendMediaKey(am, KeyEvent.KEYCODE_MEDIA_NEXT);
                    break;
                case "prev":
                    sendMediaKey(am, KeyEvent.KEYCODE_MEDIA_PREVIOUS);
                    break;
            }
        } catch (Exception ignored) {
        }
    }

    private void sendMediaKey(AudioManager am, int keyCode) {
        am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, keyCode));
        am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, keyCode));
    }

    private void openSettingsByKey(String key) {
        switch (key.toLowerCase(Locale.ROOT)) {
            case "wifi": openSettings(Settings.ACTION_WIFI_SETTINGS, ""); break;
            case "bluetooth": openSettings(Settings.ACTION_BLUETOOTH_SETTINGS, ""); break;
            case "display": openSettings(Settings.ACTION_DISPLAY_SETTINGS, ""); break;
            case "sound": openSettings(Settings.ACTION_SOUND_SETTINGS, ""); break;
            case "location": openSettings(Settings.ACTION_LOCATION_SOURCE_SETTINGS, ""); break;
            default: openSettings(Settings.ACTION_SETTINGS, ""); break;
        }
    }

    private String openSettings(String action, String okMsg) {
        try {
            Intent i = new Intent(action);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
            return okMsg;
        } catch (Exception e) {
            return "Settings nahi khul paayi.";
        }
    }

    private String openYouTubeSearch(String query) {
        try {
            Intent i = new Intent(Intent.ACTION_SEARCH);
            i.setPackage("com.google.android.youtube");
            i.putExtra("query", query);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
            return "YouTube par '" + query + "' chala rahi hoon.";
        } catch (Exception e) {
            return openWebSearch("site:youtube.com " + query);
        }
    }

    private String openMaps(String place) {
        try {
            Uri uri = Uri.parse("geo:0,0?q=" + Uri.encode(place));
            Intent i = new Intent(Intent.ACTION_VIEW, uri);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
            return "Maps par '" + place + "' dikha rahi hoon.";
        } catch (Exception e) {
            return openWebSearch(place + " map");
        }
    }

    private String openWebSearch(String query) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://www.google.com/search?q=" + Uri.encode(query)));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
            return "'" + query + "' Google par search kar rahi hoon.";
        } catch (Exception e) {
            return "Browser nahi khul paaya.";
        }
    }

    private String openApp(String name) {
        String n = aliases.containsKey(name) ? aliases.get(name) : name;
        PackageManager pm = ctx.getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> apps = pm.queryIntentActivities(main, 0);
        ResolveInfo startsMatch = null;
        ResolveInfo containsMatch = null;
        for (ResolveInfo ri : apps) {
            String label = ri.loadLabel(pm).toString().toLowerCase(Locale.ROOT).trim();
            if (label.equals(n)) {
                startsMatch = ri;
                break;
            }
            if (startsMatch == null && label.startsWith(n)) {
                startsMatch = ri;
            } else if (containsMatch == null && label.contains(n)) {
                containsMatch = ri;
            }
        }
        ResolveInfo best = startsMatch != null ? startsMatch : containsMatch;
        if (best == null) return "Mujhe '" + name + "' naam ka app nahi mila.";
        try {
            Intent launch = pm.getLaunchIntentForPackage(best.activityInfo.packageName);
            if (launch == null) return "Ye app khul nahi sakta.";
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(launch);
            return best.loadLabel(pm) + " khol rahi hoon.";
        } catch (Exception e) {
            return "App kholne mein dikkat aayi.";
        }
    }
}
