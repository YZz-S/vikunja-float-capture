# Vikunja 速记 · 安卓全局悬浮窗快速加待办

> 非官方项目，与 Vikunja 官方无关。「Vikunja」名称/商标归其作者所有。

给 Vikunja 安卓生态加一个**全局悬浮球**：在任何 App 里点一下悬浮球，弹出单行输入框，点「添加」就能把待办写进你的 Vikunja（服务器 / 项目 / API Token 在 App 里填，走 API Token 认证）。

官方 Vikunja App 只有桌面小组件和长按图标的快捷方式，**没有系统级悬浮窗**；fork 官方仓库（Flutter）成本高。所以这里做了一个独立的小伴生 App：纯 Java、无 AndroidX、无 Gradle，约 75 KB APK，和官方 App 共用同一个 Vikunja 账号数据。

## 截图

| 待办列表（父子任务） | 任务详情（子任务） |
|:---:|:---:|
| ![待办列表](docs/screenshots/main.png) | ![任务详情](docs/screenshots/task-detail.png) |
| **侧边栏** | **悬浮球快速添加** |
| ![侧边栏](docs/screenshots/drawer.png) | ![悬浮快速添加](docs/screenshots/overlay-quick-add.png) |
| **悬浮待办列表** | |
| ![悬浮列表](docs/screenshots/overlay-list.png) | |

## 功能

- **悬浮球**（`TYPE_APPLICATION_OVERLAY`）：常驻其他应用之上，可拖动并记住位置；拖到屏幕左右边缘自动吸成 10dp×48dp 细条，单击弹输入面板、长按展开回完整球
- **快速添加**（悬浮输入面板）：点悬浮球 → 顶部弹出单行输入面板（自动弹键盘，不切换 App）→ 点「添加」→ `PUT /api/v1/projects/{id}/tasks`
  - 输入里写 `!1`~`!5` 直接带优先级（如 `修路由器 !3`）
  - 两个选项胶囊：优先级（无/低/中/高/紧急/立刻）、提醒（无/今晚/明天/提前 1h/提前 10m/后天/一周后）
  - 面板底排 `→ <项目>`、`列表`、`取消`、`添加`；`列表` 打开悬浮待办列表
- **悬浮待办列表**：显示当前项目未完成待办；点一行 → 跳到 App 任务详情；点 ○ 直接标完成；`＋子` 把当前输入挂成该任务的子任务
- **App 待办列表**：点击「待办 · <项目> ▾」胶囊切换项目；点一行进详情；点 ○ 标完成
  - **父子任务展示**：子任务按 `↳` 缩进排在父任务下面（`Tree.order` 排序，防环），父任务右侧显示 `N 子` / `已完/总 子` 徽标
- **任务详情**：改标题、优先级、到期（系统日期/时间选择器）、提醒（相对到期时间）、重复（每天/每周/每月）、标完成；显示「↑ 父任务」并可点回父任务；子任务列表 +「＋ 添加子任务」
- **侧边栏（汉堡菜单）**：`待办列表` / `设置` / `关于本仓库`（跳转 GitHub 仓库）/ 版本信息
- **设置**：权限检查（悬浮窗 / 通知 / 超级岛 / 电池优化 / 自启动）、深浅模式 + 6 种主题色、服务器地址 / API Token / 默认项目、悬浮球开关、后台巡检与每日汇总、通知测试
- **权限检查卡片**：缺权限时逐项提示并给出跳转按钮；主界面顶部也有橙色横幅提醒
- **后台巡检**：每 15 分钟查一次（跨全部项目），到点提醒 + 每天固定时间「今日待办」汇总；支持小米超级岛 / Android 16+ 实时活动（promoted ongoing）样式
- 全部本地，无第三方 SDK、无统计、无网络请求（除了你自己的 Vikunja 服务器）

## 构建

不需要 Gradle / Android Studio，只要 SDK 命令行工具：

```bash
export ANDROID_SDK=/path/to/sdk                   # 需要 platforms;android-36 + build-tools;36.0.0
export JAVA_HOME=/path/to/jdk17                   # JDK 17
./scripts/build.sh                                 # 产出 build/vikunja-float.apk（debug 签名，key 在 ./debug.keystore，已 gitignore）
```

- 如果 `platforms/android-36/android.jar` 不在默认位置，用 `ANDROID_JAR=/path/to/android.jar` 指定
- 可用 `VERSION_CODE=... VERSION_NAME=... ./scripts/build.sh` 临时指定版本号（默认 1.0.0）

## 安装 / 首次配置

