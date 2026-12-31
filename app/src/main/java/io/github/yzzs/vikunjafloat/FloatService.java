package io.github.yzzs.vikunjafloat;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.IBinder;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Foreground service that keeps two overlay windows:
 *  1) a draggable bubble (always visible over other apps)
 *  2) a one-line quick-add panel (EditText + IME Done) shown when the bubble is tapped
 */
public class FloatService extends Service implements View.OnTouchListener {

    public static volatile boolean running = false;

    private static final String CHANNEL_ID = "bubble";
    private static final int NOTIF_ID = 1;

    private Prefs prefs;
    private WindowManager wm;

    private View bubble;
    private WindowManager.LayoutParams bubbleLp;

    private View panel;
    private EditText input;

    // drag state
    private float downRawX, downRawY;
    private int downLpX, downLpY;
    private boolean moved;

    @Override
    public void onCreate() {
        super.onCreate();
        prefs = new Prefs(this);
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        try {
            startForegroundWithNotification();
        } catch (Exception e) {
            // fall through; still try to show the bubble
        }
        try {
            showBubble();
        } catch (Exception e) {
            Toast.makeText(this, "无法显示悬浮球（缺少悬浮窗权限？）", Toast.LENGTH_LONG).show();
            stopSelf();
            return;
        }
        running = true;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // keep running until explicitly stopped
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        running = false;
        hidePanel();
        if (bubble != null) {
            try {
                wm.removeView(bubble);
            } catch (Exception ignored) {
            }
            bubble = null;
        }
        super.onDestroy();
    }

    private void startForegroundWithNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && nm != null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "悬浮速记", NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            ch.setDescription("悬浮球常驻通知");
            nm.createNotificationChannel(ch);
        }
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        b.setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("Vikunja 速记")
                .setContentText("悬浮球运行中：点按悬浮球即可快速添加待办")
                .setOngoing(true);
        Notification n = b.build();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIF_ID, n);
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void showBubble() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int size = dp(56);

        TextView tv = new TextView(this);
        tv.setText("＋");
        tv.setTextSize(26);
        tv.setTextColor(0xFFFFFFFF);
        tv.setGravity(Gravity.CENTER);
        tv.setBackgroundResource(R.drawable.bubble_bg);
        if (Build.VERSION.SDK_INT >= 21) {
            tv.setElevation(dp(6));
        }
        tv.setOnTouchListener(this);
        bubble = tv;

        int type = Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        bubbleLp = new WindowManager.LayoutParams(
                size, size, type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        bubbleLp.gravity = Gravity.TOP | Gravity.START;
        int savedX = prefs.bubbleX();
        bubbleLp.x = savedX >= 0 ? savedX : dm.widthPixels - size - dp(8);
        bubbleLp.y = prefs.bubbleY();

        wm.addView(bubble, bubbleLp);
    }

    @Override
    public boolean onTouch(View v, MotionEvent ev) {
        switch (ev.getAction()) {
            case MotionEvent.ACTION_DOWN:
                downRawX = ev.getRawX();
                downRawY = ev.getRawY();
                downLpX = bubbleLp.x;
                downLpY = bubbleLp.y;
                moved = false;
                return true;
            case MotionEvent.ACTION_MOVE:
                float dx = ev.getRawX() - downRawX;
                float dy = ev.getRawY() - downRawY;
                if (!moved && (Math.abs(dx) > dp(6) || Math.abs(dy) > dp(6))) {
                    moved = true;
                }
                if (moved) {
                    bubbleLp.x = downLpX + (int) dx;
                    bubbleLp.y = downLpY + (int) dy;
                    wm.updateViewLayout(bubble, bubbleLp);
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (!moved) {
                    showPanel();
                } else {
                    prefs.setBubblePos(bubbleLp.x, bubbleLp.y);
                }
                return true;
        }
        return false;
    }

    private void showPanel() {
        if (panel != null) {
            if (input != null) {
                input.requestFocus();
                showIme();
            }
            return;
        }
        panel = LayoutInflater.from(this).inflate(R.layout.overlay_panel, null);
        input = (EditText) panel.findViewById(R.id.qa_input);
        TextView project = (TextView) panel.findViewById(R.id.qa_project);
        project.setText("→ " + prefs.projectTitle() + " · 回车保存");
        TextView cancel = (TextView) panel.findViewById(R.id.qa_cancel);
        cancel.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                hidePanel();
            }
        });
        TextView send = (TextView) panel.findViewById(R.id.qa_send);
        send.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                submit();
            }
        });

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                Build.VERSION.SDK_INT >= 26
                        ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        : WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.x = 0;
        lp.y = dp(88);
        lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;

        wm.addView(panel, lp);

        input.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId != 0
                        || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                    submit();
                    return true;
                }
                return false;
            }
        });
        input.setOnKeyListener(new View.OnKeyListener() {
            public boolean onKey(View v, int keyCode, KeyEvent event) {
                if (keyCode == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN) {
                    submit();
                    return true;
                }
                return false;
            }
        });
        input.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View v, MotionEvent event) {
                if (event.getAction() == MotionEvent.ACTION_OUTSIDE) {
                    hidePanel();
                }
                return false;
            }
        });

        input.postDelayed(new Runnable() {
            public void run() {
                if (input == null) {
                    return;
                }
                input.requestFocus();
                showIme();
            }
        }, 150);
    }

    private void showIme() {
        try {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null && input != null) {
                imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
            }
        } catch (Exception ignored) {
        }
    }

    private void hidePanel() {
        if (panel == null) {
            return;
        }
        try {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null && panel.getWindowToken() != null) {
                imm.hideSoftInputFromWindow(panel.getWindowToken(), 0);
            }
        } catch (Exception ignored) {
        }
        try {
            wm.removeView(panel);
        } catch (Exception ignored) {
        }
        panel = null;
        input = null;
    }

    /** Returns {title, priorityString}. Supports trailing/inline "!1".."!5" for priority. */
    static String[] parseInput(String raw) {
        String s = raw == null ? "" : raw.trim();
        int pri = 0;
        Matcher m = Pattern.compile("(?:^|\\s)!(\\d)(?=\\s|$)").matcher(s);
        if (m.find()) {
            int v = Integer.parseInt(m.group(1));
            if (v >= 1 && v <= 5) {
                pri = v;
                s = (s.substring(0, m.start()) + " " + s.substring(m.end())).trim();
            }
        }
        return new String[]{s, String.valueOf(pri)};
    }

    private void submit() {
        if (input == null) {
            return;
        }
        String raw = input.getText().toString();
        if (raw.trim().isEmpty()) {
            return;
        }
        String[] parsed = parseInput(raw);
        final String title = parsed[0];
        final int priority = Integer.parseInt(parsed[1]);
        if (title.isEmpty()) {
            return;
        }
        if (prefs.token().isEmpty()) {
            Toast.makeText(this, "请先在 Vikunja 速记里填写 API Token", Toast.LENGTH_LONG).show();
            return;
        }
        input.setEnabled(false);
        Api.createTask(prefs.server(), prefs.token(), prefs.projectId(), title, priority, new Api.Cb<Long>() {
            public void ok(Long id) {
                Toast.makeText(FloatService.this,
                        "已添加：" + title + "  →  " + prefs.projectTitle(), Toast.LENGTH_SHORT).show();
                hidePanel();
            }

            public void fail(String err) {
                Toast.makeText(FloatService.this, "添加失败：" + err, Toast.LENGTH_LONG).show();
                if (input != null) {
                    input.setEnabled(true);
                    input.requestFocus();
                }
            }
        });
    }
}
