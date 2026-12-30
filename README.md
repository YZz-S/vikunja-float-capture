# Vikunja 速记 · 安卓全局悬浮窗快速加待办

给 Vikunja 安卓生态加一个**全局悬浮球**：在任何 App 里都能点一下，弹出单行输入框，回车直接把待办写进 Vikunja（默认项目 Inbox，默认走 API Token）。

官方 Vikunja App（`io.vikunja.app`，Flutter）只有桌面小组件 / 应用快捷方式「New task」，没有系统级悬浮窗；fork 官方仓库代价大（Flutter + 原生 overlay + 换签名会丢 Play 自动更新）。所以这里做成一个**独立的小伴生 App**（纯 Java、无 AndroidX、~30KB APK），官方 App 照常使用，两边共用同一个 Vikunja 账号数据。

## 功能

- 悬浮球（`TYPE_APPLICATION_OVERLAY`）常驻其他应用之上，可拖动，位置会记住
- 点悬浮球 → 顶部弹出单行输入框（自动弹键盘，不切换 App）→ 回车/点击输入法完成键即添加
- 输入里写 `!1`~`!5` 可以带上优先级（如 `修路由器 !3`）
- 设置页：服务器地址、API Token、默认项目（从 `/api/v1/projects` 拉取）、开关悬浮球
- 前台服务 + 常驻通知（Android 14+ `specialUse` FGS 类型）

## 构建

不依赖 Gradle / Android Studio，直接用 SDK 命令行工具：

```bash
export ANDROID_SDK=~/Library/Android/sdk          # 需 platforms;android-36 + build-tools;36.0.0
export JAVA_HOME=$(/usr/libexec/java_home -v 17)  # JDK 17
./scripts/build.sh                                 # 产出 build/vikunja-float.apk
```

当前机器上的工具链在 `/path/to/sdk`，platform 的 `android.jar` 在 `/path/to/android.jar`（可用 `ANDROID_JAR=` 指定）。

## 安装 / 首次配置

```bash
# 1. 把 API Token 放进本机（chmod 600），脚本会自动通过 am start 注入
mkdir -p ~/.config/vikunja-float && printf '%s' 'tk_xxx' > ~/.config/vikunja-float/token && chmod 600 ~/.config/vikunja-float/token
# 2. 手机开 USB/无线调试并连着 adb
./scripts/install.sh
```

或手动：装 APK → 打开「Vikunja 速记」→ 填服务器、API Token → 「验证并加载项目」→ 选默认项目 → 「开启悬浮球」→ 按提示授予「显示在其他应用上层」。

小米 / HyperOS 额外两步（否则悬浮球可能被系统回收）：
- 应用信息 → 其他权限 → 显示在其他应用上层：允许（脚本里已用 `appops` 尝试直接授予）
- 应用信息 → 自启动：开；省电策略 → 无限制

## API Token 说明

服务器是自建 Vikunja v2.9.1（`https://your-vikunja.example`）。admin 开了 TOTP，REST 登录要 6 位验证码，所以直接在该实例库 `api_tokens` 表里建了一条 token（备注名自定，权限按需）。v2.9.1 校验逻辑：`token_sha256 = sha256("tk_" + 40 hex)`；新 token 首用时会自动回填 `token_sha256`。

## 代码结构

```
app/src/main/
  AndroidManifest.xml
  java/top/yzzs/vikunjafloat/
    MainActivity.java   # 设置页（代码拼 UI）
    FloatService.java   # 前台服务 + 悬浮球 + 输入面板
    Api.java            # HttpURLConnection：createTask / listProjects
    Prefs.java          # SharedPreferences
  res/layout/overlay_panel.xml
  res/drawable/{bubble_bg,panel_bg,ic_launcher,ic_stat}.xml
scripts/build.sh        # aapt2 → javac → d8 → zipalign → apksigner
scripts/install.sh      # adb install + appops 授权 + 注入 token
```

## 已知限制 / 后续

- v1 只支持标题 + `!1`~`!5` 优先级，没实现完整 Quick Add Magic（日期、`+project`、`*label`）
- 悬浮窗内输入法的兼容性取决于 ROM；HyperOS 上若键盘不弹，后续可改成透明 Activity 方案
- 悬浮球点击后输入面板是另一个 overlay 窗口，不会把官方 App 拉到前台
