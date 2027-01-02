package io.github.yzzs.vikunjafloat;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.TimePickerDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Insets;
import android.hardware.biometrics.BiometricPrompt;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.text.method.PasswordTransformationMethod;
import android.app.KeyguardManager;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.DatePicker;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.TimePicker;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/** Main screen: task list, task detail/edit, appearance, connection & bubble settings. */
public class MainActivity extends Activity {

    private static final String[] PRI_LABELS = FloatService.PRI_LABELS;
    private static final String[] REM_LABELS = FloatService.REM_LABELS;
    private static final int[] REM_OFFSETS = FloatService.REM_OFFSETS;
    private static final String[] REP_LABELS = FloatService.REP_LABELS;
    private static final long[] REP_SECONDS = FloatService.REP_SECONDS;
    private static final int[] REP_MODES = FloatService.REP_MODES;

    private Prefs prefs;
    private Context th;

    private EditText etServer;
    private EditText etToken;
    private EditText etProjectId;
    private Spinner spProjects;
    private TextView tvStatus;
    private TextView connStatus;
    private TextView connTest;
    private View lockOverlay;

    private LinearLayout taskRows;
    private TextView taskSub;
    private TextView listTitle;
    private LinearLayout permBox;
    private boolean notifPromptFromButton;
    private FrameLayout rootFrame;
    private View drawerScrim;
    private LinearLayout drawerPanel;
    private TextView permBanner;
    private boolean inSettings;
    private static boolean sRecreateToSettings;

    private final List<Long> ids = new ArrayList<>();
    private final List<String> titles = new ArrayList<>();

    // detail page state
    private long dId = -1;
    private JSONObject dTask;
    private String dTitleText = "";
    private EditText dTitle;
    private int dPri;
    private TextView dPriChip;
    private Calendar dDue;
    private TextView dDueLabel;
    private int dRemIdx;
    private TextView dRemChip;
    private int dRepIdx;
    private TextView dRepChip;
    private LinearLayout dSubBox;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new Prefs(this);

        // Optional adb bootstrap:
        //   am start -n io.github.yzzs.vikunjafloat/.MainActivity --es token <tk_...> --ei project 1
        Intent it = getIntent();
        if (it != null) {
            String t = it.getStringExtra("token");
            String s = it.getStringExtra("server");
            long p = it.getLongExtra("project", -1);
            if (p <= 0) {
                p = it.getIntExtra("project", -1);
            }
            String pn = it.getStringExtra("projectTitle");
            if (t != null && !t.isEmpty()) {
                prefs.save(
                        s != null && !s.isEmpty() ? s : prefs.server(),
                        t,
                        p > 0 ? p : prefs.projectId(),
                        pn != null && !pn.isEmpty() ? pn : prefs.projectTitle());
            }
            if (it.getBooleanExtra("bubble", false)) {
                prefs.setBubbleWanted(true);
            }
        }

