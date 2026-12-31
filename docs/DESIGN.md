# 暗幕（Anmu）设计契约 · v1.0

> 本文件是三个并行工作流（core / ui / qa）的共同契约。所有包名、类名、方法签名、资源命名以此为准；如需偏离，先改本文件并在交付说明里注明。

## 1. 产品目标

- 一个极轻量的 Android 屏幕调光工具：**通过在屏幕上方盖一层纯黑半透明遮罩**降低可见亮度，不改系统亮度设置、不需要 root、不联网、无第三方 SDK。
- 强度 0.0%–99.5%，步进 0.1%，可任意调节；目标是在夜间做到“极致的暗”，同时**所有触摸、滑动、打字必须正常穿透到下层 App**。
- 常驻前台服务 + 常驻通知（可一键关闭/微调）+ 快捷设置磁贴（快速开关）。
- 性能优先：单一全屏纯色 View，无动画循环、无定时器、无 wakelock；内存占用尽量低；R8 压缩资源；APK 尽量小。
- 系统范围：minSdk 26（Android 8.0），targetSdk / compileSdk 35。不使用 AndroidX / Compose / 任何第三方运行时依赖。语言 Kotlin。

## 2. 关键系统约束与“双通道”方案（必须按此实现）

Android 12（API 31）起，不受信任的 `TYPE_APPLICATION_OVERLAY` 窗口如果遮挡不透明度 `LayoutParams.alpha > 0.8`（或同 UID 多个此类窗口合成后 > 0.8），系统 `InputDispatcher` 会丢弃穿透到下层窗口的触摸事件（logcat：`Untrusted touch due to occlusion by ...`）。

因此：

1. **禁止多窗口叠加来突破 80%**。系统会按 UID 合成多个普通悬浮窗的不透明度，两个 0.8 的窗口合成 0.96，触摸会被拦截。运行时只用**一个**遮罩窗口。
2. **禁止用 `FLAG_DIM_BEHIND` / `dimAmount` 做调光**：部分 Android 12+ / 厂商系统会把 Dim Layer 计入不可信遮挡并拦截触摸。
3. **必须用窗口级 `LayoutParams.alpha` 控制遮罩浓度**，`View` 自身是不透明纯黑 `#FF000000`，`PixelFormat.TRANSLUCENT`；不能只改 View alpha（系统安全检查看的是窗口 alpha）。
4. 双通道：
   - **标准通道（默认）**：`TYPE_APPLICATION_OVERLAY`，`alpha` 单窗口安全值 = `min(0.8, InputManager.getMaximumObscuringOpacityForTouch()) - 0.001`（避免浮点边界），即 Android 12+ 通常最高 **79.9%**；Android 8–11 没有该限制，标准通道即可到 **99.5%**。
   - **极暗通道（可选，用户主动开启无障碍服务后生效）**：`TYPE_ACCESSIBILITY_OVERLAY`（`AccessibilityService` 的 context 创建）。它是系统信任的 overlay，不参与上述不透明度拦截，单窗口即可到 **99.5%**，且能覆盖状态栏、导航栏、输入法，触摸照常穿透。无障碍服务只用来承载这个窗口，**不读取屏幕内容、不处理无障碍事件、不申请手势能力**。
   - 解析顺序：无障碍服务在线 → 极暗通道；否则 → 标准通道（需要悬浮窗权限且安全上限 > 0）。同一时刻只存在一个遮罩窗口。
5. 所有遮罩窗口参数必须为：
   - flags：`FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCHABLE | FLAG_NOT_TOUCH_MODAL | FLAG_LAYOUT_IN_SCREEN | FLAG_LAYOUT_NO_LIMITS`；
   - `MATCH_PARENT × MATCH_PARENT`，`gravity = TOP or START`，`x = 0, y = 0`；
   - `PixelFormat.TRANSLUCENT`，`title = "AnmuDimOverlay"`；
   - API 28+：`layoutInDisplayCutoutMode`，30+ 用 `LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS`，28–29 用 `SHORT_EDGES`；
   - 背景纯黑、不可点击、不可聚焦、`importantForAccessibility = NO`、`filterTouchesWhenObscured = true`（防御性，正常不会收到触摸）。
6. API 30+ 可选调用 `setFitInsetsTypes(0)`（若编译可用）并配合 `FLAG_LAYOUT_NO_LIMITS`，确保铺满物理屏幕；实现后需通过编译验证。

