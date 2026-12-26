package it.mereu.tempofamiglia.domain

import kotlin.math.max
import kotlin.math.roundToInt

enum class UsageProgressStatus {
    DISABLED,
    UNLIMITED,
    NORMAL,
    WARNING,
    BLOCKED
}

data class UsageProgress(
    val fraction: Float,
    val percent: Int,
    val status: UsageProgressStatus,
    val remainingSeconds: Int?
)

/**
 * Calcolo unico dell'avanzamento proporzionale delle barre uso/limite
 * per totale, dispositivo, categoria, app e widget home.
 */
object UsageProgressPolicy {
    const val UNLIMITED_ACTIVE_FRACTION: Float = 0.15f
    const val UNLIMITED_ACTIVE_PERCENT: Int = 15

    fun compute(
        usedSeconds: Int,
        limitSeconds: Int?,
        warningThresholdSeconds: Int = 600,
        enabled: Boolean = true
    ): UsageProgress {
        val safeUsed = max(0, usedSeconds)
        val safeWarn = max(1, warningThresholdSeconds)

        if (!enabled) {
            return UsageProgress(
                fraction = 0f,
                percent = 0,
                status = UsageProgressStatus.DISABLED,
                remainingSeconds = null
            )
        }

        if (limitSeconds == null) {
            val active = safeUsed > 0
            return UsageProgress(
                fraction = if (active) UNLIMITED_ACTIVE_FRACTION else 0f,
                percent = if (active) UNLIMITED_ACTIVE_PERCENT else 0,
                status = UsageProgressStatus.UNLIMITED,
                remainingSeconds = null
            )
        }

        val safeLimit = max(0, limitSeconds)
        if (safeLimit <= 0) {
            return UsageProgress(
                fraction = 1f,
                percent = 100,
                status = UsageProgressStatus.BLOCKED,
                remainingSeconds = 0
            )
        }

        val remaining = max(0, safeLimit - safeUsed)
        val blocked = safeUsed >= safeLimit
        val warning = !blocked && remaining <= safeWarn
        val status = when {
            blocked -> UsageProgressStatus.BLOCKED
            warning -> UsageProgressStatus.WARNING
            else -> UsageProgressStatus.NORMAL
        }
        val fraction = if (blocked) {
            1f
        } else {
            (safeUsed.toFloat() / safeLimit.toFloat()).coerceIn(0f, 1f)
        }
        val percent = when {
            blocked -> 100
            safeUsed == 0 -> 0
            else -> ((safeUsed.toDouble() * 100.0) / safeLimit.toDouble()).roundToInt().coerceIn(1, 99)
        }

        return UsageProgress(
            fraction = fraction,
            percent = percent,
            status = status,
            remainingSeconds = remaining
        )
    }
}
