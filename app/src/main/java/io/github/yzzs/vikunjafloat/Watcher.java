package io.github.yzzs.vikunjafloat;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;

/** Background watcher: due/reminder notifications + daily summary. */
final class Watcher {

    static final String ACTION_CHECK = "io.github.yzzs.vikunjafloat.CHECK";
    private static final long INTERVAL_MS = 15 * 60 * 1000L;
    private static final long REMINDER_TIMEOUT_MS = 30 * 60 * 1000L;
    private static final long REMINDER_WINDOW_MS = 60 * 60 * 1000L;
    private static final long TEST_TIMEOUT_MS = 2 * 60 * 1000L;
    private static final String CH_REMIND = "reminders";
    static final String CH_REMIND_ID = CH_REMIND;
    private static final String CH_SUMMARY = "summary";
    private static final int SUMMARY_ID = 4242;

    private Watcher() {
    }

    static void ensureChannels(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) {
            return;
        }
        NotificationChannel a = new NotificationChannel(CH_REMIND, "待办提醒", NotificationManager.IMPORTANCE_HIGH);
        a.setDescription("任务到期提醒");
        nm.createNotificationChannel(a);
        NotificationChannel b = new NotificationChannel(CH_SUMMARY, "每日待办汇总", NotificationManager.IMPORTANCE_HIGH);
        b.setDescription("每天指定时间汇总今日到期 / 已过期");
        nm.createNotificationChannel(b);
    }

    static void schedule(Context c) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am == null) {
                return;
            }
            PendingIntent pi = PendingIntent.getBroadcast(c, 0,
                    new Intent(c, CheckReceiver.class).setAction(ACTION_CHECK),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            am.setInexactRepeating(AlarmManager.RTC_WAKEUP,
                    System.currentTimeMillis() + 60 * 1000L, INTERVAL_MS, pi);
        } catch (Exception ignored) {
        }
    }

    /** Called on a background thread (broadcast receiver). */
    static void checkAndNotify(Context ctx) {
        Prefs p = new Prefs(ctx);
        if (!p.watcher() || p.token().isEmpty()) {
            return;
        }
        JSONArray tasks;
        try {
            tasks = Api.listUpcomingBlocking(p.server(), p.token());
        } catch (Exception e) {
            return;
        }
        ensureChannels(ctx);
        SimpleDateFormat dateFmt = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        SimpleDateFormat hmFmt = new SimpleDateFormat("HH:mm", Locale.US);
        long nowMs = System.currentTimeMillis();
        String today = dateFmt.format(new Date(nowMs));

        // 1) daily summary at the configured time
        String daily = p.dailyTime();
        if (daily != null && daily.length() == 5
                && hmFmt.format(new Date(nowMs)).compareTo(daily) >= 0
                && !today.equals(p.lastSummaryDate())) {
            int dueToday = 0;
            int overdue = 0;
            StringBuilder detail = new StringBuilder();
            for (int i = 0; i < tasks.length(); i++) {
                JSONObject t = tasks.optJSONObject(i);
                if (t == null) {
                    continue;
                }
                String dueAt = t.optString("due_at", "");
                if (dueAt.isEmpty()) {
                    continue;
                }
                long dueMs = parseIso(dueAt);
                if (dueMs <= 0) {
                    continue;
                }
                if (dueMs < nowMs) {
                    overdue++;
                    if (detail.length() < 400) {
                        detail.append("• 已过期 ").append(t.optString("title")).append('\n');
                    }
                } else if (dateFmt.format(new Date(dueMs)).equals(today)) {
                    dueToday++;
                    if (detail.length() < 400) {
                        detail.append("• 今天到期 ").append(t.optString("title")).append('\n');
                    }
                }
            }
            notifySummary(ctx, dueToday, overdue, detail.toString().trim());
            p.setLastSummaryDate(today);
        }

        // 2) reminder notifications (first reminder, else due time)
        Set<String> notified = p.notified();
        boolean changed = false;
        for (int i = 0; i < tasks.length(); i++) {
            JSONObject t = tasks.optJSONObject(i);
            if (t == null) {
                continue;
            }
            long id = t.optLong("id");
            String remAt = t.optString("reminder_at", "");
            if (remAt.isEmpty()) {
                remAt = t.optString("due_at", "");
            }
            if (remAt.isEmpty()) {
                continue;
            }
            long t0 = parseIso(remAt);
            if (t0 <= 0) {
                continue;
            }
            if (nowMs >= t0 && nowMs < t0 + REMINDER_WINDOW_MS) {
                String key = id + "@" + remAt;
                if (!notified.contains(key)) {
                    String title = t.optString("title");
                    notifyReminder(ctx, (int) (id % 100000) + 1000, title, hmFmt.format(new Date(t0)), REMINDER_TIMEOUT_MS);
                    notified.add(key);
                    changed = true;
                }
            }
        }
        if (changed) {
            if (notified.size() > 300) {
                Set<String> trimmed = new HashSet<>();
                int skip = notified.size() - 200;
                for (String s : notified) {
                    if (skip-- > 0) {
                        continue;
                    }
                    trimmed.add(s);
                }
                notified = trimmed;
            }
            p.setNotified(notified);
        }
    }

    private static long parseIso(String s) {
        try {
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US);
            f.setTimeZone(TimeZone.getDefault());
            return f.parse(s).getTime();
        } catch (Exception e) {
            return 0;
        }
    }

    private static PendingIntent openApp(Context c) {
        return PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** Post a sample 到点提醒 through the same path as real reminders (设置 → 通知测试). */
    static void sendTestReminder(Context ctx) {
        ensureChannels(ctx);
        notifyReminder(ctx, 5233, "通知测试 · 待办提醒", "测试", TEST_TIMEOUT_MS);
    }

    private static void notifySummary(Context c, int dueToday, int overdue, String detail) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) {
            return;
        }
        Notification.Builder b = new Notification.Builder(c, CH_SUMMARY)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("今日待办")
                .setContentText("今天到期 " + dueToday + " 条 · 已过期 " + overdue + " 条")
                .setStyle(new Notification.BigTextStyle().bigText(detail.isEmpty() ? "今天没有到期/过期的待办" : detail))
                .setAutoCancel(true)
                .setContentIntent(openApp(c));
        nm.notify(SUMMARY_ID, b.build());
    }

    private static void notifyReminder(Context c, int id, String title, String when, long timeoutMs) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) {
            return;
        }
        String fullTitle = "⏰ " + title;
        String sub = "到点提醒 · " + when;
        boolean island = XiaomiFocus.islandAvailable(c);
        Notification.Builder b = new Notification.Builder(c, CH_REMIND)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(fullTitle)
                .setContentText(sub)
                .setAutoCancel(true)
                .setOngoing(island)
                .setTimeoutAfter(timeoutMs)
                .setContentIntent(openApp(c));
        if (island) {
            XiaomiFocus.decorate(c, b, "vikunja_reminder", "待办", fullTitle, sub);
            if (Build.VERSION.SDK_INT >= 36 && XiaomiFocus.promotedAllowed(c)) {
                try {
                    Notification.ProgressStyle ps = new Notification.ProgressStyle();
                    ps.setProgressIndeterminate(true);
                    b.setStyle(ps);
                } catch (Exception ignored) {
                }
            }
        }
        nm.notify(id, b.build());
    }
}