## 3. 模块与文件所有权

| 工作流 | 负责文件 |
|---|---|
| 脚手架（已完成，勿改） | 根 `build.gradle.kts`、`settings.gradle.kts`、`gradle.properties`、`app/build.gradle.kts`、`app/proguard-rules.pro`、`AndroidManifest.xml`、`.gitignore`、`docs/DESIGN.md` |
| core-agent | `app/src/main/java/com/anmu/dimmer/core/**`、`service/**`、`accessibility/**`、`tile/**`；`res/values/strings_core.xml`；`res/xml/accessibility_service_config.xml`；`res/drawable/ic_tile.xml`、`ic_notif_*.xml` |
| ui-agent | `app/src/main/java/com/anmu/dimmer/ui/**`；`res/values/strings.xml`、`colors.xml`、`themes.xml`；`res/drawable/ic_launcher_foreground.xml` 及 `ui_*` 资源；`res/mipmap-anydpi-v26/ic_launcher*.xml` |
| qa-agent | SDK/Gradle 工具链（项目外）；`gradlew*`、`gradle/wrapper/**`、`.gitignore` 补充；`app/src/test/**`；`docs/TESTING.md`、`docs/QA_REPORT.md`；不改 main 源码 |

禁止跨所有权修改；发现别人文件有问题，写入你的交付说明由编排者处理。

## 4. 精确 API 契约

### 4.1 `com.anmu.dimmer.core.DimMath`（纯 Kotlin，无 Android 依赖，必须可单测）

```kotlin
object DimMath {
    const val MAX_TENTHS: Int = 995          // 99.5%
    const val DEFAULT_LEVEL_TENTHS: Int = 500
    const val FINE_STEP_TENTHS: Int = 1      // 0.1%
    const val COARSE_STEP_TENTHS: Int = 5    // 0.5%
    const val NOTIFICATION_STEP_TENTHS: Int = 50 // 5%

    fun clamp(tenths: Int, maxTenths: Int = MAX_TENTHS): Int
    fun alphaFor(tenths: Int): Float          // clamp到 0..1000 后 / 1000f
    fun formatPercent(tenths: Int): String    // 例: 995 -> "99.5%", 0 -> "0.0%"，Locale.US 小数点
    fun safeStandardMaxTenths(touchCap: Float?, api31Plus: Boolean): Int
}
```

`safeStandardMaxTenths` 规则：`!api31Plus` → 995；`touchCap` 为 null / NaN → 按 0.8 处理；取 `min(0.8, touchCap.coerceAtLeast(0f))`，减 `0.001f`，`<= 0` → 0，否则 `*1000` 四舍五入取整并 `coerceIn(0, 995)`。例：0.8 → 799；0.75 → 749；0.0 → 0；null → 799。

### 4.2 `com.anmu.dimmer.core.Prefs`

```kotlin
object Prefs {
    fun getLevel(context: Context): Int   // SharedPreferences "anmu_prefs"，key "level_tenths"；默认 500；读时 clamp 0..995
    fun setLevel(context: Context, tenths: Int) // clamp 后 apply()
    fun isEnabled(context: Context): Boolean    // key "enabled"，默认 false
    fun setEnabled(context: Context, enabled: Boolean)
}
```

### 4.3 `com.anmu.dimmer.accessibility.DimAccessibilityService`

```kotlin
class DimAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile var activeInstance: DimAccessibilityService? = null
            private set
        fun isConnected(): Boolean = activeInstance != null
    }
    // onServiceConnected(): activeInstance = this; DimService.onAccessibilityHostChanged()
    // onAccessibilityEvent(): 空实现
    // onInterrupt(): 空实现
    // onUnbind()/onDestroy(): 若 activeInstance === this 则置 null，并调用 DimService.onAccessibilityHostChanged()
}
```

无障碍配置：`res/xml/accessibility_service_config.xml`，`accessibilityEventTypes="typeWindowStateChanged"`、`accessibilityFeedbackType="feedbackGeneric"`、`accessibilityFlags="flagDefault"`、`canRetrieveWindowContent="false"`、`notificationTimeout="1000"`、`description="@string/accessibility_description"`。不要声明手势能力、不要声明读取窗口内容。`strings_core.xml` 必须提供 `accessibility_label`（无障碍列表里的服务名，如“暗幕 · 极暗遮罩”）、`accessibility_description`、`tile_label`（如“暗幕”）、通知相关字符串。

