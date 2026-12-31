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
        return sp.getString("server", "https://your-vikunja.example");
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
