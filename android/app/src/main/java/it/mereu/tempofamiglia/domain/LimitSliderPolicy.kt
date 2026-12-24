package it.mereu.tempofamiglia.domain

import kotlin.math.abs

enum class LimitValueKind {
    BLOCKED,
    TIMED,
    UNLIMITED
}

/**
 * Policy unica per gli slider limiti 0..24 ore (0 = Bloccato, 24h / 1440m = Illimitato).
 * Indipendente da Compose così da essere testabile su JVM e condivisa da dominio e UI.
 */
object LimitSliderPolicy {
    const val MIN_MINUTES = 0
    const val UNLIMITED_MINUTES = 1440

    /**
     * 69 stop ordinati da 0 a 1440 minuti:
     * - 0..60 passo 5m (13 valori)
     * - 75..360 passo 15m (20 valori)
     * - 390..1440 passo 30m (36 valori)
     */
    val SLIDER_STOPS_MINUTES: List<Int> = buildList {
        var m = 0
        while (m <= 60) {
            add(m)
            m += 5
        }
        m = 75
        while (m <= 360) {
            add(m)
            m += 15
        }
        m = 390
        while (m <= UNLIMITED_MINUTES) {
            add(m)
            m += 30
        }
    }

    fun normalizeStoredLimit(minutes: Int?): Int? = when {
        minutes == null -> null
        minutes <= MIN_MINUTES -> MIN_MINUTES
        minutes >= UNLIMITED_MINUTES -> null
        else -> minutes
    }

    fun classify(limitMinutes: Int?): LimitValueKind = when (val norm = normalizeStoredLimit(limitMinutes)) {
        null -> LimitValueKind.UNLIMITED
        MIN_MINUTES -> LimitValueKind.BLOCKED
        else -> LimitValueKind.TIMED
    }

    fun limitToSliderMinutes(limitMinutes: Int?): Int =
        normalizeStoredLimit(limitMinutes) ?: UNLIMITED_MINUTES

    fun sliderMinutesToLimit(sliderMinutes: Int): Int? = when {
        sliderMinutes <= MIN_MINUTES -> MIN_MINUTES
        sliderMinutes >= UNLIMITED_MINUTES -> null
        else -> sliderMinutes
    }

    fun limitToStopIndex(limitMinutes: Int?): Int {
        val lastIdx = SLIDER_STOPS_MINUTES.lastIndex
        val norm = normalizeStoredLimit(limitMinutes) ?: return lastIdx
        if (norm == MIN_MINUTES) return 0
        var bestIdx = 1
        var bestDiff = Int.MAX_VALUE
        for (i in 1 until lastIdx) {
            val diff = abs(SLIDER_STOPS_MINUTES[i] - norm)
            if (diff < bestDiff) {
                bestDiff = diff
                bestIdx = i
            }
        }
        return bestIdx.coerceIn(1, lastIdx - 1)
    }

    fun stopIndexToLimit(index: Int): Int? {
        val clamped = index.coerceIn(0, SLIDER_STOPS_MINUTES.lastIndex)
        return sliderMinutesToLimit(SLIDER_STOPS_MINUTES[clamped])
    }

    fun stepDown(currentLimitMinutes: Int?): Int? {
        val current = limitToSliderMinutes(currentLimitMinutes)
        if (current <= MIN_MINUTES) return MIN_MINUTES
        var prev = MIN_MINUTES
        for (stop in SLIDER_STOPS_MINUTES) {
            if (stop < current) {
                prev = stop
            } else {
                break
            }
        }
        return sliderMinutesToLimit(prev)
    }

    fun stepUp(currentLimitMinutes: Int?): Int? {
        val norm = normalizeStoredLimit(currentLimitMinutes) ?: return null
        for (stop in SLIDER_STOPS_MINUTES) {
            if (stop > norm) {
                return sliderMinutesToLimit(stop)
            }
        }
        return null
    }

    /**
     * Migra in modo idempotente una configurazione esistente alla rappresentazione canonica:
     * - valori >= 1440 -> null (Illimitato)
     * - valori < 0 -> 0 (Bloccato)
     * - valori 0..1439 invariati
     * - per deviceLimitOverrides preserva la distinzione chiave assente vs chiave con null
     * - per appOverrides rimuove le chiavi con valore >= 1440 (illimitato / segue categoria)
     */
    fun migrateConfig(config: FamilyConfig): FamilyConfig {
        val nextGlobal = normalizeStoredLimit(config.globalDailyLimitMinutes)
        val nextDeviceDefault = normalizeStoredLimit(config.deviceDailyLimitMinutes)

        val nextDevicePerDay = config.devicePerDayLimits.mapValues { (_, v) -> normalizeStoredLimit(v) }
        val nextDeviceOverrides = LinkedHashMap<String, Int?>(config.deviceLimitOverrides.size)
        for ((devId, v) in config.deviceLimitOverrides) {
            nextDeviceOverrides[devId] = normalizeStoredLimit(v)
        }

        val nextCategories = config.categories.map { cat ->
            val normDaily = normalizeStoredLimit(cat.dailyLimitMinutes)
            val normPerDay = cat.perDayLimits.mapValues { (_, v) -> normalizeStoredLimit(v) }
            if (normDaily == cat.dailyLimitMinutes && normPerDay == cat.perDayLimits) {
                cat
            } else {
                cat.copy(dailyLimitMinutes = normDaily, perDayLimits = normPerDay)
            }
        }

        val nextAppOverrides = LinkedHashMap<String, Int>(config.appOverrides.size)
        for ((pkg, v) in config.appOverrides) {
            val norm = normalizeStoredLimit(v)
            if (norm != null) {
                nextAppOverrides[pkg] = norm
            }
        }

        if (nextGlobal == config.globalDailyLimitMinutes &&
            nextDeviceDefault == config.deviceDailyLimitMinutes &&
            nextDevicePerDay == config.devicePerDayLimits &&
            nextDeviceOverrides == config.deviceLimitOverrides &&
            nextCategories == config.categories &&
            nextAppOverrides == config.appOverrides
        ) {
            return config
        }

        return config.copy(
            globalDailyLimitMinutes = nextGlobal,
            deviceDailyLimitMinutes = nextDeviceDefault,
            devicePerDayLimits = nextDevicePerDay,
            deviceLimitOverrides = nextDeviceOverrides,
            categories = nextCategories,
            appOverrides = nextAppOverrides
        )
    }
}