### 4.4 `com.anmu.dimmer.service.OverlayHosts`

```kotlin
data class OverlayHost(
    val context: Context,
    val windowType: Int,
    val trusted: Boolean,
    val maxTenths: Int
)

object OverlayHosts {
    fun standardMaxTenths(context: Context): Int  // 只看系统能力，不检查权限；API31+ 读取 InputManager.maximumObscuringOpacityForTouch 传入 DimMath.safeStandardMaxTenths
    fun standardHostOrNull(context: Context): OverlayHost?  // Settings.canDrawOverlays 且 standardMaxTenths > 0
    fun accessibilityHostOrNull(): OverlayHost?             // activeInstance != null 时: context=service, TYPE_ACCESSIBILITY_OVERLAY, trusted=true, max=995
    fun resolve(context: Context): OverlayHost?             // 先 accessibilityHostOrNull()，再 standardHostOrNull(appContext)
    fun canStart(context: Context): Boolean = resolve(context) != null
}
```

### 4.5 `com.anmu.dimmer.service.OverlayController`

```kotlin
class OverlayController(context: Context) { // 使用 applicationContext 获取 WindowManager
    val isShowing: Boolean
    fun show(host: OverlayHost, alpha: Float): Boolean  // 已显示且同 host(context 同一实例 + windowType 相同) -> 仅 setAlpha；否则先 hide 再 add；任何异常 catch 返回 false 并清理干净
    fun setAlpha(alpha: Float): Boolean                 // 变化 < 0.0005 不调用 updateViewLayout；失败返回 false 并清理
    fun refreshLayout()                                 // 配置变化时用当前 params 调 updateViewLayout，失败忽略/安全清理
    fun hide()                                          // removeViewImmediate，异常吞掉并清空引用；可重复调用
}
```

- `WindowManager` 必须使用 host 自己的 context 获取（无障碍窗口必须用 `AccessibilityService` 的 WindowManager）。
- 复用同一个 `View` 实例，不要在拖条时重建 View；仅在 host 切换时重建窗口。
- 字体缩放/横竖屏切换不应导致窗口残留或崩溃。

### 4.6 `com.anmu.dimmer.service.DimService`

```kotlin
data class DimTileSnapshot(val active: Boolean, val levelTenths: Int, val canStart: Boolean)

class DimService : Service() {
    data class DimState(
        val active: Boolean,
        val levelTenths: Int,
        val maxTenths: Int,
        val overlayPermission: Boolean,
        val extremeAvailable: Boolean,
        val canStart: Boolean
    )
    interface StateListener { fun onStateChanged(state: DimState) }
    inner class LocalBinder : Binder() {
        fun getState(): DimState
        fun addListener(listener: StateListener)   // 仅注册；调用方随后自行 getState()
        fun removeListener(listener: StateListener)
        fun setLevel(tenths: Int): DimState        // clamp 到当前 max；持久化；active 时同步更新遮罩/通知/磁贴；通知监听者；返回最新 state
        fun stepLevel(deltaTenths: Int): DimState  // setLevel(level + delta)
        fun refreshHost(): DimState                // 重新检查权限/无障碍并协调遮罩（inactive 也更新 max/canStart）；返回最新 state
    }
    companion object {
        const val ACTION_START: String   // + optional EXTRA_LEVEL_TENTHS
        const val ACTION_STOP: String
        const val ACTION_TOGGLE: String
        const val ACTION_ADJUST: String  // + EXTRA_DELTA_TENTHS（通知按钮用）
        const val EXTRA_LEVEL_TENTHS: String
        const val EXTRA_DELTA_TENTHS: String
        fun requestStart(context: Context, levelTenths: Int? = null): Boolean
        fun requestStop(context: Context): Boolean
        fun requestToggle(context: Context): Boolean
        fun requestAdjust(context: Context, deltaTenths: Int): Boolean
        fun peekState(context: Context): DimState          // 不创建服务；若实例存在返回实时 state，否则按 Prefs/权限/无障碍在线状态推导（active=false）
        fun tileSnapshot(context: Context): DimTileSnapshot
        internal fun onAccessibilityHostChanged()          // instance?.reconcileHost()
    }
}
```

