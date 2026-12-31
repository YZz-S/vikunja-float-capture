# Vikunja 速记 · 安卓全局悬浮窗快速加待办

给 Vikunja 安卓生态加一个**全局悬浮球**：在任何 App 里都能点一下，弹出单行输入框，点「添加」直接把待办写进 Vikunja（服务器/项目/API Token 在 App 里填）。

官方 Vikunja App（`io.vikunja.app`，Flutter）只有桌面小组件（Tasks / Quick Add）和长按图标「New task」应用快捷方式，**没有系统级悬浮窗**；fork 官方仓库代价大（Flutter + 原生 overlay + 换签名会丢 Play 自动更新）。所以做成一个**独立的小伴生 App**（纯 Java、无 AndroidX、~29KB APK），官方 App 照常使用，两边共用同一个 Vikunja 账号数据。仓库：`~/Code/GitHub/vikunja-float-capture`。

## 功能

- 悬浮球（`TYPE_APPLICATION_OVERLAY`）常驻其他应用之上，可拖动，位置会记住
- 点悬浮球 → 顶部弹出单行输入面板（自动弹键盘，不切换 App）→ 点「添加」（或输入法完成键）→ `PUT /api/v1/projects/{id}/tasks` 写入
- 输入里写 `!1`~`!5` 会带上优先级（如 `修路由器 !3`）
- 设置页：服务器地址、API Token（掩码显示）、默认项目（下拉 + 可手填项目 ID）、开关悬浮球
- 前台服务 + 常驻通知（Android 14+ `specialUse` FGS 类型）；重开 App 时若之前开着球会自动拉起（`bubbleWanted`）

## 构建

不依赖 Gradle / Android Studio，直接用 SDK 命令行工具：

```bash
export ANDROID_SDK=~/Library/Android/sdk          # 需 platforms;android-36 + build-tools;36.0.0
export JAVA_HOME=$(/usr/libexec/java_home -v 17)  # JDK 17
VERSION_CODE=4 ./scripts/build.sh                  # 产出 build/vikunja-float.apk（debug 签名，key 在 ./debug.keystore）
```

本机工具链临时在 `/path/to/sdk`，platform 的 `android.jar` 在 `/path/to/android.jar`（用 `ANDROID_JAR=` 覆盖）。

## 安装 / 首次配置

```bash
mkdir -p ~/.config/vikunja-float && printf '%s' 'tk_xxx' > ~/.config/vikunja-float/token && chmod 600 ~/.config/vikunja-float/token
./scripts/install.sh   # adb install -r + appops 授权 + am start 注入 server/token/project
```

手动/升级（MIUI 上 `adb install` 会报 `INSTALL_FAILED_USER_RESTRICTED`，走文件安装器可绕过）：

```bash
adb push build/vikunja-float.apk /sdcard/Download/vikunja-float.apk
adb shell am start -a android.intent.action.VIEW -t application/vnd.android.package-archive -d file:///sdcard/Download/vikunja-float.apk
# 等 MIUI 安装器出现 → 确认安装完成
adb shell appops set io.github.yzzs.vikunjafloat SYSTEM_ALERT_WINDOW allow
adb shell am start -n io.github.yzzs.vikunjafloat/.MainActivity --es server https://your-vikunja.example --es token <tk_...> --ei project 1
```

设置页把「默认项目」选成「默认项目」（项目 ID），点「开启悬浮球」。小米/HyperOS 还需要：
- 应用信息 → 其他权限 → **显示在其他应用上层**：允许（`appops set ... SYSTEM_ALERT_WINDOW allow` 也可直接授）
- 应用信息 → **自启动**：打开；省电策略 → 无限制（否则后台会回收悬浮球服务）

## Vikunja 接口要点（v2.9.1 实测）

- 认证：`Authorization: Bearer tk_…`。服务器开了 TOTP，REST 登录要验证码，所以直接在 `api_tokens` 表里插了一条（备注名自定，权限按需）。新算法校验：`token_sha256 = sha256("tk_" + 40 hex)`；老 token 首用自动回填。
- 任务创建：`PUT /api/v1/projects/{id}/tasks`（**PUT，不是 POST**；POST 会 405） body `{"title":"…","priority":1..5}`。
- 项目列表：`GET /api/v1/projects?per_page=200` 只返回 50 来个（缺 Inbox=1 等），但 `GET /api/v1/projects/{id}` 单查正常（200）→ App 的做法：配置里的默认项目如果不在列表中，单独 `getProject` 拉一次 title 再塞进下拉框；也可手填项目 ID。
- 删除测试任务：`DELETE /api/v1/tasks/{id}`。

## 实测记录（2026-12-31，小米 17 Max HyperOS 3 / Android 17，1200×2608，density 480）

- 悬浮球默认位置：`x=width-dp(56)-dp(8)`、`y=420px`；实际 frame 带状态栏偏移（`frame=[1008,564][1176,732]`，点中心约 `(1092,648)`）
- 点球 → overlay 面板出现（白色圆角，`→ 默认项目 · 回车保存` + 取消/添加）→ **HyperOS 上 overlay 窗口能正常弹输入法** ✔
- 输入文字 → 点「添加」→ `PUT` 成功 → Toast「已添加：… → 默认项目」→ 面板关闭；Vikunja 项目 查出新任务（测试用的 2979/2980 已软删）✔
- 踩坑：① 中文输入法还在拼音 composing 时点「添加」，`getText()` 可能为空/带组合态，先选词上屏再点「添加」；② `adb shell input text` 注入的中文路径会带 `————` 前缀（adb 注入拼音组合残留），真实手输没这个问题；③ `etToken.setSingleLine(true)` 会覆盖密码 transformation，mask 要放在 setSingleLine/setText 之后；④ `am start --ei project 1` 是 int extra，手机会 `getLongExtra` 读不到（代码里加了 getIntExtra 兜底）。

## 代码结构

```
app/src/main/
  AndroidManifest.xml
  java/top/yzzs/vikunjafloat/
    MainActivity.java   # 设置页（代码拼 UI；Token 掩码；项目下拉 + ID 手填；自动加载项目）
    FloatService.java   # 前台服务 + 悬浮球 + 输入面板（添加按钮 / IME action / 硬件回车）
    Api.java            # HttpURLConnection：createTask(PUT) / listProjects / getProject
    Prefs.java          # SharedPreferences
  res/layout/overlay_panel.xml
  res/drawable/{bubble_bg,panel_bg,ic_launcher,ic_stat}.xml
scripts/build.sh        # aapt2 → javac → d8 → zipalign → apksigner（支持 VERSION_CODE/VERSION_NAME）
scripts/install.sh      # adb install + appops 授权 + 注入 token（token 在 ~/.config/vikunja-float/token）
```

## 已知限制 / 后续

- 只支持标题 + `!1`~`!5` 优先级，没实现 Quick Add Magic（日期、`+project`、`*label`）
- 硬件 Enter 在中文输入法 composing 时被输入法吃掉、不会触发提交 → 主力路径是「添加」按钮（输入法「完成」键走 IME_ACTION_DONE 也会提交）
- 悬浮球位置拖动后会写回 `Prefs.bubblePos`；prefs 不在导出范围（allowBackup=false）
- 如果 MIUI 仍然回收服务：可把 `FloatService` 的 `START_STICKY` 保留 + 自启动 + 无省电限制；必要时由 cron/桌面快捷方式重新拉起
