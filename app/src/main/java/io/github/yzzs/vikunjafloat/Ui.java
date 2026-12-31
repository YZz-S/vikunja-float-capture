package io.github.yzzs.vikunjafloat;

import android.content.Context;
import android.content.res.Configuration;

/** Theme (light/dark override) + accent palette helpers. */
final class Ui {

    static final int[] ACCENTS = {
            0xFF7C4DFF, // 紫
            0xFF3D7BFF, // 蓝
            0xFF00A6A6, // 青
            0xFF2E9E5B, // 绿
            0xFFFF8A00, // 橙
            0xFFE0457B, // 粉
    };
    static final String[] ACCENT_NAMES = {"紫", "蓝", "青", "绿", "橙", "粉"};

    private Ui() {
    }

    /** Effective dark-mode state considering the in-app override (0 follow / 1 light / 2 dark). */
    static boolean isNight(Context c) {
        int mode = new Prefs(c).themeMode();
        if (mode == 1) {
            return false;
        }
        if (mode == 2) {
            return true;
        }
        return (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    /** Context whose resources resolve the day/night qualifiers according to the user's override. */
    static Context themed(Context base) {
        int mode = new Prefs(base).themeMode();
        if (mode == 0) {
            return base;
        }
        Configuration cfg = new Configuration(base.getResources().getConfiguration());
        cfg.uiMode = (cfg.uiMode & ~Configuration.UI_MODE_NIGHT_MASK)
                | (mode == 2 ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO);
        return base.createConfigurationContext(cfg);
    }

    static int accent(Context c) {
        int idx = new Prefs(c).accentIndex();
        if (idx < 0 || idx >= ACCENTS.length) {
            idx = 0;
        }
        return ACCENTS[idx];
    }

    static int accentOn() {
        return 0xFFFFFFFF;
    }

    /** Tinted background for chips: accent blended over the card surface. */
    static int accentSoft(Context c) {
        int surface = c.getColor(R.color.surface);
        return blend(surface, accent(c), isNight(c) ? 0.30f : 0.15f);
    }

    /** Readable text color on top of {@link #accentSoft} backgrounds. */
    static int accentText(Context c) {
        int a = accent(c);
        if (isNight(c)) {
            return blend(0xFFFFFFFF, a, 0.45f);
        }
        return blend(a, 0xFF000000, 0.15f);
    }

    static int blend(int c1, int c2, float t) {
        int a1 = (c1 >>> 24) & 0xFF;
        int r1 = (c1 >> 16) & 0xFF;
        int g1 = (c1 >> 8) & 0xFF;
        int b1 = c1 & 0xFF;
        int a2 = (c2 >>> 24) & 0xFF;
        int r2 = (c2 >> 16) & 0xFF;
        int g2 = (c2 >> 8) & 0xFF;
        int b2 = c2 & 0xFF;
        int a = Math.round(a1 + (a2 - a1) * t);
        int r = Math.round(r1 + (r2 - r1) * t);
        int g = Math.round(g1 + (g2 - g1) * t);
        int bl = Math.round(b1 + (b2 - b1) * t);
        return (a << 24) | (r << 16) | (g << 8) | bl;
    }
}