状态语义：

- `maxTenths`：当前可用 host 的 `maxTenths`；无可用 host 时为 `OverlayHosts.standardMaxTenths(this)`（仅展示用，便于 UI 先调值）。
- `overlayPermission = Settings.canDrawOverlays(this)`；`extremeAvailable = DimAccessibilityService.isConnected()`；`canStart = OverlayHosts.canStart(this)`。
- `levelTenths` 始终 ≤ `maxTenths`；host 能力下降时自动 clamp 并持久化。

`onStartCommand` 规则：

- 每次由 `startForegroundService` 发起的命令，必须在 5 秒内满足前台服务契约：已在后台运行时直接更新通知；否则先 `startForegroundCompat(buildNotification(level))`，再处理动作；若最终未激活成功，必须 `stopForeground(STOP_FOREGROUND_REMOVE)` + `stopSelf()`（允许通知一闪而过，绝不能 ANR）。
- `ACTION_START`：目标 level = extra（若有）或当前 `levelTenths`；解析 host；无 host → 前台契约后停止，不崩溃、`Prefs.enabled=false`。有 host → clamp、`overlay.show(host, alpha)`，成功则 `active=true`、`Prefs.setEnabled(true)`、通知/磁贴/监听者同步；失败则清理并停止。
- `ACTION_STOP`：要求用户主动关闭；移除遮罩、`Prefs.setEnabled(false)`、移除通知、通知监听者/磁贴、`stopSelf()`。
- `ACTION_TOGGLE`：`active` → STOP，否则 START。
- `ACTION_ADJUST`：仅 active 时按 delta 调整（走与 setLevel 相同逻辑）；不 active 时忽略。
- `null` intent（START_STICKY 系统重启）：若 `Prefs.isEnabled` 且可解析 host → 恢复遮罩与前台通知；否则 `Prefs.setEnabled(false)` 并停止。返回 `START_STICKY`。
- 服务被系统杀死时（非用户关闭）不要主动把 `Prefs.enabled` 置 false；用户主动 STOP / 失败 / 权限丢失才置 false。

遮罩变更规则：

- `active && host 变化`（如用户开启/关闭无障碍、撤销悬浮窗权限）→ 重新解析 host：可用则重建/迁移窗口并把 level clamp 到新 max；完全不可用则按“用户不可用”停用并停止服务（清 enabled）。迁移后立即刷新通知、磁贴、监听者。
- 配置变化（`onConfigurationChanged`）→ `overlay.refreshLayout()`（DimService 与 DimAccessibilityService 都可通知；至少 DimService 覆盖）。
- `setLevel` / 通知调整：更新 `overlay.setAlpha`；若返回 false，尝试用当前 host `overlay.show` 一次重建；仍失败 → 停用并停止（清 enabled）。更新通知需节流（约 120ms，可用 Handler postDelayed 合并），但激活/停用/host 切换必须立即更新。磁贴仅在整百分比变化或 active 变化时调用 `DimTileService.requestListeningState`（静态方法，注意组件名 `ComponentName(context, DimTileService::class.java)`）。
- 连续拖动时 `setLevel` 必须同步更新遮罩（不节流遮罩本身），只节流通知/磁贴。
- 监听者回调与所有 Service 方法都在主线程执行；回调用快照遍历并 try/catch 单个 listener，避免 UI 异常拖垮服务。
- `runningInstance` 静态引用仅在 `onCreate` 设置、`onDestroy` 清空（`=== this` 才清），不得泄漏。`onDestroy` 必须 `overlay.hide()`，但不改 `Prefs.enabled`（系统杀死时保留恢复标记；用户主动 STOP 已经清掉）。绑定但未激活的 service 被销毁时 `overlay` 本就为空。
- `onTaskRemoved` 不需要停止服务；不要加 `stopWithTask` 行为。
- 通知：channel id `anmu_status`，IMPORTANCE_LOW，无声音/震动/角标，`setShowWhen(false)`、`setOngoing(true)`、`setOnlyAlertOnce(true)`、`CATEGORY_SERVICE`、`VISIBILITY_PUBLIC`；小图标用 core 的 vector；标题含状态与百分比（如 `遮罩运行中 · 95.0%` / `极暗遮罩 · 99.5%`），点击打开 `com.anmu.dimmer.ui.MainActivity`（`FLAG_ACTIVITY_SINGLE_TOP or FLAG_ACTIVITY_CLEAR_TOP`）；三个 action：调暗 `-50`、调亮 `+50`、关闭。`PendingIntent` 用 `FLAG_UPDATE_CURRENT or FLAG_IMMUTABLE` 且 requestCode 唯一。Android 13+ 即使用户拒绝通知权限，前台服务仍要能运行（不要因权限缺失而拒绝启动）。
- `startForegroundCompat`：API 34+ 用三参 `startForeground(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)`；API 26–33 用两参。minSdk 26，无需兼容更低版本。
- 不申请 `WAKE_LOCK`；不注册任何定时器/动画；除通知节流和磁贴刷新外无常驻 Handler 任务。

