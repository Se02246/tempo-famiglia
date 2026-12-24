package it.mereu.tempofamiglia.domain

import kotlin.math.ceil
import kotlin.math.min

data class PinLockoutState(
    val failedAttempts: Int = 0,
    val lockedUntilMs: Long = 0L
)

data class PinVerifyResult(
    val success: Boolean,
    val lockedRemainingSeconds: Int = 0,
    val failedAttempts: Int = 0
)

/**
 * Protezione anti brute-force per il PIN genitore:
 * - dopo 5 tentativi consecutivi errati scatta un blocco temporaneo di 30 secondi;
 * - ad ogni ulteriore fallimento il blocco raddoppia (60s, 120s, 240s, ...) fino a max 15 min (900s);
 * - un successo azzera il contatore;
 * - un eventuale rollback dell'orologio viene limitato al blocco massimo (900s).
 */
object PinLockoutPolicy {
    const val FREE_ATTEMPTS = 5
    const val BASE_LOCKOUT_MS = 30_000L
    const val MAX_LOCKOUT_MS = 15 * 60 * 1000L

    fun remainingLockoutSeconds(state: PinLockoutState, nowMs: Long): Int {
        if (state.lockedUntilMs <= nowMs) return 0
        val diff = min(state.lockedUntilMs - nowMs, MAX_LOCKOUT_MS)
        return ceil(diff / 1000.0).toInt().coerceAtLeast(1)
    }

    fun computeLockoutDurationMs(failedAttempts: Int): Long {
        if (failedAttempts < FREE_ATTEMPTS) return 0L
        val exponent = (failedAttempts - FREE_ATTEMPTS).coerceIn(0, 10)
        val scaled = BASE_LOCKOUT_MS * (1L shl exponent)
        return min(scaled, MAX_LOCKOUT_MS)
    }

    /**
     * Valuta un tentativo PIN e restituisce il nuovo stato + esito.
     */
    fun evaluateAttempt(
        state: PinLockoutState,
        pinMatches: Boolean,
        nowMs: Long
    ): Pair<PinLockoutState, PinVerifyResult> {
        val activeLockSec = remainingLockoutSeconds(state, nowMs)
        if (activeLockSec > 0) {
            return state to PinVerifyResult(
                success = false,
                lockedRemainingSeconds = activeLockSec,
                failedAttempts = state.failedAttempts
            )
        }

        if (pinMatches) {
            return PinLockoutState(failedAttempts = 0, lockedUntilMs = 0L) to PinVerifyResult(
                success = true,
                lockedRemainingSeconds = 0,
                failedAttempts = 0
            )
        }

        val nextAttempts = state.failedAttempts + 1
        val lockMs = computeLockoutDurationMs(nextAttempts)
        val nextLockedUntil = if (lockMs > 0L) nowMs + lockMs else 0L
        val nextState = PinLockoutState(failedAttempts = nextAttempts, lockedUntilMs = nextLockedUntil)
        val remSec = if (lockMs > 0L) ceil(lockMs / 1000.0).toInt() else 0
        return nextState to PinVerifyResult(
            success = false,
            lockedRemainingSeconds = remSec,
            failedAttempts = nextAttempts
        )
    }

    fun formatLockoutDuration(remainingSeconds: Int): String {
        val safe = remainingSeconds.coerceAtLeast(1)
        val m = safe / 60
        val s = safe % 60
        return when {
            m > 0 && s > 0 -> "${m}m ${s}s"
            m > 0 -> "${m}m"
            else -> "${s}s"
        }
    }

    fun formatLockoutMessage(remainingSeconds: Int): String =
        "Troppi tentativi, riprova tra ${formatLockoutDuration(remainingSeconds)}."
}
