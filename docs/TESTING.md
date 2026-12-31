# 暗幕（Anmu）测试指南 · v1.0

> 适用源码：`/workspace/anmu`。设计契约见 [DESIGN.md](./DESIGN.md)，验收记录见 [QA_REPORT.md](./QA_REPORT.md)。
> 本环境已装好工具链，但**没有 Android 真机、也没有 `/dev/kvm`**（已安装 emulator 37.3.10.0 与软件 AVD `anmu31`，可用 TCG 极慢启动，见 §5）；第 4 节完整真机项仍需在有设备的环境执行（阶段 4 已在 API 31 软件模拟器上完成主流程与修复复测，详见 QA_REPORT.md）。

---

## 1. 工具链与固定环境变量

| 组件 | 路径 | 版本 |
|---|---|---|
| JDK | `/root/.sdkman/candidates/java/current`（= `20.fx-zulu`） | OpenJDK 20 |
| Android SDK | `/opt/android-sdk` | platform-35 / build-tools 35.0.0 / platform-tools 37.0.3 / cmdline-tools 12.0 |
| Gradle wrapper | 项目内 `./gradlew`（由 wrapper 下载） | Gradle 8.11.1 |
| Gradle 独立缓存 | `/opt/gradle-home` | 已预热 AGP 8.7.3 / Kotlin 2.0.21 依赖 |
| Gradle 发行版（备用直跑） | `/opt/gradle-8.11.1/bin/gradle` | Gradle 8.11.1 |

**重要：** 系统 `~/.gradle/init.gradle` 有坏脚本（`mavelCentral()` 拼写错误），会让默认 Gradle 构建失败。
所有命令统一使用：

```bash
export JAVA_HOME=/root/.sdkman/candidates/java/current
export ANDROID_HOME=/opt/android-sdk
export ANDROID_SDK_ROOT=/opt/android-sdk
export GRADLE_USER_HOME=/opt/gradle-home
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"
```

- 不要用系统 Gradle 9.8.2 跑本项目（与 AGP 8.7.3 不兼容）。
- `/opt/gradle-home/init.gradle` 是空文件（干净）。
- 项目根 `local.properties` 已写 `sdk.dir=/opt/android-sdk`（被 `.gitignore` 忽略，不入源码包）。
- 项目 wrapper：`gradlew`（可执行）、`gradlew.bat`、`gradle/wrapper/gradle-wrapper.jar`、`gradle/wrapper/gradle-wrapper.properties`（`distributionUrl` 指向 `gradle-8.11.1-bin.zip`）。

自检：

```bash
cd /workspace/anmu
java -version                      # 20
./gradlew --version                # Gradle 8.11.1 + JVM 20
aapt2 version                      # /opt/android-sdk/build-tools/35.0.0/aapt2
apksigner --version
zipalign 2>&1 | head -1
adb version
```

> 若 AGP 在当前 JDK 20 下出现工具链告警/失败，把 `JAVA_HOME` 切到 JDK 17 重试（`JAVA_HOME` 需 ≥17；AGP 8.7 官方推荐 JDK 17）。

---

## 2. 构建与自动化检查

```bash
cd /workspace/anmu

# Debug APK + JVM 单元测试 + Lint（验收必须全绿）
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug

# Release（R8 + shrinkResources；未配置 keystore.properties 时回退 debug 签名）
./gradlew :app:assembleRelease :app:lintRelease

# 仅单元测试（快速回归）
./gradlew :app:testDebugUnitTest
```

产物与报告：

| 项 | 路径 |
|---|---|
| Debug APK | `app/build/outputs/apk/debug/app-debug.apk` |
| Release APK | `app/build/outputs/apk/release/app-release.apk` |
| 单元测试报告 | `app/build/reports/tests/testDebugUnitTest/index.html` |
| Lint 报告 | `app/build/reports/lint-results-debug.html`、`app/build/reports/lint-results-release.html` |
| R8 mapping | `app/build/outputs/mapping/release/mapping.txt` |