### 4.7 `com.anmu.dimmer.tile.DimTileService`

- 继承 `TileService`，`onStartListening` 读取 `DimService.tileSnapshot(this)` 更新磁贴：`state = STATE_ACTIVE / STATE_INACTIVE`，`label = getString(R.string.tile_label)`，API 29+ 设置 `subtitle`（active 时 `DimMath.formatPercent(level)`，否则“点击开启”/“点击授权”）与 `contentDescription`。
- `onClick`：active → `DimService.requestToggle(this)`；inactive 且 `!canStart` → 打开 MainActivity；否则 `requestToggle`。`requestToggle` 返回 false（后台启动受限）时也回退打开 MainActivity。打开方式：API 34+ 用 `startActivityAndCollapse(PendingIntent)`，旧版用已弃用的 `startActivityAndCollapse(Intent)`（`@Suppress("DEPRECATION")`），Intent 指向 `MainActivity` 并带 `FLAG_ACTIVITY_NEW_TASK or FLAG_ACTIVITY_SINGLE_TOP or FLAG_ACTIVITY_CLEAR_TOP`。

## 5. UI 契约（ui-agent）

- `MainActivity`（`com.anmu.dimmer.ui.MainActivity`，继承 `android.app.Activity`，Kotlin，无 AndroidX）。全屏深色打磨级界面，建议单页：
  1. 顶部品牌区：应用名“暗幕” + 一句克制的副标题（如“只压暗画面，不改系统亮度”）；运行状态胶囊（运行中/已关闭）。不要做设置页/多余入口。
  2. 中央主表盘 `DimDialView`：环形 270° 滑轨 + 渐变进度弧 + 发光旋钮；中心超大数字显示当前百分比（0.1% 精度）+ “遮罩强度”小标签。支持点按/环形拖动（0.5% 吸附，拖到端点可到 max）；大圆中心区域不响应以免误触跳动；拖动时 `requestDisallowInterceptTouchEvent(true)`；支持触摸取消；无内存分配型 onDraw（Paint/Path/RectF 复用，文案缓存），只在值/尺寸变化时 invalidate；提供无障碍 RangeInfo、contentDescription、`ACTION_SCROLL_FORWARD/BACKWARD`（±0.5% 或 ±1%）、`ACTION_SET_PROGRESS`；触觉反馈要克制（例如每跨 1% 一次 `CLOCK_TICK`，可用系统设置尊重触觉开关；不强制）。
  3. 预设胶囊一行（可横向滚动）：根据 `maxTenths` 展示合理档位（例如上限 79.9% 时：30.0 / 50.0 / 65.0 / 75.0 / 79.9；上限 99.5% 时：50.0 / 80.0 / 90.0 / 95.0 / 99.0 / 99.5）；当前值命中时高亮；未命中不高亮。
  4. 微调行：`−0.1%` / `+0.1%`（禁用态在 0 / max 时清晰可见），中间小字“精细调节 0.1%”。
  5. 极暗模式卡片（逻辑见下）。 6. 底部主按钮（开启/关闭/授权，逻辑见下）。内容需适配小屏（`ScrollView` + `fillViewport`，不能裁切/重叠）、横屏、刘海/挖孔、Android 15 强制 edge-to-edge（自己处理 WindowInsets 给内容加 padding，背景铺满全屏）。
