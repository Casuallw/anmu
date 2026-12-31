package com.anmu.dimmer.ui

import android.app.Activity
import android.app.Dialog
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.anmu.dimmer.R
import com.anmu.dimmer.core.Support

/**
 * 「支持作者」弹窗：一张裁剪到二维码本体的微信收款码 + 抖音号主页入口。
 * 全部使用平台控件代码构建，不依赖 AndroidX；不申请任何额外权限。
 */
internal object SupportDialog {

    fun show(activity: Activity): Dialog {
        val dialog = Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val scroll = ScrollView(activity).apply {
            isFillViewport = false
            overScrollMode = View.OVER_SCROLL_NEVER
            isVerticalScrollBarEnabled = false
            clipToPadding = false
            addView(
                buildContent(activity) { dialog.dismiss() },
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }
        dialog.setContentView(scroll)
        dialog.setCanceledOnTouchOutside(true)
        dialog.show()

        val dm = activity.resources.displayMetrics
        val width = minOf(
            dm.widthPixels - activity.dpInt(40),
            activity.dpInt(360)
        ).coerceAtLeast(activity.dpInt(240))
        val maxHeight = (dm.heightPixels - activity.dpInt(56)).coerceAtLeast(activity.dpInt(240))
        // 先按目标宽度量一次内容高度：内容放得下就包紧，横屏/小屏放不下则限高并允许滚动。
        scroll.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val height = minOf(scroll.measuredHeight, maxHeight)

        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(width, height)
            setDimAmount(0.72f)
            attributes = attributes.also { it.gravity = Gravity.CENTER }
        }
        return dialog
    }

