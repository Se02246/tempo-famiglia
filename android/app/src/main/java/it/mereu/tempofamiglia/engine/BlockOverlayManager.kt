package it.mereu.tempofamiglia.engine

import android.content.Context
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
        val blue = Color.parseColor("#1A73E8")
        val blueLight = Color.parseColor("#E8F0FE")
        val textPrimary = Color.parseColor("#202124")
        val textSecondary = Color.parseColor("#5F6368")
        val surface = Color.parseColor("#F8F9FA")
        val border = Color.parseColor("#DADCE0")
        val red = Color.parseColor("#D93025")

        val root = ScrollView(context).apply {
            setBackgroundColor(Color.parseColor("#F2FFFFFF"))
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
            background = roundedBg(Color.WHITE, 28, border, 1)
            setPadding(dp(24), dp(28), dp(24), dp(24))
            elevation = dp(6).toFloat()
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
            setTextColor(blue)
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            background = roundedBg(blueLight, 99)
            setPadding(dp(14), dp(6), dp(14), dp(6))
        }
        card.addView(badge)

        val title = TextView(context).apply {
            text = decision.title.ifBlank { "Tempo scaduto" }
            setTextColor(textPrimary)
            textSize = 24f
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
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
                setTypeface(null, Typeface.BOLD)
                background = roundedBg(surface, 14)
                setPadding(dp(16), dp(12), dp(16), dp(12))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(18) }
            }
            card.addView(statsBox)
        }

        val homeBtn = Button(context).apply {
            text = "Torna alla Home"
            isAllCaps = false
            setTextColor(Color.WHITE)
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            background = roundedBg(blue, 24)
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
                background = roundedBg(surface, 18, border, 1)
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
                setTypeface(null, Typeface.BOLD)
            }
            extraSection.addView(pinLabel)

            val pinInput = EditText(context).apply {
                hint = "PIN (4–6 cifre)"
                inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
                transformationMethod = PasswordTransformationMethod.getInstance()
                background = roundedBg(Color.WHITE, 12, border, 1)
                setPadding(dp(14), dp(10), dp(14), dp(10))
                setTextColor(textPrimary)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(10) }
            }
            extraSection.addView(pinInput)

            val errorText = TextView(context).apply {
                setTextColor(red)
                textSize = 12f
                visibility = View.GONE
                setPadding(0, dp(6), 0, 0)
            }
            extraSection.addView(errorText)

            val customMinutesInput = EditText(context).apply {
                hint = "Minuti personalizzati (es. 20)"
                inputType = InputType.TYPE_CLASS_NUMBER
                background = roundedBg(Color.WHITE, 12, border, 1)
                setPadding(dp(14), dp(8), dp(14), dp(8))
                setTextColor(textPrimary)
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
                ).apply { topMargin = dp(10) }
            }

            listOf(15, 30).forEachIndexed { idx, mins ->
                val b = Button(context).apply {
                    text = "+$mins min"
                    isAllCaps = false
                    setTextColor(blue)
                    setTypeface(null, Typeface.BOLD)
                    background = roundedBg(blueLight, 16)
                    layoutParams = LinearLayout.LayoutParams(0, dp(42), 1f).apply {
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
                setTextColor(Color.WHITE)
                background = roundedBg(blue, 16)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(42)
                ).apply { topMargin = dp(8) }
                setOnClickListener {
                    val m = customMinutesInput.text?.toString()?.trim()?.toIntOrNull() ?: 0
                    tryGrant(m)
                }
            }
            extraSection.addView(customBtn)

            val toggleExtraBtn = Button(context).apply {
                text = "Tempo extra (PIN genitore)"
                isAllCaps = false
                setTextColor(blue)
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                background = roundedBg(blueLight, 24)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(46)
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
