# 暗幕（Anmu）QA 报告（阶段 8 复测 · 当前结论）

## 阶段 8：v1.2.2 抖音入口直达抖音 App 原生主页（2026-12-31）

- 背景：v1.2.0 / v1.2.1 使用 `https://www.douyin.com/user/<sec_uid>` 链接，部分设备不会由 App Links 截获而停留在浏览器或网页，用户反馈应“跳转到抖音再打开主页”。
- 变更：通过公开用户信息接口取得抖音号 51255705701（昵称 Vesper）的数字 uid `524893981778240`（与 unique_id / sec_uid / nickname 交叉核对；查询脚本 `/root/.codebuddy/artifact/donate/fetch_uid.py`，接口 `/aweme/v1/web/user/profile/other/`）；`Support` 新增 `DOUYIN_UID` 与 `DOUYIN_APP_URL = snssdk1128://user/profile/524893981778240`；`SupportDialog.openDouyinProfile` 改为三级跳转：
  1. `snssdk1128://user/profile/<uid>` 拉起抖音 App 原生主页（Intent 不带 `CATEGORY_BROWSABLE`）；
  2. 捕获 `ActivityNotFoundException` / `SecurityException` 后回退 `https://www.douyin.com/user/<sec_uid>`（带 `CATEGORY_BROWSABLE`）；
  3. 仍失败 → 复制抖音号 51255705701 并 Toast。
  版本 `versionCode 5 / versionName 1.2.2`；README / TESTING / DESIGN 同步。
- 自动化：`:app:testDebugUnitTest :app:assembleDebug :app:assembleRelease :app:lintDebug :app:lintRelease` BUILD SUCCESSFUL（38s）；JUnit 21/21（`SupportTest` 增至 4 项，含 uid 数字格式与原生 scheme 断言）；lint debug/release 均 0 issue。
- Release APK：117,518 字节；SHA-256 `fa338f8ce490b0890f96269685c7765225fe1ff4377ae246388829b0f323362e`；v2 签名通过，证书 SHA-256 与历史版本一致（`e6d4ad41…e0c1f`）；zipalign 16 KB 页对齐通过；`aapt2 dump badging` 确认 `versionCode=5 / versionName=1.2.2`。
- API 31 软件模拟器（`anmu31`）动态验证（期间系统出现一次 system_server 重启与 ImmersiveModeConfirmation，等待恢复并重新拉起应用后完成；属 TCG 模拟器现象，与暗幕无关）：
  1. `adb install -r` 从 v1.2.0 覆盖 v1.2.2 成功（versionCode 5）。
  2. 打开「支持作者」弹窗：显示新抖音号「51255705701」，旧号 `42351991718` 不再出现；弹窗其余元素与二维码正常。
  3. 模拟器未安装抖音：`cmd package resolve-activity -a VIEW -d 'snssdk1128://user/profile/524893981778240'` 返回 `No activity found`；点击抖音号整行后，第一个 Intent 的 `ActivityNotFoundException` 被捕获并回退到 https 链接，系统 `WebViewBrowserActivity` 打开 `https://www.douyin.com/user/MS4wLjABAAAAtaXBwbHIM47sE-LO0Bv68m7IR5Qs50tvUka6j66T7vw`（新 sec_uid），URL 正确；logcat 无 `FATAL EXCEPTION` / `ANR in com.anmu.dimmer` / `WindowLeaked`。
  4. 说明：`snssdk1128://user/profile/<uid>` 仅能由安装了抖音（或支持该 scheme 的抖音系 App）的设备处理，本环境无抖音安装包，无法验证抖音 App 内的页面展示；已验证无抖音时回退路径、scheme 的不可解析行为与 uid/抖音号/昵称一致性。
- 未覆盖：真机安装抖音后点击是否实际进入抖音原生主页（需真机确认）、抖音极速版等其他包名对 `snssdk1128` 的处理。
- 证据：`/root/.codebuddy/artifact/emu8/` 下 `main_v122.png`、`support_dialog_v122.png`、`after_douyin_tap_v122.png`；uid 查询脚本与输出见 `/root/.codebuddy/artifact/donate/fetch_uid.py`。

---

## 阶段 7：v1.2.1 抖音号更新（2026-12-31）

- 变更：`Support.DOUYIN_ID` 由 `42351991718` 改为 `51255705701`；`Support.DOUYIN_SEC_UID` 更新为 `MS4wLjABAAAAtaXBwbHIM47sE-LO0Bv68m7IR5Qs50tvUka6j66T7vw`，对应主页链接 `https://www.douyin.com/user/MS4wLjABAAAAtaXBwbHIM47sE-LO0Bv68m7IR5Qs50tvUka6j66T7vw`。数据来源：`https://www.iesdouyin.com/web/api/v2/user/info/?unique_id=51255705701` 返回昵称 `Vesper`、`unique_id=51255705701`、上述 `sec_uid`（记录于 `/root/.codebuddy/artifact/donate/douyin_user_new.json`）。版本 `versionCode 4 / versionName 1.2.1`；README / TESTING / DESIGN 同步（阶段 6 记录保留 v1.2.0 时的旧号，属于历史记录）。
- 自动化：`:app:testDebugUnitTest :app:assembleDebug :app:assembleRelease :app:lintDebug :app:lintRelease` BUILD SUCCESSFUL（49s）；JUnit 19/19；lint debug/release 均 0 issue。
- Release APK：117,474 字节；SHA-256 `a707ee5fa2f01cb3ddc76d4fbc5934adbacb18ae5c09851b676eb1667396064e`；v2 签名通过，证书 SHA-256 与历史版本一致（`e6d4ad41…e0c1f`）；zipalign 16 KB 页对齐通过；`aapt2 dump badging` 确认 `versionCode=4 / versionName=1.2.1`；minSdk 26 / targetSdk 35。
- 静态核对：弹窗仍通过 `Support.DOUYIN_ID` / `Support.DOUYIN_PROFILE_URL` 取数，UI 与跳转逻辑未改；新抖音号仍为 11 位数字（与旧号等宽），无需调整布局；`app/src` 与 README 已无旧号残留（`docs/QA_REPORT.md` 阶段 6 历史记录除外）。
- 范围说明：本轮只改数据常量与版本号，未重复运行模拟器 UI 测试；沿用阶段 6 对弹窗/二维码/回退路径的动态验证结论。
- 证据：`/root/.codebuddy/artifact/donate/douyin_user_new.json`、构建与静态校验输出。

