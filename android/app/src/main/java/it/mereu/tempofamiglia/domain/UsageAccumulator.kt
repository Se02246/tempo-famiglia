package it.mereu.tempofamiglia.domain

import java.util.UUID

/**
 * Accumulatore monotono puro che tiene traccia ESATTA del package e del dayKey
 * a cui appartengono i millisecondi accumulati.
 * Risolve l'attribuzione errata a cavallo di mezzanotte o al cambio app.
 */
class UsageAccumulator(initialElapsedMs: Long = 0L) {
    var accPackage: String? = null
        private set
    var accDayKey: String? = null
        private set
    var accCategoryId: String? = null
        private set
    var accumulatedMs: Long = 0L
        private set
    var lastElapsedMs: Long = initialElapsedMs
        private set

    fun account(
        nowElapsedMs: Long,
        activePackage: String?,
        activeDayKey: String,
        isManaged: Boolean,
        categoryId: String? = null,
        maxGapMs: Long = 15_000L
    ) {
        val dt = nowElapsedMs - lastElapsedMs
        lastElapsedMs = nowElapsedMs
        if (dt <= 0L || dt > maxGapMs) return
        if (!isManaged || activePackage.isNullOrBlank()) return

        if (accPackage == null || accDayKey == null) {
            accPackage = activePackage
            accDayKey = activeDayKey
            accCategoryId = categoryId
        } else if (accDayKey != activeDayKey) {
            if (accumulatedMs < 1000L) {
                accumulatedMs = 0L
                accPackage = activePackage
                accDayKey = activeDayKey
                accCategoryId = categoryId
            } else {
                // Do not mix new-day time into an unflushed previous day
                return
            }
        }
        accumulatedMs += dt
    }

    /**
     * Genera un delta con il package e il dayKey ACCUMULATI (non quelli nuovi dopo mezzanotte).
     */
    fun flushIfReady(
        minWholeSeconds: Int = 5,
        nowWallMs: Long = System.currentTimeMillis(),
        force: Boolean = false
    ): UsageDelta? {
        val pkg = accPackage
        val day = accDayKey
        val wholeSeconds = (accumulatedMs / 1000L).toInt()
        if (wholeSeconds <= 0 || pkg.isNullOrBlank() || day.isNullOrBlank()) {
            if (accumulatedMs == 0L || (force && accumulatedMs < 1000L)) {
                accumulatedMs = 0L
                accPackage = null
                accDayKey = null
                accCategoryId = null
            }
            return null
        }
        if (!force && wholeSeconds < minWholeSeconds) return null

        accumulatedMs -= wholeSeconds * 1000L
        val delta = UsageDelta(
            eventId = UUID.randomUUID().toString(),
            dayKey = day,
            packageName = pkg,
            seconds = wholeSeconds,
            recordedAtMs = nowWallMs,
            synced = false,
            categoryId = accCategoryId
        )
        if (accumulatedMs < 1000L && force) {
            accumulatedMs = 0L
            accPackage = null
            accDayKey = null
            accCategoryId = null
        }
        return delta
    }

    /**
     * Da chiamare quando cambia app in primo piano O cambia giorno (mezzanotte Europe/Rome):
     * prima accredita i millisecondi residui al vecchio (package, dayKey), poi li flusha con quei valori
     * e imposta il nuovo contesto.
     */
    fun switchContext(
        nowElapsedMs: Long,
        nextPackage: String?,
        nextDayKey: String,
        prevManaged: Boolean,
        nowWallMs: Long = System.currentTimeMillis(),
        nextCategoryId: String? = null,
        maxGapMs: Long = 15_000L
    ): UsageDelta? {
        if (accPackage != null && accDayKey != null) {
            account(nowElapsedMs, accPackage, accDayKey!!, prevManaged, accCategoryId, maxGapMs)
        } else {
            lastElapsedMs = nowElapsedMs
        }
        val flushed = flushIfReady(minWholeSeconds = 1, nowWallMs = nowWallMs, force = true)
        accumulatedMs = 0L
        accPackage = if (!nextPackage.isNullOrBlank()) nextPackage else null
        accDayKey = if (!nextPackage.isNullOrBlank()) nextDayKey else null
        accCategoryId = if (!nextPackage.isNullOrBlank()) nextCategoryId else null
        return flushed
    }

    fun rolloverDayIfNeeded(
        nowElapsedMs: Long,
        nextPackage: String?,
        nextDayKey: String,
        prevManaged: Boolean,
        nowWallMs: Long = System.currentTimeMillis(),
        nextCategoryId: String? = null,
        maxGapMs: Long = 15_000L
    ): UsageDelta? {
        if (accDayKey != null && accDayKey != nextDayKey) {
            return switchContext(
                nowElapsedMs = nowElapsedMs,
                nextPackage = nextPackage,
                nextDayKey = nextDayKey,
                prevManaged = prevManaged,
                nowWallMs = nowWallMs,
                nextCategoryId = nextCategoryId,
                maxGapMs = maxGapMs
            )
        }
        return null
    }

    fun pendingDeltaPreview(nowWallMs: Long = System.currentTimeMillis()): UsageDelta? {
        val pkg = accPackage
        val day = accDayKey
        val wholeSeconds = (accumulatedMs / 1000L).toInt()
        if (wholeSeconds <= 0 || pkg.isNullOrBlank() || day.isNullOrBlank()) return null
        return UsageDelta(
            eventId = "in_flight",
            dayKey = day,
            packageName = pkg,
            seconds = wholeSeconds,
            recordedAtMs = nowWallMs,
            synced = false,
            categoryId = accCategoryId
        )
    }

    fun resetTracking(nowElapsedMs: Long) {
        accumulatedMs = 0L
        accPackage = null
        accDayKey = null
        accCategoryId = null
        lastElapsedMs = nowElapsedMs
    }

    companion object {
        /**
         * Elimina tutti i delta locali (sincronizzati E non sincronizzati) di [dayKey]
         * registrati prima o durante [resetAtMs], preservando quelli successivi.
         * Se [resetAtMs] == 0 (retrocompatibilità), scarta solo quelli già sincronizzati di [dayKey].
         */
        fun pruneDeltasForReset(
            deltas: List<UsageDelta>,
            dayKey: String,
            resetAtMs: Long
        ): List<UsageDelta> {
            return if (resetAtMs > 0L) {
                deltas.filterNot { it.dayKey == dayKey && it.recordedAtMs <= resetAtMs }
            } else {
                deltas.filterNot { it.dayKey == dayKey && it.synced }
            }
        }
    }
}