        Watcher.ensureChannels(this);
        Watcher.schedule(this);

        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 7);
        }

        showMain();
        if (sRecreateToSettings) {
            sRecreateToSettings = false;
            showSettings();
        }
        handleOpenTaskIntent();
        if (prefs.appLock()) {
            showLockOverlay();
        }
        int miss = missingCount();
        if (miss > 0) {
            Toast.makeText(this, "还有 " + miss + " 项必要权限未开启，见菜单「设置」里的权限检查", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        android.util.Log.i("VKFloat", "onNewIntent " + (intent == null ? "null" : intent.toString()));
        setIntent(intent);
        handleOpenTaskIntent();
    }

    /** Opened from the floating list: jump straight to a task's detail page. */
    private void handleOpenTaskIntent() {
        Intent it = getIntent();
        if (it == null) {
            return;
        }
        android.util.Log.i("VKFloat", "handleOpenTaskIntent extras=" + it.getExtras());
        long tid = it.getLongExtra("openTask", -1);
        if (tid <= 0) {
            tid = it.getIntExtra("openTask", -1);
        }
        android.util.Log.i("VKFloat", "handleOpenTaskIntent tid=" + tid);
        if (tid <= 0) {
            return;
        }
        it.removeExtra("openTask");
        openTaskById(tid);
    }

    private void openTaskById(final long id) {
        if (prefs.server().isEmpty() || prefs.token().isEmpty()) {
            return;
        }
        Api.getTask(prefs.server(), prefs.token(), id, new Api.Cb<JSONObject>() {
            @Override
            public void ok(JSONObject t) {
                android.util.Log.i("VKFloat", "getTask ok " + t.optString("title"));
                openDetail(t);
            }

            @Override
            public void fail(String err) {
                android.util.Log.i("VKFloat", "getTask fail " + err);
                toast("加载任务失败：" + err);
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateStatus();
        if (permBox != null) {
            refreshPermCard();
        }
        if (permBanner != null) {
            refreshMainBanner();
        }
        // auto-start after the user comes back from the overlay-permission screen
        if (prefs.bubbleWanted() && Settings.canDrawOverlays(this) && !FloatService.running) {
            startBubbleNow();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (permBox != null) {
            refreshPermCard();
        }
        if (permBanner != null) {
            refreshMainBanner();
        }
        if (requestCode == 7 && notifPromptFromButton) {
            notifPromptFromButton = false;
            boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            if (!granted && !notifEnabled()) {
                // 系统不再弹窗（用户拒绝过）→ 直接带去应用的通知设置页
                openNotifSettings();
            }
        }
    }

    private boolean fingerprintReady() {
        try {
            boolean hw = getPackageManager().hasSystemFeature(PackageManager.FEATURE_FINGERPRINT);
            KeyguardManager km = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
            return hw && km != null && km.isDeviceSecure();
        } catch (Exception e) {
            return false;
        }
    }

    private void showLockOverlay() {
        if (rootFrame == null || lockOverlay != null) {
            return;
        }
        FrameLayout cover = new FrameLayout(this);
        cover.setBackgroundColor(col(R.color.app_bg));
        cover.setClickable(true);
        cover.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                requestUnlock();
            }
        });
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(28), 0, dp(28), 0);
        TextView ic = text("🔒", 40, accentText(), true);
        ic.setGravity(Gravity.CENTER);
        box.addView(ic);
        TextView t1 = text("已锁定", 20, col(R.color.text_primary), true);
        t1.setGravity(Gravity.CENTER);
        t1.setPadding(0, dp(8), 0, dp(4));
        box.addView(t1);
        TextView t2 = text("验证指纹后查看待办", 12, col(R.color.text_tertiary), false);
        t2.setGravity(Gravity.CENTER);
        box.addView(t2);
        TextView btn = pill("指纹解锁", true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(18);
        box.addView(btn, lp);
        btn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                requestUnlock();
            }
        });
        cover.addView(box, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT,
                Gravity.CENTER_VERTICAL));
        rootFrame.addView(cover, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        lockOverlay = cover;
        cover.post(new Runnable() {
            public void run() {
                requestUnlock();
            }
        });
    }

    private void removeLockOverlay() {
        if (lockOverlay != null && rootFrame != null) {
            rootFrame.removeView(lockOverlay);
        }
        lockOverlay = null;
    }

    private void requestUnlock() {
        if (lockOverlay == null) {
            return;
        }
        if (Build.VERSION.SDK_INT < 28) {
            removeLockOverlay();
            return;
        }
        BiometricPrompt prompt = new BiometricPrompt.Builder(this)
                .setTitle("解锁 Vikunja 速记")
                .setSubtitle("请验证指纹")
                .setNegativeButton("退出", getMainExecutor(), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        finishAndRemoveTask();
                    }
                })
                .build();
        try {
        prompt.authenticate(new CancellationSignal(), getMainExecutor(),
                new BiometricPrompt.AuthenticationCallback() {
                    @Override
                    public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                        removeLockOverlay();
                    }

                    @Override
                    public void onAuthenticationError(int errorCode, CharSequence errString) {
                        if (errorCode == 11 || errorCode == 12 || errorCode == 1) {
                            // 未录入指纹 / 无硬件 / 暂不可用 → 放行，避免被锁在门外
                            removeLockOverlay();
                            toast("指纹不可用，已跳过应用锁");
                        } else {
                            toast("解锁失败：" + errString);
                        }
                    }

                    @Override
                    public void onAuthenticationFailed() {
                        toast("指纹不匹配，请重试");
                    }
                });
        } catch (Exception e) {
            toast("无法启动指纹验证：" + e.getMessage());
            removeLockOverlay();
        }
    }

    @Override
    public void onBackPressed() {
        if (dId > 0) {
            showMain();
            return;
        }
        if (inSettings) {
            showMain();
            return;
        }
        super.onBackPressed();
    }

    private static final String REPO_URL = "https://github.com/YZz-S/vikunja-float-capture";

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "";
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private int col(int id) {
        return th.getColor(id);
    }

    private int accent() {
        return Ui.accent(this);
    }

    private int accentSoft() {
        return Ui.accentSoft(th);
    }

    private int accentText() {
        return Ui.accentText(th);
    }

    private GradientDrawable rounded(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setCornerRadius(radiusDp * getResources().getDisplayMetrics().density);
        g.setColor(color);
        return g;
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) {
            t.setTypeface(null, Typeface.BOLD);
        }
        t.setPadding(0, dp(4), 0, dp(4));
        return t;
    }

    private TextView label(String s) {
        TextView t = text(s, 12, col(R.color.text_secondary), false);
        t.setPadding(0, dp(12), 0, dp(4));
        return t;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setCornerRadius(dp(18));
        bg.setColor(col(R.color.surface));
        bg.setStroke(dp(1), col(R.color.divider));
        c.setBackground(bg);
        c.setPadding(dp(16), dp(14), dp(16), dp(16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(14);
        c.setLayoutParams(lp);
        return c;
    }

    private EditText input(String value, int inputType, boolean password) {
        EditText e = new EditText(this);
        e.setBackground(rounded(col(R.color.input_bg), 12));
        e.setText(value);
        e.setInputType(inputType);
        e.setSingleLine(true);
        e.setTextSize(15);
        e.setTextColor(col(R.color.text_primary));
        e.setHintTextColor(col(R.color.text_tertiary));
        e.setPadding(dp(12), dp(10), dp(12), dp(10));
        if (password) {
            e.setTransformationMethod(new PasswordTransformationMethod());
        }
        return e;
    }

    private TextView pill(String text, boolean primary) {
        TextView b = new TextView(this);
        b.setText(text);
        b.setTextSize(14);
        b.setTypeface(null, Typeface.BOLD);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(14), dp(11), dp(14), dp(11));
        if (primary) {
            b.setBackground(rounded(accent(), 22));
            b.setTextColor(Ui.accentOn());
        } else {
            b.setBackground(rounded(accentSoft(), 14));
            b.setTextColor(accentText());
        }
        return b;
    }

    private TextView chip(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(13);
        t.setTextColor(accentText());
        t.setBackground(rounded(accentSoft(), 14));
        t.setPadding(dp(12), dp(8), dp(12), dp(8));
        return t;
    }

    private View.OnApplyWindowInsetsListener insetsListener() {
        return new View.OnApplyWindowInsetsListener() {
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int top;
                int bottom;
                if (Build.VERSION.SDK_INT >= 30) {
                    Insets b = insets.getInsets(WindowInsets.Type.systemBars());
                    top = b.top;
                    bottom = b.bottom;
                } else {
                    top = insets.getSystemWindowInsetTop();
                    bottom = insets.getSystemWindowInsetBottom();
                }
                v.setPadding(0, top, 0, bottom);
                return insets;
            }
        };
    }

    private void applySystemBars() {
        boolean dark = Ui.isNight(this);
        int bg = col(R.color.app_bg);
        getWindow().setStatusBarColor(bg);
        getWindow().setNavigationBarColor(bg);
        View decor = getWindow().getDecorView();
        int flags = decor.getSystemUiVisibility();
        if (Build.VERSION.SDK_INT >= 23) {
            if (dark) {
                flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            } else {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            }
        }
        if (Build.VERSION.SDK_INT >= 26) {
            if (dark) {
                flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            } else {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
        }
        decor.setSystemUiVisibility(flags);
    }

    // ---------------------------------------------------------------- permission check

    private static final int WARN_COLOR = 0xFFFF8A00;
    private static final int OK_COLOR = 0xFF2E9E5B;

    private boolean notifEnabled() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null || !nm.areNotificationsEnabled()) {
            return false;
        }
        NotificationChannel ch = nm.getNotificationChannel(Watcher.CH_REMIND_ID);
        return ch == null || ch.getImportance() != NotificationManager.IMPORTANCE_NONE;
    }

    private boolean batteryOk() {
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        return pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
    }

    private boolean isXiaomi() {
        String m = Build.MANUFACTURER == null ? "" : Build.MANUFACTURER.toLowerCase(Locale.US);
        return m.contains("xiaomi") || m.contains("redmi") || m.contains("poco");
    }

    private void openNotifSettings() {
        try {
            Intent i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
            i.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
            startActivity(i);
        } catch (Exception e) {
            openAppDetails();
        }
    }

    private void openAppDetails() {
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName())));
        } catch (Exception e) {
            toast("无法打开应用信息：" + e.getMessage());
        }
    }

    private int missingCount() {
        int n = (Settings.canDrawOverlays(this) ? 0 : 1)
                + (notifEnabled() ? 0 : 1)
                + (batteryOk() ? 0 : 1);
        if (XiaomiFocus.supportedPlatform(this) && XiaomiFocus.promotionPageAvailable(this)
                && !XiaomiFocus.islandAvailable(this)) {
            n++;
        }
        return n;
    }

    private void refreshPermCard() {
        if (permBox == null) {
            return;
        }
        permBox.removeAllViews();
        boolean overlay = Settings.canDrawOverlays(this);
        boolean notif = notifEnabled();
        boolean batt = batteryOk();
        boolean xiaomi = isXiaomi();

        int missing = (overlay ? 0 : 1) + (notif ? 0 : 1) + (batt ? 0 : 1);
        TextView head = text(missing > 0
                        ? "还缺 " + missing + " 项权限，点「开启」去设置，回来会自动刷新"
                        : "必要权限都已开启 ✓",
                13, missing > 0 ? WARN_COLOR : OK_COLOR, missing > 0);
        head.setPadding(0, dp(6), 0, dp(4));
        permBox.addView(head);

        permRow("悬浮窗（显示在其他应用上层）", Boolean.valueOf(overlay), "开启", new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:" + getPackageName())));
                } catch (Exception e) {
                    toast("无法打开悬浮窗设置：" + e.getMessage());
                }
            }
        });
        permRow("通知（到点提醒 / 每日汇总）", Boolean.valueOf(notif), "开启", new View.OnClickListener() {
            public void onClick(View v) {
                if (Build.VERSION.SDK_INT >= 33
                        && checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                        != PackageManager.PERMISSION_GRANTED) {
                    notifPromptFromButton = true;
                    requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 7);
                } else {
                    openNotifSettings();
                }
            }
        });
        if (XiaomiFocus.supportedPlatform(this)) {
            boolean islandOk = XiaomiFocus.islandAvailable(this);
            permRow("超级岛 / 实时活动（到点提醒）", Boolean.valueOf(islandOk), "开启", new View.OnClickListener() {
                public void onClick(View v) {
                    boolean opened = false;
                    if (XiaomiFocus.promotionPageAvailable(MainActivity.this)) {
                        try {
                            Intent i = new Intent(XiaomiFocus.ACTION_PROMOTION_SETTINGS);
                            i.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
                            startActivity(i);
                            opened = true;
                        } catch (Exception ignored) {
                        }
                    }
                    if (!opened) {
                        openNotifSettings();
                    }
                }
            });
        }
        permRow("电池优化 / 省电策略（无限制）", Boolean.valueOf(batt), "开启", new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.parse("package:" + getPackageName())));
                } catch (Exception e) {
                    try {
                        startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                    } catch (Exception e2) {
                        toast("无法打开电池优化设置：" + e2.getMessage());
                    }
                }
            }
        });
        if (xiaomi) {
            permRow("自启动（HyperOS 需手动确认）", null, "去确认", new View.OnClickListener() {
                public void onClick(View v) {
                    openAppDetails();
                }
            });
        }

        if (missing > 0 && tvStatus != null) {
            // 启动时在状态行里也点一句，防止用户没注意到上面的卡片
            tvStatus.setText("还有 " + missing + " 项权限未开启，见顶部「权限检查」");
        }
    }
    // (updateStatus 会在 showMain 之后覆盖状态行，缺权限的提醒以顶部卡片 + 启动 Toast 为准)

    private void permRow(String label, Boolean ok, String actionText, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(7), 0, dp(1));

        boolean okVal = ok != null && ok.booleanValue();
        String mark = ok == null ? "•" : (okVal ? "✓" : "✗");
        int markColor = ok == null ? col(R.color.text_tertiary) : (okVal ? OK_COLOR : WARN_COLOR);
        TextView mk = text(mark, 14, markColor, true);
        mk.setPadding(0, 0, dp(8), 0);
        row.addView(mk);

        TextView lb = text(label, 13, col(R.color.text_primary), false);
        lb.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(lb);

        if (ok == null || !okVal) {
            TextView btn = pill(actionText, ok != null && !okVal);
            btn.setTextSize(12);
            btn.setPadding(dp(12), dp(5), dp(12), dp(5));
            btn.setOnClickListener(click);
            row.addView(btn);
        } else {
            TextView st = text("已开启", 11, col(R.color.text_tertiary), false);
            row.addView(st);
        }
        permBox.addView(row);
    }

    // ---------------------------------------------------------------- settings page

    private void showSettings() {
        th = Ui.themed(this);
        dId = -1;
        dTask = null;
        inSettings = true;
        permBanner = null;
        rootFrame = null;
        drawerPanel = null;
        drawerScrim = null;
        applySystemBars();

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(col(R.color.app_bg));
        sv.setFillViewport(true);
        sv.setOnApplyWindowInsetsListener(insetsListener());
        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        ll.setPadding(pad, dp(12), pad, dp(30));
        sv.addView(ll);

        TextView back = text("← 返回待办", 14, accent(), true);
        back.setPadding(0, dp(6), 0, dp(10));
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showMain();
            }
        });
        ll.addView(back);
        ll.addView(text("设置", 24, col(R.color.text_primary), true));
        ll.addView(text("权限 · 外观 · 连接 · 项目 · 悬浮球 · 后台巡检", 13, col(R.color.text_secondary), false));

        // ---- Card: 权限检查 ----
        LinearLayout cPerm = card();
        LinearLayout ph = new LinearLayout(this);
        ph.setOrientation(LinearLayout.HORIZONTAL);
        ph.setGravity(Gravity.CENTER_VERTICAL);
        TextView pTitle = text("权限检查", 15, col(R.color.text_primary), true);
        pTitle.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        ph.addView(pTitle);
        TextView recheck = pill("重新检查", false);
        recheck.setTextSize(12);
        recheck.setPadding(dp(12), dp(5), dp(12), dp(5));
        recheck.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                refreshPermCard();
                updateStatus();
                toast("已重新检查权限");
            }
        });
        ph.addView(recheck);
        cPerm.addView(ph);
        permBox = new LinearLayout(this);
        permBox.setOrientation(LinearLayout.VERTICAL);
        cPerm.addView(permBox);
        ll.addView(cPerm);
        refreshPermCard();

        // ---- Card: 外观 ----
        LinearLayout cTheme = card();
        cTheme.addView(label("深浅模式"));
        LinearLayout themeRow = new LinearLayout(this);
        themeRow.setOrientation(LinearLayout.HORIZONTAL);
        final String[] themeLabels = {"跟随系统", "浅色", "深色"};
        final int curTheme = prefs.themeMode();
        for (int i = 0; i < 3; i++) {
            TextView b = pill(themeLabels[i], i == curTheme);
            final int mode = i;
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    prefs.setThemeMode(mode);
                    sRecreateToSettings = true;
                    recreate();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) {
                lp.leftMargin = dp(6);
            }
            themeRow.addView(b, lp);
        }
        cTheme.addView(themeRow);

        cTheme.addView(label("主题色"));
        LinearLayout accentRow = new LinearLayout(this);
        accentRow.setOrientation(LinearLayout.HORIZONTAL);
        final int curAccent = prefs.accentIndex();
        for (int i = 0; i < Ui.ACCENTS.length; i++) {
            final int idx = i;
            TextView dot = new TextView(this);
            dot.setText(Ui.ACCENT_NAMES[i]);
            dot.setTextSize(12);
            dot.setGravity(Gravity.CENTER);
            dot.setTextColor(0xFFFFFFFF);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.RECTANGLE);
            g.setCornerRadius(dp(12));
            g.setColor(Ui.ACCENTS[i]);
            dot.setBackground(g);
            dot.setPadding(0, dp(9), 0, dp(9));
            dot.setAlpha(i == curAccent ? 1.0f : 0.45f);
            dot.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    prefs.setAccentIndex(idx);
                    sRecreateToSettings = true;
                    recreate();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) {
                lp.leftMargin = dp(6);
            }
            accentRow.addView(dot, lp);
        }
        cTheme.addView(accentRow);
        ll.addView(cTheme);

        // ---- Card: 连接 ----
        LinearLayout c1 = card();
        c1.addView(label("服务器地址"));
        etServer = input(prefs.server(), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI, false);
        etServer.setHint("https://your-vikunja.example");
        c1.addView(etServer);
        c1.addView(label("API Token"));
        etToken = input(prefs.token(), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, true);
        c1.addView(etToken);

        TextView load = pill("验证并加载项目", false);
        LinearLayout.LayoutParams lpW = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpW.topMargin = dp(12);
        c1.addView(load, lpW);
        load.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                save();
                loadProjects(false);
            }
        });
        connStatus = text("", 12, col(R.color.text_secondary), false);
        connStatus.setPadding(0, dp(8), 0, 0);
        c1.addView(connStatus);
        connTest = pill("测试连接", false);
        connTest.setVisibility(View.GONE);
        LinearLayout.LayoutParams lpConnTest = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpConnTest.topMargin = dp(10);
        c1.addView(connTest, lpConnTest);
        connTest.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                testConnection();
            }
        });
        ll.addView(c1);

        // ---- Card: 默认项目 ----
        LinearLayout c2 = card();
        c2.addView(label("默认项目"));
        LinearLayout spRow = new LinearLayout(this);
        spRow.setOrientation(LinearLayout.HORIZONTAL);
        spRow.setGravity(Gravity.CENTER_VERTICAL);
        spRow.setBackground(rounded(col(R.color.input_bg), 12));
        spRow.setPadding(dp(4), dp(2), dp(10), dp(8));
        spProjects = new Spinner(this);
        spProjects.setBackgroundColor(0x00000000);
        spRow.addView(spProjects, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView arrow = text("▾", 14, col(R.color.text_tertiary), false);
        arrow.setPadding(0, 0, dp(2), 0);
        spRow.addView(arrow);
        c2.addView(spRow);
        c2.addView(label("项目 ID（列表里缺项时手填）"));
        etProjectId = input(String.valueOf(prefs.projectId()), InputType.TYPE_CLASS_NUMBER, false);
        c2.addView(etProjectId);
        spProjects.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (position >= 0 && position < ids.size() && etProjectId != null) {
                    etProjectId.setText(String.valueOf(ids.get(position)));
                }
            }

            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        TextView saveBtn = pill("保存设置", true);
        LinearLayout.LayoutParams lpW2 = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpW2.topMargin = dp(12);
        c2.addView(saveBtn, lpW2);
        saveBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                save();
                toast("已保存");
                updateStatus();
            }
        });
        ll.addView(c2);

        // ---- Card: 悬浮球 ----
        LinearLayout c3 = card();
        c3.addView(label("悬浮球"));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        TextView on = pill("开启悬浮球", true);
        TextView off = pill("关闭悬浮球", false);
        LinearLayout.LayoutParams half1 = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        half1.rightMargin = dp(8);
        row.addView(on, half1);
        row.addView(off, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        on.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                enableBubble();
            }
        });
        off.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                disableBubble();
            }
        });
        c3.addView(row);
        tvStatus = text("", 12, col(R.color.text_secondary), false);
        tvStatus.setPadding(0, dp(10), 0, 0);
        c3.addView(tvStatus);
        c3.addView(text(
                "小米/HyperOS：还需在「应用信息 → 其他权限」中允许「显示在其他应用上层」，并建议打开「自启动」，否则系统会回收悬浮球服务。",
                11, col(R.color.text_tertiary), false));
        ll.addView(c3);

        // ---- Card: 后台提醒 ----
        LinearLayout c4 = card();
        c4.addView(label("后台巡检与每日汇总"));
        final boolean[] watcherOn = {prefs.watcher()};
        TextView watchBtn = pill("后台巡检：开", false);
        c4.addView(watchBtn, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        watchBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                watcherOn[0] = !watcherOn[0];
                prefs.setWatcher(watcherOn[0]);
                ((TextView) v).setText(watcherOn[0] ? "后台巡检：开" : "后台巡检：关");
            }
        });
        c4.addView(label("每日汇总时间（24 小时制 HH:mm）"));
        final EditText dailyIn = input(prefs.dailyTime(), InputType.TYPE_CLASS_TEXT, false);
        c4.addView(dailyIn);
        TextView dailySave = pill("保存汇总时间", false);
        LinearLayout.LayoutParams lpW3 = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpW3.topMargin = dp(10);
        c4.addView(dailySave, lpW3);
        dailySave.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String t = dailyIn.getText().toString().trim();
                if (t.length() == 5 && t.charAt(2) == ':' ) {
                    prefs.setDailyTime(t);
                    toast("每日汇总时间：" + t);
                } else {
                    toast("格式应为 HH:mm，例如 09:00");
                }
            }
        });
        c4.addView(label("通知测试"));
        TextView testNotif = pill("发送测试通知", true);
        LinearLayout.LayoutParams lpW4 = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpW4.topMargin = dp(8);
        c4.addView(testNotif, lpW4);
        testNotif.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Watcher.sendTestReminder(MainActivity.this);
                toast("已发送测试通知（" + (XiaomiFocus.islandAvailable(MainActivity.this) ? "超级岛可用" : "普通通知") + "）");
            }
        });
        c4.addView(text("后台每 15 分钟检查一次（全部项目的未完成任务）：到点提醒（优先用任务提醒，否则用到期时间；错过 60 分钟内的也会补发）+ 每天指定时间汇总今日到期 / 已过期。", 11, col(R.color.text_tertiary), false));
        ll.addView(c4);

        // ---- Card: 安全 ----
        LinearLayout c5 = card();
        c5.addView(label("安全与显示"));
        final boolean[] lockOn = {prefs.appLock()};
        TextView lockBtn = pill("启动指纹解锁：" + (lockOn[0] ? "开" : "关"), false);
        c5.addView(lockBtn, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        lockBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                lockOn[0] = !lockOn[0];
                if (lockOn[0] && !fingerprintReady()) {
                    toast("未检测到已录入的指纹，开启后启动会自动跳过");
                }
                prefs.setAppLock(lockOn[0]);
                ((TextView) v).setText("启动指纹解锁：" + (lockOn[0] ? "开" : "关"));
                toast(lockOn[0] ? "已开启：下次冷启动需指纹解锁" : "已关闭启动指纹解锁");
            }
        });
        c5.addView(text("开启后，冷启动 App 时需先验证系统指纹。", 11, col(R.color.text_tertiary), false));
        final boolean[] showDoneOn = {prefs.showDone()};
        TextView doneBtn = pill("显示已完成任务：" + (showDoneOn[0] ? "开" : "关"), false);
        LinearLayout.LayoutParams lpDone = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpDone.topMargin = dp(10);
        c5.addView(doneBtn, lpDone);
        doneBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showDoneOn[0] = !showDoneOn[0];
                prefs.setShowDone(showDoneOn[0]);
                ((TextView) v).setText("显示已完成任务：" + (showDoneOn[0] ? "开" : "关"));
                toast(showDoneOn[0] ? "列表将包含已完成任务（排在最后）" : "列表只显示未完成任务");
            }
        });
        ll.addView(c5);

        TextView ft = text("v" + versionName() + " · 改完点「← 返回待办」看列表", 11, col(R.color.text_tertiary), false);
        ft.setGravity(Gravity.CENTER);
        ft.setPadding(0, dp(18), 0, 0);
        ll.addView(ft);

        setContentView(sv);
        updateStatus();

        loadProjects(true);
    }

    private void showProjectChooser() {
        if (prefs.server().isEmpty() || prefs.token().isEmpty()) {
            toast("先在「设置」里填服务器地址和 API Token");
            return;
        }
        toast("加载项目列表…");
        Api.listProjects(prefs.server(), prefs.token(), new Api.Cb<JSONArray>() {
            @Override
            public void ok(JSONArray arr) {
                final List<Long> pids = new ArrayList<>();
                final List<String> ptitles = new ArrayList<>();
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) {
                        continue;
                    }
                    pids.add(o.optLong("id"));
                    ptitles.add(o.optString("title"));
                }
                final long cur = prefs.projectId();
                if (cur > 0 && !pids.contains(Long.valueOf(cur))) {
                    Api.getProject(prefs.server(), prefs.token(), cur, new Api.Cb<JSONObject>() {
                        @Override
                        public void ok(JSONObject o) {
                            pids.add(o.optLong("id", cur));
                            ptitles.add(o.optString("title", "ID " + cur));
                            showProjectDialog(pids, ptitles, cur);
                        }

                        @Override
                        public void fail(String err) {
                            showProjectDialog(pids, ptitles, cur);
                        }
                    });
                } else {
                    showProjectDialog(pids, ptitles, cur);
                }
            }

            @Override
            public void fail(String err) {
                toast("项目加载失败：" + err);
            }
        });
    }

    private void showProjectDialog(final List<Long> pids, final List<String> ptitles, long cur) {
        if (pids.isEmpty()) {
            toast("没有可用项目");
            return;
        }
        int sel = pids.indexOf(Long.valueOf(cur));
        String[] names = ptitles.toArray(new String[0]);
        AlertDialog.Builder b = new AlertDialog.Builder(dialogCtx());
        b.setTitle("切换项目");
        b.setSingleChoiceItems(names, sel, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface dialog, int which) {
                String pt = ptitles.get(which);
                prefs.save(prefs.server(), prefs.token(), pids.get(which), pt);
                dialog.dismiss();
                if (listTitle != null) {
                    listTitle.setText("待办 · " + pt + " ▾");
                }
                toast("已切到：" + pt);
                loadTasks();
            }
        });
        b.setNegativeButton("取消", null);
        b.show();
    }

    // ---------------------------------------------------------------- main page (待办)

    private void showMain() {
        th = Ui.themed(this);
        dId = -1;
        dTask = null;
        inSettings = false;
        permBox = null;
        drawerPanel = null;
        drawerScrim = null;
        applySystemBars();

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(col(R.color.app_bg));
        rootFrame = root;

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(col(R.color.app_bg));
        sv.setFillViewport(true);
        sv.setOnApplyWindowInsetsListener(insetsListener());
        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        ll.setPadding(pad, dp(10), pad, dp(30));
        sv.addView(ll);
        root.addView(sv, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // header: ☰ + title
        LinearLayout headRow = new LinearLayout(this);
        headRow.setOrientation(LinearLayout.HORIZONTAL);
        headRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView ham = text("☰", 24, col(R.color.text_primary), false);
        ham.setPadding(0, dp(2), dp(16), dp(2));
        ham.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                openDrawer();
            }
        });
        headRow.addView(ham);
        TextView title = text("Vikunja 速记", 24, col(R.color.text_primary), true);
        title.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        headRow.addView(title);
        ll.addView(headRow);
        ll.addView(text("点悬浮球速记 · 列表里看详情 / 改提醒 / 标完成", 13, col(R.color.text_secondary), false));

        // 权限缺失横幅（完整检查在设置页）
        permBanner = text("", 12, WARN_COLOR, false);
        permBanner.setPadding(dp(10), dp(9), dp(10), dp(9));
        permBanner.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showSettings();
            }
        });
        ll.addView(permBanner);
        refreshMainBanner();

        // ---- Card: 待办列表 ----
        LinearLayout cList = card();
        LinearLayout lh = new LinearLayout(this);
        lh.setOrientation(LinearLayout.HORIZONTAL);
        lh.setGravity(Gravity.CENTER_VERTICAL);
        listTitle = text("待办 · " + prefs.projectTitle() + " ▾", 14, accentText(), true);
        listTitle.setBackground(rounded(accentSoft(), 16));
        listTitle.setPadding(dp(12), dp(7), dp(12), dp(7));
        listTitle.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        listTitle.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showProjectChooser();
            }
        });
        lh.addView(listTitle);
        lh.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        TextView refresh = text("⟳", 20, accent(), false);
        refresh.setPadding(dp(10), 0, dp(4), 0);
        refresh.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                loadTasks();
            }
        });
        lh.addView(refresh);
        cList.addView(lh);
        taskSub = text("", 12, col(R.color.text_secondary), false);
        taskSub.setPadding(0, dp(2), 0, dp(2));
        cList.addView(taskSub);
        taskRows = new LinearLayout(this);
        taskRows.setOrientation(LinearLayout.VERTICAL);
        cList.addView(taskRows);
        ll.addView(cList);

        TextView ft = text("v" + versionName() + " · 点 ☰ 进入设置 / 关于本仓库", 11, col(R.color.text_tertiary), false);
        ft.setGravity(Gravity.CENTER);
        ft.setPadding(0, dp(18), 0, 0);
        ll.addView(ft);

        setContentView(root);

        if (prefs.server().isEmpty() || prefs.token().length() <= 8) {
            taskSub.setText("还没有配置服务器/Token：点 ☰ → 设置 里填");
        } else {
            loadTasks();
        }
    }

    private void refreshMainBanner() {
        if (permBanner == null) {
            return;
        }
        int miss = missingCount();
        if (miss > 0) {
            permBanner.setVisibility(View.VISIBLE);
            permBanner.setBackground(rounded(0x22FF8A00, 10));
            permBanner.setPadding(dp(10), dp(9), dp(10), dp(9));
            permBanner.setText("⚠ 还缺 " + miss + " 项权限，点这里去「设置」检查并开启 →");
        } else {
            permBanner.setVisibility(View.GONE);
        }
    }

    // ---------------------------------------------------------------- drawer menu

    private void openDrawer() {
        if (rootFrame == null || drawerPanel != null) {
            return;
        }
        final int w = dp(288);
        View scrim = new View(this);
        scrim.setBackgroundColor(0x99000000);
        scrim.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                closeDrawer();
            }
        });
        drawerScrim = scrim;
        rootFrame.addView(scrim, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setColor(col(R.color.surface));
        panel.setBackground(bg);
        panel.setClickable(true);
        panel.setPadding(dp(14), dp(46), dp(14), dp(16));
        panel.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int top;
                if (Build.VERSION.SDK_INT >= 30) {
                    top = insets.getInsets(WindowInsets.Type.systemBars()).top;
                } else {
                    top = insets.getSystemWindowInsetTop();
                }
                v.setPadding(dp(14), Math.max(dp(46), top + dp(12)), dp(14), dp(16));
                return insets;
            }
        });
        drawerPanel = panel;

        // ---- header ----
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setPadding(dp(8), dp(2), dp(8), dp(14));
        head.addView(text("Vikunja 速记", 21, col(R.color.text_primary), true));
        head.addView(text("悬浮球速记 · v" + versionName(), 12, col(R.color.text_tertiary), false));
        panel.addView(head);
        View hd = new View(this);
        hd.setBackgroundColor(col(R.color.divider));
        panel.addView(hd, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)));

        // ---- 导航 ----
        panel.addView(sectionLabel("导航"));
        menuItem("☑", "待办列表", "当前 · " + prefs.projectTitle(), true, new View.OnClickListener() {
            public void onClick(View v) {
                closeDrawer();
            }
        });
        final int miss = missingCount();
        menuItem("⚙", "设置", miss > 0 ? "缺 " + miss + " 项权限" : "权限 · 外观 · 连接 · 项目 · 更多", false,
                new View.OnClickListener() {
                    public void onClick(View v) {
                        closeDrawer();
                        showSettings();
                    }
                });

        // ---- 关于 ----
        panel.addView(sectionLabel("关于"));
        menuItem("★", "关于本仓库", "GitHub · YZz-S / vikunja-float-capture", false, new View.OnClickListener() {
            public void onClick(View v) {
                closeDrawer();
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(REPO_URL)));
                } catch (Exception e) {
                    toast("无法打开链接：" + e.getMessage());
                }
            }
        });

        panel.addView(new View(this), new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        TextView foot = text("© 2026 YZz-S · MIT License · 非官方伴生 App", 10, col(R.color.text_tertiary), false);
        foot.setPadding(dp(8), 0, dp(8), 0);
        panel.addView(foot);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, FrameLayout.LayoutParams.MATCH_PARENT);
        lp.gravity = Gravity.LEFT;
        rootFrame.addView(panel, lp);
        panel.setTranslationX(-w);
        panel.animate().translationX(0).setDuration(180).start();
    }

    private TextView sectionLabel(String s) {
        TextView t = text(s, 11, col(R.color.text_tertiary), true);
        t.setPadding(dp(8), dp(12), 0, dp(4));
        return t;
    }

    private void menuItem(String icon, String title, String sub, boolean selected, View.OnClickListener click) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.HORIZONTAL);
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(dp(10), dp(11), dp(10), dp(11));
        if (selected) {
            item.setBackground(rounded(accentSoft(), 14));
        }
        if (click != null) {
            item.setOnClickListener(click);
        }
        TextView ic = text(icon, 16, selected ? accent() : col(R.color.text_secondary), false);
        ic.setWidth(dp(30));
        item.addView(ic);
        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        mid.addView(text(title, 15, selected ? accentText() : col(R.color.text_primary), true));
        if (sub != null && !sub.isEmpty()) {
            mid.addView(text(sub, 11, col(R.color.text_tertiary), false));
        }
        item.addView(mid);
        if (click != null) {
            item.addView(text("›", 17, col(R.color.text_tertiary), false));
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(3);
        drawerPanel.addView(item, lp);
    }

    private void closeDrawer() {
        final LinearLayout panel = drawerPanel;
        final View scrim = drawerScrim;
        if (panel == null) {
            return;
        }
        drawerPanel = null;
        drawerScrim = null;
        panel.animate().translationX(-(panel.getWidth() > 0 ? panel.getWidth() : dp(280)))
                .setDuration(150)
                .withEndAction(new Runnable() {
                    public void run() {
                        if (rootFrame != null) {
                            rootFrame.removeView(panel);
                            if (scrim != null) {
                                rootFrame.removeView(scrim);
                            }
                        }
                    }
                }).start();
    }

    // ---------------------------------------------------------------- task list

    private void loadTasks() {
        if (taskSub == null) {
            return;
        }
        if (prefs.server().isEmpty()) {
            taskSub.setText("填好服务器地址和 API Token 后点 ⟳ 加载");
            return;
        }
        if (prefs.token().length() <= 8) {
            taskSub.setText("填好 API Token 后加载");
            return;
        }
        taskSub.setText("加载中…");
        Api.listTasks(prefs.server(), prefs.token(), prefs.projectId(), prefs.showDone(), new Api.Cb<JSONArray>() {
            @Override
            public void ok(JSONArray arr) {
                if (taskRows != null) {
                    renderTasks(arr);
                }
            }

            @Override
            public void fail(String err) {
                if (taskSub != null) {
                    taskSub.setText("加载失败：" + err);
                }
            }
        });
    }

    private void renderTasks(JSONArray arr) {
        taskRows.removeAllViews();
        int n = arr.length();
        List<Tree.Row> trs = Tree.order(arr);
        List<Tree.Row> ordered = new ArrayList<>();
        List<Tree.Row> doneRows = new ArrayList<>();
        for (int i = 0; i < trs.size(); i++) {
            Tree.Row r = trs.get(i);
            if (r.t.optBoolean("done", false)) {
                doneRows.add(r);
            } else {
                ordered.add(r);
            }
        }
        ordered.addAll(doneRows);
        int doneCount = doneRows.size();
        for (int i = 0; i < ordered.size(); i++) {
            Tree.Row tr = ordered.get(i);
            final JSONObject t = tr.t;
            final int depth = tr.depth;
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
            row.setPadding(dp(14 * depth), dp(10), 0, dp(10));

            TextView check = text(isDone ? "✓" : "○", 16,
                    isDone ? col(R.color.text_tertiary) : accent(), false);
            check.setPadding(0, 0, dp(10), 0);
            check.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    markDone(id, row);
                }
            });
            row.addView(check);

            if (depth > 0) {
                TextView br = text("↳", 13, col(R.color.text_tertiary), false);
                br.setPadding(0, 0, dp(4), 0);
                row.addView(br);
            }

            TextView tv = text(title, depth > 0 ? 14 : 15,
                    isDone ? col(R.color.text_tertiary)
                            : (depth > 0 ? col(R.color.text_secondary) : col(R.color.text_primary)), false);
            if (isDone) {
                tv.setPaintFlags(tv.getPaintFlags() | android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
            }
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            tv.setLayoutParams(new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(tv);

            if (subTotal > 0) {
                TextView badge = text((subDone > 0 ? subDone + "/" : "") + subTotal + " 子",
                        11, accentText(), false);
                badge.setBackground(rounded(accentSoft(), 8));
                badge.setPadding(dp(5), dp(1), dp(5), dp(1));
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                blp.leftMargin = dp(6);
                row.addView(badge, blp);
            }

            if (pri > 0 || !due.isEmpty()) {
                TextView meta = text((due.isEmpty() ? "" : due + " ") + (pri > 0 ? "!" + pri : ""),
                        11, col(R.color.text_tertiary), false);
                meta.setPadding(dp(8), 0, dp(2), 0);
                row.addView(meta);
            }
            TextView arrow = text("›", 18, col(R.color.text_tertiary), false);
            arrow.setPadding(dp(4), 0, 0, 0);
            row.addView(arrow);

            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    openDetail(t);
                }
            });
            taskRows.addView(row);
            View div = new View(this);
            div.setBackgroundColor(col(R.color.divider));
            taskRows.addView(div, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(1)));
        }
        taskSub.setText("未完成 " + (n - doneCount) + " 条"
                + (doneCount > 0 ? " · 已完成 " + doneCount + " 条" : "")
                + " · ↳ 为子任务 · 点一行看详情 · 点 ○ 标完成");
    }

    private void markDone(long id, final View row) {
        Api.setTaskDone(prefs.server(), prefs.token(), id, new Api.Cb<Void>() {
            @Override
            public void ok(Void v) {
                try {
                    taskRows.removeView(row);
                } catch (Exception ignored) {
                }
                toast("已完成 ✓");
            }

            @Override
            public void fail(String err) {
                toast("标记失败：" + err);
            }
        });
    }

    // ---------------------------------------------------------------- detail page

    private Calendar parseIsoCal(String s) {
        try {
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US);
            f.setTimeZone(TimeZone.getDefault());
            Calendar c = Calendar.getInstance();
            c.setTime(f.parse(s));
            return c;
        } catch (Exception e) {
            return null;
        }
    }

    private void openDetail(JSONObject t) {
        dTask = t;
        dId = t.optLong("id");
        dTitleText = t.optString("title");
        dPri = t.optInt("priority", 0);
        String dueAt = t.optString("due_at", "");
        dDue = dueAt.isEmpty() ? null : parseIsoCal(dueAt);
        dRemIdx = 0;
        if (t.optBoolean("has_rem", false)) {
            int off = t.optInt("rem_off", 0);
            dRemIdx = 1;
            for (int i = 1; i < REM_OFFSETS.length; i++) {
                if (REM_OFFSETS[i] == off) {
                    dRemIdx = i;
                    break;
                }
            }
        }
        dRepIdx = 0;
        long ra = t.optLong("repeat_after", 0);
        int rm = t.optInt("repeat_mode", 0);
        for (int i = 1; i < REP_SECONDS.length; i++) {
            if (REP_SECONDS[i] == ra && REP_MODES[i] == rm) {
                dRepIdx = i;
                break;
            }
        }
        showDetail();
    }

    private Context dialogCtx() {
        boolean dark = Ui.isNight(this);
        return new ContextThemeWrapper(this, dark
                ? android.R.style.Theme_DeviceDefault_Dialog_Alert
                : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert);
    }

    private String dueText() {
        if (dDue == null) {
            return "无到期时间";
        }
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);
        return f.format(dDue.getTime());
    }

    private void refreshDueLabel() {
        if (dDueLabel != null) {
            dDueLabel.setText(dueText());
        }
    }

    private void showDetail() {
        th = Ui.themed(this);
        applySystemBars();

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(col(R.color.app_bg));
        sv.setFillViewport(true);
        sv.setOnApplyWindowInsetsListener(insetsListener());
        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        ll.setPadding(pad, dp(12), pad, dp(30));
        sv.addView(ll);

        TextView back = text("← 返回列表", 14, accent(), true);
        back.setPadding(0, dp(6), 0, dp(10));
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showMain();
            }
        });
        ll.addView(back);
        ll.addView(text("任务详情", 24, col(R.color.text_primary), true));

        LinearLayout c = card();
        c.addView(label("标题"));
        dTitle = input(dTitleText, InputType.TYPE_CLASS_TEXT, false);
        c.addView(dTitle);

        c.addView(label("紧急程度 / 优先级"));
        dPriChip = chip("优先级 · " + PRI_LABELS[dPri]);
        dPriChip.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                dPri = (dPri + 1) % PRI_LABELS.length;
                dPriChip.setText("优先级 · " + PRI_LABELS[dPri]);
            }
        });
        c.addView(dPriChip);

        String lblStr = dTask != null ? dTask.optString("labels", "") : "";
        c.addView(label("标签"));
        c.addView(text(lblStr.isEmpty() ? "无标签" : lblStr, 14,
                lblStr.isEmpty() ? col(R.color.text_tertiary) : col(R.color.text_primary), false));

        int pdPct = dTask != null ? (int) Math.round(dTask.optDouble("percent_done", 0) * 100) : 0;
        c.addView(label("进度"));
        c.addView(text(pdPct + "%", 14, col(R.color.text_primary), false));

        c.addView(label("到期时间"));
        dDueLabel = text(dueText(), 14, col(R.color.text_primary), false);
        c.addView(dDueLabel);
        LinearLayout dueRow = new LinearLayout(this);
        dueRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView pickDate = pill("选日期", false);
        TextView pickTime = pill("选时间", false);
        TextView clearDue = pill("清除", false);
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp1.rightMargin = dp(6);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp2.rightMargin = dp(6);
        dueRow.addView(pickDate, lp1);
        dueRow.addView(pickTime, lp2);
        dueRow.addView(clearDue, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams lpRow = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpRow.topMargin = dp(4);
        c.addView(dueRow, lpRow);
        pickDate.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Calendar base = dDue != null ? dDue : Calendar.getInstance();
                DatePickerDialog dlg = new DatePickerDialog(dialogCtx(), new DatePickerDialog.OnDateSetListener() {
                    public void onDateSet(DatePicker view, int year, int month, int dayOfMonth) {
                        if (dDue == null) {
                            dDue = Calendar.getInstance();
                            dDue.set(Calendar.HOUR_OF_DAY, 9);
                            dDue.set(Calendar.MINUTE, 0);
                        }
                        dDue.set(Calendar.YEAR, year);
                        dDue.set(Calendar.MONTH, month);
                        dDue.set(Calendar.DAY_OF_MONTH, dayOfMonth);
                        dDue.set(Calendar.SECOND, 0);
                        dDue.set(Calendar.MILLISECOND, 0);
                        refreshDueLabel();
                    }
                }, base.get(Calendar.YEAR), base.get(Calendar.MONTH), base.get(Calendar.DAY_OF_MONTH));
                dlg.show();
            }
        });
        pickTime.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Calendar base = dDue != null ? dDue : Calendar.getInstance();
                TimePickerDialog dlg = new TimePickerDialog(dialogCtx(), new TimePickerDialog.OnTimeSetListener() {
                    public void onTimeSet(TimePicker view, int hourOfDay, int minute) {
                        if (dDue == null) {
                            dDue = Calendar.getInstance();
                        }
                        dDue.set(Calendar.HOUR_OF_DAY, hourOfDay);
                        dDue.set(Calendar.MINUTE, minute);
                        dDue.set(Calendar.SECOND, 0);
                        dDue.set(Calendar.MILLISECOND, 0);
                        refreshDueLabel();
                    }
                }, base.get(Calendar.HOUR_OF_DAY), base.get(Calendar.MINUTE), true);
                dlg.show();
            }
        });
        clearDue.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                dDue = null;
                refreshDueLabel();
            }
        });

        c.addView(label("提醒（相对到期时间）"));
        dRemChip = chip("提醒 · " + REM_LABELS[dRemIdx]);
        dRemChip.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                dRemIdx = (dRemIdx + 1) % REM_LABELS.length;
                dRemChip.setText("提醒 · " + REM_LABELS[dRemIdx]);
            }
        });
        c.addView(dRemChip);

        c.addView(label("重复"));
        dRepChip = chip("重复 · " + REP_LABELS[dRepIdx]);
        dRepChip.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                dRepIdx = (dRepIdx + 1) % REP_LABELS.length;
                dRepChip.setText("重复 · " + REP_LABELS[dRepIdx]);
            }
        });
        c.addView(dRepChip);

        c.addView(label("子任务"));
        final long upId = dTask != null ? dTask.optLong("parent_id", 0) : 0;
        final String upTitle = dTask != null ? dTask.optString("parent_title", "") : "";
        if (upId > 0 && upTitle != null && !upTitle.isEmpty()) {
            TextView up = text("↑ 父任务：" + upTitle, 12, accentText(), false);
            up.setPadding(0, 0, 0, dp(4));
            up.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    openTaskById(upId);
                }
            });
            c.addView(up);
        }
        dSubBox = new LinearLayout(this);
        dSubBox.setOrientation(LinearLayout.VERTICAL);
        c.addView(dSubBox);
        TextView addSub = pill("＋ 添加子任务", false);
        LinearLayout.LayoutParams lpAddSub = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpAddSub.topMargin = dp(6);
        c.addView(addSub, lpAddSub);
        addSub.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                promptAddSubtask();
            }
        });

        TextView save = pill("保存修改", true);
        LinearLayout.LayoutParams lpSave = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpSave.topMargin = dp(16);
        c.addView(save, lpSave);
        save.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                saveDetail();
            }
        });

        TextView done = pill("标记完成", false);
        LinearLayout.LayoutParams lpDone = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpDone.topMargin = dp(8);
        c.addView(done, lpDone);
        done.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Api.setTaskDone(prefs.server(), prefs.token(), dId, new Api.Cb<Void>() {
                    @Override
                    public void ok(Void x) {
                        toast("已完成 ✓");
                        showMain();
                    }

                    @Override
                    public void fail(String err) {
                        toast("标记失败：" + err);
                    }
                });
            }
        });
        ll.addView(c);

        setContentView(sv);
        loadSubtasks();
    }

    private void loadSubtasks() {
        if (dSubBox == null || dId <= 0) {
            return;
        }
        dSubBox.removeAllViews();
        dSubBox.addView(text("加载中…", 12, col(R.color.text_tertiary), false));
        Api.getSubtasks(prefs.server(), prefs.token(), dId, new Api.Cb<JSONArray>() {
            @Override
            public void ok(JSONArray arr) {
                if (dSubBox == null) {
                    return;
                }
                dSubBox.removeAllViews();
                if (arr.length() == 0) {
                    dSubBox.addView(text("还没有子任务", 12, col(R.color.text_tertiary), false));
                    return;
                }
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject s = arr.optJSONObject(i);
                    if (s == null) {
                        continue;
                    }
                    boolean done = s.optBoolean("done", false);
                    TextView row = text((done ? "✓ " : "○ ") + s.optString("title"), 14,
                            done ? col(R.color.text_tertiary) : col(R.color.text_primary), false);
                    row.setPadding(0, dp(6), 0, dp(6));
                    dSubBox.addView(row);
                }
            }

            @Override
            public void fail(String err) {
                if (dSubBox != null && dSubBox.getChildCount() <= 1) {
                    dSubBox.removeAllViews();
                    dSubBox.addView(text("子任务加载失败：" + err, 12, col(R.color.text_tertiary), false));
                }
            }
        });
    }

    private void promptAddSubtask() {
        final EditText et = new EditText(this);
        et.setHint("子任务标题");
        et.setTextSize(15);
        final long parentId = dId;
        final long projId = dTask != null && dTask.optLong("project_id", 0) > 0
                ? dTask.optLong("project_id", 0) : prefs.projectId();
        new AlertDialog.Builder(dialogCtx())
                .setTitle("添加子任务")
                .setView(et)
                .setPositiveButton("添加", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        final String t = et.getText().toString().trim();
                        if (t.isEmpty()) {
                            toast("标题不能为空");
                            return;
                        }
                        Api.createTask(prefs.server(), prefs.token(), projId, t, 0, null, null, 0, 0,
                                new Api.Cb<Long>() {
                                    @Override
                                    public void ok(Long newId) {
                                        Api.addSubtask(prefs.server(), prefs.token(), parentId, newId, new Api.Cb<Void>() {
                                            @Override
                                            public void ok(Void v) {
                                                toast("已添加子任务");
                                                loadSubtasks();
                                            }

                                            @Override
                                            public void fail(String err) {
                                                toast("关联子任务失败：" + err);
                                            }
                                        });
                                    }

                                    @Override
                                    public void fail(String err) {
                                        toast("创建子任务失败：" + err);
                                    }
                                });
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void saveDetail() {
        if (dTitle == null) {
            return;
        }
        String title = dTitle.getText().toString().trim();
        if (title.isEmpty()) {
            toast("标题不能为空");
            return;
        }
        if (dRemIdx > 0 && dDue == null) {
            toast("无到期时间，提醒已忽略");
        }
        try {
            JSONObject body = new JSONObject();
            body.put("title", title);
            body.put("priority", dPri);
            SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US);
            iso.setTimeZone(TimeZone.getDefault());
            body.put("due_date", dDue == null ? "0001-01-01T00:00:00Z" : iso.format(dDue.getTime()));
            body.put("repeat_after", REP_SECONDS[dRepIdx]);
            body.put("repeat_mode", REP_MODES[dRepIdx]);
            JSONArray rems = new JSONArray();
            if (dDue != null && dRemIdx > 0) {
                JSONObject r = new JSONObject();
                r.put("relative_to", "due_date");
                r.put("relative_period", REM_OFFSETS[dRemIdx]);
                rems.put(r);
            }
            body.put("reminders", rems);
            Api.updateTask(prefs.server(), prefs.token(), dId, body, new Api.Cb<Void>() {
                @Override
                public void ok(Void v) {
                    toast("已保存");
                    showMain();
                }

                @Override
                public void fail(String err) {
                    toast("保存失败：" + err);
                }
            });
        } catch (Exception e) {
            toast("保存失败：" + e.getMessage());
        }
    }

    // ---------------------------------------------------------------- settings

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private void save() {
        if (etServer == null || etToken == null) {
            return;
        }
        String server = etServer.getText().toString().trim();
        String token = etToken.getText().toString().trim();
        long pid = prefs.projectId();
        String ptitle = prefs.projectTitle();
        String pidStr = etProjectId == null ? "" : etProjectId.getText().toString().trim();
        if (!pidStr.isEmpty()) {
            try {
                pid = Long.parseLong(pidStr);
            } catch (Exception ignored) {
            }
        } else if (spProjects != null) {
            int pos = spProjects.getSelectedItemPosition();
            if (pos >= 0 && pos < ids.size()) {
                pid = ids.get(pos);
                ptitle = titles.get(pos);
            }
        }
        int idx = ids.indexOf(Long.valueOf(pid));
        if (idx >= 0) {
            ptitle = titles.get(idx);
        }
        prefs.save(server, token, pid, ptitle);
        if (listTitle != null) {
            listTitle.setText("待办 · " + ptitle + " ▾");
        }
    }

    private void bindProjects(long selectId, boolean silent) {
        if (spProjects == null) {
            return;
        }
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                th, R.layout.spinner_item, titles);
        adapter.setDropDownViewResource(R.layout.spinner_dropdown_item);
        spProjects.setAdapter(adapter);
        int sel = ids.indexOf(Long.valueOf(selectId));
        if (sel < 0) {
            sel = 0;
        }
        if (!ids.isEmpty()) {
            spProjects.setSelection(sel);
            if (etProjectId != null) {
                etProjectId.setText(String.valueOf(ids.get(sel)));
            }
        }
        String title = sel >= 0 && sel < titles.size() ? titles.get(sel) : String.valueOf(selectId);
        save(); // persist the resolved project title/id so the bubble panel shows the right name
        if (!silent) {
            setConn("✓ 连接成功 · 共 " + ids.size() + " 个项目（默认 " + title + "）", true);
        }
        if (connTest != null) {
            connTest.setVisibility(View.VISIBLE);
        }
    }

    /** 「测试连接」：重新拉一次项目列表，用 Toast 报结果。 */
    private void testConnection() {
        if (prefs.server().isEmpty() || prefs.token().isEmpty()) {
            toast("请先填服务器地址和 API Token");
            return;
        }
        Api.listProjects(prefs.server(), prefs.token(), new Api.Cb<JSONArray>() {
            @Override
            public void ok(JSONArray arr) {
                toast("✓ 连接成功 · 共 " + arr.length() + " 个项目");
            }

            @Override
            public void fail(String err) {
                String msg = err != null && err.startsWith("HTTP 401")
                        ? "Token 无效或已过期（401）" : err;
                toast("✗ 连接失败：" + msg);
            }
        });
    }

    private void loadProjects(final boolean silent) {
        if (prefs.server().isEmpty() || prefs.token().isEmpty()) {
            if (!silent) {
                setConn("请先填服务器地址和 API Token", false);
            }
            return;
        }
        if (!silent) {
            setConn("连接中…", null);
        }
        Api.listProjects(prefs.server(), prefs.token(), new Api.Cb<JSONArray>() {
            @Override
            public void ok(JSONArray arr) {
                ids.clear();
                titles.clear();
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) {
                        continue;
                    }
                    ids.add(o.optLong("id"));
                    titles.add(o.optString("title"));
                }
                final long cur = prefs.projectId();
                if (cur > 0 && !ids.contains(Long.valueOf(cur))) {
                    // The list endpoint doesn't return every project (e.g. Inbox) —
                    // fetch the configured default project by id so it can be selected/kept.
                    if (tvStatus != null) {
                        tvStatus.setText("项目列表里没有 ID " + cur + "，单独拉取…");
                    }
                    Api.getProject(prefs.server(), prefs.token(), cur, new Api.Cb<JSONObject>() {
                        @Override
                        public void ok(JSONObject o) {
                            ids.add(o.optLong("id", cur));
                            titles.add(o.optString("title", "ID " + cur));
                            bindProjects(cur, silent);
                        }

                        @Override
                        public void fail(String err) {
                            bindProjects(cur, silent);
                        }
                    });
                } else {
                    bindProjects(cur, silent);
                }
            }

            @Override
            public void fail(String err) {
                if (!silent) {
                    String msg = err != null && err.startsWith("HTTP 401")
                            ? "Token 无效或已过期（401）" : err;
                    setConn("✗ 连接失败：" + msg, false);
                }
            }
        });
    }

    private void setConn(String msg, Boolean ok) {
        if (connStatus == null) {
            return;
        }
        connStatus.setText(msg);
        connStatus.setTextColor(ok == null ? col(R.color.text_secondary) : (ok ? OK_COLOR : WARN_COLOR));
    }

    private void enableBubble() {
        save();
        if (prefs.token().isEmpty()) {
            toast("请先填 API Token");
            return;
        }
        if (!Settings.canDrawOverlays(this)) {
            prefs.setBubbleWanted(true);
            toast("请打开「显示在其他应用上层」，返回后会自动开启");
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception e) {
                toast("无法打开权限页：" + e.getMessage());
            }
            return;
        }
        if (!notifEnabled()) {
            Toast.makeText(this, "提醒：通知权限未开，到点提醒 / 每日汇总不会显示", Toast.LENGTH_LONG).show();
        }
        startBubbleNow();
    }

    private void startBubbleNow() {
        prefs.setBubbleWanted(true);
        Intent i = new Intent(this, FloatService.class);
        if (Build.VERSION.SDK_INT >= 26) {
            startForegroundService(i);
        } else {
            startService(i);
        }
        toast("悬浮球已开启");
        updateStatus();
    }

    private void disableBubble() {
        stopService(new Intent(this, FloatService.class));
        prefs.setBubbleWanted(false);
        toast("已关闭悬浮球");
        updateStatus();
    }

    private void updateStatus() {
        String overlay = Settings.canDrawOverlays(this) ? "✔ 已授权" : "✘ 未授权";
        String run = FloatService.running ? "运行中" : "未运行";
        if (tvStatus != null) {
            tvStatus.setText("悬浮窗权限：" + overlay + " · 悬浮球：" + run);
        }
    }
}
