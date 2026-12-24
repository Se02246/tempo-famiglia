package it.mereu.tempofamiglia.engine

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.text.method.PasswordTransformationMethod
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import it.mereu.tempofamiglia.R
import it.mereu.tempofamiglia.domain.BlockDecision
import it.mereu.tempofamiglia.domain.BlockReason
import it.mereu.tempofamiglia.domain.ExtraTimeTarget
import it.mereu.tempofamiglia.domain.LimitEngine
import it.mereu.tempofamiglia.domain.PinVerifyResult
import it.mereu.tempofamiglia.ui.UiStrings
import java.util.concurrent.atomic.AtomicLong

/**
 * Overlay a tutto schermo nativo (zero dipendenze Compose nell'overlay per massima stabilità).
 * Stile visivo coerente con l'app (bianco + blu #1A73E8 + card arrotondate).
 */
class BlockOverlayManager(
    private val context: Context,
    private val verifyPin: (String) -> PinVerifyResult,
    private val getLockoutRemainingSeconds: () -> Int,
    private val hasPin: () -> Boolean,
    private val isSelfMode: () -> Boolean,
    private val currentDeviceId: () -> String,
    private val onGrantExtra: (target: ExtraTimeTarget, minutes: Int) -> Unit,
    private val onGoHome: () -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private val commandSeq = AtomicLong(0L)
    @Volatile
    private var overlayView: View? = null
    @Volatile
    private var currentDecisionKey: String? = null
    @Volatile
    private var currentViewDetached: Boolean = true
    @Volatile
    private var expectedVisible: Boolean = false

    val isShowing: Boolean
        get() = expectedVisible

    fun show(decision: BlockDecision) {
        val seq = commandSeq.incrementAndGet()
        expectedVisible = true
        mainHandler.post {
            if (seq != commandSeq.get()) return@post
            if (!Settings.canDrawOverlays(context)) {
                dismissInternal()
                if (seq == commandSeq.get()) expectedVisible = false
                return@post
            }
            val key = "${decision.packageName}|${decision.reason}|${decision.categoryId}"
            if (overlayView != null && !currentViewDetached && currentDecisionKey == key) return@post
            dismissInternal()
            val view = buildView(decision)
            view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    if (v === overlayView) {
                        currentViewDetached = false
                    }
                }

                override fun onViewDetachedFromWindow(v: View) {
                    if (v === overlayView) {
                        overlayView = null
                        currentDecisionKey = null
                        currentViewDetached = true
                        expectedVisible = false
                    }
                }
            })
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.CENTER
            }
            val added = runCatching {
                windowManager.addView(view, params)
                true
            }.getOrDefault(false)
            if (added) {
                overlayView = view
                currentDecisionKey = key
                currentViewDetached = false
            } else {
                overlayView = null
                currentDecisionKey = null
                currentViewDetached = true
                if (seq == commandSeq.get()) expectedVisible = false
            }
        }
    }

    fun dismiss() {
        val seq = commandSeq.incrementAndGet()
        expectedVisible = false
        mainHandler.post {
            if (seq == commandSeq.get()) dismissInternal()
        }
    }

    private fun dismissInternal() {
        val v = overlayView
        overlayView = null
        currentDecisionKey = null
        currentViewDetached = true
        if (v != null) {
            runCatching { windowManager.removeView(v) }
        }
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            context.resources.displayMetrics
        ).toInt()

    private fun roundedBg(color: Int, radiusDp: Int, strokeColor: Int? = null, strokeDp: Int = 1): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radiusDp).toFloat()
            setColor(color)
            if (strokeColor != null) setStroke(dp(strokeDp), strokeColor)
        }

    private fun buildView(decision: BlockDecision): View {
        val isDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val primary = if (isDark) Color.parseColor("#FFA8C7FA") else Color.parseColor("#FF1A73E8")
        val onPrimary = if (isDark) Color.parseColor("#FF062E6F") else Color.WHITE
        val primaryContainer = if (isDark) Color.parseColor("#FF0842A0") else Color.parseColor("#FFD3E3FD")
        val onPrimaryContainer = if (isDark) Color.parseColor("#FFD3E3FD") else Color.parseColor("#FF041E49")
        val cardSurface = if (isDark) Color.parseColor("#FF212836") else Color.WHITE
        val surfaceHigh = if (isDark) Color.parseColor("#FF2C3446") else Color.parseColor("#FFF1F5FA")
        val inputSurface = if (isDark) Color.parseColor("#FF131720") else Color.WHITE
        val textPrimary = if (isDark) Color.parseColor("#FFECEEF5") else Color.parseColor("#FF16191D")
        val textSecondary = if (isDark) Color.parseColor("#FFC0C6D5") else Color.parseColor("#FF424752")
        val outlineVariant = if (isDark) Color.parseColor("#FF364056") else Color.parseColor("#FFC9D3E3")
        val errorColor = if (isDark) Color.parseColor("#FFF2B8B5") else Color.parseColor("#FFB3261E")
        val scrim = if (isDark) Color.parseColor("#EB080A0E") else Color.parseColor("#F0DCE4F0")
        val mediumTypeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)

        val root = ScrollView(context).apply {
            setBackgroundColor(scrim)
            isFillViewport = true
        }

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(48), dp(24), dp(48))
        }

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = roundedBg(cardSurface, 28, outlineVariant, 1)
            setPadding(dp(24), dp(28), dp(24), dp(24))
            elevation = dp(4).toFloat()
        }

        val badge = TextView(context).apply {
            text = UiStrings.blockBadge(context, decision)
            setTextColor(onPrimaryContainer)
            textSize = 12f
            typeface = mediumTypeface
            background = roundedBg(primaryContainer, 99)
            setPadding(dp(14), dp(6), dp(14), dp(6))
        }
        card.addView(badge)

        val title = TextView(context).apply {
            text = UiStrings.blockTitle(context, decision)
            setTextColor(textPrimary)
            textSize = 24f
            gravity = Gravity.CENTER
            typeface = mediumTypeface
            setPadding(0, dp(16), 0, dp(8))
        }
        card.addView(title)

        val message = TextView(context).apply {
            text = UiStrings.blockMessage(context, decision)
            setTextColor(textSecondary)
            textSize = 15f
            gravity = Gravity.CENTER
            setLineSpacing(dp(2).toFloat(), 1f)
        }
        card.addView(message)

        if (decision.limitSeconds != null) {
            val statsBox = TextView(context).apply {
                text = context.getString(
                    R.string.block_used_today,
                    LimitEngine.formatDuration(decision.usedSeconds),
                    LimitEngine.formatDuration(decision.limitSeconds)
                )
                setTextColor(textPrimary)
                textSize = 14f
                gravity = Gravity.CENTER
                typeface = mediumTypeface
                background = roundedBg(surfaceHigh, 16)
                setPadding(dp(16), dp(12), dp(16), dp(12))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(20) }
            }
            card.addView(statsBox)
        }

        val homeBtn = Button(context).apply {
            text = context.getString(R.string.block_go_home)
            isAllCaps = false
            setTextColor(onPrimary)
            textSize = 15f
            typeface = mediumTypeface
            background = roundedBg(primary, 24)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(48)
            ).apply { topMargin = dp(20) }
            setOnClickListener {
                commandSeq.incrementAndGet()
                expectedVisible = false
                dismissInternal()
                onGoHome()
            }
        }
        card.addView(homeBtn)

        // Sezione tempo extra immediato (con PIN se configurato, oppure conferma leggera in modalità Per me)
        if (decision.reason != BlockReason.DOWNTIME) {
            val pinRequired = hasPin()
            val selfMode = isSelfMode()
            val extraSection = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                visibility = View.GONE
                background = roundedBg(surfaceHigh, 16, outlineVariant, 1)
                setPadding(dp(16), dp(16), dp(16), dp(16))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(12) }
            }

            val pinLabel = TextView(context).apply {
                text = when {
                    !pinRequired -> context.getString(R.string.block_extra_no_pin)
                    selfMode -> context.getString(R.string.block_extra_pin_self)
                    else -> context.getString(R.string.block_extra_pin_minor)
                }
                setTextColor(textPrimary)
                textSize = 13f
                typeface = mediumTypeface
            }
            extraSection.addView(pinLabel)

            val pinInput = EditText(context).apply {
                hint = context.getString(R.string.pin_input_label)
                inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
                transformationMethod = PasswordTransformationMethod.getInstance()
                background = roundedBg(inputSurface, 12, outlineVariant, 1)
                setPadding(dp(14), dp(12), dp(14), dp(12))
                setTextColor(textPrimary)
                setHintTextColor(textSecondary)
                minHeight = dp(48)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(12) }
            }
            if (pinRequired) {
                extraSection.addView(pinInput)
            }

            val errorText = TextView(context).apply {
                setTextColor(errorColor)
                textSize = 12f
                visibility = View.GONE
                setPadding(0, dp(6), 0, 0)
            }
            extraSection.addView(errorText)

            val customMinutesInput = EditText(context).apply {
                hint = context.getString(R.string.block_extra_custom_hint)
                inputType = InputType.TYPE_CLASS_NUMBER
                background = roundedBg(inputSurface, 12, outlineVariant, 1)
                setPadding(dp(14), dp(12), dp(14), dp(12))
                setTextColor(textPrimary)
                setHintTextColor(textSecondary)
                minHeight = dp(48)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(10) }
            }

            val extraTarget: ExtraTimeTarget = when (decision.reason) {
                BlockReason.GLOBAL_LIMIT -> ExtraTimeTarget.Global
                BlockReason.DEVICE_LIMIT -> ExtraTimeTarget.Device(currentDeviceId())
                else -> decision.categoryId?.let { ExtraTimeTarget.Category(it) } ?: ExtraTimeTarget.Global
            }

            fun tryGrant(minutes: Int) {
                if (pinRequired) {
                    val activeLock = getLockoutRemainingSeconds()
                    if (activeLock > 0) {
                        errorText.text = UiStrings.pinLockoutMessage(context, activeLock)
                        errorText.visibility = View.VISIBLE
                        return
                    }
                    val pin = pinInput.text?.toString()?.trim() ?: ""
                    val result = verifyPin(pin)
                    if (!result.success) {
                        errorText.text = if (result.lockedRemainingSeconds > 0) {
                            UiStrings.pinLockoutMessage(context, result.lockedRemainingSeconds)
                        } else {
                            context.getString(R.string.pin_wrong_short)
                        }
                        errorText.visibility = View.VISIBLE
                        pinInput.setText("")
                        return
                    }
                }
                if (minutes <= 0) {
                    errorText.text = context.getString(R.string.block_extra_min_one)
                    errorText.visibility = View.VISIBLE
                    return
                }
                errorText.visibility = View.GONE
                commandSeq.incrementAndGet()
                expectedVisible = false
                dismissInternal()
                onGrantExtra(extraTarget, minutes)
            }

            val quickRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(12) }
            }

            listOf(15, 30).forEachIndexed { idx, mins ->
                val b = Button(context).apply {
                    text = context.getString(R.string.common_plus_minutes, mins)
                    isAllCaps = false
                    setTextColor(onPrimaryContainer)
                    typeface = mediumTypeface
                    background = roundedBg(primaryContainer, 24)
                    layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                        if (idx > 0) leftMargin = dp(8)
                    }
                    setOnClickListener { tryGrant(mins) }
                }
                quickRow.addView(b)
            }
            extraSection.addView(quickRow)
            extraSection.addView(customMinutesInput)

            val customBtn = Button(context).apply {
                text = context.getString(R.string.block_extra_grant_custom)
                isAllCaps = false
                setTextColor(onPrimary)
                typeface = mediumTypeface
                background = roundedBg(primary, 24)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(48)
                ).apply { topMargin = dp(10) }
                setOnClickListener {
                    val m = customMinutesInput.text?.toString()?.trim()?.toIntOrNull() ?: 0
                    tryGrant(m)
                }
            }
            extraSection.addView(customBtn)

            val toggleExtraBtn = Button(context).apply {
                text = when {
                    !pinRequired -> context.getString(R.string.block_extra_toggle_no_pin)
                    selfMode -> context.getString(R.string.block_extra_toggle_self_pin)
                    else -> context.getString(R.string.block_extra_toggle_minor)
                }
                isAllCaps = false
                setTextColor(onPrimaryContainer)
                textSize = 14f
                typeface = mediumTypeface
                background = roundedBg(primaryContainer, 24)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(48)
                ).apply { topMargin = dp(10) }
                setOnClickListener {
                    extraSection.visibility =
                        if (extraSection.visibility == View.VISIBLE) View.GONE else View.VISIBLE
                }
            }
            card.addView(toggleExtraBtn)
            card.addView(extraSection)
        }

        container.addView(
            card,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
        root.addView(container)
        return root
    }
}
