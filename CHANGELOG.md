# 更新记录（CHANGELOG）

## 1.1.0（2027-01-02）

- 设置新增「启动指纹解锁」开关：开启后冷启动 App 需先验证系统指纹（`BiometricPrompt`，接入 `USE_BIOMETRIC` 权限；无指纹/未录入自动放行）。
- 设置新增「显示已完成任务」开关：列表与悬浮列表包含已完成任务（✓、删除线、排在最后），副标题显示「未完成 X 条 · 已完成 Y 条」。
- 任务详情新增「标签」「进度」显示；「优先级」标题改为「紧急程度 / 优先级」。
- 设置页进入不再自动提示「连接成功」；验证成功后出现「测试连接」按钮，点击才用 Toast 报连接结果。
- 重拍 3 张 README 截图（侧栏 / 悬浮面板 / 悬浮列表，清掉通知横幅与超级岛胶囊）。

## 1.0.0（2027-01-02）

- 包名改为 `io.github.yzzs.vikunjafloat`（原包名含个人域名，已从 git 全部历史重写移除）。
- 侧边栏（抽屉）改版：头部标题/版本 + 「导航」「关于」分组 + 图标/选中态 + 底部版权；新增「关于本仓库」可跳转 GitHub 仓库。
- 待办页项目下拉从纯文本改成胶囊按钮（浅紫底 + ▾），一眼能看出可点。
- 「验证并加载项目」结果反馈：按钮下方显示「连接中… / ✓ 连接成功 · 共 N 个项目 / ✗ 连接失败…」并配 Toast；401 直接提示「Token 无效或已过期」。
- 悬浮列表：点一行直接跳到 App 的任务详情页（`openTask` intent，`onNewIntent` 处理）；顶部提示改为「点一行看详情 · ○ 完成 · ＋子 子任务」。
- 父子任务关系展示：App 待办列表与悬浮列表按 父 → ↳ 子任务 缩进排序，父任务右侧有「N 子 / 已完/总 子」徽标；任务详情显示「↑ 父任务：…」（可点进入父任务），并列出子任务。
- 任务详情新增「＋ 添加子任务」：输入标题 → 建任务并 `PUT /tasks/{parent}/relations (subtask)` → 列表刷新。
- 后台提醒修复：巡检从「只看默认项目」改为跨项目查询所有临近到期任务（`filter=done = false && due_date > now-72h && due_date < now+14d`，分页）；命中窗口从 20 分钟放宽到 60 分钟，避免 inexact alarm 偏移导致漏提醒。
- README 重写：新增真实截图（示例清单）、功能/安装/构建/接口说明；修改记录移到本文件。

## 早期实测记录（v4 ~ v10）（2026-12-31，小米 HyperOS 3 / Android 17，1200×2608，density 480）

