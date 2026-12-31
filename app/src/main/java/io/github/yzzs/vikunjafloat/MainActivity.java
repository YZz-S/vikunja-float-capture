package io.github.yzzs.vikunjafloat;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.text.method.PasswordTransformationMethod;
import android.view.Gravity;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Settings screen: server + API token + default project + bubble on/off. */
public class MainActivity extends Activity {

    private Prefs prefs;
    private EditText etServer;
    private EditText etToken;
    private EditText etProjectId;
    private Spinner spProjects;
    private TextView tvStatus;

    private final List<Long> ids = new ArrayList<>();
    private final List<String> titles = new ArrayList<>();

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
        }

        buildUi();
        updateStatus();

        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 7);
        }

        if (prefs.token().length() > 8) {
            loadProjects();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateStatus();
        // auto-start after the user comes back from the overlay-permission screen
        if (prefs.bubbleWanted() && Settings.canDrawOverlays(this) && !FloatService.running) {
            startBubbleNow();
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private int col(int id) {
        return getColor(id);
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
        c.setBackgroundResource(R.drawable.panel_bg);
        c.setPadding(dp(16), dp(14), dp(16), dp(16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(14);
        c.setLayoutParams(lp);
        return c;
    }

    private EditText input(String value, int inputType, boolean password) {
        EditText e = new EditText(this);
        e.setBackgroundResource(R.drawable.input_bg);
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
            b.setBackgroundResource(R.drawable.btn_primary);
            b.setTextColor(col(R.color.accent_on));
        } else {
            b.setBackgroundResource(R.drawable.chip_bg);
            b.setTextColor(col(R.color.chip_text));
        }
        return b;
    }

    private void buildUi() {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(col(R.color.app_bg));
        sv.setFillViewport(true);
        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        ll.setPadding(pad, dp(32), pad, dp(30));
        sv.addView(ll);

        ll.addView(text("Vikunja 速记", 26, col(R.color.text_primary), true));
        ll.addView(text("点悬浮球快速记待办 · 看列表 · 标完成；拖到屏幕边缘可收起", 13, col(R.color.text_secondary), false));

        // ---- Card 1: 连接 ----
        LinearLayout c1 = card();
        c1.addView(label("服务器地址"));
        etServer = input(prefs.server(), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI, false);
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
                loadProjects();
            }
        });
        ll.addView(c1);

        // ---- Card 2: 默认项目 ----
        LinearLayout c2 = card();
        c2.addView(label("默认项目"));
        LinearLayout spRow = new LinearLayout(this);
        spRow.setOrientation(LinearLayout.HORIZONTAL);
        spRow.setGravity(Gravity.CENTER_VERTICAL);
        spRow.setBackgroundResource(R.drawable.input_bg);
        spRow.setPadding(dp(4), dp(2), dp(10), dp(2));
        spProjects = new Spinner(this);
        spProjects.setBackgroundColor(0x00000000);
        spRow.addView(spProjects, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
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

        // ---- Card 3: 悬浮球 ----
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
        row.addView(off, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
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

        TextView ft = text("v9 · 跟随系统深色模式", 11, col(R.color.text_tertiary), false);
        ft.setGravity(Gravity.CENTER);
        ft.setPadding(0, dp(18), 0, 0);
        ll.addView(ft);

        setContentView(sv);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private void save() {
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
        } else {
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
    }

    private void bindProjects(long selectId) {
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                MainActivity.this, R.layout.spinner_item, titles);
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
        tvStatus.setText("已连接 ✓ 共 " + ids.size() + " 个项目（默认 " + title + "）");
        save(); // persist the resolved project title/id so the bubble panel shows the right name
    }

    private void loadProjects() {
        tvStatus.setText("连接中…");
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
                    // The list endpoint doesn't return every project (e.g. Inbox / 默认项目) —
                    // fetch the configured default project by id so it can be selected/kept.
                    tvStatus.setText("项目列表里没有 ID " + cur + "，单独拉取…");
                    Api.getProject(prefs.server(), prefs.token(), cur, new Api.Cb<JSONObject>() {
                        @Override
                        public void ok(JSONObject o) {
                            ids.add(o.optLong("id", cur));
                            titles.add(o.optString("title", "ID " + cur));
                            bindProjects(cur);
                        }

                        @Override
                        public void fail(String err) {
                            bindProjects(cur);
                        }
                    });
                } else {
                    bindProjects(cur);
                }
            }

            @Override
            public void fail(String err) {
                tvStatus.setText("连接失败：" + err);
            }
        });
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
