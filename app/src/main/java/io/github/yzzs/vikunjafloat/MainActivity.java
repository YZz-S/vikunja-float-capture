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

    private TextView makeText(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) {
            t.setTypeface(null, Typeface.BOLD);
        }
        t.setPadding(0, dp(6), 0, dp(6));
        return t;
    }

    private TextView makeLabel(String s) {
        TextView t = makeText(s, 13, 0xFF666666, false);
        t.setPadding(0, dp(14), 0, dp(2));
        return t;
    }

    private void buildUi() {
        ScrollView sv = new ScrollView(this);
        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        ll.setPadding(pad, pad, pad, pad);
        sv.addView(ll);

        ll.addView(makeText("Vikunja 速记 · 悬浮窗快速添加", 22, 0xFF1F1F1F, true));
        ll.addView(makeText("点悬浮球 → 输入一行 → 点「添加」即写入 Vikunja；面板里点「列表」看该项目未完成待办，点 ○ 标完成。球可拖到屏幕左右边缘自动收起成小把手。", 13, 0xFF666666, false));

        ll.addView(makeLabel("服务器地址"));
        etServer = new EditText(this);
        etServer.setText(prefs.server());
        etServer.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        ll.addView(etServer);

        ll.addView(makeLabel("API Token"));
        etToken = new EditText(this);
        etToken.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        etToken.setSingleLine(true);
        etToken.setText(prefs.token());
        // must come after setSingleLine()/setText() — otherwise the mask gets replaced
        etToken.setTransformationMethod(new PasswordTransformationMethod());
        ll.addView(etToken);

        Button load = new Button(this);
        load.setText("验证并加载项目");
        load.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                save();
                loadProjects();
            }
        });
        ll.addView(load);

        ll.addView(makeLabel("默认项目"));
        spProjects = new Spinner(this);
        ll.addView(spProjects);

        ll.addView(makeLabel("默认项目 ID（列表里找不到时手填）"));
        etProjectId = new EditText(this);
        etProjectId.setInputType(InputType.TYPE_CLASS_NUMBER);
        etProjectId.setText(String.valueOf(prefs.projectId()));
        ll.addView(etProjectId);

        spProjects.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (position >= 0 && position < ids.size() && etProjectId != null) {
                    etProjectId.setText(String.valueOf(ids.get(position)));
                }
            }

            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

        Button saveBtn = new Button(this);
        saveBtn.setText("保存设置");
        saveBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                save();
                toast("已保存");
                updateStatus();
            }
        });
        ll.addView(saveBtn);

        Button on = new Button(this);
        on.setText("开启悬浮球");
        on.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                enableBubble();
            }
        });
        ll.addView(on);

        Button off = new Button(this);
        off.setText("关闭悬浮球");
        off.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                disableBubble();
            }
        });
        ll.addView(off);

        tvStatus = makeText("", 13, 0xFF444444, false);
        ll.addView(tvStatus);

        ll.addView(makeText(
                "小米/HyperOS：还需在「应用信息 → 其他权限」中允许「显示在其他应用上层」，并建议打开「自启动」，否则系统会回收悬浮球服务。",
                12, 0xFF888888, false));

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
                MainActivity.this, android.R.layout.simple_spinner_item, titles);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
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
