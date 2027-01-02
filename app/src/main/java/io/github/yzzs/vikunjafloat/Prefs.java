package io.github.yzzs.vikunjafloat;

import android.content.Context;
import android.content.SharedPreferences;

/** Tiny persistent settings store. */
final class Prefs {
    private final SharedPreferences sp;

    Prefs(Context c) {
        sp = c.getSharedPreferences("cfg", Context.MODE_PRIVATE);
    }

    String server() {
        return sp.getString("server", "");
    }

    String token() {
        return sp.getString("token", "");
    }

    long projectId() {
        return sp.getLong("projectId", 1L);
    }

    String projectTitle() {
        return sp.getString("projectTitle", "Inbox");
    }

    int bubbleX() {
        return sp.getInt("bx", -1);
    }

    int bubbleY() {
        return sp.getInt("by", 420);
    }

    boolean bubbleWanted() {
        return sp.getBoolean("bubbleWanted", false);
    }

    boolean docked() {
        return sp.getBoolean("docked", false);
    }

    int dockSide() {
        return sp.getInt("dockSide", 1);
    }

    void setDock(boolean docked, int side) {
        sp.edit().putBoolean("docked", docked).putInt("dockSide", side).apply();
    }

    int themeMode() {
        return sp.getInt("themeMode", 0);   // 0 follow system, 1 light, 2 dark
    }

    void setThemeMode(int m) {
        sp.edit().putInt("themeMode", m).apply();
    }

    int accentIndex() {
        return sp.getInt("accentIndex", 0);
    }

    void setAccentIndex(int i) {
        sp.edit().putInt("accentIndex", i).apply();
    }

    String dailyTime() {
        return sp.getString("dailyTime", "09:00");
    }

    void setDailyTime(String t) {
        sp.edit().putString("dailyTime", t).apply();
    }

    String lastSummaryDate() {
        return sp.getString("lastSummaryDate", "");
    }

    void setLastSummaryDate(String d) {
        sp.edit().putString("lastSummaryDate", d).apply();
    }

    java.util.Set<String> notified() {
        return new java.util.HashSet<String>(sp.getStringSet("notified", new java.util.HashSet<String>()));
    }

    void setNotified(java.util.Set<String> s) {
        sp.edit().putStringSet("notified", new java.util.HashSet<String>(s)).apply();
    }

    boolean appLock() {
        return sp.getBoolean("appLock", false);
    }

    void setAppLock(boolean v) {
        sp.edit().putBoolean("appLock", v).apply();
    }

    boolean showDone() {
        return sp.getBoolean("showDone", false);
    }

    void setShowDone(boolean v) {
        sp.edit().putBoolean("showDone", v).apply();
    }

    boolean watcher() {
        return sp.getBoolean("watcher", true);
    }

    void setWatcher(boolean v) {
        sp.edit().putBoolean("watcher", v).apply();
    }

    void save(String server, String token, long projectId, String projectTitle) {
        sp.edit()
                .putString("server", server)
                .putString("token", token)
                .putLong("projectId", projectId)
                .putString("projectTitle", projectTitle)
                .apply();
    }

    void setBubblePos(int x, int y) {
        sp.edit().putInt("bx", x).putInt("by", y).apply();
    }

    void setBubbleWanted(boolean v) {
        sp.edit().putBoolean("bubbleWanted", v).apply();
    }
}