- 与 Service 交互：
  - `onStart` 里 `bindService(Intent(this, DimService::class.java), conn, BIND_AUTO_CREATE)`；`onServiceConnected` 中 `binder = service as DimService.LocalBinder`、`addListener(listener)`、`applyState(binder.getState())`、启用主按钮。
  - `onStop` 中 `removeListener` + `unbindService`（仅当 bind 成功），置空引用；`onServiceDisconnected` 置空并禁用主按钮。
  - `onResume`：更新权限相关 UI，并 `binder?.refreshHost()`（若尚未绑定，绑定后的 state 已是新状态；同时刷新本地 fallback UI）。不要在 `onResume` 里重复绑定。
  - 初次渲染 fallback 用 `DimService.peekState(this)`。
  - 拖动/预设/微调：立即更新 dial 与文字（乐观 UI），调用 `binder?.stepLevel(...)` / `binder?.setLevel(...)`，并接收回调 `applyState`（幂等）。**注意拖动中收到回调不要把旋钮位置回写打断手势**；以 dial 自身值为准直到手势结束，手势结束后以 state 为准确认。若 binder 暂未连接，先更新本地目标值，连接后 `applyState` 修正；主按钮在绑定前 `isEnabled=false`。
  - 主按钮逻辑：
    - `!state.canStart`（且无权限）：文案“授予悬浮窗权限”，点击用 `Settings.ACTION_MANAGE_OVERLAY_PERMISSION` + `package:` URI 打开（捕获 `ActivityNotFoundException` 回退到无 URI 的 action / Toast）。
    - `state.canStart && !state.active`：文案“开启遮罩”。点击时若 API 33+ 且 `POST_NOTIFICATIONS` 未授予，可先 `requestPermissions`，**无论用户允许还是拒绝，回调后都要继续开启**；随后 `DimService.requestStart(this, 当前 UI 强度)`；返回 false 则 Toast 提示。注意避免权限回调重复触发。
    - `state.active`：文案“关闭遮罩”，点击 `DimService.requestStop(this)`。
    - 请求进行中/未绑定：禁用按钮，避免重复启动；状态回调到达后恢复。
  - 极暗模式卡片逻辑：
    - 若 `state.maxTenths >= 995` 且 `state.extremeAvailable`：展示“极暗模式已解锁 · 最高 99.5% / 触摸照常穿透”完成态，无按钮。
    - 若 `state.maxTenths >= 995` 且 `!state.extremeAvailable`（仅 API<31 会出现）：展示已支持 99.5%，不引导无障碍。
    - 若 `state.maxTenths < 995`：展示“当前上限 xx.x%” + 简短说明：Android 12+ 对普通悬浮窗的触摸安全限制；开启无障碍服务可解锁 99.5%，仅用于承载遮罩，不读取屏幕内容。按钮“解锁 99.5%”打开 `Settings.ACTION_ACCESSIBILITY_SETTINGS`（捕获异常 Toast）。无障碍权限被拒/找不到设置页不能崩溃。若上限 < 995 但 `extremeAvailable` 为 true（极少见，例如 acc 刚被系统解绑的瞬间），按 `maxTenths` 展示并允许再次尝试开启。
    - 无障碍设置页引导文案应包含提示：若无障碍开关为灰色，请到“应用信息 → 右上角菜单 → 允许受限制的设置”（Android 13+ 侧载限制）。可做在卡片说明或点击后的 Toast/说明里，不要用会阻塞流程的 Dialog。
  - 当 `maxTenths` 缩小时（无障碍被关），dial 的当前值若超限应被夹紧并展示服务返回的值；扩大时保留当前值。`DimDialView` 需要 `setMaxTenths(max)` 与 `setLevelTenths(level, fromUser=false)` 之类的 API（细节 ui-agent 定，但必须避免回调风暴/递归）。
