package com.nimdha.ai;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Persistent storage for long-term memories, tasks, and chat history. */
public class MemoryStore {
    public static class TaskItem {
        public final String title;
        public boolean done;

        public TaskItem(String title, boolean done) {
            this.title = title;
            this.done = done;
        }
    }

    public static class ChatEntry {
        public final boolean isUser;
        public final String text;

        public ChatEntry(boolean isUser, String text) {
            this.isUser = isUser;
            this.text = text;
        }
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("nimdha_memory", Context.MODE_PRIVATE);
    }

    // ---------- Long-term Memories ----------

    public static List<String> getMemories(Context c) {
        List<String> list = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(prefs(c).getString("memories", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                String s = arr.optString(i, "").trim();
                if (!s.isEmpty()) list.add(s);
            }
        } catch (Exception ignored) {
        }
        return list;
    }

    public static void addMemory(Context c, String fact) {
        if (fact == null) return;
        String clean = fact.trim();
        if (clean.isEmpty()) return;
        List<String> list = getMemories(c);
        for (String existing : list) {
            if (existing.equalsIgnoreCase(clean)) return;
        }
        list.add(clean);
        while (list.size() > 40) list.remove(0);
        saveMemories(c, list);
    }

    public static void deleteMemory(Context c, int index) {
        List<String> list = getMemories(c);
        if (index >= 0 && index < list.size()) {
            list.remove(index);
            saveMemories(c, list);
        }
    }

    private static void saveMemories(Context c, List<String> list) {
        JSONArray arr = new JSONArray();
        for (String s : list) arr.put(s);
        prefs(c).edit().putString("memories", arr.toString()).apply();
    }

    // ---------- Tasks / Reminders ----------

    public static List<TaskItem> getTasks(Context c) {
        List<TaskItem> list = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(prefs(c).getString("tasks", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null) {
                    String t = o.optString("title", "").trim();
                    if (!t.isEmpty()) list.add(new TaskItem(t, o.optBoolean("done", false)));
                }
            }
        } catch (Exception ignored) {
        }
        return list;
    }

    public static int pendingTaskCount(Context c) {
        int count = 0;
        for (TaskItem t : getTasks(c)) {
            if (!t.done) count++;
        }
        return count;
    }

    public static void addTask(Context c, String title) {
        if (title == null) return;
        String clean = title.trim();
        if (clean.isEmpty()) return;
        List<TaskItem> list = getTasks(c);
        list.add(new TaskItem(clean, false));
        while (list.size() > 50) list.remove(0);
        saveTasks(c, list);
    }

    public static void toggleTask(Context c, int index) {
        List<TaskItem> list = getTasks(c);
        if (index >= 0 && index < list.size()) {
            list.get(index).done = !list.get(index).done;
            saveTasks(c, list);
        }
    }

    public static String completeTaskByKeyword(Context c, String keyword) {
        List<TaskItem> list = getTasks(c);
        String k = keyword == null ? "" : keyword.toLowerCase(Locale.ROOT).trim();
        for (TaskItem t : list) {
            if (!t.done && (k.isEmpty() || t.title.toLowerCase(Locale.ROOT).contains(k))) {
                t.done = true;
                saveTasks(c, list);
                return t.title;
            }
        }
        return null;
    }

    public static void deleteTask(Context c, int index) {
        List<TaskItem> list = getTasks(c);
        if (index >= 0 && index < list.size()) {
            list.remove(index);
            saveTasks(c, list);
        }
    }

    private static void saveTasks(Context c, List<TaskItem> list) {
        JSONArray arr = new JSONArray();
        for (TaskItem t : list) {
            try {
                arr.put(new JSONObject().put("title", t.title).put("done", t.done));
            } catch (Exception ignored) {
            }
        }
        prefs(c).edit().putString("tasks", arr.toString()).apply();
    }

    // ---------- Persistent Chat History ----------

    public static List<ChatEntry> getChat(Context c) {
        List<ChatEntry> list = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(prefs(c).getString("chat_history", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null) {
                    list.add(new ChatEntry(o.optBoolean("u", false), o.optString("t", "")));
                }
            }
        } catch (Exception ignored) {
        }
        return list;
    }

    public static void appendChat(Context c, boolean isUser, String text) {
        if (text == null || text.trim().isEmpty()) return;
        List<ChatEntry> list = getChat(c);
        list.add(new ChatEntry(isUser, text.trim()));
        while (list.size() > 30) list.remove(0);
        JSONArray arr = new JSONArray();
        for (ChatEntry e : list) {
            try {
                arr.put(new JSONObject().put("u", e.isUser).put("t", e.text));
            } catch (Exception ignored) {
            }
        }
        prefs(c).edit().putString("chat_history", arr.toString()).apply();
    }

    public static void clearChat(Context c) {
        prefs(c).edit().putString("chat_history", "[]").apply();
    }

    // ---------- Context Builder for AI ----------

    public static String buildContextBlock(Context c) {
        List<String> mems = getMemories(c);
        List<TaskItem> tasks = getTasks(c);
        StringBuilder sb = new StringBuilder();
        if (!mems.isEmpty()) {
            sb.append("Saved user memories: ");
            for (int i = 0; i < mems.size(); i++) {
                if (i > 0) sb.append("; ");
                sb.append(mems.get(i));
            }
            sb.append(". ");
        }
        List<String> pending = new ArrayList<>();
        for (TaskItem t : tasks) {
            if (!t.done) pending.add(t.title);
        }
        if (!pending.isEmpty()) {
            sb.append("Pending user tasks: ");
            for (int i = 0; i < pending.size(); i++) {
                if (i > 0) sb.append("; ");
                sb.append(pending.get(i));
            }
            sb.append(". ");
        }
        return sb.toString().trim();
    }
}