- 悬浮球默认位置：`x=width-dp(56)-dp(8)`、`y=420px`；实际 frame 带状态栏偏移（`frame=[1008,564][1176,732]`，点中心约 `(1092,648)`）
- 点球 → overlay 面板出现（白色圆角，`→ <项目名> · 回车保存` + 取消/添加）→ **HyperOS 上 overlay 窗口能正常弹输入法** ✔
- 输入文字 → 点「添加」→ `PUT` 成功 → Toast「已添加：… → <项目名>」→ 面板关闭；Vikunja 项目里查出新任务 ✔
- v5/v6 新功能实测（12:28-12:45）：面板「列表」→ 列表窗口 `[0,408][1200,1545]`，标题「<项目名>」、显示「未完成 N 条」，首行是测试任务 `float list probe`，还带 `!3` 优先级角标；点 ○ → `tasks.done=1`、`done_at` 填上，计数减 1 ✔；拖到右缘 → 窗口变 `(1134,422)(66x168)`、alpha 0.45 小把手 ✔；单击把手 → 输入面板照常弹出 ✔；长按 700ms → 回 `(1008,422)(168x168)` 完整球 ✔（`input swipe 1167 650 → 700 900` 会触发系统返回手势、直接回桌面，所以展开只能靠长按）。
- v7（12:47）：贴边把手改为 16dp×52dp 玻璃感圆角矩形（窗口 `(1152,422)(48x156)`，看截图确认：淡灰透明填充 + 细白描边 + 一枚 30% 白 `›` 箭头，无紫底无阴影），比 v6 的紫色胶囊低调很多 ✔
- v8/v9（13:05-13:23）：贴边条再收窄到 10dp×48dp（窗口 `(1170,422)(30x144)`）✔；面板胶囊实测：点「优先级」→低、点「到期」→今天/明天 09:00、点「提醒」→到期时、点「重复」→每天，提交后 DB：`priority=1, due_date=2027-01-01 01:00 UTC(=明天09:00), repeat_after=86400, repeat_mode=0`，`task_reminders` 有 `relative_to=due_date, relative_period=0` 行 ✔；「列表」首行点「＋子」→ 胶囊变 `↳ 子任务 · v8optpro…` → 添加后 `task_relations` 出现 `subtask(2987→2988)` + 反向 `parenttask(2988→2987)` ✔；深色模式：`cmd uimode night yes` 后像素采样 `app_bg=#111014 / card=#1C1B21 / input=#2A2833`，`night no` 后 `#FAF7F2` ✔；截图观感：三张圆角卡 + 胶囊按钮，暗紫高亮可读（小瑕疵：下拉框补了 ▾ 在 input 同款底上、标题上边距加到 32dp）。
- 测试产物清理：测试任务均已 `DELETE /tasks/{id}` 软删。
- 踩坑：① 中文输入法还在拼音 composing 时点「添加」，`getText()` 可能为空/带组合态，先选词上屏再点「添加」；② `adb shell input text` 注入的中文路径会带 `————` 前缀（adb 注入拼音组合残留），真实手输没这个问题；③ `etToken.setSingleLine(true)` 会覆盖密码 transformation，mask 要放在 setSingleLine/setText 之后；④ `am start --ei project <id>` 是 int extra，手机会 `getLongExtra` 读不到（代码里加了 getIntExtra 兜底）；⑤ MIUI 走「文件安装器」升级时可能弹「是否允许 Shell 安装应用？」（勾了「记住我的选择」+ 允许）→ 再弹「未查询到 ICP 备案」→ 点「继续安装」才完成；之后有时自动装完、有时要手动点；⑥ 胶囊文字变长会撑宽 → 同一行后续胶囊位置会挪，自动化点击前要先重新 dump 坐标；⑦ 切换系统夜间模式时已 inflate 的 overlay 不会自动换色（重启面板/服务后生效）。

## 代码结构

```
app/src/main/
  AndroidManifest.xml
  java/top/yzzs/vikunjafloat/
    MainActivity.java   # 主界面：待办列表 + 任务详情(改标题/优先级/日期时间/提醒/重复/完成) + 外观/连接/项目/悬浮球/后台巡检设置
    FloatService.java   # 前台服务 + 悬浮球（拖动/贴边细条/长按展开）+ 输入面板（优先级 / 提醒 两个胶囊）
    Api.java            # HttpURLConnection：createTask(PUT) / updateTask / addSubtask / listTasks / listTasksBlocking / setTaskDone / listProjects / getProject
    Prefs.java          # SharedPreferences（含 themeMode / accentIndex / dailyTime / notified）
    Ui.java             # 深浅色 override + 6 色强调色
    Watcher.java        # 后台巡检：到点提醒 + 每日汇总通知
    CheckReceiver.java  # AlarmManager 回调 + BOOT_COMPLETED 重臂
  res/layout/{overlay_panel,overlay_list,spinner_item,spinner_dropdown_item}.xml
  res/drawable/{bubble_bg,dock_bg,panel_bg,chip_bg,input_bg,btn_primary,ic_launcher,ic_stat}.xml
  res/values/colors.xml + res/values-night/colors.xml   # 浅色/深色两套配色
  res/values/styles.xml + res/values-night/styles.xml   # 浅色/深色 AppTheme
scripts/build.sh        # aapt2 → javac → d8 → zipalign → apksigner（支持 VERSION_CODE/VERSION_NAME）
scripts/install.sh      # adb install + appops 授权 + 注入 token（token 在 ~/.config/vikunja-float/token）
```