---

## 阶段 6：v1.2.0 支持作者（2026-12-31）

- 变更：主界面主按钮下新增「♡ 支持作者」胶囊入口；新增 `ui/SupportDialog.kt`（代码构建 Dialog）、`core/Support.kt`（抖音号 / 主页链接常量）、`drawable-nodpi/donate_qr.webp`（裁剪后的微信收款码）；`strings.xml` 新增支持作者文案；`MainActivity` 持有弹窗引用并在 `onDestroy` 关闭；`versionCode 3 / versionName 1.2.0`；README/DESIGN/TESTING 同步。
- 自动化：`:app:testDebugUnitTest :app:assembleDebug :app:assembleRelease :app:lintDebug :app:lintRelease` BUILD SUCCESSFUL（45s）；JUnit 19/19（新增 `SupportTest` 2 项）；lint debug/release 均 0 issue。
- Release APK：117,494 字节；SHA-256 `bbbe2e4436d1786d2852d1f0caa79616701eefcc8f95dfe8576b65372500f556`；v2 签名通过，证书 SHA-256 与 v1.0.0/v1.1.0 一致（`e6d4ad41…e0c1f`）；zipalign 16 KB 页对齐通过；`aapt2 dump badging` 确认 `versionCode=3 / versionName=1.2.0`，权限仍为 4 项（无 INTERNET / 无新增权限）；资源表中 `drawable/donate_qr` 指向 `res/eS.webp`（55,528 字节，无损 WebP）。
- 二维码裁剪与可解码性：
  - 源图 745×1014；按暗色像素行/列投影定位二维码本体（x 214–530，y 263–579，317×317），四周外扩 30px 白色静区 → 裁剪框 (184,233)–(561,610) = 377×377；去除了绿色背景、顶部“推荐使用微信支付”、底部微信支付标识与“unknown(**磊)”名称；保留二维码本体（含中心头像与微信支付小标）及白色静区。
  - ZXing-C++ 对源图、裁剪 PNG、无损 WebP（放大的预览亦可）及最终 APK 内 `res/eS.webp` 解码结果一致：`wxp://f2f0NtE2kQA0zY4Bqbz5vV73fJSKr1uIFDN-1o0ipWEXBGxDncf1x0YMuh09B6YnyLQ1`（74 字符，QR，EC Level Q）。
- 抖音入口数据：`https://www.iesdouyin.com/web/api/v2/user/info/?unique_id=42351991718` 返回昵称 `Casual`、`unique_id=42351991718`、`sec_uid=MS4wLjABAAAAvvKHg8GNeVTMjNqXMmsZamPYl_PBCqInxhbLy4qwr2fJPYZRFZWAu7AmbTfaULMB`；主页链接为 `https://www.douyin.com/user/<sec_uid>`。抖音官方 `https://www.douyin.com/.well-known/assetlinks.json` 对 `www.douyin.com` 校验了 `com.ss.android.ugc.aweme`、`com.ss.android.ugc.aweme.lite`、`com.ss.android.ugc.aweme.mobile`（含现有抖音包名），因此已装抖音设备会由系统 App Links 直接拉起抖音打开该主页。由于抖音号不是 scheme 所要求的数字 uid，未使用不稳定的 `snssdk1128://` scheme，避免跳转到空白主页。
- API 31 软件模拟器（`anmu31`，冷启动约 3 分钟）动态验证：
  1. 在已装 v1.1.0（versionCode 2）的模拟器上 `adb install -r` 覆盖 v1.2.0 成功（versionCode 3）。
  2. 主界面正常；UI 树确认新增「♡ 支持作者」（bounds [415,1919][664,2024]，位于主按钮与页脚之间）。
  3. 点击入口：弹窗出现，包含「支持作者」「关闭」、副标题、「微信扫一扫 · 支持作者」「抖音号」「42351991718」「去主页 ›」；截图见 `support_dialog.png`。直接对整屏截图运行 ZXing-C++ 仍可解码出同一 `wxp://…` 链接 → 屏幕上展示的二维码（仅二维码本体）清晰可扫。
  4. 点击抖音号整行：模拟器未安装抖音，系统以 `https://www.douyin.com/user/MS4w…` 唤起 `org.chromium.webview_shell/.WebViewBrowserActivity`（WebView 标题显示完整 URL），验证了链接与 fallback 路径；真机装抖音时的 App Links 直达依赖上述 assetlinks 校验。
  5. 返回应用 → 重新打开弹窗 → 点「关闭」：弹窗关闭，主界面恢复且「♡ 支持作者」仍在；logcat 未见 `WindowLeaked`、`FATAL EXCEPTION`、`ANR in com.anmu.dimmer`。
  6. 收尾：`am force-stop`、`adb emu kill`，无 emulator/qemu 残留；`uiautomator dump` 在 TCG 偶有延迟/旧树，关键状态均以截图、UI dump 重试与 dumpsys/logcat 交叉确认。
- 本轮未覆盖：真机抖音 App Links 实际直达主页、真机微信扫码支付、Android 13–15 上弹窗渲染与刘海/横屏细节（弹窗内容已包在 ScrollView 中并按可用高度限高，横屏预期可滚动）。
- 证据：`/root/.codebuddy/artifact/emu7/` 下 `main_v120.png`、`support_dialog.png`、`support_dialog2.png`、`after_douyin_tap.png`、`main_v120_clean.png`、`browser_after_douyin.png`；`/root/.codebuddy/artifact/donate/` 下原图、裁剪图、变体与抖音用户 JSON。

---

## 阶段 5：v1.1.0 最近任务隐藏（2026-12-27）

