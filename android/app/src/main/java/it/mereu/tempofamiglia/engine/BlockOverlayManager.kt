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
import it.mereu.tempofamiglia.domain.BlockDecision
import it.mereu.tempofamiglia.domain.BlockReason
import it.mereu.tempofamiglia.domain.ExtraTimeTarget
import it.mereu.tempofamiglia.domain.LimitEngine
import it.mereu.tempofamiglia.domain.PinLockoutPolicy
import it.mereu.tempofamiglia.domain.PinVerifyResult
import java.util.concurrent.atomic.AtomicLong

/**
 * Overlay a tutto schermo nativo (zero dipendenze Compose nell'overlay per massima stabilità).
 * Stile visivo coerente con l'app (bianco + blu #1A73E8 + card arrotondate).
 */
class BlockOverlayManager(
    private val context: Context,
    private val verifyPin: (String) -> PinVerifyResult,
    private val getLockoutRemainingSeconds: () -> Int,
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
        val cardSurface = if (isDark) Color.parseColor("#FF191C20") else Color.parseColor("#FFF6F8FC")
        val surfaceHigh = if (isDark) Color.parseColor("#FF282A2F") else Color.parseColor("#FFE9EEF6")
        val inputSurface = if (isDark) Color.parseColor("#FF111318") else Color.WHITE
        val textPrimary = if (isDark) Color.parseColor("#FFE2E2E9") else Color.parseColor("#FF1A1C1E")
        val textSecondary = if (isDark) Color.parseColor("#FFC4C6D0") else Color.parseColor("#FF44474F")
        val outlineVariant = if (isDark) Color.parseColor("#FF44474F") else Color.parseColor("#FFC4C6D0")
        val errorColor = if (isDark) Color.parseColor("#FFF2B8B5") else Color.parseColor("#FFB3261E")
        val scrim = if (isDark) Color.parseColor("#E60C0E13") else Color.parseColor("#F2FDFBFF")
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
            text = when (decision.reason) {
                BlockReason.DOWNTIME -> "RIPOSO"
                BlockReason.GLOBAL_LIMIT -> "LIMITE TOTALE"
                BlockReason.DEVICE_LIMIT -> "LIMITE DISPOSITIVO"
                BlockReason.CATEGORY_LIMIT -> (decision.categoryName ?: "CATEGORIA").uppercase()
                BlockReason.APP_LIMIT -> "LIMITE APP"
                BlockReason.NONE -> "PAUSA"
            }
            setTextColor(onPrimaryContainer)
            textSize = 12f
            typeface = mediumTypeface
            background = roundedBg(primaryContainer, 99)
            setPadding(dp(14), dp(6), dp(14), dp(6))
        }
        card.addView(badge)

        val title = TextView(context).apply {
            text = decision.title.ifBlank { "Tempo scaduto" }
            setTextColor(textPrimary)
            textSize = 24f
            gravity = Gravity.CENTER
            typeface = mediumTypeface
            setPadding(0, dp(16), 0, dp(8))
        }
        card.addView(title)

        val message = TextView(context).apply {
            text = decision.message
            setTextColor(textSecondary)
            textSize = 15f
            gravity = Gravity.CENTER
            setLineSpacing(dp(2).toFloat(), 1f)
        }
        card.addView(message)

        if (decision.limitSeconds != null) {
            val statsBox = TextView(context).apply {
                text = "Usato oggi: ${LimitEngine.formatDuration(decision.usedSeconds)} / ${LimitEngine.formatDuration(decision.limitSeconds)}"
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
            text = "Torna alla Home"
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

        // Sezione genitore con PIN per tempo extra immediato
        if (decision.reason != BlockReason.DOWNTIME) {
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
                text = "Inserisci il PIN genitore per aggiungere tempo extra:"
                setTextColor(textPrimary)
                textSize = 13f
                typeface = mediumTypeface
            }
            extraSection.addView(pinLabel)

            val pinInput = EditText(context).apply {
                hint = "PIN (4–6 cifre)"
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
            extraSection.addView(pinInput)

            val errorText = TextView(context).apply {
                setTextColor(errorColor)
                textSize = 12f
                visibility = View.GONE
                setPadding(0, dp(6), 0, 0)
            }
            extraSection.addView(errorText)

            val customMinutesInput = EditText(context).apply {
                hint = "Minuti personalizzati (es. 20)"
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
                val activeLock = getLockoutRemainingSeconds()
                if (activeLock > 0) {
                    errorText.text = PinLockoutPolicy.formatLockoutMessage(activeLock)
                    errorText.visibility = View.VISIBLE
                    return
                }
                val pin = pinInput.text?.toString()?.trim() ?: ""
                val result = verifyPin(pin)
                if (!result.success) {
                    errorText.text = if (result.lockedRemainingSeconds > 0) {
                        PinLockoutPolicy.formatLockoutMessage(result.lockedRemainingSeconds)
                    } else {
                        "PIN non corretto."
                    }
                    errorText.visibility = View.VISIBLE
                    pinInput.setText("")
                    return
                }
                if (minutes <= 0) {
                    errorText.text = "Inserisci almeno 1 minuto."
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
                    text = "+$mins min"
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
                text = "Concedi minuti personalizzati"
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
                text = "Tempo extra (PIN genitore)"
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