- UI 文案与资源：`strings.xml` 放 `app_name`=“暗幕” 与 `ui_` 前缀文案；颜色/主题 `colors.xml`/`themes.xml`，主题名必须 `Theme.Anmu`（parent `@android:style/Theme.Material.NoActionBar`，深色、无 ActionBar、windowBackground 深色防白闪）；提供自适应图标 `@mipmap/ic_launcher` 与 `@mipmap/ic_launcher_round`（`mipmap-anydpi-v26/` XML + `drawable/ic_launcher_foreground.xml`，minSdk 26 全量支持自适应图标，无需 PNG），深色背景 + 暖琥珀色极简“月蚀/夜幕”图形，需在 108dp 画布中央 66dp 安全区内。
- 视觉基调：深空黑蓝背景（#070A0F → #0E131C 纵向渐变 + 极淡径向暖光）、主色暖琥珀/余烬橙（如 #FFB45A → #FF7A3D），文字高对比（主文字 #F4F1EA，次级 #8C94A3），圆角卡片 20–24dp、1dp 微描边（低透明白）。界面要像精致独立应用，不要像系统设置/AOSP demo。所有可点控件最小触控 48dp，提供 ripple/按压态与 `contentDescription`。不要引入任何网络、广告、分析、权限之外的 SDK。
- 界面主线程流畅：不要在主线程做 IO、不要在 onDraw 分配对象；无动画循环（可选用 View 属性动画做一次性的旋钮/状态过渡，但静止后不得持续刷新；为了极致性能，建议完全静态绘制，仅交互时 invalidate）。

## 6. 验收与验证

- `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` 通过；release 构建（R8 + shrinkResources）通过。
- 单元测试覆盖 `DimMath` 边界（clamp、alpha、format、safeStandardMaxTenths 各边界）。
- 静态审查重点：FGS 5 秒契约、无权限/权限撤销/无障碍开关时的迁移与收敛、Service 泄漏、Activity 绑定生命周期、通知 PendingIntent flags/requestCode、触摸穿透参数、99.5% 窗口 alpha、旋转/小屏/横屏布局、R8 后组件不被误删。
- 真机不可用时的验证边界要写清楚（见 docs/QA_REPORT.md）。

## 7. 构建环境（qa-agent 负责准备）

- 本机初始无 Android SDK，有 Java 20 与系统 Gradle 9.8.2（注意：`~/.gradle/init.gradle` 含错误脚本 `mavelCentral()`，不要依赖全局 Gradle 配置；使用独立 `GRADLE_USER_HOME`（如 `/opt/gradle-home`）或清理逻辑）。
- 目标：Android SDK（platform 35、build-tools 35.0.0、platform-tools）安装到 `/opt/android-sdk`；Gradle 8.11.1（与 AGP 8.7.3 兼容）可用；生成项目 wrapper（`gradlew` + `gradle/wrapper/*`）；`local.properties` 指向 SDK（不纳入源码包，仅本机构建用）。
- 构建命令统一带 `GRADLE_USER_HOME=/opt/gradle-home ANDROID_HOME=/opt/android-sdk`。

## 8. v1.1.0 变更：最近任务隐藏（2026-12-27）

- `AndroidManifest.xml` 的 `MainActivity` 增加 `android:excludeFromRecents="true"`；版本升至 `versionCode 2 / versionName 1.1.0`（build 配置）。
- 原因：遮罩由常驻前台服务持有，控制界面不需要留在最近任务卡片中——避免误划掉，也让任务列表更干净。
- 行为约束：
  - 不影响 `launchMode="singleTop"`；`MainActivity` 仍是唯一 Activity 与任务根，因此该标志覆盖整个任务。
  - 不影响 `DimService` 的 `stopWithTask="false"`、`START_STICKY`、host 迁移、窗口 flags/alpha、通知与 QS 磁贴。
  - 回到控制界面的入口保持不变：桌面图标、状态通知内容 Intent、深链/磁贴；从 launcher intent 重新打开复用现有任务，不重复建任务。
- 兼容性：使用标准 manifest 属性，在 Android 8–15 均支持；个别深度定制 ROM 的任务列表实现可能有差异（不阻塞遮罩，只能影响卡片是否展示）。
- 验证：API 31 软件模拟器实测 Overview 不显示「暗幕」卡片（含遮罩运行状态），后台进程与遮罩窗口持续，桌面图标可重新打开同一界面，见 QA_REPORT.md 阶段 5。

## 9. v1.2.0 变更：支持作者（2026-12-31）