- 变更：`AndroidManifest.xml` 的 `MainActivity` 增加 `android:excludeFromRecents="true"`；`app/build.gradle.kts` 升至 `versionCode = 2 / versionName = "1.1.0"`；README / TESTING / DESIGN 同步。
- 自动化：`:app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleRelease :app:lintRelease` BUILD SUCCESSFUL（1m19s）；JUnit 17/17；lint debug/release 均 0 issue。
- Release APK：58,697 字节；SHA-256 `ccb1dfd7ce6fb340b1b003173664feef1ac12d0f87289693fb7893b847d8a389`；v2 签名通过，签名证书 SHA-256 与 v1.0.0 一致（`e6d4ad41…e0c1f`）；zipalign 16 KB 页对齐通过；`aapt2 dump xmltree` 确认 `excludeFromRecents(0x01010017)=true`、`versionCode=2`、`versionName=1.1.0`。
- API 31 软件模拟器（`anmu31`，冷启动 165.8s）动态验证：
  1. 在已装 v1.0.0（versionCode 1）的模拟器上 `adb install -r` 覆盖 v1.1.0 成功 → 同签名升级路径通过。
  2. 从桌面图标启动，主界面正常（表盘、预设、±0.1% 微调、极暗卡片）；`ResumedActivity` 为 `MainActivity`，`Task #28`。
  3. 按 Home → 点导航栏最近任务键打开 Overview：**界面只显示 Settings 卡片，没有「暗幕」卡片**（截图 `r1_overview3.png`）。
  4. 授权悬浮窗后点「开启遮罩」：`AnmuDimOverlay` 窗口 `ty=APPLICATION_OVERLAY`、`alpha=0.5`、`shown=true`；通知为「遮罩运行中 · 50.0%」。
  5. 遮罩运行中按 Home → 打开 Overview：整个 Overview 被遮罩压暗，仍**没有「暗幕」卡片**（截图 `r1_overview_active.png`）；进程仍存活（pid 1805）、`AnmuDimOverlay` 窗口仍在 → 无法从最近任务划掉，遮罩持续。
  6. 从 Overview 经桌面图标（launcher intent）重新打开：显示「遮罩运行中」、主按钮为「关闭遮罩」，且只有同一个 task（#37）→ 可以回到控制界面、不会重复创建任务。
  7. 点「关闭遮罩」：`AnmuDimOverlay` 窗口数量归 0。
  8. `adb emu kill` 退出模拟器，无 emulator/qemu 残留（后台任务退出码 139 为 qemu 被 kill 的信号，属预期）。
- 说明：`dumpsys activity recents` 是 AMS 内部列表，排除任务在不同时机可能仍被列出；是否展示以 Launcher3 Overview 实际界面截图为准（验证时未显示暗幕卡片）。
- 本轮未覆盖：通知栏点击进入（PendingIntent 未改动，v1.0.0 已验证通知按钮与内容意图）、锁屏、Android 13–15、真机触摸与厂商 ROM 最近任务实现差异。
- 证据：`/root/.codebuddy/artifact/emu5/` 下 `r1_launch.png`、`r1_recents.png`、`r1_overview3.png`、`r1_overview_active.png`、`r1_reopen_active.png`、`emu5.log`。

---

## 阶段 4 复测（2026-12-27，原文保留）

- 角色：qa-engineer
- 契约：[DESIGN.md](./DESIGN.md)；手工验收手册：[TESTING.md](./TESTING.md)
- 本轮范围：对编排者修复 P0/P2/P3 后的最新构建做独立复核与 API 31 软件模拟器动态复测（启动、标准/极暗通道、调光交互、触摸穿透、通知按钮、无障碍回落与 P2 回归、旋转/生命周期、停止/强杀清理、Release R8 冒烟），并更新文档。
- 约束遵守：本轮**未修改** `app/src/main/**`、`AndroidManifest.xml`、根/模块构建脚本、`docs/DESIGN.md`；只更新 `docs/` 下文档。

## 阶段 4 复测结论

**P0/P2/P3 修复均已核对：P0、P2 动态验证通过，P3 因 API 31 无通知运行时权限仅做代码静态核对。Debug 与 Release（R8）APK 在 API 31 软件模拟器上完成主流程、极暗通道、无障碍回退/重进位、P2 回归、通知按钮、旋转/Home 生命周期、停止与强杀清理，全部通过。未发现新的应用缺陷，当前版本可交付；API 33–35 及真机物理触摸仍需后续真机验收。**

### 1. 最新构建与自动化复核

| 项目 | 结果 | 证据 |
|---|---|---|
| Debug APK | ✅ | `app/build/outputs/apk/debug/app-debug.apk`，`2026-12-27 19:19:42`，924,118 bytes，SHA-256 `e14d42d4…01ad`；设备安装时间 `19:24:50`，从设备拉取的 base.apk 哈希与本地产物一致 |
| Release APK | ✅ | `app/build/outputs/apk/release/app-release.apk`，`19:19:49`，58,597 bytes，SHA-256 `f4be73d2…13f7` |
| 单元测试 | ✅ | `:app:testDebugUnitTest`：`tests="17" skipped="0" failures="0" errors="0"` |
| Lint | ✅ | 重跑 `:app:lintDebug :app:lintRelease`：`BUILD SUCCESSFUL in 7s`；两份报告均 `No issues found.`（报告文件时间仍为 `19:01:43`，因源码输入未变 Gradle 判定 up-to-date，并非漏跑） |
| Release 静态校验 | ✅（沿用阶段 3，APK 已由编排者重签） | v2 签名、zipalign、清单/权限/四组件/FGS `specialUse`/R8 组件保留此前核验通过；本轮 release 动态冒烟正常 |

### 2. 修复点核对

| 修复项 | 代码核对 | 复测结果 |
|---|---|---|
| **P0** API 31 启动崩溃 | `MainActivity.onCreate` 先 `setupWindow()`、`buildUi()`、`setContentView(rootView)`，之后才调用 `applySystemBarsAppearance()`；方法内使用 `window.insetsController ?: window.decorView.windowInsetsController`，不再在 setContentView 前触碰 `insetsController` | ✅ **通过**：最新 debug 与 release 在 API 31 正常启动并显示完整主界面，无 `FATAL EXCEPTION` / `ANR in com.anmu.dimmer` |
| **P2** 上限降低期间停止/重开会丢失 99.5% desired | `MainActivity.startDim()` 改调 `DimService.requestStart(this)`（不传 explicit level）；`DimService.startDimming()` 对“显式值等于当前被上限夹取的生效值且 `desired > explicitTarget`”跳过覆盖 desired | ✅ **通过**：无障碍关闭 active 79.9% → 关闭遮罩 → 重开遮罩，`Prefs.level_tenths` 仍为 995，重开无脑后自动回到 99.5% 极暗窗口与通知标题（详见 §3 项 8） |
| **P3** 权限弹窗/排队启动期间旋转丢失意图 | `onSaveInstanceState` 保存 4 个排队布尔键（`KEY_START_AFTER_NOTIF` 等），`onCreate` 开头 `restoreQueuedState()` 恢复，`onServiceConnected` 的 `resumeQueuedStartIfNeeded()` 在 `startAfterNotifPermission` 为真时直接续接开启 | ⏳ **仅静态核对通过**：API 31 无 `POST_NOTIFICATIONS` 运行时权限，无法触发该权限排队路径；需 API 33+ 真机/模拟器动态复测 |

