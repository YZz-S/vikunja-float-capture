package io.github.yzzs.vikunjafloat;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.content.pm.ServiceInfo;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.IBinder;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Foreground service that keeps overlay windows:
 *  1) a draggable bubble (always visible over other apps; docks to the screen edge as a slim handle)
 *  2) a one-line quick-add panel shown when the bubble is tapped
 *  3) a task list panel of the default project (unfinished tasks, tap ○ to mark done)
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

    private View listPanel;
    private LinearLayout listRows;
    private TextView listSub;

    // quick-add chips + option state
    private Context th;
    private TextView chipPri, chipDue, chipRem, chipRep, chipSub;
    private int optPriority;   // 0..5
    private int optAlert;      // index into ALERT_LABELS (combined due+reminder preset)
    private int optDue;        // index into DUE_LABELS (app detail uses it; overlay no longer)
    private int optReminder;   // index into REM_LABELS
    private int optRepeat;     // index into REP_LABELS
    private long optParentId = -1;
    private String optParentTitle = "";

    static final String[] PRI_LABELS = {"无", "低", "中", "高", "紧急", "立刻"};
    static final String[] DUE_LABELS = {"无", "今天 21:00", "明天 09:00", "后天 09:00", "7天后 09:00"};
    static final String[] REM_LABELS = {"无", "到期时", "提前10分钟", "提前1小时", "提前1天"};
    static final int[] REM_OFFSETS = {0, 0, -600, -3600, -86400};
    static final String[] REP_LABELS = {"无", "每天", "每周", "每月"};
    static final long[] REP_SECONDS = {0, 86400, 604800, 0};
    static final int[] REP_MODES = {0, 0, 0, 1};

    // overlay reminder presets: label / day offset / hour of day / reminder offset (s, 0 = at due)
    static final String[] ALERT_LABELS = {"无", "今晚 21:00", "明天 09:00", "明天 09:00 提前1h",
            "明天 09:00 提前10m", "后天 09:00", "一周后 09:00"};
    static final int[] ALERT_DAY = {-1, 0, 1, 1, 1, 2, 7};
    static final int[] ALERT_HOUR = {0, 21, 9, 9, 9, 9, 9};
    static final int[] ALERT_REM = {0, 0, 0, -3600, -600, 0, 0};

    // drag / dock state
    private float downRawX, downRawY;
    private int downLpX, downLpY;
    private boolean moved;
    private boolean docked;
    private int dockSide; // 0 = left, 1 = right
    private boolean longPressFired;

    private final Runnable longPressRun = new Runnable() {
        public void run() {
            if (docked && !moved) {
                longPressFired = true;
                expandFromDock();
                Toast.makeText(FloatService.this, "已展开悬浮球", Toast.LENGTH_SHORT).show();
            }
        }
    };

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
        hideListPanel();
        if (bubble != null) {
            try {
                wm.removeView(bubble);
            } catch (Exception ignored) {
            }
            bubble = null;
        }
        super.onDestroy();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // Rotation / fold / resize: the overlay keeps absolute x/y from the old orientation,
        // which leaves a docked handle stranded mid-screen. Re-snap it to the current edge.
        if (bubble == null || bubbleLp == null) {
            return;
        }
        try {
            DisplayMetrics dm = getResources().getDisplayMetrics();
            if (docked) {
                bubbleLp.x = dockSide == 0 ? 0 : dm.widthPixels - bubbleLp.width;
            }
            clampBubble(dm);
            wm.updateViewLayout(bubble, bubbleLp);
            prefs.setBubblePos(bubbleLp.x, bubbleLp.y);
        } catch (Exception ignored) {
        }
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
                .setContentText("悬浮球运行中：点按悬浮球即可快速添加待办 / 查看列表")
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

        TextView tv = new TextView(this);
        tv.setText("＋");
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
                dp(56), dp(56), type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        bubbleLp.gravity = Gravity.TOP | Gravity.START;
        docked = prefs.docked();
        dockSide = prefs.dockSide();
        if (docked) {
            bubbleLp.width = dp(10);
            bubbleLp.height = dp(48);
            bubbleLp.x = dockSide == 0 ? 0 : dm.widthPixels - dp(10);
            bubbleLp.y = prefs.bubbleY();
            applyDockLook(tv, true);
        } else {
            int savedX = prefs.bubbleX();
            bubbleLp.x = savedX >= 0 ? savedX : dm.widthPixels - dp(56) - dp(8);
            bubbleLp.y = prefs.bubbleY();
            applyDockLook(tv, false);
        }

        wm.addView(bubble, bubbleLp);
    }

    private void clampBubble(DisplayMetrics dm) {
        int w = bubbleLp.width;
        int h = bubbleLp.height;
        if (bubbleLp.x < 0) {
            bubbleLp.x = 0;
        }
        if (bubbleLp.x > dm.widthPixels - w) {
            bubbleLp.x = dm.widthPixels - w;
        }
        if (bubbleLp.y < dp(24)) {
            bubbleLp.y = dp(24);
        }
        if (bubbleLp.y > dm.heightPixels - h - dp(24)) {
            bubbleLp.y = dm.heightPixels - h - dp(24);
        }
    }

    /** Collapse the bubble into a slim, frosted-glass rounded bar at the given screen edge. */
    private void dock(int side) {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        docked = true;
        dockSide = side;
        bubbleLp.width = dp(10);
        bubbleLp.height = dp(48);
        bubbleLp.x = side == 0 ? 0 : dm.widthPixels - dp(10);
        if (bubble instanceof TextView) {
            applyDockLook((TextView) bubble, true);
        }
        wm.updateViewLayout(bubble, bubbleLp);
        prefs.setDock(true, side);
        prefs.setBubblePos(bubbleLp.x, bubbleLp.y);
        Toast.makeText(this, "已靠边收起 · 长按展开，单击快速添加", Toast.LENGTH_SHORT).show();
    }

    /** Docked look: transparent rounded rectangle + faint chevron; normal look: purple circle + "+". */
    private void applyDockLook(TextView tv, boolean dockedLook) {
        if (dockedLook) {
            tv.setText(dockSide == 0 ? "‹" : "›");
            tv.setTextSize(11);
            tv.setTextColor(getColor(R.color.dock_arrow));
            tv.setBackgroundResource(R.drawable.dock_bg);
            if (Build.VERSION.SDK_INT >= 21) {
                tv.setElevation(0f);
            }
        } else {
            tv.setText("＋");
            tv.setTextSize(26);
            tv.setTextColor(0xFFFFFFFF);
            tv.setBackgroundResource(R.drawable.bubble_bg);
            if (Build.VERSION.SDK_INT >= 21) {
                tv.setElevation(dp(6));
            }
        }
    }

    /** Long-press on the docked handle → expand back to the full bubble, slightly inside the edge. */
    private void expandFromDock() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        undock();
        bubbleLp.x = dm.widthPixels - dp(56) - dp(8);
        clampBubble(dm);
        wm.updateViewLayout(bubble, bubbleLp);
        prefs.setBubblePos(bubbleLp.x, bubbleLp.y);
    }

    /** Restore the full-size bubble (caller is responsible for updateViewLayout). */
    private void undock() {
        docked = false;
        bubbleLp.width = dp(56);
        bubbleLp.height = dp(56);
        if (bubble instanceof TextView) {
            applyDockLook((TextView) bubble, false);
        }
        prefs.setDock(false, dockSide);
    }

    @Override
    public boolean onTouch(View v, MotionEvent ev) {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        switch (ev.getAction()) {
            case MotionEvent.ACTION_DOWN:
                downRawX = ev.getRawX();
                downRawY = ev.getRawY();
                downLpX = bubbleLp.x;
                downLpY = bubbleLp.y;
                moved = false;
                longPressFired = false;
                if (docked && bubble != null) {
                    bubble.postDelayed(longPressRun, 450);
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                float dx = ev.getRawX() - downRawX;
                float dy = ev.getRawY() - downRawY;
                if (!moved && (Math.abs(dx) > dp(6) || Math.abs(dy) > dp(6))) {
                    moved = true;
                    if (bubble != null) {
                        bubble.removeCallbacks(longPressRun);
                    }
                    if (docked) {
                        // 从贴边把手拖出 → 恢复完整悬浮球，并跟手继续拖
                        undock();
                        bubbleLp.x = (int) (ev.getRawX() - bubbleLp.width / 2f);
                        bubbleLp.y = (int) (ev.getRawY() - bubbleLp.height / 2f);
                        clampBubble(dm);
                        wm.updateViewLayout(bubble, bubbleLp);
                        downRawX = ev.getRawX();
                        downRawY = ev.getRawY();
                        downLpX = bubbleLp.x;
                        downLpY = bubbleLp.y;
                        return true;
                    }
                }
                if (moved) {
                    bubbleLp.x = downLpX + (int) dx;
                    bubbleLp.y = downLpY + (int) dy;
                    clampBubble(dm);
                    wm.updateViewLayout(bubble, bubbleLp);
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (bubble != null) {
                    bubble.removeCallbacks(longPressRun);
                }
                if (!moved) {
                    if (!longPressFired) {
                        showPanel();
                    }
                } else {
                    int w = bubbleLp.width;
                    if (bubbleLp.x <= dp(2)) {
                        dock(0);
                    } else if (bubbleLp.x + w >= dm.widthPixels - dp(2)) {
                        dock(1);
                    } else if (bubbleLp.x < dp(28)) {
                        dock(0);
                    } else if (bubbleLp.x + w > dm.widthPixels - dp(28)) {
                        dock(1);
                    } else {
                        prefs.setBubblePos(bubbleLp.x, bubbleLp.y);
                    }
                }
                return true;
        }
        return false;
    }

    // ---------------------------------------------------------------- quick add

    private void showPanel() {
        resetOptions();
        showPanelInternal();
    }

    /** From the list's "＋子" button: open quick-add with a preset parent subtask context. */
    private void showPanelWithParent(long parentId, String parentTitle) {
        resetOptions();
        optParentId = parentId;
        optParentTitle = parentTitle == null ? "" : parentTitle;
        showPanelInternal();
    }

    private void resetOptions() {
        optPriority = 0;
        optAlert = 0;
        optDue = 0;
        optReminder = 0;
        optRepeat = 0;
        optParentId = -1;
        optParentTitle = "";
    }

    private void showPanelInternal() {
        hideListPanel();
        if (panel != null) {
            updateChips();
            if (input != null) {
                input.requestFocus();
                showIme();
            }
            return;
        }
        th = Ui.themed(this);
        panel = LayoutInflater.from(th).inflate(R.layout.overlay_panel, null);
        input = (EditText) panel.findViewById(R.id.qa_input);
        chipPri = (TextView) panel.findViewById(R.id.qa_pri);
        chipRem = (TextView) panel.findViewById(R.id.qa_rem);
        chipPri.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                optPriority = (optPriority + 1) % PRI_LABELS.length;
                updateChips();
            }
        });
        chipRem.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                optAlert = (optAlert + 1) % ALERT_LABELS.length;
                updateChips();
            }
        });
        styleChip(chipPri);
        styleChip(chipRem);
        TextView project = (TextView) panel.findViewById(R.id.qa_project);
        project.setText(optParentId > 0
                ? "↳ 子任务 · " + optParentTitle
                : "→ " + prefs.projectTitle());
        TextView listBtn = (TextView) panel.findViewById(R.id.qa_list);
        listBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showListPanel();
            }
        });
        TextView cancel = (TextView) panel.findViewById(R.id.qa_cancel);
        cancel.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                hidePanel();
            }
        });
        TextView send = (TextView) panel.findViewById(R.id.qa_send);
        send.setTextColor(Ui.accentOn());
        send.setBackground(rounded(Ui.accent(this), 20));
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

        updateChips();
    }

    private GradientDrawable rounded(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setCornerRadius(radiusDp * getResources().getDisplayMetrics().density);
        g.setColor(color);
        return g;
    }

    private void styleChip(TextView chip) {
        if (chip == null) {
            return;
        }
        chip.setBackground(rounded(Ui.accentSoft(th), 14));
        chip.setTextColor(Ui.accentText(th));
    }

    private void updateChips() {
        if (chipPri == null) {
            return;
        }
        chipPri.setText("优先级 · " + PRI_LABELS[optPriority]);
        chipRem.setText("提醒 · " + ALERT_LABELS[optAlert]);
    }

    private String buildDueIso(int dayOffset, int hour) {
        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.DAY_OF_YEAR, dayOffset);
        cal.set(Calendar.HOUR_OF_DAY, hour);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US);
        sdf.setTimeZone(TimeZone.getDefault());
        return sdf.format(cal.getTime());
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
        int inlinePri = Integer.parseInt(parsed[1]);
        if (inlinePri > 0) {
            optPriority = inlinePri;   // typed "!3" wins over the chip
        }
        final int priority = optPriority;
        if (title.isEmpty()) {
            return;
        }
        if (prefs.token().isEmpty()) {
            Toast.makeText(this, "请先在 Vikunja 速记里填写 API Token", Toast.LENGTH_LONG).show();
            return;
        }
        final String dueIso = optAlert > 0
                ? buildDueIso(ALERT_DAY[optAlert], ALERT_HOUR[optAlert]) : null;
        final Integer reminderOffset = optAlert > 0 ? Integer.valueOf(ALERT_REM[optAlert]) : null;
        final String meta = buildMetaSuffix();

        input.setEnabled(false);
        Api.createTask(prefs.server(), prefs.token(), prefs.projectId(), title, priority,
                dueIso, reminderOffset, 0L, 0, new Api.Cb<Long>() {
                    public void ok(final Long id) {
                        if (optParentId > 0 && id != null && id > 0) {
                            final long parent = optParentId;
                            Api.addSubtask(prefs.server(), prefs.token(), parent, id, new Api.Cb<Void>() {
                                public void ok(Void v) {
                                    Toast.makeText(FloatService.this,
                                            "已添加子任务：" + title + " ↳ " + optParentTitle + meta, Toast.LENGTH_SHORT).show();
                                    hidePanel();
                                }

                                public void fail(String err) {
                                    Toast.makeText(FloatService.this,
                                            "任务已建，但挂子任务失败：" + err, Toast.LENGTH_LONG).show();
                                    hidePanel();
                                }
                            });
                        } else {
                            Toast.makeText(FloatService.this,
                                    "已添加：" + title + "  →  " + prefs.projectTitle() + meta, Toast.LENGTH_SHORT).show();
                            hidePanel();
                        }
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

    private int tcol(int id) {
        Context c = th != null ? th : this;
        return c.getColor(id);
    }

    private String buildMetaSuffix() {
        StringBuilder sb = new StringBuilder();
        if (optAlert > 0) {
            sb.append(" · 提醒 ").append(ALERT_LABELS[optAlert]);
        }
        if (optPriority > 0) {
            sb.append(" · 优先级 ").append(PRI_LABELS[optPriority]);
        }
        return sb.toString();
    }

    // ---------------------------------------------------------------- task list

    private void showListPanel() {
        hidePanel();
        if (listPanel != null) {
            loadList();
            return;
        }
        listPanel = LayoutInflater.from(th != null ? th : this).inflate(R.layout.overlay_list, null);
        listRows = (LinearLayout) listPanel.findViewById(R.id.ls_rows);
        listSub = (TextView) listPanel.findViewById(R.id.ls_sub);
        TextView title = (TextView) listPanel.findViewById(R.id.ls_title);
        title.setText(prefs.projectTitle());
        TextView refresh = (TextView) listPanel.findViewById(R.id.ls_refresh);
        refresh.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                loadList();
            }
        });
        TextView close = (TextView) listPanel.findViewById(R.id.ls_close);
        close.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                hideListPanel();
            }
        });
        listPanel.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View v, MotionEvent ev) {
                if (ev.getAction() == MotionEvent.ACTION_OUTSIDE) {
                    hideListPanel();
                }
                return false;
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
        wm.addView(listPanel, lp);
        loadList();
    }

    private void hideListPanel() {
        if (listPanel == null) {
            return;
        }
        try {
            wm.removeView(listPanel);
        } catch (Exception ignored) {
        }
        listPanel = null;
        listRows = null;
        listSub = null;
    }

    private void loadList() {
        if (listPanel == null) {
            return;
        }
        listSub.setText("加载中…");
        if (listRows != null) {
            listRows.removeAllViews();
        }
        Api.listTasks(prefs.server(), prefs.token(), prefs.projectId(), prefs.showDone(), new Api.Cb<JSONArray>() {
            public void ok(JSONArray arr) {
                if (listPanel == null) {
                    return;
                }
                renderTasks(arr);
            }

            public void fail(String err) {
                if (listPanel == null) {
                    return;
                }
                listSub.setText("加载失败：" + err);
            }
        });
    }

    private void renderTasks(JSONArray arr) {
        if (listRows == null) {
            return;
        }
        listRows.removeAllViews();
        int n = arr.length();
        List<Tree.Row> trs = Tree.order(arr);
        List<Tree.Row> ordered = new ArrayList<>();
        List<Tree.Row> doneRows = new ArrayList<>();
        for (int i = 0; i < trs.size(); i++) {
            Tree.Row r = trs.get(i);
            if (r.t != null && r.t.optBoolean("done", false)) {
                doneRows.add(r);
            } else {
                ordered.add(r);
            }
        }
        ordered.addAll(doneRows);
        int doneCount = doneRows.size();
        for (int i = 0; i < ordered.size(); i++) {
            Tree.Row tr = ordered.get(i);
            JSONObject t = tr.t;
            if (t == null) {
                continue;
            }
            int depth = tr.depth;
            final boolean isDone = t.optBoolean("done", false);
            final long id = t.optLong("id");
            String title = t.optString("title");
            String due = t.optString("due");
            int pri = t.optInt("priority", 0);
            int subTotal = t.optInt("sub_total", 0);
            int subDone = t.optInt("sub_done", 0);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12 * depth), dp(6), 0, dp(6));

            TextView check = new TextView(this);
            check.setText(isDone ? "✓" : "○");
            check.setTextSize(16);
            check.setTextColor(isDone ? tcol(R.color.text_tertiary) : Ui.accent(this));
            check.setPadding(0, 0, dp(10), 0);
            check.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    markDone(id, row);
                }
            });
            row.addView(check);

            if (depth > 0) {
                TextView br = new TextView(this);
                br.setText("↳ ");
                br.setTextSize(12);
                br.setTextColor(tcol(R.color.text_tertiary));
                row.addView(br);
            }

            TextView tv = new TextView(this);
            tv.setText(title);
            tv.setTextSize(depth > 0 ? 13 : 14);
            tv.setTextColor(isDone ? tcol(R.color.text_tertiary)
                    : (depth > 0 ? tcol(R.color.text_secondary) : tcol(R.color.text_primary)));
            if (isDone) {
                tv.setPaintFlags(tv.getPaintFlags() | android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
            }
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            tv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(tv);

            if (subTotal > 0) {
                TextView badge = new TextView(this);
                badge.setText((subDone > 0 ? subDone + "/" : "") + subTotal + " 子");
                badge.setTextSize(10);
                badge.setTextColor(Ui.accent(this));
                badge.setPadding(dp(4), 0, dp(4), 0);
                row.addView(badge);
            }

            TextView subAdd = new TextView(this);
            subAdd.setText("＋子");
            subAdd.setTextSize(12);
            subAdd.setTextColor(Ui.accent(this));
            subAdd.setPadding(dp(6), dp(4), dp(6), dp(4));
            subAdd.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    hideListPanel();
                    showPanelWithParent(id, title);
                }
            });
            row.addView(subAdd);

            if (pri > 0 || (due != null && !due.isEmpty())) {
                TextView meta = new TextView(this);
                StringBuilder sb = new StringBuilder();
                if (due != null && !due.isEmpty()) {
                    sb.append(due);
                }
                if (pri > 0) {
                    if (sb.length() > 0) {
                        sb.append(' ');
                    }
                    sb.append('!').append(pri);
                }
                meta.setText(sb.toString());
                meta.setTextSize(11);
                meta.setTextColor(tcol(R.color.text_tertiary));
                meta.setPadding(dp(8), 0, 0, 0);
                row.addView(meta);
            }
            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    openTaskDetail(id);
                }
            });
            listRows.addView(row);
            View div = new View(this);
            div.setBackgroundColor(tcol(R.color.divider));
            listRows.addView(div, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
        }
        listSub.setText("未完成 " + (n - doneCount) + " 条"
                + (doneCount > 0 ? " · 已完成 " + doneCount : "")
                + " · ↳ 子任务 · 点一行看详情 · ○ 完成");
    }

    private void openTaskDetail(long taskId) {
        try {
            hideListPanel();
            Intent i = new Intent(FloatService.this, MainActivity.class);
            i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            i.putExtra("openTask", taskId);
            startActivity(i);
        } catch (Exception ignored) {
        }
    }

    private void markDone(final long id, final View rowView) {
        Api.setTaskDone(prefs.server(), prefs.token(), id, new Api.Cb<Void>() {
            public void ok(Void v) {
                if (listRows != null) {
                    try {
                        listRows.removeView(rowView);
                    } catch (Exception ignored) {
                    }
                    listSub.setText("未完成 " + listRows.getChildCount() + " 条 · 点一行看详情 · ○ 完成 · ＋子 子任务");
                }
                Toast.makeText(FloatService.this, "已完成 ✓", Toast.LENGTH_SHORT).show();
            }

            public void fail(String err) {
                Toast.makeText(FloatService.this, "标记失败：" + err, Toast.LENGTH_LONG).show();
            }
        });
    }
}