单元测试为纯 JVM（JUnit 4，仅覆盖 `DimMath` 纯函数，不引用 Android 类、不使用 Robolectric/AndroidX）。
`app/src/test/java/com/anmu/dimmer/core/DimMathTest.kt` 覆盖常量、`clamp`、`alphaFor`、`formatPercent`（含 Locale 独立性）、`safeStandardMaxTenths` 全部契约边界。

R8 构建后建议检查（防止组件/资源被误删）：

```bash
$ANDROID_HOME/build-tools/35.0.0/aapt2 dump badging app/build/outputs/apk/release/app-release.apk | head -30
$ANDROID_HOME/build-tools/35.0.0/aapt2 dump permissions app/build/outputs/apk/release/app-release.apk
$ANDROID_HOME/build-tools/35.0.0/aapt2 dump xmltree app/build/outputs/apk/release/app-release.apk --file AndroidManifest.xml > /tmp/r8-manifest.txt
grep -nE "MainActivity|DimService|DimAccessibilityService|DimTileService|foregroundServiceType|PROPERTY_SPECIAL_USE|accessibilityservice|QS_TILE|BIND_" /tmp/r8-manifest.txt
$ANDROID_HOME/build-tools/35.0.0/apksigner verify --verbose --print-certs app/build/outputs/apk/release/app-release.apk
$ANDROID_HOME/build-tools/35.0.0/zipalign -c -v 4 app/build/outputs/apk/release/app-release.apk | tail -3
```

确认合并后清单包含 `MainActivity`、`DimService`、`DimAccessibilityService`、`DimTileService`、无障碍配置 meta-data、QS tile meta-data、FGS `foregroundServiceType=0x40000000` + `PROPERTY_SPECIAL_USE_FGS_SUBTYPE`，且权限仅 4 项（无 `WAKE_LOCK` 等额外权限）；`apksigner` 应 `Verifies`，`zipalign` 应 `Verification succesful`；mapping/dexdump 中四个组件类名保留。

---

## 3. 真机安装与日志采集

```bash
adb devices
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.anmu.dimmer/.ui.MainActivity
adb logcat -c                 # 每轮测试前清日志
# 另开终端持续抓全量日志（含崩溃缓冲区）
adb logcat -b all -v threadtime > anmu_logcat.txt
```

建议测试矩阵（至少覆盖）：

| 设备/系统 | 用途 |
|---|---|
| Android 12+（优先 13/14/15，API 31–35） | 双通道、79.9% 上限、通知权限、受限设置、FGS specialUse |
| Android 8–11（API 26–30，至少一台或模拟器） | 标准通道直达 99.5%、旧版权限/磁贴行为 |

测试记录请写入 `QA_REPORT.md`（设备型号、系统版本、ROM、结果、日志摘要）。

---

## 4. 手工验收 Checklist

> 在每项前记录设备/系统版本；失败项保留 `logcat` 片段与复现步骤。涉及 `adb` 的命令按需替换设备序列号（`-s <serial>`）。

### A. 首次启动与权限流程

- [ ] **A1 初始界面**：冷启动进入 `MainActivity`，深色主题无白闪；默认强度显示 `50.0%`（或上次保存值）；无悬浮窗权限时主按钮文案为“授予悬浮窗权限”，不崩溃、无 ANR。
- [ ] **A2 悬浮窗授权**：点击主按钮跳系统“显示在其他应用上层”页；授权返回后按钮变为“开启遮罩”（或直接可开启）；拒绝/返回不崩溃且状态仍为待授权。
- [ ] **A3 通知权限（Android 13+）**：首次点“开启遮罩”时请求 `POST_NOTIFICATIONS`：
  - 允许：遮罩生效且通知栏出现常驻通知；
  - 拒绝：再次测试拒绝路径——**遮罩与前台服务仍须正常启动运行**，不因缺少通知权限而拒绝启动/崩溃；通知不显示可接受。可用 `adb shell dumpsys activity services com.anmu.dimmer` 确认服务处于前台（`isForeground=true`）。
