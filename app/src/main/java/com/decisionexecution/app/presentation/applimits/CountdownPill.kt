package com.decisionexecution.app.presentation.applimits

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.AccelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.TextView
import com.decisionexecution.app.domain.service.formatCountdown

/**
 * A small pill floating at the top of the screen over an app in its last few minutes, counting
 * down to the lock. It can't be touched, so it never gets in the way of the app underneath, and it
 * turns red for the final minute.
 *
 * Safe to call from any thread: everything is handed to the main thread.
 */
class CountdownPill(private val context: Context) {

    private val main = Handler(Looper.getMainLooper())
    private val windows = context.getSystemService(WindowManager::class.java)
    private var view: TextView? = null
    private var shownFor: String? = null
    private var urgent = false
    private var pulse: ValueAnimator? = null

    /** Shows or updates the pill for [label] with [millisLeft] to go */
    fun show(packageName: String, label: String, millisLeft: Long) = main.post {
        val pill = view ?: create()?.also { view = it } ?: return@post
        if (shownFor != packageName) {
            shownFor = packageName
            enter(pill)
        }
        pill.text = text(formatCountdown(millisLeft), label)
        setUrgent(pill, millisLeft < URGENT_MILLIS)
    }

    /** Slides the pill away, if it's up */
    fun hide() = main.post {
        val pill = view ?: return@post
        view = null
        shownFor = null
        urgent = false
        pulse?.cancel()
        pulse = null
        pill.animate().cancel()
        pill.animate()
            .alpha(0f)
            .translationY(-dp(16f))
            .setDuration(EXIT_MS)
            .setInterpolator(AccelerateInterpolator())
            .withEndAction { runCatching { windows.removeView(pill) } }
            .start()
    }

    @SuppressLint("InternalInsetResource", "DiscouragedApi")
    private fun create(): TextView? {
        val pill = TextView(context).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            setPadding(dp(18f).toInt(), dp(10f).toInt(), dp(18f).toInt(), dp(10f).toInt())
            background = GradientDrawable().apply {
                cornerRadius = dp(100f)
                setColor(CALM_COLOR)
            }
            elevation = dp(6f)
            alpha = 0f
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val statusBarId = context.resources.getIdentifier("status_bar_height", "dimen", "android")
        val statusBar = if (statusBarId > 0) context.resources.getDimensionPixelSize(statusBarId) else dp(24f).toInt()
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = statusBar + dp(8f).toInt()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        return runCatching { windows.addView(pill, params); pill }.getOrNull()
    }

    /** Drops in from above with a little bounce */
    private fun enter(pill: TextView) {
        pill.animate().cancel()
        pill.translationY = -dp(24f)
        pill.scaleX = 0.8f
        pill.scaleY = 0.8f
        pill.animate()
            .alpha(1f)
            .translationY(0f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(ENTER_MS)
            .setInterpolator(OvershootInterpolator(1.6f))
            .start()
    }

    /** The last minute goes red and gently throbs, once per second like the clock */
    private fun setUrgent(pill: TextView, value: Boolean) {
        if (value == urgent) return
        urgent = value
        val background = pill.background as GradientDrawable
        ValueAnimator.ofArgb(if (value) CALM_COLOR else URGENT_COLOR, if (value) URGENT_COLOR else CALM_COLOR).apply {
            duration = 500
            addUpdateListener { background.setColor(it.animatedValue as Int) }
            start()
        }
        pulse?.cancel()
        pulse = if (!value) null else ValueAnimator.ofFloat(1f, 1.06f, 1f).apply {
            duration = 1_000
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener {
                val s = it.animatedValue as Float
                pill.scaleX = s
                pill.scaleY = s
            }
            start()
        }
    }

    private fun text(time: String, label: String): CharSequence = SpannableStringBuilder().apply {
        append(time, StyleSpan(Typeface.BOLD), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        append(" left on ")
        append(label, ForegroundColorSpan(Color.argb(210, 255, 255, 255)), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    private fun dp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, context.resources.displayMetrics)

    private companion object {
        const val ENTER_MS = 450L
        const val EXIT_MS = 220L
        const val URGENT_MILLIS = 60_000L
        val CALM_COLOR = Color.argb(235, 32, 26, 29)
        val URGENT_COLOR = Color.argb(240, 179, 38, 30)
    }
}