    private fun buildContent(activity: Activity, onClose: () -> Unit): LinearLayout {
        val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        val regular = Typeface.create("sans-serif", Typeface.NORMAL)

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setShape(GradientDrawable.RECTANGLE)
                setCornerRadius(activity.dpFloat(24f))
                setColor(UiPalette.SURFACE_RAISED)
                setStroke(activity.dpInt(1), UiPalette.STROKE)
            }
            setPadding(activity.dpInt(20), activity.dpInt(14), activity.dpInt(20), activity.dpInt(18))
        }

        // 标题行
        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(
            TextView(activity).apply {
                text = activity.getString(R.string.ui_support_title)
                textSize = 18f
                typeface = medium
                setTextColor(UiPalette.TEXT_PRIMARY)
                includeFontPadding = false
                letterSpacing = 0.02f
            },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        header.addView(
            Button(activity).flatten().apply {
                text = activity.getString(R.string.ui_support_close)
                textSize = 12f
                typeface = medium
                setTextColor(UiPalette.TEXT_SECONDARY)
                gravity = Gravity.CENTER
                background = makeRoundRectRipple(
                    Color.TRANSPARENT,
                    0,
                    0,
                    activity.dpFloat(999f),
                    0x33FFFFFF
                )
                setPadding(activity.dpInt(12), 0, activity.dpInt(12), 0)
                contentDescription = activity.getString(R.string.ui_support_close)
                setOnClickListener { onClose() }
            },
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                activity.dpInt(40)
            )
        )
        root.addView(
            header,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        // 副标题
        root.addView(
            TextView(activity).apply {
                text = activity.getString(R.string.ui_support_subtitle)
                textSize = 12f
                typeface = regular
                setTextColor(UiPalette.TEXT_SECONDARY)
                includeFontPadding = false
                setLineSpacing(activity.dpFloat(3f), 1f)
            },
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = activity.dpInt(6) }
        )

        // 微信收款二维码（资源已裁剪到二维码本体，仅保留白色静区）
        val qrSize = activity.dpInt(212)
        val qrBox = FrameLayout(activity).apply {
            background = GradientDrawable().apply {
                setShape(GradientDrawable.RECTANGLE)
                setCornerRadius(activity.dpFloat(18f))
                setColor(Color.WHITE)
            }
            setPadding(activity.dpInt(10), activity.dpInt(10), activity.dpInt(10), activity.dpInt(10))
        }
        qrBox.addView(
            ImageView(activity).apply {
                setImageResource(R.drawable.donate_qr)
                scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = activity.getString(R.string.ui_support_qr_desc)
            },
            FrameLayout.LayoutParams(qrSize, qrSize)
        )
        root.addView(
            qrBox,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = activity.dpInt(16)
            }
        )

        root.addView(
            TextView(activity).apply {
                text = activity.getString(R.string.ui_support_qr_caption)
                textSize = 12f
                typeface = regular
                setTextColor(UiPalette.TEXT_SECONDARY)
                gravity = Gravity.CENTER
                includeFontPadding = false
            },
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = activity.dpInt(10) }
        )

        // 抖音号入口（整行可点：https 主页链接，由系统路由到抖音 App Links 或浏览器）
        val douyinRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = makeRoundRectRipple(
                UiPalette.SURFACE,
                UiPalette.STROKE,
                activity.dpInt(1),
                activity.dpFloat(16f),
                0x33FFB45A
            )
            setPadding(activity.dpInt(14), activity.dpInt(8), activity.dpInt(14), activity.dpInt(8))
            isClickable = true
            isFocusable = true
            contentDescription =
                activity.getString(R.string.ui_support_douyin_desc, Support.DOUYIN_ID)
            setOnClickListener { openDouyinProfile(activity) }
        }

        val labels = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = false
            isFocusable = false
        }
        labels.addView(
            TextView(activity).apply {
                text = activity.getString(R.string.ui_support_douyin_label)
                textSize = 11f
                typeface = regular
                setTextColor(UiPalette.TEXT_LABEL)
                includeFontPadding = false
            }
        )
        labels.addView(
            TextView(activity).apply {
                text = Support.DOUYIN_ID
                textSize = 17f
                typeface = medium
                setTextColor(UiPalette.TEXT_PRIMARY)
                includeFontPadding = false
                letterSpacing = 0.04f
                setPadding(0, activity.dpInt(2), 0, 0)
            }
        )
        douyinRow.addView(
            labels,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        douyinRow.addView(
            TextView(activity).apply {
                text = activity.getString(R.string.ui_support_douyin_action)
                textSize = 13f
                typeface = medium
                setTextColor(UiPalette.ACCENT)
                includeFontPadding = false
            },
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
        root.addView(
            douyinRow,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                activity.dpInt(60)
            ).apply { topMargin = activity.dpInt(14) }
        )

        return root
    }

    private fun openDouyinProfile(activity: Activity) {
        // 1) 优先拉起抖音 App，直达原生个人主页（需要数字 uid，非抖音号）
        if (tryStartActivity(activity, Support.DOUYIN_APP_URL, browsable = false)) return
        // 2) 未安装抖音（或无 App 响应 scheme）→ 用系统浏览器打开同一主页
        if (tryStartActivity(activity, Support.DOUYIN_PROFILE_URL, browsable = true)) return
        // 3) 都不可用 → 复制抖音号并提示
        copyDouyinIdAndToast(activity)
    }

    private fun tryStartActivity(activity: Activity, url: String, browsable: Boolean): Boolean {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        if (browsable) {
            intent.addCategory(Intent.CATEGORY_BROWSABLE)
        }
        return try {
            activity.startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            false
        } catch (e: SecurityException) {
            false
        }
    }

    private fun copyDouyinIdAndToast(activity: Activity) {
        try {
            val clipboard =
                activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(ClipData.newPlainText("抖音号", Support.DOUYIN_ID))
        } catch (e: RuntimeException) {
            // 剪贴板不可用时不阻塞提示
        }
        Toast.makeText(
            activity,
            R.string.ui_support_douyin_unavailable,
            Toast.LENGTH_LONG
        ).show()
    }
}