## 已知限制 / 后续

- 只支持标题 + `!1`~`!5` 优先级，没实现完整 Quick Add Magic（日期词、`+project`、`*label`）；到期/提醒/重复都是预设胶囊循环（没有自定义日期时间选择器）
- 选项胶囊只对「新建」生效（列表里查看/完成现有任务，没做编辑到期/提醒/重复；子任务目前只能在列表行「＋子」创建，看不到子任务层级）
- 硬件 Enter 在中文输入法 composing 时被输入法吃掉、不会触发提交 → 主力路径是「添加」按钮（输入法「完成」键走 IME_ACTION_DONE 也会提交）
- 悬浮球位置拖动后会写回 `Prefs.bubblePos`；prefs 不在导出范围（allowBackup=false）
- 贴边把手里能安全拖拽的区域太小：HyperOS 右边缘约 48px 是系统返回手势区，从把手往内划会触发返回 → 展开请用**长按**；把手单击=打开输入面板
- 「列表」窗口和输入面板都从顶部弹出且宽度铺满，打开时会把悬浮球盖在下面（先点 × 或外部收起）
- 如果 MIUI 仍然回收服务：可把 `FloatService` 的 `START_STICKY` 保留 + 自启动 + 无省电限制；必要时由 cron/桌面快捷方式重新拉起

## v11（2026-12-31）：设置搬进 App + 主题自定义 + 后台提醒

- **主界面换成待办列表 + 任务详情**：`MainActivity` 首页第一张卡是默认项目的未完成待办（`未完成 N 条`，点一行 → 详情页；点 ○ → 标完成）。详情页可改标题、优先级（循环）、**到期日期/时间用系统 DatePickerDialog / TimePickerDialog** 选、提醒（无/到期时/提前10分钟/提前1小时/提前1天，相对 due_date）、重复（无/每天/每周/每月），保存走 `POST /api/v1/tasks/{id}`（可清空：`due_date=0001-01-01T00:00:00Z` + `reminders=[]` + `repeat_after=0`）。
- **悬浮输入面板精简为 2 个胶囊**（原「到期/提醒/重复/子任务」都移进 App 详情页）：`优先级` 和 `提醒 · <预设>`（无 / 今晚 21:00 / 明天 09:00 / 明天 09:00 提前1h / 明天 09:00 提前10m / 后天 09:00 / 一周后 09:00，每个预设同时给出 due_date 和 reminders）。
- **设置里切换深浅色 + 6 种主题色**：`Prefs.themeMode`（0 跟随系统 / 1 浅 / 2 深）与 `Prefs.accentIndex`（紫/蓝/青/绿/橙/粉），`Ui.themed(Context)` 按 override 生成 day/night 的 Configuration context；卡片/输入框背景改用代码 GradientDrawable 取 `th.getColor(...)`（原来用 `@drawable/panel_bg` 走 Activity 资源，系统深色时强制浅色会导致卡片仍黑）。
- **全面屏适配**：根 ScrollView 设 `setOnApplyWindowInsetsListener`，按 `systemBars` 的 top/bottom 设 padding；状态栏/导航栏颜色跟主题（深浅对应 LIGHT_STATUS_BAR / LIGHT_NAVIGATION_BAR）。
- **后台巡检 + 每日汇总**：`Watcher.schedule()` 用 `AlarmManager.setInexactRepeating` 每 15 分钟发 `CheckReceiver`；`CheckReceiver` 在 `BOOT_COMPLETED` 重新 arm；每次 `Api.listTasksBlocking` 拉未完成后：① 每日 `HH:mm`（默认 09:00，可在 App 设）发「今日待办：今天到期 X 条 · 已过期 Y 条」BigText 汇总（`lastSummaryDate` 当日只发一次）；② 对 `reminders[0].reminder`（没有就用 `due_date`）落点在 `[t0, t0+20min)` 的任务发「⏰ 标题 · 到点提醒 HH:mm」，并用 `notified` set（`id@remAt`）去重。两个通知渠道 `reminders` / `summary`（IMPORTANCE_HIGH）。
- 实测：主界面 inset 后标题不再被 HyperOS 胶囊遮挡 ✔；详情页改优先级(1)+日期(2026-12-31 09:00)+提醒(到期时)点保存 → API 读回 `priority=1, due=…+08:00, reminders=[{relative_period:0, relative_to:due_date}]` ✔；广播 `am broadcast -n .CheckReceiver -a io.github.yzzs.vikunjafloat.CHECK` → `dumpsys notification` 见 summary 通知「今天到期 0 条 · 已过期 1 条」✔；把测试任务 due 设到 80s 后等时再广播 → 见 `channel=reminders` 通知「⏰ probe detail edit v10 / 到点提醒 13:52」✔；浅色/蓝色主题截图确认卡片白底深字、圆圈/刷新图标变蓝 ✔；测试任务 2996 已 `DELETE`。
- 没做 / 待确认：**超级岛 / 焦点通知**——普通三方 App 只能走 NotificationChannel，没有公开的焦点通知 API（未验证，先按普通高优先级通知做）；**应用图标自定义**（activity-alias 多图标方案）还没实现。