### 3. 模拟器动态复测（API 31）

- 环境：无 `/dev/kvm`；`ANDROID_I_WANT_MY_TCG=yes` + `-avd anmu31 -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -accel off -cores 4 -memory 2048`；冷启动到 `sys.boot_completed=1` 用时 **201 秒（约 3 分 21 秒）**（阶段 3 为 323 秒）。
- 噪音：TCG 慢导致 `System UI isn't responding` 弹窗（点 Wait，非本应用）；logcat 中 `FATAL EXCEPTION: AsyncTask #5` 属于系统 `com.android.messaging`，`AndroidRuntime` 行来自 `uiautomator` 启动进程；系统通知 “暗幕 is displaying over other apps” 是 Android 12 悬浮窗 appop 提醒。过滤 `Process: com.anmu.dimmer` / `ANR in com.anmu.dimmer` 均为空。
- 结束清理：已 `adb emu kill`，`ps` 无 qemu/emulator 残留，`adb devices` 为空。
- 截图/证据目录：`/root/.codebuddy/artifact/emu2/`（本轮实际文件名前缀为 `r2_*`，未使用 `round2_*`）。

| # | 测试项 | 结果 | 证据摘要 / 截图 |
|---|---|---|---|
| 1 | 启动（debug） | ✅ 通过 | `am start` 成功，`MainActivity` resumed；UI 含“暗幕/表盘/预设/微调/极暗卡片/开启遮罩”；无应用崩溃/ANR（仅系统噪音）。截图 `r2_01_main.png` |
| 2 | 授权后 UI 状态 | ✅ 通过 | `appops set ... SYSTEM_ALERT_WINDOW allow` 后主按钮“开启遮罩”、状态“未开启”；极暗卡片显示“当前上限 79.9%”“去开启”。`r2_01_main.png` |
| 3 | 开启标准遮罩 | ✅ 通过 | `AnmuDimOverlay`：`ty=APPLICATION_OVERLAY`(2038)、`alpha=0.5`、`(fillxfill)`、flags 含 `NOT_FOCUSABLE NOT_TOUCHABLE NOT_TOUCH_MODAL LAYOUT_IN_SCREEN LAYOUT_NO_LIMITS`；通知标题“遮罩运行中 · 50.0%”；`DimService isForeground=true foregroundId=1001`；截图均值 35.84→14.65。`r2_02_active.png` |
| 4 | 调光交互（预设/微调/表盘） | ✅ 通过 | 预设 75.0%→level 750/alpha 0.75；`−`→749、`+`→750；预设 79.9%→799/alpha 0.799；上限处再 `+` 仍 799 不越界；表盘环点按→400/alpha 0.4、滑动→799/alpha 0.799；`Prefs.level_tenths` 同步持久化。`r2_03_max799.png`、`r2_04_dial.png` |
| 5 | 触摸穿透（标准 79.9%） | ✅ 通过 | 遮罩下启动 Settings 并点击 “Display” 成功进入 `SubSettings`；logcat 无 `Untrusted touch due to occlusion by com.anmu.dimmer`。`r2_05_settings_behind_overlay.png`（注：使用 `adb shell input tap` 合成注入，非真实手指） |
| 6 | 通知按钮（调暗/调亮/关闭） | ✅ 通过（复测修正） | 展开通知后点“调暗”：799→749，标题“遮罩运行中 · 74.9%”，alpha 0.749；重新 dump 获取新坐标后点“调亮”：749→799，标题“遮罩运行中 · 79.9%”，alpha 0.799；点“关闭”：窗口/通知清零、`enabled=false`、level 799 保留、服务退出前台。此前“调亮未生效”为坐标过时/TCG 延迟的测试假象，复测正常。`r2_06_notif_panel.png`、`r2_06b_notif_expanded.png`、`r2_06c_after_stop.png` |
| 7 | 极暗通道 | ✅ 通过 | 设置 `enabled_accessibility_services` 后 `dumpsys accessibility` 显示已绑定；UI 显示“极暗模式已解锁”、上限 99.5%、预设 50/80/90/95/99；设 99.0% 开启后窗口 `ty=2032`(TYPE_ACCESSIBILITY_OVERLAY)、`alpha=0.99`、`appop=NONE`、通知“极暗遮罩 · 99.0%”，截图均值 0.058 / 最大 2；`+` 至 99.5% 时 `Prefs=995`、alpha 0.995、通知“极暗遮罩 · 99.5%”、截图均值 0.034 / 最大 1，再 `+` 仍 995；99.5% 下点击 Settings “Display” 成功进入 `SubSettings`（截图均值 0.975 / 最大 1），无 `Untrusted touch` 日志。`r2_08_now.png`、`r2_09_preset99.png`、`r2_10_extreme_active.png`、`r2_11_extreme_995.png`、`r2_12_settings_under995.png` |
| 8 | 无障碍关闭回落 + 重开恢复 + P2 回归 | ✅ 通过 | 关闭无障碍：窗口自动迁移 `ty=APPLICATION_OVERLAY` alpha 0.799（仍 active，无崩溃），通知“遮罩运行中 · 79.9%”，`Prefs.level_tenths=995` 保留，UI 显示 79.9% / “关闭遮罩” / 去开启；重开无障碍自动回到 `ty=2032` alpha 0.995、通知“极暗遮罩 · 99.5%”。P2 场景：无障碍关闭 active 79.9% → 点“关闭遮罩”（win=0/notif=0，`enabled=false, level_tenths=995`）→ 点“开启遮罩”（`ty=APPLICATION_OVERLAY` alpha 0.799，通知“遮罩运行中 · 79.9%”，`Prefs.level_tenths=995` 未被覆盖）→ 重开无障碍自动回 `ty=2032` alpha 0.995、通知“极暗遮罩 · 99.5%”、Prefs 995。`r2_13_fallback_ui.png`（以及 `app_fallback.xml`、`app_p2a.xml`） |
| 9 | 旋转 / 生命周期 / Home | ✅ 通过 | 竖→横（`user_rotation=1`）：显示 2400×1080、ROTATION_90，`MainActivity` 重建且根布局 `scrollable=true [0,0][2274,1080]`，内容居中不裁切；横→竖恢复 1080×2400。遮罩 active 时旋转：窗口 token 保持 `1e18a1b`，alpha 0.799 在横/竖屏保持、服务继续前台、通知标题不变；按 Home 后遮罩保留，返回 App 后 resumed 且绑定恢复；全程无 FATAL/ANR/WindowLeaked/ServiceConnectionLeaked。`r2_14_landscape_inactive.png`、`r2_15_landscape_active.png` |
| 10 | 停止清理 / 强杀 | ✅ 通过 | 点“关闭遮罩”：`AnmuDimOverlay` 计数 0、通知 0、服务不再前台（Activity 仍绑定）、`enabled=false`、level 799 保留、UI 回“未开启/开启遮罩”。再次开启后 `am force-stop com.anmu.dimmer`：窗口 0、通知 0、进程与服务均无、无崩溃。`r2_16_stopped_ui.png` |
| 11 | Release APK（R8/shrinkResources） | ✅ 通过 | 卸载 debug 后安装 release 并启动：主界面显示正常、无崩溃/ANR；开启标准遮罩 `ty=2038` alpha 0.5、通知“遮罩运行中 · 50.0%”、前台服务正常，关闭后 win=0/notif=0；开启无障碍后显示“极暗模式已解锁”（`r2_18_release_ext.png`），极暗遮罩 `ty=2032` alpha 0.5、通知“极暗遮罩 · 50.0%”，关闭后清理干净。`r2_17_release_main.png` |