```bash
mkdir -p ~/.config/vikunja-float && printf '%s' '<你的 API Token>' > ~/.config/vikunja-float/token && chmod 600 ~/.config/vikunja-float/token
SERVER=https://your-vikunja.example PROJECT=1 ./scripts/install.sh
```

或者直接装 APK，然后在 App「设置 → 连接」里填服务器地址和 API Token（网页版「设置 → API Tokens」新建一个 token 即可），点「验证并加载项目」，再选默认项目。

小米 / HyperOS 还需要：
- 应用信息 → 其他权限 → **显示在其他应用上层**：允许
- 应用信息 → **自启动**：打开；省电策略 → 无限制（否则后台可能回收悬浮球服务）
- 通知权限（设置页的权限检查会逐项提示怎么开）

MIUI/HyperOS 上 `adb install` 可能报 `INSTALL_FAILED_USER_RESTRICTED`：可在开发者选项里打开「USB 安装」，或者把 APK 发到手机用文件管理器安装。

## Vikunja 接口要点（v2.9.1 实测）

- 认证：`Authorization: Bearer <token>`
- 建任务：`PUT /api/v1/projects/{id}/tasks`（**PUT**，不是 POST，POST 会 405）
- 项目列表：`GET /api/v1/projects?per_page=200` 可能只返回 50 来个（Inbox 等项目缺失），用 `GET /api/v1/projects/{id}` 兜底
- 未完成待办：`GET /api/v1/tasks?filter=<project_id = <id> && done = false>&per_page=50&sort_by=created&order_by=desc`
- 跨项目巡检：`GET /api/v1/tasks?filter=<done = false && due_date > now-72h && due_date < now+14d>&per_page=50&page=N&sort_by=due_date&order_by=asc`（分页）
- 改任务：`POST /api/v1/tasks/{id}`（`done`、`priority`、`due_date`、`reminders`、`repeat_after`、`repeat_mode` 等）
- 子任务：`PUT /api/v1/tasks/{parentId}/relations` body `{"relation_kind":"subtask","other_task_id":<childId>}`；`GET /tasks/{id}` 的 `related_tasks.subtask` / `parenttask` 给出双向关系；项目任务列表里每个任务也直接带 `related_tasks`
- 删除：`DELETE /api/v1/tasks/{id}`（软删）

## 项目结构

```
app/src/main/
  AndroidManifest.xml
  java/io/github/yzzs/vikunjafloat/
    MainActivity.java   # 待办列表 / 任务详情 / 设置 / 侧边栏 / 权限检查
    FloatService.java   # 前台服务 + 悬浮球 + 输入面板 + 悬浮列表
    Api.java            # HttpURLConnection 封装（建任务 / 改任务 / 列表 / 子任务 / 提醒巡检）
    Tree.java           # 任务按父子关系排序（防环）
    Watcher.java        # 后台巡检：到点提醒 + 每日汇总通知
    CheckReceiver.java  # AlarmManager 回调 + BOOT_COMPLETED 重臂（signature 权限保护）
    XiaomiFocus.java    # 小米超级岛 / Android 实时活动装饰
    Prefs.java / Ui.java
  res/layout/{overlay_panel,overlay_list,spinner_item,spinner_dropdown_item}.xml
  res/drawable/{bubble_bg,dock_bg,panel_bg,chip_bg,input_bg,btn_primary,ic_launcher,ic_stat}.xml
  res/values/colors.xml + res/values-night/colors.xml
scripts/build.sh        # aapt2 → javac → d8 → zipalign → apksigner
scripts/install.sh      # adb install + appops 授权 + 注入 token
docs/screenshots/       # README 截图
CHANGELOG.md            # 版本更新记录
```

## 已知限制

- 悬浮输入只支持标题 + `!1`~`!5` 优先级 + 两个预设胶囊（优先级 / 提醒），没有完整 Quick Add Magic（日期词、`+project`、`*label`）
- 到期日期时间、重复等完整编辑都在 App 的任务详情页里做
- 小米/HyperOS 右侧边缘 48px 是系统返回手势区，从贴边把手往内滑会触发返回 → 展开请长按
- 通知的超级岛 / 实时活动只在 HyperOS / Android 16+ 上生效，其余系统回退为普通高优先级通知
- 后台巡检用 `setInexactRepeating`（省电友好），提醒可能比设定时间晚几分钟；错过 60 分钟内的提醒会在下次巡检补发

## 许可证

MIT，见 [LICENSE](LICENSE)。更新记录见 [CHANGELOG.md](CHANGELOG.md)。