## v14（2026-12-31）：权限检查卡片

- 主界面顶部新增**权限检查**卡片：逐项显示 `悬浮窗（显示在其他应用上层）` / `通知（到点提醒 / 每日汇总）` / `电池优化 / 省电策略（无限制）`（小米设备额外显示 `自启动（HyperOS 需手动确认）`）的 ✓/✗，缺项右侧有「开启」按钮：
  - 悬浮窗 → `Settings.ACTION_MANAGE_OVERLAY_PERMISSION`（`package:` URI）
  - 通知 → API 33+ 先 `requestPermissions(POST_NOTIFICATIONS)`；被系统静默拒绝（用户拒绝过）则在 `onRequestPermissionsResult` 里直接打开 `Settings.ACTION_APP_NOTIFICATION_SETTINGS`；已授权时点它打开同一页
  - 电池优化 → `Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`（小米会落到自带「电量详情 / 省电策略」页，选「无限制」后 `isIgnoringBatteryOptimizations` 变 true）；失败退回 `ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS`
  - 自启动 → `Settings.ACTION_APPLICATION_DETAILS_SETTINGS`（无系统 API 可查，只列出来提醒）
- 状态判断：`Settings.canDrawOverlays`、`NotificationManager.areNotificationsEnabled()` + `reminders` 渠道 importance、`PowerManager.isIgnoringBatteryOptimizations(pkg)`、`Build.MANUFACTURER` 含 xiaomi/redmi/poco 才显示自启动行。
- 刷新时机：`onResume`（从设置页返回自动刷新）、`onRequestPermissionsResult`、「重新检查」按钮；打开 App 时若还有缺项，`Toast` 一句「还有 N 项必要权限未开启，见页顶「权限检查」」；点「开启悬浮球」时若通知未开也提示一句。
- 实测（小米 HyperOS / Android 17）：撤销 `POST_NOTIFICATIONS` → 卡片 `还缺 1 项 · 通知 ✗`，点「开启」系统不再弹窗而是直接落到 `AppNotificationSettingsActivity` ✔；`appops set ... SYSTEM_ALERT_WINDOW disable` → 卡片 `悬浮窗 ✗`，点「开启」→ `OverlaySettingsActivity`（显示在其他应用上层）✔；电池优化点「开启」→ `com.miui.powercenter...PowerDetailActivity`（省电策略页），之后 `deviceidle whitelist` 出现该应用、卡片变 ✓ ✔；权限全开时卡片显示 `必要权限都已开启 ✓`，从设置页返回 `onResume` 自动刷新 ✔。

## v15（2026-12-31）：待办页与设置页分开（汉堡菜单抽屉）