- [ ] **A4 极暗模式卡片（Android 12+、未开无障碍）**：卡片显示当前上限 `79.9%` 并说明触摸安全限制；有“解锁 99.5%”按钮；点击跳转系统无障碍设置（或厂商无障碍页），无设置页时不崩溃（Toast/回退）。
- [ ] **A5 无障碍开启与受限设置**：在无障碍设置中启用“暗幕 · 极暗遮罩”：
  - 服务描述不含“读取屏幕内容/手势”等误导性权限说明；
  - Android 13+ 侧载安装若开关灰色，按提示走“应用信息 → 右上角菜单 → 允许受限制的设置”后可启用（界面应有引导说明）；
  - 返回 App 后卡片显示极暗模式已解锁（上限 `99.5%`），不要求再次授权。
- [ ] **A6 权限撤销（运行中）**：遮罩运行于标准通道时，到系统设置关闭“显示在其他应用上层”（或 `adb shell appops set com.anmu.dimmer SYSTEM_ALERT_WINDOW deny`）。预期：不能残留黑屏遮罩/幽灵通知；服务停止或收敛；再次打开 App 显示“授予悬浮窗权限”，无崩溃。恢复时执行 `adb shell appops set com.anmu.dimmer SYSTEM_ALERT_WINDOW allow` 或系统 UI 开启。
  - 注：部分系统撤销 appop 会直接杀进程，属正常；重点验证下次启动状态干净、不崩溃、无残留窗口。
- [ ] **A7 无障碍关闭（运行中，极暗通道）**：设置中关闭无障碍服务（或重启无障碍开关）：
  - 若仍有悬浮窗权限：自动迁移到标准通道，上限降为 `79.9%`（或设备标准上限），超过部分被夹紧并同步到通知/界面；黑屏程度立即变化但仍可触摸、仅一个遮罩窗口；
  - 若已无悬浮窗权限：自动停用并停止服务，清除 `enabled` 标记，通知/遮罩移除；
  - 重新开启无障碍：迁移回极暗通道，上限恢复 `99.5%`，不残留旧窗口、不崩溃。
- [ ] **A8 权限被拒/找不到设置页**：点击“解锁 99.5%”遇 Activity 不存在/厂商拦截时捕获异常并 Toast，不崩溃。
- [ ] **A9 权限弹窗/排队启动期间旋转（回归）**：Android 13+ 首次点“开启遮罩”弹出通知权限框时旋转屏幕，再允许/拒绝权限：应继续完成开启或至少保留可重试状态（当前实现已知会丢失本次点击意图，需复测是否修复）；同理验证 `bindService` 尚未连接时旋转/返回后排队开启是否续接。弹窗期间不崩溃、不重复开启。

### B. 双通道与触摸穿透（核心）

- [ ] **B1 标准通道上限（Android 12+）**：未开无障碍时，界面最大只能到 `79.9%`（读取系统 `maximumObscuringOpacityForTouch=0.8` 计算），拖到端点/尝试超限均被夹在 `79.9%`。
- [ ] **B2 标准通道上限（Android 8–11）**：无需无障碍即可调到 `99.5%`，遮罩明显变暗且触摸正常；极暗卡片不强行引导无障碍。
- [ ] **B3 极暗通道上限与覆盖**：开启无障碍后调到 `99.5%`：屏幕极暗；遮罩覆盖状态栏、导航栏、输入法区域（下拉状态栏、弹出键盘观察边缘无未压暗条带）；刘海/挖孔屏全覆盖；旋转后仍全覆盖。
- [ ] **B4 单窗口**：任意时刻仅一个遮罩窗口：
  ```bash
  adb shell dumpsys window windows | grep -c AnmuDimOverlay
  ```
  预期为 `1`（切换通道、旋转、调节过程中均成立）。