### 4. 新发现问题与异常

**本轮未发现新的应用级缺陷（无新增 P0–P3）。** 复测过程中的异常均为环境/测试工具现象，已排查确认：

1. **`uiautomator dump` 树偶发陈旧**：启用本应用 AccessibilityService 后，`uiautomator dump` 有时仍返回解锁前节点（如 79.9%/未解锁），而 `screencap` 已显示“极暗模式已解锁/上限 99.5%”；以截图和 `dumpsys` 为准，非 UI 未刷新缺陷（debug 与 release 均出现同样现象并截图确认）。
2. **通知“调亮”初次未生效**：因 TCG 慢/通知展开后布局变化，沿用了旧坐标；重新展开并 `uiautomator dump` 获取新坐标后点击成功（749→799），非应用缺陷。
3. **`am force-stop` 会清空 `enabled_accessibility_services`**：Android 平台行为，复测时需重新写入无障碍设置；非应用问题。
4. **系统噪音日志**：`com.android.messaging` 的 `FATAL EXCEPTION`、SystemUI ANR、`uiautomator` 的 `AndroidRuntime` 启动日志、系统 appop 提醒通知均不属于本应用；`Process: com.anmu.dimmer` 与 `ANR in com.anmu.dimmer` 均为空。
5. **Lint 报告文件时间早于 APK**：源码未变、Gradle 判定任务 up-to-date；重跑 `BUILD SUCCESSFUL` 且报告均 0 issue。如 CI 需要刷新时间戳可加 `--rerun-tasks`。

### 5. 残余风险与未动态覆盖项

- **Android 版本差异**：API 33+ `POST_NOTIFICATIONS` 运行时权限允许/拒绝与权限请求排队旋转（P3 仅静态核对）、API 34+ FGS `specialUse` 权限/重启、API 35 edge-to-edge、API 26–30 旧版上限 99.5% 与通知渠道路径未动态覆盖。
- **物理触摸**：触摸穿透使用 `adb shell input tap` 合成注入，已验证 InputDispatcher 路由且无 `Untrusted touch` 日志，但不能完全替代真机手指测试。
- **快捷设置磁贴**：`TileService` 点击/状态同步未动态测试（系统日志 `Couldn't find tile ...` 因默认未添加到 QS 面板）；静态与 Lint 已核验。
- **其他**：`START_STICKY` 进程被杀/重启恢复、锁屏/重启、真实无悬浮窗权限 UI 流程未动态覆盖，建议按 [TESTING.md](./TESTING.md) 在真机（API 33+/35）补测。
- **交付判断**：阶段 4 在 API 31 上修复验证与主流程全部通过，无阻塞问题，**可交付**；上述未覆盖的版本/物理触摸项作为发布前真机验收清单保留。

---

# 附录：阶段 3 历史报告（结论已被阶段 4 取代）

## 1. 总结论

**构建、单元测试、Lint 与 Release 静态产物全部通过；但动态冒烟发现 Android 12（API 31）启动即崩溃的 P0 缺陷，当前版本不能视为可发布/可验收。**

| 项目 | 状态 | 关键结果 |
|---|---|---|
| `:app:clean :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleRelease :app:lintRelease` | ✅ 通过 | `BUILD SUCCESSFUL in 9s`（100 tasks，EXIT=0，缓存命中 48） |
| JVM 单元测试（`DimMathTest.kt`） | ✅ 通过 | 17 tests / 0 failures / 0 errors / 0 skipped；上一轮 `formatPercent` 夹取问题已修复 |
| Lint debug & release | ✅ 通过 | 两份报告均 `No issues found`（0 errors / 0 warnings） |
| Debug APK | ✅ 产出 | `app/build/outputs/apk/debug/app-debug.apk` = 887,832 bytes（约 868 KB） |
| Release APK | ✅ 产出 | `app/build/outputs/apk/release/app-release.apk` = 58,281 bytes（约 57 KB），v2 签名验证通过、zipalign 通过 |
| 清单 / 权限 / 四组件 / FGS / XML / 图标 / R8 | ✅ 通过 | 详见 §2；四个 manifest 组件类在 release dex 中保留 |
| API 31 软件模拟器安装与启动 | ❌ **失败（P0）** | 安装成功，但 `MainActivity` 启动即 `NullPointerException` 崩溃，见 §3 |
| 真机/模拟器动态验收（A–H） | ⏳ 未完成 | 因启动崩溃被阻断；仅完成安装、权限授予（`SYSTEM_ALERT_WINDOW`）与启动失败复现 |

## 2. 构建与 APK 静态核验

### 2.1 环境（复核）

- JDK 20（`/root/.sdkman/candidates/java/current`，Zulu 20.28+85-CA）、Gradle wrapper 8.11.1、`GRADLE_USER_HOME=/opt/gradle-home`、Android SDK `/opt/android-sdk`（platform-35、build-tools 35.0.0、platform-tools 37.0.3）。
- 构建命令（全部成功）：