- 主界面 = **待办列表**：顶栏 `☰` + `Vikunja 速记`，下面只有待办卡片（标题 + ⟳ + 未完成 N 条 + 列表行 → 详情/标完成）；权限缺失时在顶部显示一条橙色横幅 `⚠ 还缺 N 项权限，点这里去「设置」检查并开启 →`（全开时隐藏）。
- 点 `☰` 从左侧滑出**抽屉菜单**（`FrameLayout` 叠层 + `scrim` 遮罩 + `TranslationAnimation`/`animate().translationX`，280dp 宽；无 DrawerLayout/AndroidX）：`待办列表`（当前）、`设置`（副标题显示缺几项权限）；点遮罩或选「待办列表」收起；点「设置」→ `showSettings()`。
- `showSettings()` 是独立整页（`← 返回待办` + 标题 + 副标题），把权限检查、外观（深浅模式/主题色）、连接（服务器/Token/验证并加载）、默认项目、悬浮球、后台巡检全部搬进来；切换主题/主题色 `recreate()` 后用静态标志 `sRecreateToSettings` 回到设置页而不是跳回待办页。
- 返回键：详情页 → 待办页；设置页 → 待办页；待办页 → 退出。
- 实测：主界面只有列表 + ☰（截图确认）；点 ☰ 抽屉滑出（`菜单/待办列表/当前/设置`）；点设置进入设置页（权限检查卡 + 外观 + 连接 + 项目…）✔；在设置里切「浅色」recreate 后仍停在设置页 ✔；切回「跟随系统」→ 点「← 返回待办」→ 主界面列表照常加载 50 条 ✔。

## v16（2026-12-31）：悬浮面板回列表 + 项目切换 + 超级岛/焦点通知

- **悬浮输入面板带回「列表」**：面板底排 `→ <项目>` 右侧加 `列表` 按钮 → 打开 `overlay_list` 悬浮列表窗（`未完成 N 条 · 点 ○ 完成 · ＋子 加子任务`，`⟳` 刷新、`×` 关闭），列表跟当前默认项目；列表里「＋子」恢复可用（添加时 `PUT /tasks/{parent}/relations {relation_kind:subtask}`，面板项目行显示 `↳ 子任务 · <父>`）。
- **App 内待办清单可切换项目**：卡片标题 `待办 · <项目> ▾` 可点 → 拉 `Api.listProjects` 弹「切换项目」单选对话框（当前项目不在列表时用 `getProject` 补一条）→ 选中后 `prefs.save(...)` 并刷新列表。
- **超级岛 / 焦点通知**（参考 `ccch1mneyyy/dsh-Go` 的 `XiaomiFocus.kt`，MIT）：
  - 新 `XiaomiFocus.java`：① HyperOS 焦点模板 `miui.focus.param`（`param_v2`: `protocol`/`business`/`ticker`/`aodTitle`/`param_island` big+small/`baseInfo`）+ `miui.focus.pics`（`miui.focus.pic_icon`）；是否可行用 `contentResolver.call("content://miui.statusbar.notification.public", "canShowFocus", …)` 查询；② Android 16+ 实时活动（promoted ongoing）：`addExtras("android.requestPromotedOngoing"=true)` + `setShortCriticalText` + `ProgressStyle`，是否可行用 `NotificationManager.canPostPromotedNotifications()`；manifest 加 `POST_PROMOTED_NOTIFICATIONS`。
  - `Watcher.notifyReminder` 在 `XiaomiFocus.islandAvailable(c)` 时 `.setOngoing(true)` / `.setAutoCancel(false)` 并加上述 extras；不可用时仍旧发普通可清除通知。
  - 权限检查卡在 Android 16+ 或 HyperOS（`notification_focus_protocol>=1`）时多一行「超级岛 / 实时活动（到点提醒）」；`islandAvailable` 时 ✓ 已开启；否则「开启」→ 尝试 `android.settings.APP_NOTIFICATION_PROMOTION_SETTINGS`（带 `EXTRA_APP_PACKAGE`），无该页则落应用通知设置。
  - 实测（HyperOS 4.0 / Android 17）：测试任务到期 ~80s 后广播 → `dumpsys notification` 该通知 `flags=ONGOING_EVENT|PROMOTED_ONGOING … focusType=PARAMS`；状态栏超级岛出现本应用图标小胶囊（另一 App 的快递岛占着主岛，所以本 App 显示为旁边圆形小胶囊）✔；权限检查卡该行显示 `✓ 已开启`；测试任务已删、通知已划掉。