- [ ] **B5 窗口属性抽查**：在 `adb shell dumpsys window windows` 中找到 `AnmuDimOverlay`，确认存在 `NOT_TOUCHABLE`、`NOT_FOCUSABLE`、`NOT_TOUCH_MODAL`、`LAYOUT_IN_SCREEN`、`LAYOUT_NO_LIMITS`，窗口类型为应用悬浮窗或无障碍悬浮窗；不出现 `DIM_BEHIND`/`dimAmount` 主导调光。标准 Android 12+ 窗口 alpha 不超过 ~0.799（极暗通道可达 0.995，具体打印格式随系统版本）。
- [ ] **B6 触摸穿透（标准 79.9% 与极暗 99.5% 各测一遍）**：打开任意其他应用（如设置、浏览器、信息、地图）：
  - 点击按钮、滑动列表、拖动进度条/旋钮、软键盘打字均正常响应；
  - 多点触控（双指缩放图片/地图）正常；
  - 遮罩层自身不可点击、不抢焦点、不阻挡输入法；
  - 上述操作后检查 logcat **无** `Untrusted touch due to occlusion` 且无 app 相关的输入丢弃。
- [ ] **B7 关闭遮罩后触摸**：用户关闭后遮罩立即消失，触摸/亮度恢复正常；窗口中不再有 `AnmuDimOverlay`。

### C. 主界面交互

- [ ] **C1 主表盘**：拖动/点按改变强度实时生效（遮罩同步变化，不节流遮罩）；吸附 0.5%；中心区域不响应误触；拖到两端可到 `0.0%` / 当前上限；松手后数值与服务状态一致；触摸取消不卡手势。
- [ ] **C2 预设胶囊**：按当前上限展示合理档位；当前值命中时高亮，未命中不高亮；点击立即生效并同步遮罩/通知。
- [ ] **C3 微调**：`−0.1%` / `+0.1%` 每次 0.1%；到达 0 或 max 时对应按钮禁用态清晰；快速连点不越界、不崩溃。
- [ ] **C4 无障碍语义**：TalkBack/无障碍扫描可读出滑块数值与操作说明；支持滑动调节（±0.5% 或 ±1%）；控件触控目标 ≥48dp；各按钮有可读描述。
- [ ] **C5 连续拖动压力**：快速来回拖 10 秒以上：无 ANR、无崩溃、内存不持续增长、遮罩跟手；通知刷新被节流（不刷屏/不卡顿），松开后通知数值为最终值。
- [ ] **C6 空闲静默**：交互停止后界面静止，无动画循环/定时器刷新（可用 `adb shell dumpsys gfxinfo com.anmu.dimmer` 或 CPU 占用粗略观察），无持续 logcat 噪声。

### D. 通知

- [ ] **D1 常驻通知**：激活后出现低重要性常驻通知（无声音/震动/角标、不可划掉、不显示时间戳）；标题含通道状态与百分比（如 `遮罩运行中 · 95.0%` / `极暗遮罩 · 99.5%`）。
- [ ] **D2 通知按钮**：`−5%` / `+5%` 每次调整 50 个千分点，遮罩即时变化、到边界夹紧、通知百分比更新；`关闭` 立即移除遮罩与通知并停服。反复快速点按不崩溃、不产生重复通知。
- [ ] **D3 点击通知本体**：打开 `MainActivity`（若已在前台不堆叠重复实例），界面值/状态与当前一致。
- [ ] **D4 通知权限拒绝时**：Android 13+ 拒绝通知权限后服务仍可运行、遮罩有效；无法从通知栏关闭时可通过 App/磁贴关闭。
- [ ] **D5 通知唯一性**：开启/关闭/切换通道多次后，通知栏中只有一条“暗幕”通知；无通知残留（`adb shell dumpsys notification --noredact | grep -i anmu` 辅助检查）。

### E. 快捷设置磁贴