- 主界面主按钮与页脚之间新增低干扰的「♡ 支持作者」胶囊按钮；点击打开代码构建的 `SupportDialog`（`android.app.Dialog`，无 AndroidX、无网络、无新增权限）。
- 弹窗内容：
  - **微信收款二维码**：`res/drawable-nodpi/donate_qr.webp`（无损 WebP，377×377，55,528 字节）。来自作者提供的微信收款码海报，按二维码暗色像素包围盒（x 214–530，y 263–579）外扩 30px 白色静区裁剪为 (184,233)–(561,610)，去掉绿色背景、顶部“推荐使用微信支付”、底部微信支付标识与“unknown(**磊)”名称，只保留二维码本体（含中心头像/微信支付小标）与白边。ZXing-C++ 校验裁剪产物可解码为原 `wxp://…` 收款链接。
  - **抖音入口**：展示抖音号 42351991718，整行可点击。使用 `Support.DOUYIN_PROFILE_URL = https://www.douyin.com/user/<sec_uid>`（`sec_uid` 来自该抖音号的公开用户信息）。抖音官方 `assetlinks.json` 已对 `www.douyin.com` 校验 `com.ss.android.ugc.aweme` / `.lite` / `.mobile`，因此已装抖音的设备由系统 App Links 直接拉起抖音打开主页；未安装时由浏览器打开同一主页；`ActivityNotFoundException`/`SecurityException` 时复制抖音号并 Toast。不使用 `snssdk1128://user/profile/…` scheme，因为该 scheme 需要数字 uid，抖音号无法直接使用。
- 布局：弹窗内容放在 `ScrollView` 中；`show()` 后按 `min(screenWidth - 40dp, 360dp)` 设定窗口宽，量测内容高度并钳制到 `screenHeight - 56dp`，内容超长时可滚动（横屏/小屏）；圆角、描边由自绘 `GradientDrawable` 提供，窗口背景透明、`dimAmount 0.72`。
- 生命周期：`MainActivity` 持有 `supportDialog` 引用，再次打开前先关闭旧弹窗，`onDismiss` 清引用，`onDestroy` 中无条件关闭，避免窗口泄漏。
- 版本：`versionCode 3 / versionName 1.2.0`。
- 测试：`SupportTest` 校验抖音号格式与主页 URL；API 31 模拟器动态验证见 QA_REPORT.md 阶段 6。

## 10. v1.2.1 变更：抖音号更新（2026-12-31）

- 应用内抖音号由 `42351991718` 更换为 `51255705701`（公开昵称 `Vesper`）。
- 重新解析主页 `sec_uid`：`MS4wLjABAAAAtaXBwbHIM47sE-LO0Bv68m7IR5Qs50tvUka6j66T7vw`（来自 `https://www.iesdouyin.com/web/api/v2/user/info/?unique_id=51255705701`），`Support.DOUYIN_PROFILE_URL` 随之更新为 `https://www.douyin.com/user/<新 sec_uid>`。
- 跳转策略、弹窗 UI、二维码图片与其余功能均未改变；版本 `versionCode 4 / versionName 1.2.1`。

## 11. v1.2.2 变更：抖音入口直达抖音 App 原生主页（2026-12-31）

- 问题：v1.2.0 / v1.2.1 仅使用 `https://www.douyin.com/user/<sec_uid>` 链接，部分设备不会由 App Links 截获，结果停留在浏览器或抖音网页，而不是“跳转到抖音 App 再打开主页”。
- 方案：通过该抖音号（51255705701，昵称 Vesper）的公开用户信息取到数字用户 ID `524893981778240`（与 unique_id、sec_uid、nickname 交叉核对），新增 `Support.DOUYIN_APP_URL = snssdk1128://user/profile/524893981778240`，即抖音 App 的原生个人主页 scheme。
- 点击顺序（`SupportDialog.openDouyinProfile`）：
  1. 先以 `snssdk1128://user/profile/<uid>` 拉起抖音 App 原生主页（Intent 不加 `CATEGORY_BROWSABLE`，兼容只声明 DEFAULT 的 scheme 过滤器）；
  2. 抛出 `ActivityNotFoundException` / `SecurityException`（未安装抖音或无非浏览器可处理）时，回退到 `https://www.douyin.com/user/<sec_uid>`（带 `CATEGORY_BROWSABLE`）；
  3. 仍失败 → 复制抖音号 51255705701 并 Toast 提示。
- 说明：抖音号是用户可改的展示 ID，不能直接作为 scheme 参数；数字 uid 才是 `snssdk1128://user/profile/…` 所要求的账号主键。
- 测试：`SupportTest` 新增数字 uid 格式与原生 scheme 断言（SupportTest 4 项，总计 21 项）；版本 `versionCode 5 / versionName 1.2.2`；动态验证见 QA_REPORT.md 阶段 8。