## v17（2026-12-31）：通知测试按钮

- 设置 →「后台巡检与每日汇总」卡新增 `通知测试` 小节 + `发送测试通知` 按钮：`Watcher.sendTestReminder(ctx)` 走与真实到点提醒完全相同的路径（channel `reminders`、固定 id `5233`、经 `XiaomiFocus.decorate` + `ProgressStyle`/`setShortCriticalText`，超级岛可用时 `.setOngoing(true)`），点后 Toast「已发送测试通知（超级岛可用 / 普通通知）」。
- 实测（HyperOS 4.0 / Android 17）：点按钮 → `dumpsys notification` 见 `id=5233 … flags=ONGOING_EVENT|PROMOTED_ONGOING … focusType=PARAMS` ✔；当时超级岛主位被系统「日程」胶囊占着，屏幕顶部未显示本应用胶囊；通知栏可见「⏰ 通知测试 · 待办提醒 / 到点提醒 · 测试」，已划掉清理 ✔。

## v18（2027-01-01）：修「超级岛提醒一直不消失」

- 原因：走超级岛/实时活动时通知是 promoted ongoing，必须 `.setOngoing(true)`；当时把 `autoCancel` 也关了、也没设 timeout，而且提醒发出后没有清理逻辑 → 提醒发出去后一直挂在超级岛/通知栏（测试通知 id=5233 从 16:37 挂到次日 02:00）。
- 修：提醒通知 `.setAutoCancel(true)`（点一下即消）+ `.setTimeoutAfter(...)`：真实到点提醒 30 分钟后自动消失，测试通知 2 分钟自动消失。
- 实测（v18）：点「发送测试通知」→ `dumpsys notification` 里 `id=5233` 的 `flags=…|AUTO_CANCEL|PROMOTED_ONGOING`、`timeout=PT2M`；等 130 秒后 5233 计数 0 ✔。
- 备注：`id=1` 的 `channel=bubble … FOREGROUND_SERVICE` 常驻通知是悬浮球前台服务通知，属正常。

## v19（2027-01-02）：修横屏时贴边悬浮条卡在屏幕中央

- 原因：`FloatService` 没处理配置变化（旋转），overlay 的 `bubbleLp.x/y` 是绝对像素；贴边时 x = 竖屏 width-10（1170），旋到横屏（width 2608）后窗口管理器按旧坐标摆 → 停在屏幕中间。
- 修：新增 `FloatService.onConfigurationChanged`：已贴边就 `x = (dockSide==0 ? 0 : 新 width - w)`，再 `clampBubble(新 dm)` 把 y 夹进新屏高，然后 `wm.updateViewLayout` 并回写 prefs。
- 实测（v19）：竖屏 `mAttrs={(1170,431)(30x144)}` → `settings put system user_rotation 1`（2608×1200）后 `{(2578,431)(30x144)}`（新右缘 2608-30=2578）✔ → `user_rotation 0` 回到 `(1170,431)` ✔。
- 构建工具链备注：原 `/path/to/android-sdk` 被清理后已重装到 `/path/to/android-build-tools`（JDK 从清华 TUNA Adoptium 镜像下，build-tools 从 dl.google.com build-tools_r36_macosx.zip）。

## v20（2027-01-02）：CheckReceiver 权限收紧

- Manifest 新增签名级权限 `io.github.yzzs.vikunjafloat.permission.CHECK`（`protectionLevel="signature"`），`CheckReceiver` 加 `android:permission="…permission.CHECK"`：任意第三方 App 不能再显式广播触发巡检；系统 `BOOT_COMPLETED` 与自家 AlarmManager PendingIntent（以本 App 身份发送）不受影响。
- `CheckReceiver` 里加了一行 `Log.i("VKFloat", "CheckReceiver <action>")` 方便排查巡检是否触发。
- 实测：`adb shell am broadcast -n …/.CheckReceiver` → `ActivityManager: Enqueued broadcast …: 0`（0 个接收者，被拒）✔；`dumpsys package` 见 `prot=signature` ✔。