- [ ] **E1 添加磁贴**：编辑快捷设置中可找到“暗幕”磁贴并添加；未授权/未激活时显示未激活态。
- [ ] **E2 无权限点击**：未授权且 `canStart=false` 时点击磁贴 → 打开 `MainActivity` 进入授权流程，不崩溃、不静默失败。
- [ ] **E3 授权后一键开关**：点击磁贴开启 → 遮罩与通知出现、磁贴变为激活态（展开面板或下次打开面板可见，API 29+ 副标题显示当前百分比）；再点关闭 → 遮罩/通知移除、磁贴未激活。
- [ ] **E4 状态同步**：在 App 内或通知里开关/调节后，快捷设置面板重新展开时磁贴状态与副标题同步；整百分比变化时磁贴刷新（API 29+ 重点验证副标题）。
- [ ] **E5 后台启动受限回退**：在 Android 14/15 上从磁贴发起开启若被系统拦截（`requestToggle` 返回 false），应回退打开 `MainActivity` 而非无反应/崩溃；从磁贴关闭始终成功。

### F. 旋转、小屏、横屏、字体缩放

- [ ] **F1 旋转**：遮罩激活时连续旋转横/竖屏：遮罩始终铺满全屏、无残影/黑边、触摸穿透正常、仅一个遮罩窗口、无崩溃；通知与界面百分比保持一致。
- [ ] **F2 主界面旋转**：旋转过程中不崩溃、不重建重复绑定/重复监听；状态保留；按钮可用性正确。
- [ ] **F3 字体缩放**：系统字体调至最大/最小，主界面无文字截断、重叠、按钮不可见。
- [ ] **F4 小屏/横屏/分屏**：小屏或横屏下 `MainActivity` 可滚动（ScrollView + fillViewport），不裁切、不重叠，底部主按钮可达；全面屏手势/刘海区域内容不被遮挡（edge-to-edge 内边距正确）；表盘可正常拖动。
  - 可选模拟：`adb shell wm size 720x1280 && adb shell wm density 320`（测试后务必 `adb shell wm size reset && adb shell wm density reset`）。
- [ ] **F5 锁屏/解锁**：遮罩激活时亮屏/锁屏/解锁，状态正常、无崩溃；锁屏界面是否被压暗不作强制要求，但不得导致触摸失效或服务异常。

### G. 关闭、最小化、强杀、重启与恢复

- [ ] **G1 用户关闭三路径**：分别从 App 主按钮、通知“关闭”、磁贴关闭：遮罩立即移除、通知清理、服务停止（`adb shell dumpsys activity services com.anmu.dimmer` 无运行记录）、`enabled=false`、`level_tenths` 保留；再次打开保持上次强度且处于关闭态。
- [ ] **G2 返回桌面/划掉任务卡**：遮罩激活时按 Home、再从上个任务列表划掉暗幕：服务与遮罩必须继续运行（`onTaskRemoved` 不停止）；通知仍在；从通知/桌面重新打开 App 状态正确。
- [ ] **G3 强杀（force-stop）**：`adb shell am force-stop com.anmu.dimmer` → 遮罩/通知/服务消失；再次打开 App 不崩溃、不自动残留窗口；显示上次强度且为关闭态；可正常重新开启。
- [ ] **G4 系统进程回收恢复（START_STICKY）**：在可 root/userdebug 设备或模拟器上，遮罩激活时杀掉应用进程（如 `adb shell kill -9 <pid>`，或以系统方式回收进程），观察服务是否以 null intent 重启：
  - 因系统原因死亡时不得主动把 `enabled` 清 false；
  - 重启后若仍有可用 host，应恢复遮罩、前台通知与磁贴，强度 clamp 到当前上限；若不可用则清 `enabled` 并停止，不崩溃/不 ANR；
  - 普通量产机若无法稳定复现，记录为“代码审查项 + 有条件设备验证”。
