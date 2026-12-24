package it.mereu.tempofamiglia.domain

data class SimpleUsageEvent(
    val packageName: String,
    val timestampMs: Long,
    val isResumed: Boolean,
    val isPausedOrStopped: Boolean,
    val className: String? = null,
    val isStopped: Boolean = false,
    val isScreenOff: Boolean = false
)

data class UsageStatSnapshot(
    val packageName: String,
    val lastTimeUsedMs: Long
)

/**
 * Risolve l'app attualmente in primo piano ricostruendo lo stato da un'intera finestra
 * ampia di eventi UsageStatsManager (senza scartare eventi con timestamp <= ultimo visto).
 *
 * - Deduplica per (timestampMs, packageName, className, kind).
 * - A parità di timestamp ordina STOPPED/PAUSED prima di RESUMED così le transizioni
 *   istantanee tra app o activity convergono sempre sull'app realmente aperta.
 * - Gestisce multi-activity e PiP tenendo traccia delle activity resumed per (package, className):
 *   uno STOPPED ritardato di un'activity precedente (es. SplashActivity) non azzera
 *   l'activity corrente dello stesso package.
 * - Supporta un cross-check prudente su queryUsageStats (lastTimeUsed) per i casi in cui
 *   queryEvents omette un RESUMED recente, senza mai resuscitare app già messe in pausa/fermate.
 * - Se la finestra non contiene eventi utili, mantiene [previousPackage] (sessione continua).
 */
object ForegroundEventResolver {
    const val DEFAULT_FALLBACK_RECENCY_MS = 15_000L
    private const val FUTURE_SKEW_TOLERANCE_MS = 5_000L

    private fun kindRank(event: SimpleUsageEvent): Int = when {
        event.isScreenOff -> 3
        event.isResumed -> 2
        event.isPausedOrStopped && event.isStopped -> 0
        else -> 1
    }

    fun resolveForeground(
        previousPackage: String?,
        events: List<SimpleUsageEvent>,
        recentUsageStats: List<UsageStatSnapshot> = emptyList(),
        nowWallMs: Long = 0L,
        fallbackRecencyMs: Long = DEFAULT_FALLBACK_RECENCY_MS
    ): String? {
        val valid = events.filter { event ->
            event.isScreenOff || (event.packageName.isNotBlank() && (event.isResumed || event.isPausedOrStopped))
        }

        val ordered = valid
            .distinctBy { event ->
                QuadKey(event.timestampMs, event.packageName, event.className, kindRank(event))
            }
            .sortedWith(compareBy<SimpleUsageEvent>({ it.timestampMs }, { kindRank(it) }))

        val activeActivities = LinkedHashMap<Pair<String, String?>, Pair<Long, Long>>()
        var inheritedPackage: String? = previousPackage
        var latestEventTs = 0L
        var seq = 0L

        for (event in ordered) {
            if (event.timestampMs > latestEventTs) {
                latestEventTs = event.timestampMs
            }
            when {
                event.isScreenOff -> {
                    activeActivities.clear()
                    inheritedPackage = null
                }
                event.isResumed -> {
                    inheritedPackage = null
                    activeActivities[event.packageName to event.className] = event.timestampMs to (++seq)
                }
                event.isPausedOrStopped -> {
                    if (inheritedPackage == event.packageName) {
                        inheritedPackage = null
                    }
                    if (event.className != null) {
                        activeActivities.remove(event.packageName to event.className)
                        if (!event.isStopped) {
                            val nullKey = event.packageName to null
                            val nullEntry = activeActivities[nullKey]
                            if (nullEntry != null && nullEntry.first <= event.timestampMs) {
                                activeActivities.remove(nullKey)
                            }
                        }
                    } else if (!event.isStopped) {
                        val iter = activeActivities.entries.iterator()
                        while (iter.hasNext()) {
                            val entry = iter.next()
                            if (entry.key.first == event.packageName && entry.value.first <= event.timestampMs) {
                                iter.remove()
                            }
                        }
                    }
                    // Se className == null e isStopped == true, non rimuoviamo activity resumed in questa
                    // finestra: un'activity in foreground passa sempre da PAUSED prima di STOPPED, quindi
                    // uno STOPPED senza className senza successivo PAUSED è uno stop ritardato di un'activity
                    // precedente (inheritedPackage è già stato azzerato sopra).
                }
            }
        }

        val bestActivity = activeActivities.entries.maxWithOrNull(
            compareBy({ it.value.first }, { it.value.second })
        )
        val eventResolved = bestActivity?.key?.first ?: inheritedPackage

        val bestStat = recentUsageStats
            .asSequence()
            .filter { stat ->
                stat.packageName.isNotBlank() &&
                    stat.lastTimeUsedMs > 0L &&
                    (nowWallMs <= 0L || stat.lastTimeUsedMs <= nowWallMs + FUTURE_SKEW_TOLERANCE_MS)
            }
            .maxByOrNull { it.lastTimeUsedMs }

        if (bestStat != null && bestStat.lastTimeUsedMs > latestEventTs) {
            val keepStable = bestStat.packageName == previousPackage && latestEventTs > 0L
            val isRecent = nowWallMs <= 0L || (nowWallMs - bestStat.lastTimeUsedMs) in 0L..fallbackRecencyMs
            if (keepStable || isRecent) {
                return bestStat.packageName
            }
        }

        return eventResolved
    }

    private data class QuadKey(
        val timestampMs: Long,
        val packageName: String,
        val className: String?,
        val kind: Int
    )
}
