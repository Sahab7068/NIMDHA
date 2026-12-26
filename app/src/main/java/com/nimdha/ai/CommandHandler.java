package com.nimdha.ai;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.net.Uri;
import android.os.BatteryManager;
import android.provider.Settings;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Local (offline) commands. Returns a reply string if the text was a command, else null. */
public class CommandHandler {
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

    public String tryHandle(String raw) {
        if (raw == null) return null;
        String t = raw.toLowerCase(Locale.ROOT).trim();
        if (t.isEmpty()) return null;
        int words = wordCount(t);

        if (words <= 4 && has(t, "help", "commands", "kya kar sakti ho", "madad", "मदद", "क्या कर सकती हो")) {
            return "Main offline mein time, date, battery, torch, Wi-Fi/Bluetooth/Display settings aur apps khol sakti hoon. Online hone par main Gemini AI se har sawal ka jawab de sakti hoon.";
        }
        if (words <= 6 && has(t, "time", "samay", "kitne baje", "टाइम", "समय", "कितने बजे", "बजे हैं")) {
            return "Abhi samay hai " + new SimpleDateFormat("hh:mm a", Locale.ENGLISH).format(new Date()) + ".";
        }
        if (words <= 6 && has(t, "date", "tareekh", "tarikh", "तारीख", "आज कौन सा दिन", "aaj kaun sa din", "aaj ka din")) {
            return "Aaj " + new SimpleDateFormat("EEEE, d MMMM yyyy", Locale.ENGLISH).format(new Date()) + " hai.";
        }
        if (words <= 6 && has(t, "battery", "बैटरी")) {
            return batteryStatus();
        }
        if (words <= 6 && has(t, "flashlight", "torch", "टॉर्च", "टार्च", "फ्लैशलाइट", "फ़्लैशलाइट")) {
            boolean explicitOff = has(t, " off", "band", "बंद", "बन्द");
            boolean explicitOn = has(t, " on", "chalu", "chalao", "jala", "चालू", "जलाओ");
            boolean target = explicitOff ? false : (explicitOn ? true : !torchOn);
            return setTorch(target);
        }
        if (words <= 6 && has(t, "wifi", "wi-fi", "वाईफाई", "वाई-फाई")) {
            return openSettings(Settings.ACTION_WIFI_SETTINGS, "Wi-Fi settings khol di hain.");
        }
        if (words <= 6 && has(t, "bluetooth", "ब्लूटूथ")) {
            return openSettings(Settings.ACTION_BLUETOOTH_SETTINGS, "Bluetooth settings khol di hain.");
        }
        if (words <= 6 && has(t, "brightness", "display settings", "स्क्रीन ब्राइटनेस")) {
            return openSettings(Settings.ACTION_DISPLAY_SETTINGS, "Display settings khol di hain.");
        }
        if (words <= 6 && has(t, "location settings", "gps settings", "लोकेशन सेटिंग")) {
            return openSettings(Settings.ACTION_LOCATION_SOURCE_SETTINGS, "Location settings khol di hain.");
        }
        if (words <= 6 && has(t, "sound settings", "volume settings", "साउंड सेटिंग")) {
            return openSettings(Settings.ACTION_SOUND_SETTINGS, "Sound settings khol di hain.");
        }

        // Web search: "search <query>" or "google <query>"
        if (t.startsWith("search ") && t.length() > 7) {
            return openWebSearch(raw.trim().substring(7).trim());
        }
        if (t.startsWith("google ") && t.length() > 7 && !t.equals("google kholo") && !t.equals("google open")) {
            return openWebSearch(raw.trim().substring(7).trim());
        }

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

    private String batteryStatus() {
        BatteryManager bm = (BatteryManager) ctx.getSystemService(Context.BATTERY_SERVICE);
        if (bm == null) return "Battery ki jankari abhi uplabdh nahi hai.";
        int pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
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