- [ ] **G5 重启设备**：遮罩激活时重启手机。清单**未声明** `BOOT_COMPLETED` 接收器，因此重启后不自动启动遮罩/服务属预期（但不应崩溃、不应有残留通知）。解锁后打开 App：界面按实际状态显示关闭态并可一键恢复到已保存强度（新强化值不得超过当前上限）。重启后 logcat 无 `FATAL EXCEPTION` / `ANR in com.anmu.dimmer`。
- [ ] **G6 异常场景收敛**：连续快速切换开关（App 按钮/磁贴/通知交替）10 次以上：无崩溃、无 ANR、最多一个遮罩窗口/一条通知；通知与界面最终状态一致。
- [ ] **G7 上限降低后的期望值保留（回归）**：极暗 99.5% 激活 → 系统设置关闭无障碍（自动回落到标准通道 79.9%，服务应保留 desired=99.5%）→ 在 App 点主按钮关闭，再点开启 → 重新开启无障碍：观察强度是否恢复 99.5%（当前实现中 App 显式 `requestStart(desired=79.9)` 会把期望值覆盖为 79.9%；磁贴开关路径应保留 99.5%）。同时核对通知/磁贴/界面数值与遮罩 alpha 一致，且不崩溃。

### H. 稳定性、日志与资源检查

每轮完整测试结束后：

```bash
# 1) 崩溃/ANR/未信任触摸/FGS 超时关键字（预期均为空）
adb logcat -b all -d -v threadtime | grep -E \
  "FATAL EXCEPTION|ANR in com.anmu.dimmer|Untrusted touch|ForegroundServiceDidNotStartInTimeException|Context.startForegroundService\(\) did not then call Service.startForeground"

# 2) 服务与前台状态
adb shell dumpsys activity services com.anmu.dimmer | grep -E "DimService|isForeground|foregroundId|startRequested"

# 3) 最近 ANR / 崩溃记录（预期无 anmu 条目）
adb shell dumpsys activity lastanr | grep -i anmu
adb shell dumpsys dropbox --print 2>/dev/null | grep -i "com.anmu.dimmer" | tail -20

# 4) 内存占用（单遮罩 View，应保持轻量且无持续增长）
adb shell dumpsys meminfo com.anmu.dimmer | grep -E "TOTAL|Native Heap|Dalvik Heap"
```

- [ ] **H1** 上述关键字检查为零命中（`Untrusted touch` 若由其他应用引起需区分；暗幕不得触发）。
- [ ] **H2** 启动/切换/通知调整时无 ANR 弹窗；FGS 在 5 秒内进入前台（系统无 `ForegroundServiceDidNotStartInTimeException`、无 `RemoteServiceException`）。
- [ ] **H3** 合并后的 APK 权限仅含：`SYSTEM_ALERT_WINDOW`、`FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_SPECIAL_USE`、`POST_NOTIFICATIONS`（及系统/库自动合并项需逐项核对，不应有 `WAKE_LOCK`、网络、定位等）。
- [ ] **H4** 静态审查项（并记录到 QA_REPORT）：FGS 5 秒契约与早退清理、权限撤销/无障碍开关迁移、静态实例清理、Activity 绑定生命周期、PendingIntent flags/requestCode 唯一、窗口 flags/alpha、R8 后组件保留、节流仅作用于通知/磁贴。
- [ ] **R1 最近任务隐藏（v1.1.0）**：从桌面图标启动 → 按 Home 回桌面 → 打开最近任务：不应出现「暗幕」卡片（`adb shell dumpsys activity recents | grep -i com.anmu.dimmer` 无结果）；点状态通知或桌面图标能重新打开控制界面（不重复建任务）；遮罩在后台保持运行，清理其他任务后未中断。
- [ ] **R2 支持作者（v1.2.0+）**：主界面显示「♡ 支持作者」；弹窗内二维码只含二维码本体与白色静区（无绿色背景、顶部标题、底部标识与名称文字），微信「扫一扫」可扫；点击抖音号 51255705701 整行优先拉起抖音 App 原生主页（`snssdk1128://user/profile/524893981778240`），未安装抖音时用浏览器打开主页，都不可用时复制抖音号并提示；关闭/返回后无 WindowLeaked。

---

