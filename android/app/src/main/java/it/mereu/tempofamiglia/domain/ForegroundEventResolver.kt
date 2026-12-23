package it.mereu.tempofamiglia.domain

data class SimpleUsageEvent(
    val packageName: String,
    val timestampMs: Long,
    val isResumed: Boolean,
    val isPausedOrStopped: Boolean
)

/**
 * Risolve l'app attualmente in primo piano dai soli eventi UsageStatsManager.
 * - Se non ci sono nuovi eventi nella finestra di polling, mantiene [previousPackage]
 *   (sessione continua, es. partita lunga).
 * - Se l'evento più recente è PAUSED/STOPPED per l'app attiva senza un successivo RESUMED,
 *   restituisce null (uscita verso launcher/Home o schermo sospeso).
 * - Ignora PAUSED(old) arrivati fuori ordine dopo RESUMED(new).
 */
object ForegroundEventResolver {
    fun resolveForeground(
        previousPackage: String?,
        events: List<SimpleUsageEvent>
    ): String? {
        if (events.isEmpty()) return previousPackage
        var active = previousPackage
        val ordered = events.sortedBy { it.timestampMs }
        for (event in ordered) {
            if (event.packageName.isBlank()) continue
            when {
                event.isResumed -> active = event.packageName
                event.isPausedOrStopped -> {
                    if (active == event.packageName) {
                        active = null
                    }
                }
            }
        }
        return active
    }
}
