# 暗幕 · Anmu

**Android 屏幕极暗遮罩调光工具** —— 在屏幕上叠加一层可控的纯黑遮罩，把画面压到比系统最低亮度还暗。任意调节、最高 **99.5%**、release 包仅 **117 KB**，无 root、无广告、不联网。

[![License](https://img.shields.io/badge/License-MIT-orange.svg)](LICENSE)
[![Android](https://img.shields.io/badge/Android-8.0%2B-3ddc84.svg?logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7f52ff.svg?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![APK](https://img.shields.io/badge/APK-117%20KB-goldenrod.svg)](../../releases/latest)

<p align="center">
  <img src="docs/screenshots/main.png" width="290" alt="暗幕主界面：环形表盘、预设胶囊与 0.1% 微调">
  &nbsp;&nbsp;
  <img src="docs/screenshots/active-799.png" width="290" alt="遮罩运行中：上限 79.9%">
</p>

## 简介

「暗幕」的做法很纯粹：在屏幕最上层盖一层纯黑遮罩，只调整窗口自身的透明度来改变遮罩强度，**不修改系统亮度设置**，也不改色温、不依赖硬件背光。

- 只有一屏界面、一个前台服务和一个遮罩窗口；
- **无 AndroidX、无第三方运行时库**（仅 Kotlin 标准库 + Android 平台 API）；
- release 包经 R8 混淆与资源收缩后约 **117 KB**；
- 界面静态自绘，无动画循环、无定时轮询，常驻内存占用低。

适合夜间睡前、暗光环境，或单纯想把屏幕压得"比系统最低亮度还暗一点"的场景。

## 特性

- **最近任务隐身**：不出现在后台任务卡片中——遮罩常驻，但任务列表保持干净、不会被误划掉；从桌面图标、状态通知或快捷设置磁贴随时回到控制界面
- **支持作者**：主界面底部的「♡ 支持作者」可打开裁剪到二维码本体的微信收款码，或点击抖音号一键前往作者抖音主页（完全自愿）
- **任意调节**：0.1% 精度微调、270° 环形表盘（拖动按 0.5% 吸附）、预设胶囊（最高 99.5% 时提供 50 / 80 / 90 / 95 / 99 / 99.5%）、通知栏「−5% / +5% / 关闭」、快捷设置磁贴
- **双通道调光**
  - **标准通道**：普通应用悬浮窗，Android 12+ 最高 **79.9%**（Android 8–11 可达 99.5%），不索取无障碍权限即可使用
  - **极暗通道**：开启「暗幕 · 极暗遮罩」无障碍服务后，使用受信任的系统级遮罩，最高 **99.5%**，触摸照常穿透
- **不读屏、不联网**：应用不申请 `INTERNET` 权限；无障碍服务仅用于承载遮罩窗口，不读取屏幕内容、不处理事件、不申请手势能力，可随时关闭
- **状态可靠**：用户设定与当前生效值分离——权限暂时缺失、无障碍断开或系统限制上限时保留用户设定，恢复后自动回到 99.5%；旋转、分屏/尺寸变化自动适配
- **界面完整**：edge-to-edge、刘海/挖孔、横竖屏、小屏滚动适配；表盘支持无障碍 RangeInfo 与 `ACTION_SET_PROGRESS`
- **隐私友好**：`allowBackup=false`，不参与云备份；偏好数据只保存在本机 `SharedPreferences`

## 截图

| 主界面（未开启） | 遮罩运行中（79.9%） |
| :---: | :---: |
| ![主界面](docs/screenshots/main.png) | ![遮罩运行中](docs/screenshots/active-799.png) |

> 截图来自 Android 12（API 31）模拟器。开启遮罩后画面明显压暗，内容仍可辨认、触摸可正常穿透。

## 安装

### 直接安装

从 [Releases](../../releases/latest) 下载 `anmu-v1.2.2-release.apk`，传到 Android 8.0 及以上设备安装即可。首次安装需允许浏览器或文件管理器「安装未知应用」。

> 已装 v1.0.0 / v1.1.0 / v1.2.0 / v1.2.1 正式版可直接覆盖安装升级（签名一致）；若之前装过调试签名版本，请先卸载，再安装正式签名包。

### 从源码构建

需要 JDK 17+，以及 Android SDK Platform 35、Build-Tools 35.0.0（Gradle Wrapper 会自动下载 Gradle 8.11.1）。

```bash
./gradlew :app:assembleDebug        # 调试包 → app/build/outputs/apk/debug/
./gradlew :app:assembleRelease      # 正式包 → app/build/outputs/apk/release/
./gradlew :app:testDebugUnitTest :app:lintDebug
```

发布签名：在项目根目录放置 `keystore.properties`（`storeFile`、`storePassword`、`keyAlias`、`keyPassword`）；未配置时 release 回退为 debug 签名，仅适合本地试装，请勿用于分发。`keystore.properties` 与 `*.jks` 已列入 `.gitignore`。

## 使用

1. 打开「暗幕」，点 **授予悬浮窗权限**，在系统页面允许“显示在其他应用上层”。
2. 返回后点 **开启遮罩**。屏幕出现遮罩，同时出现一条常驻通知（Android 13+ 首次会请求通知权限，拒绝不影响遮罩运行）。
3. 调节强度：拖动表盘、点预设胶囊、用 **− / +** 以 0.1% 微调，或在通知栏点「调暗 / 调亮」，也可从下拉快捷设置添加「暗幕」磁贴。
4. **想更暗？** 点极暗卡片里的 **去开启**，在系统无障碍列表里启用「暗幕 · 极暗遮罩」，上限即可从 79.9% 提升到 99.5%。
   - 若开关是灰色：进入 应用信息 → 右上角 ⋮ → **允许受限制的设置**（部分系统会这样限制）。
5. 关闭：主界面点 **关闭遮罩**、通知栏点「关闭」，或再次点磁贴。
6. **最近任务里没有「暗幕」卡片**：这是有意设计（`excludeFromRecents`）。按 Home 后遮罩继续常驻；需要调整时点状态通知、桌面图标或快捷设置磁贴即可重新打开，不会产生重复任务。
7. **支持作者**：点主界面底部「♡ 支持作者」，可用微信扫码；点击弹窗里的抖音号整行会优先拉起抖音 App 并直达作者主页（未安装抖音时用浏览器打开）。

## 为什么上限是 99.5%，标准通道又是 79.9%？

- **99.5%**：留 0.5% 作为安全余量，既接近全黑，又保留一点画面可辨识，避免全黑后难以找回操作界面。
- **79.9%（标准通道）**：Android 12+ 对普通应用悬浮窗有触摸安全限制——不透明度超过系统上限（通常为 80%，由 `InputManager.maximumObscuringOpacityForTouch` 给出）时，遮罩区域会被判定为遮挡触摸，点击会被系统拦截，以防点击劫持。本应用把标准通道上限钳制为 `min(0.8, 系统上限) - 0.001`，即 **79.9%**，保证触摸照常穿透。
- **极暗通道**：`AccessibilityService` 提供的 `TYPE_ACCESSIBILITY_OVERLAY` 是系统信任的遮罩类型，不受上述限制，可达 99.5% 且不拦截触摸。这个无障碍服务只做一件事：提供一个受信任的遮罩窗口。

## 权限说明

| 权限 / 服务 | 用途 |
| --- | --- |
| `SYSTEM_ALERT_WINDOW` | 标准通道悬浮遮罩 |
| `FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_SPECIAL_USE` | 常驻前台服务，持有遮罩与状态通知 |
| `POST_NOTIFICATIONS` | Android 13+ 展示遮罩状态通知（可拒绝） |
| 无障碍服务（可选） | 仅承载极暗遮罩窗口：**不读取窗口内容、不处理事件、不申请手势**，可随时关闭 |
| 快捷设置磁贴（可选） | 由系统磁贴框架绑定，仅做开关与强度调整 |

应用**没有** `INTERNET` 权限，也不申请存储、位置、相机、通讯录等任何权限。「支持作者」弹窗同样不申请任何额外权限；抖音主页链接交给系统浏览器或抖音 App Links 打开。

## 工作原理（简述）

- **单遮罩窗口**：一个纯黑、不透明的 `View` 铺满屏幕，只修改窗口级 `LayoutParams.alpha` 调节遮罩强度；同一时刻只有一个遮罩窗口（同 UID 多窗口不透明度会合成，进而在 Android 12+ 触发触摸拦截）。
- **双 host**：优先使用无障碍受信任 overlay（上限 99.5%），否则使用标准应用 overlay（上限 79.9%）；host 变化时自动迁移窗口而无需重启服务。
- **desired / effective 模型**：`desiredTenths` 记录用户意图并持久化，`levelTenths` 是受当前 host 上限钳制后的生效值；上限临时降低不会覆盖用户的 99.5% 设定。
- **前台服务**：`specialUse` 类型前台服务，`START_STICKY`，`stopWithTask=false`；通知按钮以 120 ms 节流合并，避免频繁重建窗口。
- **静态 UI**：主界面与表盘均为代码构建、`onDraw` 自绘，无第三方 UI 库，无动画定时器。

更多细节见 [docs/DESIGN.md](docs/DESIGN.md)。

## 项目结构

```text
anmu/
├── app/src/main/java/com/anmu/dimmer/
│   ├── core/           调光数学、偏好存储与支持作者链接
│   ├── service/        遮罩控制器、host 解析、前台服务
│   ├── accessibility/  极暗受信任遮罩服务
│   ├── tile/           快捷设置磁贴
│   └── ui/             主界面、环形表盘、支持作者弹窗、配色与绘制组件
├── app/src/main/res/   图标、配色、文案、收款二维码、无障碍配置
├── app/src/test/       JUnit 单元测试
├── docs/               设计、测试与 QA 报告
├── gradle/             Gradle Wrapper
├── LICENSE
└── README.md
```

## 验证与已知限制

**已验证**

- 19 个 JVM 单元测试全部通过；debug / release lint 均为 0 issue
- Android 12（API 31）模拟器完成 11 项主流程复测（v1.0.0）：启动与授权、79.9% 标准遮罩、99.5% 极暗遮罩、两种通道下触摸穿透、无障碍开关自动回退与恢复、通知栏三个按钮、表盘/预设/微调与设置持久化、旋转、停止与强杀清理、R8 release 冒烟
- v1.1.0 在 API 31 模拟器补测：从桌面启动后回 Home，最近任务不显示「暗幕」卡片；遮罩运行时切到后台仍无卡片，进程与遮罩窗口保持运行；从桌面图标可重新打开同一控制界面（不重复建任务）；关闭遮罩正常；v1.0.0 可直接覆盖升级
- v1.2.0 在 API 31 模拟器补测：「♡ 支持作者」入口与弹窗打开/关闭正常；弹窗内二维码仅保留二维码本体与白色静区，界面截图可被 ZXing 解码回原微信收款链接；点击抖音号整行会以主页链接唤起系统浏览器（模拟器未装抖音；真机安装抖音时由官方 App Links 路由）；无崩溃或 WindowLeaked
- v1.2.1 仅更换抖音号与主页链接为 51255705701（昵称 Vesper，sec_uid 已重新解析）；单测、lint 与 release 构建通过，弹窗 UI 与跳转逻辑未改动
- v1.2.2 起抖音号入口优先用数字 uid 的原生 scheme `snssdk1128://user/profile/…` 拉起抖音 App 直达主页，`https://www.douyin.com/user/…` 作为未安装抖音时的回退；API 31 模拟器验证（无抖音）会回退到浏览器打开正确主页，界面显示新抖音号，无崩溃
- 签名 release APK（v2 签名，证书与 v1.0.0 相同）体积约 117 KB

**已知限制**

- 尚未在实体真机及 Android 13–15 上完整实测：通知权限弹窗、Android 14+ 前台服务 `specialUse` 行为、Android 15 强制 edge-to-edge、部分厂商 ROM 的无障碍限制或后台清理策略等
- 极暗通道依赖系统允许的受信任遮罩；个别厂商 ROM 的限制可能影响它，此时标准通道始终可用
- 本应用只叠加遮罩，不改变系统亮度；系统级安全界面（某些权限弹窗、安全键盘等）可能位于遮罩之上，这是系统设计
- 最近任务隐藏使用标准的 `android:excludeFromRecents`；极少数定制系统可能在任务卡片或“清理全部”行为上有差异，但不影响前台服务持续遮罩（`stopWithTask="false"`）
- 抖音入口优先使用 `snssdk1128://user/profile/<uid>` 直接打开抖音 App 原生主页（需安装抖音）；未安装抖音时回退到浏览器打开 `www.douyin.com` 主页；都不可用时自动复制抖音号并提示。微信收款码需用微信「扫一扫」
- 若此前装过调试签名版本，正式版无法覆盖安装，需先卸载旧包

更完整的测试步骤与验收清单见 [docs/TESTING.md](docs/TESTING.md)，QA 记录见 [docs/QA_REPORT.md](docs/QA_REPORT.md)。

## 支持作者

如果「暗幕」对你有帮助，可以在应用内点 **♡ 支持作者**：

- **微信**：展示一张裁剪到二维码本体的收款码（仅保留二维码与白色静区，去掉了海报背景、标题与底部标识），用微信「扫一扫」即可
- **抖音**：点击 **抖音号 51255705701** 所在行打开主页——点击后优先通过 `snssdk1128://user/profile/…` 唤起抖音 App 的**原生个人主页**；未安装抖音时回退到浏览器打开同一主页；都不可用时自动复制抖音号并提示
- 支持完全自愿，不影响应用的任何功能；弹窗不联网、不申请额外权限

## 许可

本项目基于 [MIT License](LICENSE) 开源。Copyright © 2026 Casuallw。