## 5. 已知环境限制与模拟器说明

- **无 `/dev/kvm`、无真机**。阶段 3 曾在 API 31 上发现 `MainActivity.setupWindow` 的 `window.insetsController` 在 `setContentView` 前调用导致启动崩溃（P0）；编排者已修复，**阶段 4 在 API 31 上用软件模拟器完成复测**：Debug/Release 启动正常，标准/极暗遮罩、调光、触摸穿透、通知按钮、无障碍回落与 P2 回归、旋转、停止/强杀清理均通过（详见 [QA_REPORT.md](./QA_REPORT.md) 阶段 4）。API 33–35 与真机物理触摸仍需真机补测。
- 本机可用的**软件模拟器方式**（无 KVM，很慢但可启动；AVD 名 `anmu31`，API 31 default x86_64）：

  ```bash
  export ANDROID_HOME=/opt/android-sdk ANDROID_SDK_ROOT=/opt/android-sdk
  export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"
  ANDROID_I_WANT_MY_TCG=yes emulator -avd anmu31 \
    -no-window -no-audio -no-boot-anim -no-snapshot \
    -gpu swiftshader_indirect -accel off -cores 4 -memory 2048 -no-metrics
  ```

  实测要点：不加 `ANDROID_I_WANT_MY_TCG=yes` 会直接报错退出；冷启动到 `sys.boot_completed=1` 约 **3 分 21 秒–5 分 23 秒**（阶段 4 为 201s，阶段 3 为 323s）；TCG 过慢会弹 **System UI isn't responding**（系统组件 ANR，不是 `com.anmu.dimmer` 的问题），点 Wait 后再操作；总模拟器时间建议控制在 10–12 分钟内，结束用 `adb emu kill` 并确认无残留 qemu/emulator 进程。操作后等待 2–5 秒再抓状态；通知/布局变化后应重新 `uiautomator dump` 取新坐标再点击。API 31 没有 `POST_NOTIFICATIONS` 运行时权限，`pm grant` 报 `Unknown permission` 属预期；该路径需 API 33+ 验证。
- **TCG + 无障碍时的 UI 抓取**：启用本应用 `DimAccessibilityService` 后，`uiautomator dump` 可能返回陈旧节点树（例如仍显示 79.9% 未解锁），而 `screencap` 已显示“极暗模式已解锁”；UI 状态以截图 + `dumpsys window/notification` 为准，必要时稍等后重试。
- **系统副作用/测试隔离**：`adb shell am force-stop com.anmu.dimmer` 会同时清空 `enabled_accessibility_services`（Android 平台行为），复测极暗通道需重新写入无障碍设置并等待 `dumpsys accessibility` 出现绑定服务；Release APK 与 Debug 签名不同，安装 release 前需先 `adb uninstall com.anmu.dimmer`。
- **日志噪音区分**：软件模拟器上 `com.android.messaging` 的 `FATAL EXCEPTION`、SystemUI ANR、`uiautomator` 自身的 `AndroidRuntime` 启动日志、系统某应用的 “暗幕 is displaying over other apps” appop 提醒均非本应用崩溃/缺陷；以 `Process: com.anmu.dimmer`、`ANR in com.anmu.dimmer` 为准（阶段 4 复测均为空）。
- API 31 上 shell 无法直接启动未导出的 `DimService`（`Requires permission not exported`）；服务操作应通过 Activity/通知按钮完成，不要用 `am start-foreground-service` 绕行。
- 纯 JVM 单测只验证 `DimMath`；窗口合成、`InputDispatcher` 触摸穿透、FGS 计时、通知、磁贴、无障碍迁移与系统权限流等只能真机/有效模拟器验证，**不得用静态审查代替真机结论**。
- 阶段 4 复测已覆盖项与未动态覆盖项（API 33+ 通知权限、API 34 FGS、API 35 edge-to-edge、API 26–30、磁贴、物理触摸）见 [QA_REPORT.md](./QA_REPORT.md) 阶段 4。
