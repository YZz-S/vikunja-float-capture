package io.github.yzzs.vikunjafloat;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;

import org.json.JSONObject;

import java.util.Locale;

/**
 * HyperOS focus notification / 超级岛 support.
 *
 * Two paths, both gated by the system:
 *  - HyperOS focus template: `miui.focus.param` + `miui.focus.pics` extras, only honoured when
 *    SystemUI allows this app (`canShowFocus`, Xiaomi review / per-app switch).
 *  - Android 16+ promoted ongoing notifications ("Live Updates"): `android.requestPromotedOngoing`
 *    extra + ongoing flag, requires NotificationManager.canPostPromotedNotifications().
 */
final class XiaomiFocus {

    static final String EXTRA_PARAM = "miui.focus.param";
    static final String EXTRA_PICS = "miui.focus.pics";
    static final String PIC_ICON = "miui.focus.pic_icon";
    static final String EXTRA_REQUEST_PROMOTED_ONGOING = "android.requestPromotedOngoing";
    static final String ACTION_PROMOTION_SETTINGS = "android.settings.APP_NOTIFICATION_PROMOTION_SETTINGS";

    private static final String PROTOCOL_SETTING = "notification_focus_protocol";
    private static final String PROVIDER = "content://miui.statusbar.notification.public";

    private XiaomiFocus() {
    }

    static boolean isXiaomi() {
        String m = Build.MANUFACTURER == null ? "" : Build.MANUFACTURER.toLowerCase(Locale.US);
        String b = Build.BRAND == null ? "" : Build.BRAND.toLowerCase(Locale.US);
        return m.contains("xiaomi") || m.contains("redmi") || m.contains("poco")
                || b.contains("xiaomi") || b.contains("redmi") || b.contains("poco");
    }

    /** 0 = not supported, 1 = HyperOS 1, 2 = HyperOS 2, 3 = 超级岛 (HyperOS 3+). */
    static int protocol(Context c) {
        if (!isXiaomi()) {
            return 0;
        }
        try {
            return Settings.System.getInt(c.getContentResolver(), PROTOCOL_SETTING, 0);
        } catch (Exception e) {
            return 0;
        }
    }

    /** SystemUI lets this app show focus notifications (Xiaomi review / per-app switch). */
    static boolean canShowFocus(Context c) {
        try {
            Bundle extras = new Bundle();
            extras.putString("package", c.getPackageName());
            Bundle r = c.getContentResolver().call(Uri.parse(PROVIDER), "canShowFocus", null, extras);
            return r != null && r.getBoolean("canShowFocus", false);
        } catch (Exception e) {
            return false;
        }
    }

    /** Android 16+ promoted ongoing notifications ("实时活动 / Live Updates") allowed for this app. */
    static boolean promotedAllowed(Context c) {
        if (Build.VERSION.SDK_INT < 36) {
            return false;
        }
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            return nm != null && nm.canPostPromotedNotifications();
        } catch (Exception e) {
            return false;
        }
    }

    /** Any path that can surface our notification in the island. */
    static boolean islandAvailable(Context c) {
        return promotedAllowed(c) || canShowFocus(c);
    }

    /** Platform can show notifications in the island at all (Android 16+ or HyperOS focus). */
    static boolean supportedPlatform(Context c) {
        return Build.VERSION.SDK_INT >= 36 || protocol(c) >= 1;
    }

    /** The system "实时活动" switch page exists on this build. */
    static boolean promotionPageAvailable(Context c) {
        if (Build.VERSION.SDK_INT < 36) {
            return false;
        }
        try {
            Intent i = new Intent(ACTION_PROMOTION_SETTINGS);
            i.putExtra(Settings.EXTRA_APP_PACKAGE, c.getPackageName());
            return i.resolveActivity(c.getPackageManager()) != null;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Adds island extras to [b] when the system allows it. Call before build().
     * Adds the HyperOS focus template when SystemUI allows this app, and requests a promoted
     * ongoing notification when the Android 16+ switch is on.
     */
    static void decorate(Context c, Notification.Builder b, String businessId,
                         String shortChip, String title, String text) {
        if (canShowFocus(c)) {
            try {
                JSONObject picInfo = new JSONObject();
                picInfo.put("type", 1);
                picInfo.put("pic", PIC_ICON);
                JSONObject left = new JSONObject();
                left.put("type", 1);
                left.put("picInfo", picInfo);
                JSONObject leftText = new JSONObject();
                leftText.put("title", shortChip);
                left.put("textInfo", leftText);
                JSONObject big = new JSONObject();
                big.put("imageTextInfoLeft", left);
                JSONObject small = new JSONObject();
                small.put("picInfo", picInfo);
                JSONObject island = new JSONObject();
                island.put("islandProperty", 1);
                island.put("bigIslandArea", big);
                island.put("smallIslandArea", small);
                JSONObject base = new JSONObject();
                base.put("type", 2);
                base.put("title", title);
                base.put("content", text);
                JSONObject v2 = new JSONObject();
                v2.put("protocol", Math.max(1, protocol(c)));
                v2.put("business", businessId);
                v2.put("updatable", true);
                v2.put("enableFloat", false);
                v2.put("ticker", shortChip);
                v2.put("aodTitle", shortChip);
                v2.put("param_island", island);
                v2.put("baseInfo", base);
                JSONObject param = new JSONObject();
                param.put("param_v2", v2);

                Bundle ex = new Bundle();
                ex.putString(EXTRA_PARAM, param.toString());
                Bundle pics = new Bundle();
                pics.putParcelable(PIC_ICON, Icon.createWithResource(c, R.drawable.ic_stat));
                ex.putBundle(EXTRA_PICS, pics);
                b.addExtras(ex);
            } catch (Exception ignored) {
            }
        }
        if (promotedAllowed(c)) {
            Bundle ex = new Bundle();
            ex.putBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, true);
            b.addExtras(ex);
            if (Build.VERSION.SDK_INT >= 36) {
                try {
                    b.setShortCriticalText(shortChip);
                } catch (Exception ignored) {
                }
            }
        }
    }
}