```bash
cd /workspace/anmu
export JAVA_HOME=/root/.sdkman/candidates/java/current
export ANDROID_HOME=/opt/android-sdk ANDROID_SDK_ROOT=/opt/android-sdk
export GRADLE_USER_HOME=/opt/gradle-home
./gradlew :app:clean :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleRelease :app:lintRelease --no-daemon
```

### 2.2 Release APK 校验结果

- **zipalign**：`zipalign -c -v 4 app-release.apk` → `Verification succesful`。
- **签名**：`apksigner verify --verbose --print-certs` → `Verifies`；APK Signature Scheme **v2 = true**（v1=false、v3=false），1 个 signer，非 debug 证书（`CN=Anmu Screen Dimmer`）。minSdk 26 支持 v2，签名有效。未在报告中记录任何口令或密钥路径。
- **badging**：`package com.anmu.dimmer`，versionCode 1 / versionName 1.0.0，minSdk **26**，targetSdk **35**，compileSdk 35，label `暗幕`，launchable `com.anmu.dimmer.ui.MainActivity`。
- **权限（仅 4 项，无 WAKE_LOCK/网络/定位等）**：`SYSTEM_ALERT_WINDOW`、`FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_SPECIAL_USE`、`POST_NOTIFICATIONS`。
- **清单（release 二进制 XML 树核对）**：
  - `MainActivity`：exported=true，launchMode=1（singleTop），theme=`@style/Theme.Anmu`，windowSoftInputMode=0x10，LAUNCHER filter。
  - `DimService`：exported=false，stopWithTask=false，`foregroundServiceType=0x40000000`（specialUse），含 `<property android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE" android:value="Persistent user-controlled screen dimming overlay">`。
  - `DimAccessibilityService`：exported=true，permission=`BIND_ACCESSIBILITY_SERVICE`，AccessibilityService intent-filter，meta-data 指向 `@xml/accessibility_service_config`。
  - `DimTileService`：exported=true，permission=`BIND_QUICK_SETTINGS_TILE`，QS_TILE intent-filter，meta-data `ACTIVE_TILE=false`，label/icon 存在。
  - `application`：allowBackup=false，`dataExtractionRules` 与 `fullBackupContent` 均存在且指向保留的 `@xml` 资源。
