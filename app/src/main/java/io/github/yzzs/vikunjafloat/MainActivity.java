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
import android.view.View;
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
        ll.addView(makeText("点悬浮球 → 输入一行 → 回车即写入 Vikunja。", 13, 0xFF666666, false));

        ll.addView(makeLabel("服务器地址"));
        etServer = new EditText(this);
        etServer.setText(prefs.server());
        etServer.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        ll.addView(etServer);

        ll.addView(makeLabel("API Token"));
        etToken = new EditText(this);
        etToken.setText(prefs.token());
        etToken.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        etToken.setSingleLine(true);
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
        int pos = spProjects.getSelectedItemPosition();
        long pid = prefs.projectId();
        String ptitle = prefs.projectTitle();
        if (pos >= 0 && pos < ids.size()) {
            pid = ids.get(pos);
            ptitle = titles.get(pos);
        }
        prefs.save(server, token, pid, ptitle);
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
                ArrayAdapter<String> adapter = new ArrayAdapter<>(
                        MainActivity.this, android.R.layout.simple_spinner_item, titles);
                adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
                spProjects.setAdapter(adapter);
                if (!ids.isEmpty()) {
                    int sel = ids.indexOf(Long.valueOf(prefs.projectId()));
                    if (sel < 0) {
                        sel = 0;
                    }
                    spProjects.setSelection(sel);
                }
                tvStatus.setText("已连接 ✓ 共 " + ids.size() + " 个项目");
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