- **无障碍配置（APK 内 XML 核对）**：`accessibilityEventTypes=0x20`（typeWindowStateChanged）、`accessibilityFeedbackType=0x10`、`accessibilityFlags=0x1`、`notificationTimeout=1000`、`canRetrieveWindowContent=false`；无手势能力声明。
- **资源与图标**：`mipmap-anydpi/ic_launcher` 与 `ic_launcher_round` 为 adaptive-icon，含 background/foreground/**monochrome**；drawable `ic_launcher_foreground/monochrome`、`ic_tile`、4 个通知图标与 `xml/accessibility_service_config`、`backup_rules`、`data_extraction_rules` 均存在于 release APK；47 条字符串保留；APK 共 25 个条目、1 个 dex、无 native 库。
- **R8 / dexdump / mapping**：
  - `classes.dex` 中四个 manifest 组件类保留原名：`com.anmu.dimmer.ui.MainActivity`、`com.anmu.dimmer.service.DimService`、`com.anmu.dimmer.accessibility.DimAccessibilityService`、`com.anmu.dimmer.tile.DimTileService`；`seeds.txt` 中四组件均在列。
  - `mapping.txt`：`DimDialView -> c.b`（保留使用）、`DimService$LocalBinder -> a.f`、`DimService$DimState -> a.e` 等内部类正常混淆；`DimMath`、`Prefs` 为纯 object 已被内联/移除（项目无反射，安全）。
  - 资源收缩保留了所有被引用的图标、字符串、主题与 xml；release 未出现缺资源/组件被删问题。

## 3. 模拟器动态验证（实际执行）

### 3.1 环境与过程

- 本机无 `/dev/kvm`（`emulator -accel-check`：`/dev/kvm is not found`）。额外安装：`emulator` 37.3.10.0、`system-images;android-31;default;x86_64`，创建 AVD `anmu31`（medium_phone，1080×2400 / 420dpi，2048MB）。
- 直接 `-accel off` 首次启动被模拟器拒绝（提示需要硬件加速或设置 `ANDROID_I_WANT_MY_TCG=yes`）。
- 加 `ANDROID_I_WANT_MY_TCG=yes` 强制 TCG 软件模拟后成功启动：
  - 启动参数：`-avd anmu31 -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -accel off -cores 4 -memory 2048 -no-metrics`
  - `sys.boot_completed=1` 用时 **323 秒（约 5 分 23 秒）**；整个模拟器会话约 9 分 48 秒，按预算停止并清理（`adb emu kill`，无残留 qemu，`adb devices` 为空）。
  - TCG 极慢导致启动后出现 **System UI 无响应** 弹窗（系统组件、非 `com.anmu.dimmer`），手动点 Wait 关闭；这属于模拟器性能伪影，不计入应用缺陷。
- 截图证据：`/root/.codebuddy/artifact/emu/initial.png`（启动初期 SystemUI ANR 弹窗）、`/root/.codebuddy/artifact/emu/after_wait.png`（回到桌面）、`/root/.codebuddy/artifact/emu/main.png`（应用崩溃后）。

### 3.2 实际执行的项目与结果

| 步骤 | 结果 | 说明 |
|---|---|---|
| `adb install -r app-debug.apk` | ✅ 成功 | `Streamed Install / Success` |
| `pm grant ... POST_NOTIFICATIONS` | N/A（API 31） | Android 12 尚无该运行时权限，报 `Unknown permission`，非应用问题；API 33+ 通知权限路径未测 |
| `appops set com.anmu.dimmer SYSTEM_ALERT_WINDOW allow` | ✅ 成功 | `appops get` 返回 `allow` |
| 启动 `MainActivity` | ❌ **P0 崩溃** | 清除 SystemUI 干扰后重试启动，捕获 `FATAL EXCEPTION`（见下方堆栈）；进程退出，无界面 |
| 遮罩/触摸/通知/磁贴/无障碍/旋转/强杀/重启等 | ⏳ 未测 | 因 Activity 启动崩溃阻断；改用 shell 直接启动未导出的 `DimService` 被系统拒绝（`Requires permission not exported from uid 10105`），未获得服务层冒烟结果 |

**崩溃堆栈（关键摘录，API 31 / debug APK）**：

```
E AndroidRuntime: FATAL EXCEPTION: main
E AndroidRuntime: Process: com.anmu.dimmer, PID: 2650
E AndroidRuntime: java.lang.RuntimeException: Unable to start activity ComponentInfo{com.anmu.dimmer/com.anmu.dimmer.ui.MainActivity}:
    java.lang.NullPointerException: Attempt to invoke virtual method
    'android.view.WindowInsetsController com.android.internal.policy.DecorView.getWindowInsetsController()'
    on a null object reference
E AndroidRuntime: Caused by: java.lang.NullPointerException: ...
E AndroidRuntime:   at com.android.internal.policy.PhoneWindow.getInsetsController(PhoneWindow.java:3914)
E AndroidRuntime:   at com.anmu.dimmer.ui.MainActivity.setupWindow(MainActivity.kt:250)
E AndroidRuntime:   at com.anmu.dimmer.ui.MainActivity.onCreate(MainActivity.kt:133)
```

- 触发链：`onCreate` 第 133 行先调用 `setupWindow()`，直到第 137 行才 `setContentView(rootView)`。`setupWindow()` 第 250 行执行 `window.insetsController?.setSystemBarsAppearance(...)`；API 31 的 `PhoneWindow.getInsetsController()` 在 DecorView 尚未创建（`mDecor == null`）时直接解引用内部 `DecorView` 抛出 NPE。Kotlin 的 `?.` 无法拦截 getter 内部抛出的 NPE。
- 影响：**Android 12（API 31）实测启动即崩溃**，所有 UI/服务功能不可用；同一调用顺序在 API 30+ 上均不安全（本轮仅实测 API 31，API 30/32–35 需修复后逐版本复测）。
- 修复建议（由编排者执行，QA 未改主代码）：将 `window.insetsController?.setSystemBarsAppearance(...)` 移到 `setContentView(rootView)` 之后（例如 `onCreate` 中 setContentView 后调用，或拆分为 `applyBarsAppearance()`）；也可在 decor 就绪后使用 `window.decorView.windowInsetsController` / `decorView.post { ... }`。`setDecorFitsSystemWindows(false)`、透明状态栏/导航栏颜色等前置调用在 API 31 实测未崩溃，但建议把窗口外观设置统一整理为「content 前安全属性 + content 后 controller」并复测 API 30–35 与 API 26–29。

## 4. 静态代码审计（不依赖运行的结论）

### 4.1 已核对通过项

- **单窗口/窗口参数**（`OverlayController.kt:164-192`）：一个 `View` + 一个窗口；flags 含 `NOT_FOCUSABLE | NOT_TOUCHABLE | NOT_TOUCH_MODAL | LAYOUT_IN_SCREEN | LAYOUT_NO_LIMITS`；无 `FLAG_DIM_BEHIND`；`PixelFormat.TRANSLUCENT` + 纯黑背景；用 `LayoutParams.alpha` 控浓度；`title=AnmuDimOverlay`；API 28/30 cutout 模式；API 30+ `setFitInsetsTypes(0)`；切换 host 时先 `hide()` 再 `addView`，同 host 仅 `setAlpha`（epsilon 0.0005）。
- **通道选择**（`OverlayHosts.kt`）：`accessibilityHostOrNull()` 仅当 `activeInstance != null` 返回 `TYPE_ACCESSIBILITY_OVERLAY`、trusted、max=995；否则 `standardHostOrNull()` 需 `canDrawOverlays` 且 `safeStandardMaxTenths(InputManager.maximumObscuringOpacityForTouch, true)` >0；API<31 返回 995；`standardMaxTenths` 对异常/NaN 有处理；无障碍优先且只解析单 host。
- **Context/生命周期**：Overlay `WindowManager` 与 `View` 均使用 host 自身 context；hide 释放 View 与 host 引用；`DimAccessibilityService.onUnbind/onDestroy` 清理 `activeInstance` 并通知 `DimService` 重算；静态 `DimService.instance` 仅 `onDestroy` 清理并判等。
- **desired/effective 模型**（`DimService.kt`）：`desiredTenths` 唯一持久化并保留高期望值；`reconcileHost()` 在上限下降时只夹紧可见 `levelTenths`（如 99.5→79.9），不覆盖 desired；上限恢复后按 desired 恢复；`applyUserLevel` 在 `target == levelTenths` 时提前返回，避免上限处 `+5%` 覆盖期望值；`onCreate`/`peekState`/`tileSnapshot` 均从 Prefs 推导。
- **FGS 5 秒契约**：`onStartCommand` 首件事即 `promoteToForeground()`；API 34+ 使用三参 `startForeground(..., FOREGROUND_SERVICE_TYPE_SPECIAL_USE)`；失败路径 `stopSelf` 并清理；`ACTION_STOP`、失败清理、`START_STICKY` null intent、无 host 停止逻辑完整；`stopForeground(STOP_FOREGROUND_REMOVE)` 与 `onDestroy` 清理完备。
- **通知/PendingIntent**（`DimService.kt:461-569`）：channel `anmu_status` IMPORTANCE_LOW、无声音/震动/角标、`setShowWhen(false)`/ongoing/onlyAlertOnce/CATEGORY_SERVICE/VISIBILITY_PUBLIC；点击打开 `MainActivity`（SINGLE_TOP|CLEAR_TOP）；三个 action 使用唯一 requestCode（10/11/12/13），全部 `FLAG_UPDATE_CURRENT | FLAG_IMMUTABLE`；通知更新经 120ms 节流，激活/停用/切换立即刷新；无动画循环、无 WAKE_LOCK。
- **Activity 绑定生命周期**：`onStart` bind / `onStop` unbind 成对；`binder` 可空保护；`removeListener` 异常捕获；`refreshHost` onResume 重算；权限请求排队（`startAfterNotifPermission`/`startWhenBound`/`requestInFlight` + 超时兜底 900/1500ms）主流程正确；释放时清理 handler callbacks；核心代码无硬编码用户文案。
- **磁贴**：`onStartListening` 读取 `tileSnapshot` 更新 state/label/icon/subtitle/contentDescription；`onClick` 在 active 或 canStart 时 `requestToggle`，返回 false/不可启动则打开 `MainActivity`；API 34+ 使用 `startActivityAndCollapse(PendingIntent)`，旧版走受抑止的 legacy 分支；`requestListeningState` 组件名正确；整百分比变化才刷新。
- **资源/无障碍**：文本占位符与调用参数匹配（Lint 0）；无障碍描述明确不读屏/不处理事件/不申请手势；`backup_rules.xml`、`data_extraction_rules.xml` 与 `allowBackup=false` 一致；Android 15 edge-to-edge 通过 `decorFitsSystemWindows(false)` + `OnApplyWindowInsetsListener`（含 cutout/系统栏）处理，背景全屏；无 EditText 不需要 IME inset。
- **性能**：`DimDialView.onDraw` 复用 Paint/Matrix/RectF/Shader，无对象分配；只有值/尺寸变化/拖动时 `invalidate()`；`BackdropLayout.onSizeChanged` 才创建 shader；无计时器/动画循环/常驻 Handler 任务（除 120ms 通知节流与请求超时）。

### 4.2 发现的问题（按严重级）

| 级别 | 问题 | 位置 | 说明与建议 |
|---|---|---|---|
| **P0 阻塞** | API 31 启动即崩溃：`window.insetsController` 在 DecorView 创建前调用 | `MainActivity.kt:133`（`setupWindow()`）、`:250`、`:137`（`setContentView` 之后） | 见 §3.2；Android 12 实测必现；修复方式：把 `insetsController.setSystemBarsAppearance` 移到 `setContentView` 之后或 decor 就绪后再调用，随后至少复测 API 30–35。 |
| **P2 中/低** | 上限降低期间经 App 停止再开启会丢失已记住的 99.5% 期望值 | `MainActivity.kt:75, 717-729, 1105`；`DimService.kt:216-218` | 复现：极暗 99.5% 激活 → 关闭无障碍服务（自动迁移 79.9%，服务 desired=995、Prefs=995，但 UI `applyState` 把本地 `desiredLevelTenths` 设为生效值 799）→ 点主按钮停止 → 再点开启（`requestStart(this, 799)` 作为显式 extra）→ `DimService.startDimming` 把 desired 覆盖写成 799 → 之后重开无障碍，上限 99.5% 但强度停留在 79.9%（磁贴 toggle 路径因不传 extra 可保留 995，形成不一致）。建议：显式 start 的 level 等于当前上限/生效值且服务 desired 高于它时不覆盖 desired；或向 UI 暴露 desired；并为此场景补测试。非崩溃，但违反“上限暂时降低不覆盖用户意图”。 |
| **P3 低** | 通知权限弹窗/排队启动期间旋转屏幕会丢失用户点击“开启”的意图 | `MainActivity.kt:79-85, 174-198, 209-226, 1074-1090` | 相关排队字段仅在 Activity 实例内存在，未保存到 `onSaveInstanceState`；旋转后新实例 `startAfterNotifPermission/awaitingNotifPermission=false`，`onRequestPermissionsResult` 直接返回（不崩溃，但需再点一次按钮）。建议用 Bundle 保存 pending 标志并在恢复时续接/去重。 |

### 4.3 残余风险 / 需真机确认项

- **API 30–35 全版本复测**：本轮只完成 API 31 的实机级模拟器启动；修复 P0 后必须重新验证 API 26–29 旧路径和 API 33–35（通知权限、FGS specialUse、edge-to-edge）。
- **Release 特有**：v2-only 签名在 minSdk 26 合法；`mipmap-anydpi` 中的 `<monochrome>` 在 Android 8–12 上依赖平台忽略未知标签（预期安全），建议在 Android 11/12 真机看一眼启动图标；R8 组件/资源本轮核验未发现问题，修复 P0 后需重新构建并复核 mapping。
- **UI 极端字体缩放/小屏**：`buildFineRow()` 的横向固定按钮+文案无权重/换行策略，较大字体缩放叠加小屏时存在文案被挤压/裁切风险；本轮无法动态验证，建议纳入真机 F3/F4 验收。
- **`standardMaxTenths == 0` 的异常设备**：`MainActivity` 主按钮在 `!canStart` 时一律显示“授予悬浮窗权限”并跳转悬浮窗设置，即使权限已授予；极罕见设备需改引导文案/路径。
- **真实触摸穿透/InputDispatcher、通知栏、磁贴、锁屏/重启、强杀**：静态与平台约束核对通过，但无有效运行验证，均须按 [TESTING.md](./TESTING.md) §4 完成。

## 5. 文档与证据

- 已更新 `docs/TESTING.md`：补充软件模拟器（无 KVM + TCG）启动方法/耗时/已知 SystemUI ANR 说明，以及本轮发现的回归测试注意点（P0 启动崩溃后的复测顺序、权限弹窗旋转、上限降低后的期望值保留）。
- 证据文件（均在项目外）：
  - `/root/.codebuddy/artifact/emu/initial.png`、`after_wait.png`、`main.png`
  - `/root/.codebuddy/artifact/qa3-build.log`（本轮构建日志）
  - `/root/.codebuddy/artifact/emulator-tcg.log`、`/root/.codebuddy/artifact/emu-boot.log`（模拟器启动日志）
  - `/root/.codebuddy/artifact/release-manifest.txt`、`release-resources.txt`（release 清单与资源核对输出）
- 交付提醒：`keystore.properties`、`local.properties`、`.gradle/`、`.kotlin/`、`build/` 均已在 `.gitignore` 中；当前目录非 git 仓库，若手工打包源码请明确排除前两者及任何密钥库文件。
- 模拟器 AVD `anmu31` 与 SDK 包 `emulator` / `system-images;android-31;default;x86_64` 保留在 SDK/用户目录供修复后复测；所有 emulator/qemu 进程已停止。

## 6. 给编排者的下一步

1. **必须先修 P0**：调整 `MainActivity.setupWindow()` 中 `window.insetsController` 的调用时机（`setContentView` 之后或 decor 就绪后），不改构建配置即可。
2. 重新执行（构建 + 单测 + Lint + Release）并在至少 API 31/35（及 API 26/33 若可得）上重跑冒烟；当前版本在 API 31 上连界面都进不去。
3. 修复后按 [TESTING.md](./TESTING.md) §4 完成 A–H；重点验证启动、主按钮开启/关闭、窗口 alpha/type/flags、触摸穿透、通知与权限拒绝、磁贴、无障碍迁移及 §4.2 的 P2/P3 回归场景。
4. 如接受 P2/P3 不修，需在发布说明/风险评估中记录；P0 不可豁免。
