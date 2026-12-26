package it.mereu.tempofamiglia

import it.mereu.tempofamiglia.domain.AppAssignmentMode
import it.mereu.tempofamiglia.domain.AuthValidation
import it.mereu.tempofamiglia.domain.BlockDecision
import it.mereu.tempofamiglia.domain.BlockReason
import it.mereu.tempofamiglia.domain.BreakdownBarReference
import it.mereu.tempofamiglia.domain.CategoryAssignmentSource
import it.mereu.tempofamiglia.domain.CategoryRule
import it.mereu.tempofamiglia.domain.ConfigMutations
import it.mereu.tempofamiglia.domain.ControlsSection
import it.mereu.tempofamiglia.domain.DeviceLimitMode
import it.mereu.tempofamiglia.domain.DeviceLimitSource
import it.mereu.tempofamiglia.domain.DeviceRole
import it.mereu.tempofamiglia.domain.DeviceRolePolicy
import it.mereu.tempofamiglia.domain.DowntimeRule
import it.mereu.tempofamiglia.domain.FamilyConfig
import it.mereu.tempofamiglia.domain.ForegroundEventResolver
import it.mereu.tempofamiglia.domain.GroupRegistry
import it.mereu.tempofamiglia.domain.GroupRegistryState
import it.mereu.tempofamiglia.domain.LimitEngine
import it.mereu.tempofamiglia.domain.LimitExemptions
import it.mereu.tempofamiglia.domain.LimitSliderPolicy
import it.mereu.tempofamiglia.domain.LimitValueKind
import it.mereu.tempofamiglia.domain.MainNavState
import it.mereu.tempofamiglia.domain.ManagedGroup
import it.mereu.tempofamiglia.domain.OverlayAction
import it.mereu.tempofamiglia.domain.OverlayStateMachine
import it.mereu.tempofamiglia.domain.PermissionSnapshot
import it.mereu.tempofamiglia.domain.PinCrypto
import it.mereu.tempofamiglia.domain.PinLockoutPolicy
import it.mereu.tempofamiglia.domain.PinLockoutState
import it.mereu.tempofamiglia.domain.RemoteTotals
import it.mereu.tempofamiglia.domain.SeedDefaults
import it.mereu.tempofamiglia.domain.ServerGuideInfo
import it.mereu.tempofamiglia.domain.SimpleUsageEvent
import it.mereu.tempofamiglia.domain.ChartGranularity
import it.mereu.tempofamiglia.domain.DayStatsEntry
import it.mereu.tempofamiglia.domain.StatsEngine
import it.mereu.tempofamiglia.domain.StatsPeriod
import it.mereu.tempofamiglia.domain.StepNavState
import it.mereu.tempofamiglia.domain.TransitionDirection
import it.mereu.tempofamiglia.domain.UnlimitedCountingPolicy
import it.mereu.tempofamiglia.domain.UrlPolicy
import it.mereu.tempofamiglia.domain.UsageAccumulator
import it.mereu.tempofamiglia.domain.UsageDelta
import it.mereu.tempofamiglia.domain.UsageMode
import it.mereu.tempofamiglia.domain.UsageProgressPolicy
import it.mereu.tempofamiglia.domain.UsageProgressStatus
import it.mereu.tempofamiglia.domain.UsageStatSnapshot
import it.mereu.tempofamiglia.domain.WidgetFormatter
import it.mereu.tempofamiglia.domain.WidgetSizeTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.URI
import javax.xml.parsers.DocumentBuilderFactory

class LimitEngineTest {

    private val day = "2026-12-23"
    private val wednesday = 3

    /**
     * Configurazione di test con limiti numerici espliciti per esercitare il motore limiti
     * (i seed di produzione v1.15 sono intenzionalmente tutti illimitati).
     */
    private fun testConfigWithLimits(nowMs: Long = 1000L, deviceId: String = "tablet"): FamilyConfig =
        FamilyConfig(
            childName = "Profilo",
            avatarColorHex = "#1A73E8",
            warningThresholdMinutes = 10,
            globalDailyLimitMinutes = null,
            categories = listOf(
                CategoryRule(
                    id = "giochi",
                    name = "Giochi",
                    icon = "games",
                    colorHex = "#1A73E8",
                    enabled = true,
                    dailyLimitMinutes = 60,
                    packages = listOf("com.epicgames.fortnite", "com.mojang.minecraftpe", "com.roblox.client")
                ),
                CategoryRule(
                    id = "film",
                    name = "Film",
                    icon = "film",
                    colorHex = "#E37400",
                    enabled = true,
                    dailyLimitMinutes = 180,
                    packages = listOf("com.netflix.mediaclient", "com.amazon.avod.thirdpartyclient")
                )
            ),
            updatedAtMs = nowMs,
            updatedByDeviceId = deviceId
        )

    @Test
    fun crossDeviceCategorySumBlocksAllAppsInCategory() {
        val cfg = testConfigWithLimits(nowMs = 1000L, deviceId = "tablet")
        // Remote totals from another device: Fortnite 35 min
        val remote = RemoteTotals(
            dayKey = day,
            byPackageSeconds = mapOf("com.epicgames.fortnite" to 35 * 60),
            byDeviceSeconds = mapOf("mamma" to 35 * 60)
        )
        // Local unsynced: Minecraft 25 min + already synced delta (must NOT double count!)
        val deltas = listOf(
            UsageDelta("e1", day, "com.mojang.minecraftpe", 25 * 60, 1000L, synced = false),
            UsageDelta("e2", day, "com.epicgames.fortnite", 35 * 60, 1000L, synced = true)
        )

        val summary = LimitEngine.computeEffectiveTotals(cfg, day, wednesday, remote, deltas, "tablet")
        assertEquals(60 * 60, summary.byCategory["giochi"]!!.usedSeconds)
        assertTrue(summary.byCategory["giochi"]!!.blocked)

        // Roblox (never opened today) MUST also be blocked because category Giochi expired
        val robloxDecision = LimitEngine.evaluatePackage("com.roblox.client", cfg, summary, wednesday, 15 * 60)
        assertTrue(robloxDecision.blocked)
        assertEquals(BlockReason.CATEGORY_LIMIT, robloxDecision.reason)

        // Netflix (category Film) stays allowed
        val netflixDecision = LimitEngine.evaluatePackage("com.netflix.mediaclient", cfg, summary, wednesday, 15 * 60)
        assertFalse(netflixDecision.blocked)
    }

    @Test
    fun extraTimeUnblocksCategoryAndDayChangeResets() {
        var cfg = testConfigWithLimits(nowMs = 1000L, deviceId = "tablet")
        val remote = RemoteTotals(
            dayKey = day,
            byPackageSeconds = mapOf("com.epicgames.fortnite" to 60 * 60),
            byDeviceSeconds = mapOf("tablet" to 60 * 60)
        )
        val before = LimitEngine.computeEffectiveTotals(cfg, day, wednesday, remote, emptyList())
        assertTrue(before.byCategory["giochi"]!!.blocked)

        cfg = ConfigMutations.grantExtraTime(cfg, day, "giochi", 15, 2000L, "tablet")
        val afterExtra = LimitEngine.computeEffectiveTotals(cfg, day, wednesday, remote, emptyList())
        assertEquals(75 * 60, afterExtra.byCategory["giochi"]!!.limitSeconds)
        assertFalse(afterExtra.byCategory["giochi"]!!.blocked)

        // Next day: neither yesterday's remote totals nor yesterday's extra time apply
        val nextDay = "2026-12-24"
        val tomorrow = LimitEngine.computeEffectiveTotals(cfg, nextDay, 4, remote, emptyList())
        assertEquals(0, tomorrow.totalSeconds)
        assertEquals(60 * 60, tomorrow.byCategory["giochi"]!!.limitSeconds)
        assertFalse(tomorrow.byCategory["giochi"]!!.blocked)
    }

    @Test
    fun perDayLimitsAndUnlimitedCategory() {
        var cfg = testConfigWithLimits(nowMs = 1000L, deviceId = "tablet")
        val giochi = cfg.categories.first { it.id == "giochi" }.copy(
            perDayLimits = mapOf(6 to 120, 7 to null) // Sabato 2h, Domenica illimitato
        )
        cfg = ConfigMutations.upsertCategory(cfg, giochi, 2000L, "tablet")

        assertEquals(60, LimitEngine.effectiveCategoryLimitMinutes(giochi, cfg, day, wednesday))
        assertEquals(120, LimitEngine.effectiveCategoryLimitMinutes(giochi, cfg, day, 6))
        assertNull(LimitEngine.effectiveCategoryLimitMinutes(giochi, cfg, day, 7))
    }

    @Test
    fun appOverrideBlocksSingleAppEvenInsideCategory() {
        var cfg = testConfigWithLimits(nowMs = 1000L, deviceId = "tablet")
        cfg = ConfigMutations.setAppOverride(cfg, "com.roblox.client", 20, 2000L, "tablet")
        val deltas = listOf(UsageDelta("r1", day, "com.roblox.client", 20 * 60, 2000L, synced = false))
        val summary = LimitEngine.computeEffectiveTotals(cfg, day, wednesday, null, deltas)

        // Roblox blocked by override (20m), Fortnite allowed (category Giochi still has 40m left)
        val roblox = LimitEngine.evaluatePackage("com.roblox.client", cfg, summary, wednesday, 14 * 60)
        assertTrue(roblox.blocked)
        assertEquals(BlockReason.APP_LIMIT, roblox.reason)

        val fortnite = LimitEngine.evaluatePackage("com.epicgames.fortnite", cfg, summary, wednesday, 14 * 60)
        assertFalse(fortnite.blocked)
    }

    @Test
    fun globalLimitBlocksAllManagedCategories() {
        var cfg = testConfigWithLimits(nowMs = 1000L, deviceId = "tablet")
        cfg = ConfigMutations.updateGlobalLimit(cfg, 90, 2000L, "tablet")
        val deltas = listOf(
            UsageDelta("a", day, "com.epicgames.fortnite", 30 * 60, 2000L),
            UsageDelta("b", day, "com.netflix.mediaclient", 60 * 60, 2000L)
        )
        val summary = LimitEngine.computeEffectiveTotals(cfg, day, wednesday, null, deltas)
        assertTrue(summary.globalBlocked)
        assertTrue(LimitEngine.evaluatePackage("com.netflix.mediaclient", cfg, summary, wednesday, 15 * 60).blocked)
        assertEquals(
            BlockReason.GLOBAL_LIMIT,
            LimitEngine.evaluatePackage("com.netflix.mediaclient", cfg, summary, wednesday, 15 * 60).reason
        )
    }

    @Test
    fun downtimeOvernightAndExemptCategory() {
        var cfg = testConfigWithLimits(nowMs = 1000L, deviceId = "tablet")
        cfg = ConfigMutations.updateDowntime(
            cfg,
            DowntimeRule(
                enabled = true,
                startMinutes = 21 * 60,
                endMinutes = 7 * 60 + 30,
                daysOfWeek = setOf(1, 2, 3, 4, 5), // Domenica->Giovedì sera (Lun..Ven)
                exemptCategoryIds = setOf("film")
            ),
            2000L,
            "tablet"
        )
        val summary = LimitEngine.computeEffectiveTotals(cfg, day, wednesday, null, emptyList())

        // 22:00 on Wednesday -> inside downtime
        assertTrue(LimitEngine.isInDowntime(cfg.downtime, 3, 22 * 60))
        // 06:30 on Saturday (prev day = Friday in set!) -> inside downtime
        assertTrue(LimitEngine.isInDowntime(cfg.downtime, 6, 6 * 60 + 30))
        // 06:30 on Sunday (prev day = Saturday NOT in set) -> outside downtime
        assertFalse(LimitEngine.isInDowntime(cfg.downtime, 7, 6 * 60 + 30))
        // 15:00 on Wednesday -> outside downtime
        assertFalse(LimitEngine.isInDowntime(cfg.downtime, 3, 15 * 60))

        // Giochi blocked during downtime, Film exempt
        val giochiDecision = LimitEngine.evaluatePackage("com.roblox.client", cfg, summary, 3, 22 * 60)
        assertTrue(giochiDecision.blocked)
        assertEquals(BlockReason.DOWNTIME, giochiDecision.reason)
        assertFalse(LimitEngine.evaluatePackage("com.netflix.mediaclient", cfg, summary, 3, 22 * 60).blocked)
    }

    @Test
    fun singleCategoryAssignmentMovesAppCleanly() {
        var cfg = testConfigWithLimits(nowMs = 1000L, deviceId = "tablet")
        cfg = ConfigMutations.assignAppToCategory(cfg, "com.roblox.client", "film", 2000L, "tablet")
        assertFalse(cfg.categories.first { it.id == "giochi" }.packages.contains("com.roblox.client"))
        assertTrue(cfg.categories.first { it.id == "film" }.packages.contains("com.roblox.client"))
    }

    @Test
    fun lwwConflictResolution() {
        val local = SeedDefaults.defaultConfig(nowMs = 5000L, deviceId = "dev-a").copy(childName = "Locale")
        val olderRemote = local.copy(childName = "Vecchio", updatedAtMs = 4000L, updatedByDeviceId = "dev-z")
        val tieRemote = local.copy(childName = "TieWinner", updatedAtMs = 5000L, updatedByDeviceId = "dev-b")
        val newerRemote = local.copy(childName = "Nuovo", updatedAtMs = 6000L, updatedByDeviceId = "dev-a")

        assertEquals("Locale", LimitEngine.resolveConfigConflict(local, olderRemote).childName)
        assertEquals("TieWinner", LimitEngine.resolveConfigConflict(local, tieRemote).childName)
        assertEquals("Nuovo", LimitEngine.resolveConfigConflict(local, newerRemote).childName)
    }

    @Test
    fun pinCryptoHashesWithSaltAndVerifies() {
        val h1 = PinCrypto.hashPin("1234")
        val h2 = PinCrypto.hashPin("1234")
        assertNotEquals(h1, h2) // random salt per hash
        assertFalse(h1.contains("1234"))
        assertTrue(PinCrypto.verifyPin("1234", h1))
        assertTrue(PinCrypto.verifyPin("1234", h2))
        assertFalse(PinCrypto.verifyPin("9999", h1))
        assertFalse(PinCrypto.isValidPinFormat("12"))
        assertTrue(PinCrypto.isValidPinFormat("2580"))
    }

    @Test
    fun overlayStateMachineDoesNotAutoDismissOnLauncherOrOtherApp() {
        val sm = OverlayStateMachine()
        val blockedRoblox = BlockDecision(
            blocked = true,
            reason = BlockReason.CATEGORY_LIMIT,
            title = "Tempo Giochi finito",
            packageName = "com.roblox.client",
            categoryId = "giochi"
        )
        val allowedLauncher = BlockDecision(blocked = false, packageName = "com.sec.android.app.launcher")
        val allowedOther = BlockDecision(blocked = false, packageName = "com.netflix.mediaclient")
        val unblockedRoblox = BlockDecision(blocked = false, packageName = "com.roblox.client")

        // App bloccata -> mostra overlay
        val a1 = sm.onForegroundEvaluation("com.roblox.client", blockedRoblox)
        assertTrue(a1 is OverlayAction.Show)
        assertEquals("com.roblox.client", sm.activeBlockedPackage)

        // Launcher o altra app in foreground -> overlay NON deve chiudersi
        assertTrue(sm.onForegroundEvaluation("com.sec.android.app.launcher", allowedLauncher) is OverlayAction.Keep)
        assertTrue(sm.onForegroundEvaluation("com.netflix.mediaclient", allowedOther) is OverlayAction.Keep)
        assertEquals("com.roblox.client", sm.activeBlockedPackage)

        // Rivalutazione ancora bloccata -> Keep
        assertTrue(sm.onReevaluateActive(blockedRoblox) is OverlayAction.Keep)

        // Genitore concede tempo extra -> ora Roblox risulta sbloccato -> Dismiss
        assertTrue(sm.onReevaluateActive(unblockedRoblox) is OverlayAction.Dismiss)
        assertNull(sm.activeBlockedPackage)

        // Nuovo blocco + tocco utente "Torna alla Home" -> Dismiss
        assertTrue(sm.onForegroundEvaluation("com.roblox.client", blockedRoblox) is OverlayAction.Show)
        assertTrue(sm.onUserDismissToHome() is OverlayAction.Dismiss)
        assertNull(sm.activeBlockedPackage)
    }

    @Test
    fun urlPolicyAllowsHttpsAndLoopbackOnly() {
        assertEquals("https://tempo.tuodominio.it", UrlPolicy.normalizeServerUrl("  https://tempo.tuodominio.it///  "))

        assertNull(UrlPolicy.validateServerUrl("https://tempo.tuodominio.it"))
        assertNull(UrlPolicy.validateServerUrl("https://tempo.tuodominio.it:8443"))
        assertNull(UrlPolicy.validateServerUrl("https://tempo.tuodominio.it/"))
        assertNull(UrlPolicy.validateServerUrl("http://localhost:3000"))
        assertNull(UrlPolicy.validateServerUrl("http://127.0.0.1:3000"))

        assertTrue(UrlPolicy.validateServerUrl("http://tempo.tuodominio.it") != null)
        assertTrue(UrlPolicy.validateServerUrl("http://192.168.1.50:3000") != null)
        assertTrue(UrlPolicy.validateServerUrl("https://user:pass@tempo.tuodominio.it") != null)
        assertTrue(UrlPolicy.validateServerUrl("https://user@tempo.tuodominio.it") != null)
        assertTrue(UrlPolicy.validateServerUrl("https://@tempo.tuodominio.it") != null)
        assertTrue(UrlPolicy.validateServerUrl("https://tempo.tuodominio.it?a=1") != null)
        assertTrue(UrlPolicy.validateServerUrl("https://tempo.tuodominio.it?") != null)
        assertTrue(UrlPolicy.validateServerUrl("https://tempo.tuodominio.it#top") != null)
        assertTrue(UrlPolicy.validateServerUrl("https://tempo.tuodominio.it con spazi") != null)
        assertTrue(UrlPolicy.validateServerUrl("ftp://tempo.tuodominio.it") != null)
        assertTrue(UrlPolicy.validateServerUrl("") != null)

        assertEquals(
            "Server raggiungibile (tempo-famiglia v1.0.0)",
            UrlPolicy.formatHealthOkMessage("tempo-famiglia", "1.0.0")
        )
        assertEquals(
            "Server raggiungibile (tempo-famiglia)",
            UrlPolicy.formatHealthOkMessage("tempo-famiglia", "")
        )
        assertEquals(
            "Server Tempo Famiglia raggiungibile",
            UrlPolicy.formatHealthOkMessage(null, null)
        )

        assertTrue(UrlPolicy.mapHealthErrorMessage(0, "URL non valido").contains("non valido"))
        assertTrue(UrlPolicy.mapHealthErrorMessage(-1, "SSLHandshakeException").contains("certificato"))
        assertTrue(UrlPolicy.mapHealthErrorMessage(-1, "SocketTimeoutException: timed out").contains("Timeout"))
        assertTrue(UrlPolicy.mapHealthErrorMessage(-1, "UnknownHostException").contains("Dominio"))
        assertTrue(UrlPolicy.mapHealthErrorMessage(-1, "ConnectException: Connection refused").contains("rifiutata"))
        assertTrue(UrlPolicy.mapHealthErrorMessage(-1, "Network error").contains("non raggiungibile"))
        assertTrue(UrlPolicy.mapHealthErrorMessage(404).contains("404"))
        assertTrue(UrlPolicy.mapHealthErrorMessage(502).contains("502"))
    }

    @Test
    fun pinLockoutPolicyExponentialBackoffAndReset() {
        var state = PinLockoutState()
        val t0 = 1_000_000L

        // Primi 4 errori: nessun blocco
        for (i in 1..4) {
            val (next, res) = PinLockoutPolicy.evaluateAttempt(state, pinMatches = false, nowMs = t0)
            state = next
            assertFalse(res.success)
            assertEquals(0, res.lockedRemainingSeconds)
            assertEquals(i, res.failedAttempts)
        }

        // 5° errore: blocco 30s
        val (s5, r5) = PinLockoutPolicy.evaluateAttempt(state, pinMatches = false, nowMs = t0)
        state = s5
        assertEquals(30, r5.lockedRemainingSeconds)

        // Durante il blocco anche il PIN corretto viene rifiutato
        val (_, blockedCorrect) = PinLockoutPolicy.evaluateAttempt(state, pinMatches = true, nowMs = t0 + 10_000L)
        assertFalse(blockedCorrect.success)
        assertEquals(20, blockedCorrect.lockedRemainingSeconds)

        // Scaduti i 30s, un altro errore raddoppia a 60s
        val (s6, r6) = PinLockoutPolicy.evaluateAttempt(state, pinMatches = false, nowMs = t0 + 31_000L)
        state = s6
        assertEquals(60, r6.lockedRemainingSeconds)

        // Verifica cap massimo 15 min (900s)
        assertEquals(900_000L, PinLockoutPolicy.computeLockoutDurationMs(20))

        // Scaduto il blocco, successo azzera tutto
        val (sOk, rOk) = PinLockoutPolicy.evaluateAttempt(state, pinMatches = true, nowMs = t0 + 95_000L)
        assertTrue(rOk.success)
        assertEquals(0, sOk.failedAttempts)
        assertEquals(0L, sOk.lockedUntilMs)
    }

    @Test
    fun usageAccumulatorMidnightRolloverAndResetPruning() {
        val acc = UsageAccumulator(initialElapsedMs = 0L)
        // 10s su Fortnite il 2026-12-23
        acc.account(nowElapsedMs = 10_000L, activePackage = "com.epicgames.fortnite", activeDayKey = "2026-12-23", isManaged = true)
        // Scatta mezzanotte e l'utente passa a Roblox: i secondi vecchi devono andare sul 23 e su Fortnite!
        val flushed = acc.switchContext(
            nowElapsedMs = 14_000L,
            nextPackage = "com.roblox.client",
            nextDayKey = "2026-12-24",
            prevManaged = true,
            nowWallMs = 5000L
        )
        assertEquals("2026-12-23", flushed!!.dayKey)
        assertEquals("com.epicgames.fortnite", flushed.packageName)
        assertEquals(14, flushed.seconds)

        // Reset pruning: rimuove delta sincronizzati E non sincronizzati <= resetAtMs, tiene quelli > resetAtMs
        val list = listOf(
            UsageDelta("old-synced", "2026-12-23", "com.roblox.client", 120, 1000L, synced = true),
            UsageDelta("old-offline", "2026-12-23", "com.roblox.client", 300, 2000L, synced = false),
            UsageDelta("post-reset", "2026-12-23", "com.roblox.client", 60, 2500L, synced = false),
            UsageDelta("yesterday", "2026-12-22", "com.roblox.client", 900, 500L, synced = false)
        )
        val kept = UsageAccumulator.pruneDeltasForReset(list, "2026-12-23", resetAtMs = 2000L)
        assertEquals(2, kept.size)
        assertEquals("post-reset", kept[0].eventId)
        assertEquals("yesterday", kept[1].eventId)
    }

    @Test
    fun familyLinkKidsPackageExemptDuringDowntime() {
        var cfg = SeedDefaults.defaultConfig(nowMs = 1000L, deviceId = "tablet")
        cfg = ConfigMutations.updateDowntime(
            cfg,
            DowntimeRule(enabled = true, startMinutes = 21 * 60, endMinutes = 7 * 60, daysOfWeek = setOf(1, 2, 3, 4, 5, 6, 7)),
            2000L,
            "tablet"
        )
        val summary = LimitEngine.computeEffectiveTotals(cfg, day, wednesday, null, emptyList())
        val fl = LimitEngine.evaluatePackage("com.google.android.apps.kids.familylinkhelper", cfg, summary, wednesday, 22 * 60)
        assertFalse(fl.blocked)
    }

    @Test
    fun foregroundEventResolverAndPermissionSnapshotWithoutAccessibility() {
        // Nessun nuovo evento -> mantiene app in sessione continua
        assertEquals(
            "com.mojang.minecraftpe",
            ForegroundEventResolver.resolveForeground("com.mojang.minecraftpe", emptyList())
        )

        // PAUSED dell'app attiva senza nuovo RESUMED -> null (launcher/Home)
        assertNull(
            ForegroundEventResolver.resolveForeground(
                "com.roblox.client",
                listOf(
                    SimpleUsageEvent("com.roblox.client", 1000L, isResumed = false, isPausedOrStopped = true)
                )
            )
        )

        // Cambio app A -> B con PAUSED(A) fuori ordine dopo RESUMED(B) -> resta B
        val resolved = ForegroundEventResolver.resolveForeground(
            "com.epicgames.fortnite",
            listOf(
                SimpleUsageEvent("com.netflix.mediaclient", 2000L, isResumed = true, isPausedOrStopped = false),
                SimpleUsageEvent("com.epicgames.fortnite", 2100L, isResumed = false, isPausedOrStopped = true)
            )
        )
        assertEquals("com.netflix.mediaclient", resolved)

        // PermissionSnapshot non richiede più accessibility né deviceAdmin
        val snap = PermissionSnapshot(
            usageStats = true,
            overlay = true,
            accessibility = false,
            notifications = true,
            batteryUnrestricted = true,
            deviceAdmin = false
        )
        assertTrue(snap.allCoreGranted)
        assertTrue(snap.missingCoreLabels.isEmpty())
    }

    @Test
    fun defaultCategoryPrecedenceExemptionsDeleteDisableAndLegacyConfig() {
        // Config legacy (defaultCategoryId = null, exemptPackages = empty) -> app nuova senza categoria
        var cfg = testConfigWithLimits(nowMs = 1000L, deviceId = "tablet")
        assertNull(cfg.defaultCategoryId)
        assertEquals(CategoryAssignmentSource.NONE, LimitEngine.resolveCategoryStatus(cfg, "com.example.newgame").source)
        assertNull(LimitEngine.findCategoryForPackage(cfg, "com.example.newgame"))

        // Imposta categoria predefinita = Giochi (60 min)
        cfg = ConfigMutations.setDefaultCategory(cfg, "giochi", 2000L, "tablet")
        assertEquals("giochi", cfg.defaultCategoryId)

        // Ordine di precedenza:
        // 1) Esplicita (Netflix -> Film, non Giochi!)
        val netflix = LimitEngine.resolveCategoryStatus(cfg, "com.netflix.mediaclient")
        assertEquals(CategoryAssignmentSource.EXPLICIT, netflix.source)
        assertEquals("film", netflix.category!!.id)

        // 2) Esenzione esplicita ("Nessuna") -> mai limitata dalla predefinita
        cfg = ConfigMutations.setAppAssignment(cfg, "com.example.duolingo", AppAssignmentMode.Exempt, 2100L, "tablet")
        val duo = LimitEngine.resolveCategoryStatus(cfg, "com.example.duolingo")
        assertEquals(CategoryAssignmentSource.EXEMPT, duo.source)
        assertNull(LimitEngine.findCategoryForPackage(cfg, "com.example.duolingo"))

        // 3) App nuova mai toccata -> segue la predefinita Giochi
        val newGame = LimitEngine.resolveCategoryStatus(cfg, "com.example.newgame")
        assertEquals(CategoryAssignmentSource.DEFAULT, newGame.source)
        assertEquals("giochi", newGame.category!!.id)

        // 4) Package di sistema / Family Link non ereditano mai la predefinita
        assertNull(LimitEngine.findCategoryForPackage(cfg, "com.google.android.apps.kids.familylinkhelper"))

        // Somma utilizzo app nuova + Fortnite -> blocca entrambe, lascia libera Duolingo (esente)
        cfg = ConfigMutations.setAppOverride(cfg, "com.example.duolingo", 10, 2200L, "tablet")
        val deltas = listOf(
            UsageDelta("f1", day, "com.epicgames.fortnite", 35 * 60, 2300L, synced = false),
            UsageDelta("n1", day, "com.example.newgame", 25 * 60, 2300L, synced = false),
            UsageDelta("d1", day, "com.example.duolingo", 10 * 60, 2300L, synced = false)
        )
        val summary = LimitEngine.computeEffectiveTotals(cfg, day, wednesday, null, deltas)
        assertEquals(60 * 60, summary.byCategory["giochi"]!!.usedSeconds)
        assertTrue(summary.byCategory["giochi"]!!.blocked)
        val newGameDecision = LimitEngine.evaluatePackage("com.example.newgame", cfg, summary, wednesday, 15 * 60)
        assertTrue(newGameDecision.blocked)
        assertEquals("giochi", newGameDecision.categoryId)
        assertEquals("Giochi", newGameDecision.categoryName)

        // Limite per-app resta indipendente anche se l'app è esente dalla categoria predefinita
        val duoDecision = LimitEngine.evaluatePackage("com.example.duolingo", cfg, summary, wednesday, 15 * 60)
        assertTrue(duoDecision.blocked)
        assertEquals(BlockReason.APP_LIMIT, duoDecision.reason)

        // Downtime esenta anche app nuove se la loro categoria predefinita è esentata
        val dtCfg = ConfigMutations.updateDowntime(
            cfg,
            DowntimeRule(enabled = true, startMinutes = 21 * 60, endMinutes = 7 * 60, exemptCategoryIds = setOf("giochi")),
            2400L,
            "tablet"
        )
        val freshSummary = LimitEngine.computeEffectiveTotals(dtCfg, day, wednesday, null, emptyList())
        assertFalse(LimitEngine.evaluatePackage("com.example.newgame", dtCfg, freshSummary, wednesday, 22 * 60).blocked)

        // Disattivare la categoria predefinita -> app che la seguono NON sono più limitate e fonte = DEFAULT_DISABLED
        val disabledCfg = ConfigMutations.toggleCategory(cfg, "giochi", false, 2500L, "tablet")
        val disabledRes = LimitEngine.resolveCategoryStatus(disabledCfg, "com.example.newgame")
        assertEquals(CategoryAssignmentSource.DEFAULT_DISABLED, disabledRes.source)
        assertNull(LimitEngine.findCategoryForPackage(disabledCfg, "com.example.newgame"))

        // Eliminare la categoria predefinita -> defaultCategoryId torna a null
        val deletedCfg = ConfigMutations.deleteCategory(cfg, "giochi", 2600L, "tablet")
        assertNull(deletedCfg.defaultCategoryId)
        assertEquals(CategoryAssignmentSource.NONE, LimitEngine.resolveCategoryStatus(deletedCfg, "com.example.newgame").source)
    }

    @Test
    fun perDeviceLimitDefaultPerDayOverridesUnlimitedAndIsolation() {
        // Config legacy senza limiti dispositivo -> nessun limite
        var cfg = SeedDefaults.defaultConfig(nowMs = 1000L, deviceId = "tablet")
        assertNull(LimitEngine.effectiveDeviceLimitMinutes(cfg, "tablet", day, wednesday))

        // Imposta predefinito dispositivi 60m + variante Sabato (6) = 120m
        cfg = ConfigMutations.updateDeviceDefaultLimit(cfg, 60, mapOf(6 to 120), 2000L, "tablet")
        assertEquals(60, LimitEngine.effectiveDeviceLimitMinutes(cfg, "tablet", day, wednesday))
        assertEquals(120, LimitEngine.effectiveDeviceLimitMinutes(cfg, "tablet", day, 6))

        // Override minuti su phone (90m) e override esplicito null (Illimitato) su studio
        cfg = ConfigMutations.setDeviceLimitOverride(cfg, "phone", DeviceLimitMode.Minutes(90), 2100L, "tablet")
        cfg = ConfigMutations.setDeviceLimitOverride(cfg, "studio", DeviceLimitMode.Unlimited, 2200L, "tablet")
        assertEquals(90, LimitEngine.effectiveDeviceLimitMinutes(cfg, "phone", day, wednesday))
        assertTrue(cfg.deviceLimitOverrides.containsKey("studio"))
        assertNull(LimitEngine.effectiveDeviceLimitMinutes(cfg, "studio", day, wednesday))

        // Rimuovere override -> torna al predefinito
        cfg = ConfigMutations.setDeviceLimitOverride(cfg, "phone", DeviceLimitMode.Default, 2300L, "tablet")
        assertFalse(cfg.deviceLimitOverrides.containsKey("phone"))
        assertEquals(60, LimitEngine.effectiveDeviceLimitMinutes(cfg, "phone", day, wednesday))

        // Tablet ha usato 60m remoti, phone 15m locali -> SOLO tablet viene bloccato con DEVICE_LIMIT!
        val remote = RemoteTotals(
            dayKey = day,
            byPackageSeconds = mapOf("com.netflix.mediaclient" to 60 * 60),
            byDeviceSeconds = mapOf("tablet" to 60 * 60)
        )
        val phoneDelta = listOf(UsageDelta("p1", day, "com.netflix.mediaclient", 15 * 60, 2400L, synced = false))

        val tabletSummary = LimitEngine.computeEffectiveTotals(cfg, day, wednesday, remote, emptyList(), localDeviceId = "tablet")
        assertTrue(tabletSummary.currentDeviceBlocked)
        val tabletDecision = LimitEngine.evaluatePackage("com.netflix.mediaclient", cfg, tabletSummary, wednesday, 15 * 60)
        assertTrue(tabletDecision.blocked)
        assertEquals(BlockReason.DEVICE_LIMIT, tabletDecision.reason)

        val phoneSummary = LimitEngine.computeEffectiveTotals(cfg, day, wednesday, remote, phoneDelta, localDeviceId = "phone")
        assertFalse(phoneSummary.currentDeviceBlocked)
        assertFalse(LimitEngine.evaluatePackage("com.netflix.mediaclient", cfg, phoneSummary, wednesday, 15 * 60).blocked)

        // Studio (esplicito Illimitato) non è bloccato neppure dopo 90m
        val studioRemote = RemoteTotals(
            dayKey = day,
            byPackageSeconds = mapOf("com.netflix.mediaclient" to 90 * 60),
            byDeviceSeconds = mapOf("studio" to 90 * 60)
        )
        val studioSummary = LimitEngine.computeEffectiveTotals(cfg, day, wednesday, studioRemote, emptyList(), localDeviceId = "studio")
        assertFalse(studioSummary.currentDeviceBlocked)
        assertNull(studioSummary.currentDeviceLimitSeconds)

        // Tempo extra +15m sul tablet sblocca solo il tablet
        cfg = ConfigMutations.grantDeviceExtraTime(cfg, day, "tablet", 15, 2500L, "tablet")
        val tabletAfterExtra = LimitEngine.computeEffectiveTotals(cfg, day, wednesday, remote, emptyList(), localDeviceId = "tablet")
        assertFalse(tabletAfterExtra.currentDeviceBlocked)
        assertEquals(75 * 60, tabletAfterExtra.currentDeviceLimitSeconds)
        assertFalse(LimitEngine.evaluatePackage("com.netflix.mediaclient", cfg, tabletAfterExtra, wednesday, 15 * 60).blocked)
    }

    @Test
    fun authValidationFamilyCodeFormattingMaskingAndErrors() {
        assertEquals("TFABCDEFGHJKMN", AuthValidation.normalizeFamilyCode("TF-ABCD-EFGH-JKMN"))
        assertEquals("TFABCDEFGHJKMN", AuthValidation.normalizeFamilyCode("  tf abcd efgh jkmn  "))
        assertEquals("TFABCDEFGHJKMN", AuthValidation.normalizeFamilyCode("tfabcdefghjkmn"))
        assertEquals("TFABCDEFGHJKMN", AuthValidation.normalizeFamilyCode("ABCD-EFGH-JKMN"))
        assertEquals("TF-ABCD-EFGH-JKMN", AuthValidation.formatFamilyCode("tfabcdefghjkmn"))

        assertTrue(AuthValidation.isValidFamilyCode("TF-2345-6789-ABCD"))
        // Ambiguous chars 0/O, 1/I/L and wrong lengths MUST be rejected
        assertFalse(AuthValidation.isValidFamilyCode("TF-0BCD-EFGH-JKMN"))
        assertFalse(AuthValidation.isValidFamilyCode("TF-OBCD-EFGH-JKMN"))
        assertFalse(AuthValidation.isValidFamilyCode("TF-1BCD-EFGH-JKMN"))
        assertFalse(AuthValidation.isValidFamilyCode("TF-IBCD-EFGH-JKMN"))
        assertFalse(AuthValidation.isValidFamilyCode("TF-LBCD-EFGH-JKMN"))
        assertFalse(AuthValidation.isValidFamilyCode("TF-ABCD-EFGH"))
        assertFalse(AuthValidation.isValidFamilyCode(""))

        assertEquals("", AuthValidation.maskFamilyCode(""))
        assertEquals("TF-••••-••••-••••", AuthValidation.maskFamilyCode("TF-ABCD-EFGH-JKMN"))

        assertTrue(AuthValidation.mapAuthErrorMessage(401).contains("non valido"))
        assertTrue(AuthValidation.mapAuthErrorMessage(410).contains("codice gruppo"))
        assertTrue(AuthValidation.mapAuthErrorMessage(429).contains("Troppi tentativi"))
        assertTrue(AuthValidation.mapAuthErrorMessage(-1).contains("raggiungibile"))
    }

    @Test
    fun statsEngineAggregationsPruningAndWidgetFormatter() {
        val cfg = testConfigWithLimits(nowMs = 1000L, deviceId = "tablet").copy(
            globalDailyLimitMinutes = 180,
            deviceDailyLimitMinutes = 120
        )
        var records = emptyList<it.mereu.tempofamiglia.domain.DailyUsageRecord>()
        records = StatsEngine.foldDeltaIntoRecords(
            records,
            UsageDelta("e1", "2026-12-23", "com.epicgames.fortnite", 1800, 1000L, categoryId = "giochi"),
            deviceId = "tablet",
            resolvedCategoryId = "giochi",
            todayKey = "2026-12-23"
        )
        records = StatsEngine.foldDeltaIntoRecords(
            records,
            UsageDelta("e2", "2026-12-22", "com.netflix.mediaclient", 1200, 1000L, categoryId = "film"),
            deviceId = "tablet",
            resolvedCategoryId = "film",
            todayKey = "2026-12-23"
        )
        // Record vecchio (>90 giorni) DEVE essere conservato (storico permanente)
        records = StatsEngine.foldDeltaIntoRecords(
            records,
            UsageDelta("old", "2025-01-01", "com.roblox.client", 900, 1000L, categoryId = "giochi"),
            deviceId = "tablet",
            resolvedCategoryId = "giochi",
            todayKey = "2026-12-23"
        )
        assertEquals(3, records.size)

        val report = StatsEngine.buildLocalStatsReport(
            records = records,
            unsyncedDeltas = emptyList(),
            config = cfg,
            deviceId = "tablet",
            deviceName = "Galaxy Tab S8",
            todayKey = "2026-12-23",
            days = 7
        )
        assertTrue(report.isLocalOnly)
        assertEquals(3000, report.totalSeconds)
        assertEquals(1800, report.byCategory["giochi"]!!.totalSeconds)
        assertEquals(1200, report.byCategory["film"]!!.totalSeconds)
        assertEquals(3000, report.byDevice["tablet"]!!.totalSeconds)
        assertEquals("Oggi", StatsEngine.formatDayLabel("2026-12-23", "2026-12-23"))
        assertEquals("Ieri", StatsEngine.formatDayLabel("2026-12-22", "2026-12-23"))

        // WidgetFormatter: non configurato, locale, offline, overflow (>4 categorie)
        val summary = LimitEngine.computeEffectiveTotals(
            cfg,
            "2026-12-23",
            3,
            null,
            listOf(UsageDelta("w1", "2026-12-23", "com.epicgames.fortnite", 3600, 1000L, synced = false)),
            "tablet"
        )
        val uncfg = WidgetFormatter.buildModel("Sofia", cfg, summary, isFirstRunCompleted = false, isPaired = false, isOffline = false, updatedTimeHm = "12:00")
        assertFalse(uncfg.isConfigured)

        val offlineModel = WidgetFormatter.buildModel("Sofia", cfg, summary, isFirstRunCompleted = true, isPaired = true, isOffline = true, updatedTimeHm = "12:45")
        assertTrue(offlineModel.isConfigured)
        assertEquals("Offline", offlineModel.statusLabel)
        assertTrue(offlineModel.limitsSummary.contains("Totale"))
        assertTrue(offlineModel.limitsSummary.contains("Dispositivo"))
        assertEquals("Giochi", offlineModel.rows.first().name) // bloccata prima in classifica!
        assertTrue(offlineModel.rows.first().isBlocked)
        assertTrue(offlineModel.footerText.contains("ultimi dati noti"))

        // >4 categorie attive -> max 4 righe + overflow
        val manyCats = (1..6).map { i ->
            it.mereu.tempofamiglia.domain.CategoryRule(id = "c$i", name = "Cat$i", enabled = true, dailyLimitMinutes = 60)
        }
        val manyCfg = cfg.copy(categories = manyCats)
        val manySummary = LimitEngine.computeEffectiveTotals(manyCfg, "2026-12-23", 3, null, emptyList(), "tablet")
        val overflowModel = WidgetFormatter.buildModel("Sofia", manyCfg, manySummary, true, false, false, "12:50")
        assertEquals(4, overflowModel.rows.size)
        assertEquals(2, overflowModel.overflowCount)
    }

    @Test
    fun foregroundResolverHandlesLateResumedOutOfOrderSameTimestampAndMultiActivity() {
        val launcher = "com.sec.android.app.launcher"
        val netflix = "com.netflix.mediaclient"
        val prime = "com.amazon.avod.thirdpartyclient"
        val youtube = "com.google.android.youtube"

        // 1) RESUMED(Netflix) in ritardo consegnato con timestamp precedente al PAUSED(Launcher)
        assertEquals(
            netflix,
            ForegroundEventResolver.resolveForeground(
                previousPackage = launcher,
                events = listOf(
                    SimpleUsageEvent(launcher, 2000L, isResumed = false, isPausedOrStopped = true),
                    SimpleUsageEvent(netflix, 1900L, isResumed = true, isPausedOrStopped = false)
                )
            )
        )

        // 2) PAUSED(Prime) arrivato fuori ordine dopo RESUMED(Netflix) -> resta Netflix
        assertEquals(
            netflix,
            ForegroundEventResolver.resolveForeground(
                previousPackage = prime,
                events = listOf(
                    SimpleUsageEvent(netflix, 3000L, isResumed = true, isPausedOrStopped = false),
                    SimpleUsageEvent(prime, 3100L, isResumed = false, isPausedOrStopped = true)
                )
            )
        )

        // 3) Stesso timestamp: PAUSED(Prime) e RESUMED(Netflix) @ 5000 (anche con RESUMED prima in lista) -> Netflix
        assertEquals(
            netflix,
            ForegroundEventResolver.resolveForeground(
                previousPackage = prime,
                events = listOf(
                    SimpleUsageEvent(netflix, 5000L, isResumed = true, isPausedOrStopped = false),
                    SimpleUsageEvent(prime, 5000L, isResumed = false, isPausedOrStopped = true)
                )
            )
        )

        // 4) Eventi duplicati nella finestra ampia vengono deduplicati senza effetti collaterali
        assertEquals(
            netflix,
            ForegroundEventResolver.resolveForeground(
                previousPackage = null,
                events = listOf(
                    SimpleUsageEvent(netflix, 5000L, isResumed = true, isPausedOrStopped = false, className = "HomeActivity"),
                    SimpleUsageEvent(netflix, 5000L, isResumed = true, isPausedOrStopped = false, className = "HomeActivity"),
                    SimpleUsageEvent(prime, 4900L, isResumed = true, isPausedOrStopped = false, className = "MainActivity"),
                    SimpleUsageEvent(prime, 5000L, isResumed = false, isPausedOrStopped = true, className = "MainActivity")
                )
            )
        )

        // 5) Multi-activity cold start: SplashActivity -> HomeActivity -> STOPPED(SplashActivity) ritardato
        assertEquals(
            netflix,
            ForegroundEventResolver.resolveForeground(
                previousPackage = null,
                events = listOf(
                    SimpleUsageEvent(netflix, 1000L, isResumed = true, isPausedOrStopped = false, className = "SplashActivity"),
                    SimpleUsageEvent(netflix, 1300L, isResumed = false, isPausedOrStopped = true, className = "SplashActivity"),
                    SimpleUsageEvent(netflix, 1350L, isResumed = true, isPausedOrStopped = false, className = "HomeActivity"),
                    SimpleUsageEvent(netflix, 1900L, isResumed = false, isPausedOrStopped = true, className = "SplashActivity", isStopped = true)
                )
            )
        )

        // 5b) Stesso package, stesso timestamp: PAUSED(Splash) e RESUMED(Home) -> resta Netflix
        assertEquals(
            netflix,
            ForegroundEventResolver.resolveForeground(
                previousPackage = null,
                events = listOf(
                    SimpleUsageEvent(netflix, 2000L, isResumed = true, isPausedOrStopped = false, className = "HomeActivity"),
                    SimpleUsageEvent(netflix, 2000L, isResumed = false, isPausedOrStopped = true, className = "SplashActivity")
                )
            )
        )

        // 5c) Eventi senza className: RESUMED -> PAUSED -> RESUMED -> STOPPED ritardato -> resta Netflix
        assertEquals(
            netflix,
            ForegroundEventResolver.resolveForeground(
                previousPackage = null,
                events = listOf(
                    SimpleUsageEvent(netflix, 1000L, isResumed = true, isPausedOrStopped = false),
                    SimpleUsageEvent(netflix, 1200L, isResumed = false, isPausedOrStopped = true),
                    SimpleUsageEvent(netflix, 1250L, isResumed = true, isPausedOrStopped = false),
                    SimpleUsageEvent(netflix, 1800L, isResumed = false, isPausedOrStopped = true, isStopped = true)
                )
            )
        )

        // 6) PiP / multi-resume: Netflix in PiP + YouTube in foreground -> YouTube; ritorno a Netflix -> Netflix
        assertEquals(
            youtube,
            ForegroundEventResolver.resolveForeground(
                previousPackage = netflix,
                events = listOf(
                    SimpleUsageEvent(netflix, 1000L, isResumed = true, isPausedOrStopped = false, className = "PlayerActivity"),
                    SimpleUsageEvent(youtube, 2000L, isResumed = true, isPausedOrStopped = false, className = "MainActivity")
                )
            )
        )
        assertEquals(
            netflix,
            ForegroundEventResolver.resolveForeground(
                previousPackage = youtube,
                events = listOf(
                    SimpleUsageEvent(netflix, 1000L, isResumed = true, isPausedOrStopped = false, className = "PlayerActivity"),
                    SimpleUsageEvent(youtube, 2000L, isResumed = true, isPausedOrStopped = false, className = "MainActivity"),
                    SimpleUsageEvent(youtube, 3000L, isResumed = false, isPausedOrStopped = true, className = "MainActivity"),
                    SimpleUsageEvent(netflix, 3100L, isResumed = true, isPausedOrStopped = false, className = "PlayerActivity")
                )
            )
        )

        // 7) SCREEN_OFF azzera le activity precedenti così un'app pre-spegnimento non risorge
        assertNull(
            ForegroundEventResolver.resolveForeground(
                previousPackage = netflix,
                events = listOf(
                    SimpleUsageEvent(netflix, 1000L, isResumed = true, isPausedOrStopped = false, className = "HomeActivity"),
                    SimpleUsageEvent("", 2000L, isResumed = false, isPausedOrStopped = false, isScreenOff = true)
                )
            )
        )
    }

    @Test
    fun foregroundResolverUsageStatsFallbackAndMonotonicAccounting() {
        val launcher = "com.sec.android.app.launcher"
        val netflix = "com.netflix.mediaclient"

        // 1) queryEvents manca RESUMED(Netflix), ma queryUsageStats mostra uso recente a t=6000 (now=7000) -> Netflix
        val fallbackPicked = ForegroundEventResolver.resolveForeground(
            previousPackage = launcher,
            events = listOf(
                SimpleUsageEvent(launcher, 5000L, isResumed = true, isPausedOrStopped = false)
            ),
            recentUsageStats = listOf(
                UsageStatSnapshot(launcher, 5000L),
                UsageStatSnapshot(netflix, 6000L)
            ),
            nowWallMs = 7000L
        )
        assertEquals(netflix, fallbackPicked)

        // Stabilità: al tick successivo (now=30000), con previousPackage=Netflix e nessuno nuovo evento -> resta Netflix
        val fallbackStable = ForegroundEventResolver.resolveForeground(
            previousPackage = netflix,
            events = listOf(
                SimpleUsageEvent(launcher, 5000L, isResumed = true, isPausedOrStopped = false)
            ),
            recentUsageStats = listOf(
                UsageStatSnapshot(netflix, 6000L)
            ),
            nowWallMs = 30_000L
        )
        assertEquals(netflix, fallbackStable)

        // 2) Netflix chiusa con PAUSED(Netflix) @ 9000: lastTimeUsed == 9000 NON la resuscita
        assertNull(
            ForegroundEventResolver.resolveForeground(
                previousPackage = netflix,
                events = listOf(
                    SimpleUsageEvent(netflix, 9000L, isResumed = false, isPausedOrStopped = true)
                ),
                recentUsageStats = listOf(
                    UsageStatSnapshot(netflix, 9000L)
                ),
                nowWallMs = 10_000L
            )
        )

        // 3) Finestra vuota con stats vecchie (>15s) mantiene previousPackage
        assertEquals(
            "com.mojang.minecraftpe",
            ForegroundEventResolver.resolveForeground(
                previousPackage = "com.mojang.minecraftpe",
                events = emptyList(),
                recentUsageStats = listOf(
                    UsageStatSnapshot(netflix, 1000L)
                ),
                nowWallMs = 30_000L
            )
        )

        // 4) Conteggio monotono senza doppi conteggi quando cambia rilevamento via fallback
        val acc = UsageAccumulator(initialElapsedMs = 0L)
        acc.account(2_000L, "com.amazon.avod.thirdpartyclient", day, isManaged = true, categoryId = "film")
        acc.account(4_000L, "com.amazon.avod.thirdpartyclient", day, isManaged = true, categoryId = "film")
        val switched = acc.switchContext(
            nowElapsedMs = 6_000L,
            nextPackage = fallbackPicked,
            nextDayKey = day,
            prevManaged = true,
            nowWallMs = 7_000L,
            nextCategoryId = "film"
        )
        assertEquals("com.amazon.avod.thirdpartyclient", switched!!.packageName)
        assertEquals(6, switched.seconds)
        acc.account(8_000L, fallbackPicked, day, isManaged = true, categoryId = "film")
        val netflixDelta = acc.flushIfReady(minWholeSeconds = 1, nowWallMs = 9_000L, force = true)
        assertEquals(netflix, netflixDelta!!.packageName)
        assertEquals(2, netflixDelta.seconds)
    }

    @Test
    fun overlayStateMachineReentryAfterHomeBackgroundReturnAndDetachedOverlay() {
        val sm = OverlayStateMachine()
        val netflix = "com.netflix.mediaclient"
        val prime = "com.amazon.avod.thirdpartyclient"
        val launcher = "com.sec.android.app.launcher"

        val blockedNetflix = BlockDecision(
            blocked = true,
            reason = BlockReason.CATEGORY_LIMIT,
            title = "Tempo Film finito",
            packageName = netflix,
            categoryId = "film"
        )
        val blockedPrime = BlockDecision(
            blocked = true,
            reason = BlockReason.CATEGORY_LIMIT,
            title = "Tempo Film finito",
            packageName = prime,
            categoryId = "film"
        )
        val allowedLauncher = BlockDecision(blocked = false, packageName = launcher)

        // 1) Rientro in app bloccata dopo Home -> Show
        assertTrue(sm.onForegroundEvaluation(netflix, blockedNetflix, isOverlayVisible = false) is OverlayAction.Show)
        assertTrue(sm.onUserDismissToHome() is OverlayAction.Dismiss)
        assertTrue(sm.onForegroundEvaluation(launcher, allowedLauncher, isOverlayVisible = false) is OverlayAction.Keep)
        assertTrue(sm.onForegroundEvaluation(netflix, blockedNetflix, isOverlayVisible = false) is OverlayAction.Show)

        // 2) Limite scaduto in un'altra app (Prime) -> Home -> ritorno a Netflix già in background -> Show
        assertTrue(sm.onForegroundEvaluation(prime, blockedPrime, isOverlayVisible = true) is OverlayAction.Show)
        assertEquals(prime, sm.activeBlockedPackage)
        assertTrue(sm.onUserDismissToHome() is OverlayAction.Dismiss)
        assertTrue(sm.onForegroundEvaluation(launcher, allowedLauncher, isOverlayVisible = false) is OverlayAction.Keep)
        assertTrue(sm.onForegroundEvaluation(netflix, blockedNetflix, isOverlayVisible = false) is OverlayAction.Show)
        assertEquals(netflix, sm.activeBlockedPackage)

        // 3) Overlay rimosso esternamente mentre stato resta "bloccato" per identica decisione -> Show
        assertTrue(sm.onForegroundEvaluation(netflix, blockedNetflix, isOverlayVisible = true) is OverlayAction.Keep)
        assertTrue(sm.onForegroundEvaluation(netflix, blockedNetflix, isOverlayVisible = false) is OverlayAction.Show)

        // 4) Overlay rimosso esternamente mentre si è su Home -> pulisce stato stantio; rientro in Netflix -> Show
        assertTrue(sm.onForegroundEvaluation(launcher, allowedLauncher, isOverlayVisible = false) is OverlayAction.Keep)
        assertNull(sm.activeBlockedPackage)
        assertTrue(sm.onForegroundEvaluation(netflix, blockedNetflix, isOverlayVisible = false) is OverlayAction.Show)
    }

    @Test
    fun navigationStackPushPopBackAndZIndexOrdering() {
        val initial = MainNavState<String>()
        assertEquals(0, initial.tabIndex)
        assertNull(initial.currentDetail)
        assertFalse(initial.canGoBack)
        assertEquals(TransitionDirection.NONE, initial.direction)

        // Avanzamento tra tab principali: PUSH e zIndex crescente
        val controls = initial.selectTab(1)
        assertEquals(1, controls.tabIndex)
        assertEquals(TransitionDirection.PUSH, controls.direction)
        assertTrue(controls.zIndex > initial.zIndex)
        assertTrue(controls.canGoBack)

        val devices = controls.selectTab(3)
        assertEquals(3, devices.tabIndex)
        assertEquals(TransitionDirection.PUSH, devices.direction)
        assertTrue(devices.zIndex > controls.zIndex)

        // Ritorno verso tab precedente: POP e zIndex decrescente
        val backToToday = devices.selectTab(0)
        assertEquals(0, backToToday.tabIndex)
        assertEquals(TransitionDirection.POP, backToToday.direction)
        assertTrue(backToToday.zIndex < devices.zIndex)
        assertFalse(backToToday.canGoBack)

        // Drill-down statistiche multi-livello: PUSH -> PUSH -> POP -> POP
        val cat = backToToday.pushDetail("cat:giochi")
        assertEquals("cat:giochi", cat.currentDetail)
        assertEquals(TransitionDirection.PUSH, cat.direction)
        assertTrue(cat.canGoBack)

        val app = cat.pushDetail("app:roblox")
        assertEquals("app:roblox", app.currentDetail)
        assertEquals(TransitionDirection.PUSH, app.direction)
        assertTrue(app.zIndex > cat.zIndex)

        // Push duplicato identico è no-op
        assertEquals(app, app.pushDetail("app:roblox"))

        val pop1 = app.popBack()
        assertEquals("cat:giochi", pop1.currentDetail)
        assertEquals(TransitionDirection.POP, pop1.direction)
        assertTrue(pop1.zIndex < app.zIndex)

        // Tapping sul tab attivo chiude lo stack di dettaglio con POP
        val tapActive = app.selectTab(0)
        assertNull(tapActive.currentDetail)
        assertEquals(TransitionDirection.POP, tapActive.direction)
        assertFalse(tapActive.canGoBack)

        // Back da tab non-TODAY torna a TODAY con POP
        val backFromApps = initial.selectTab(2).popBack()
        assertEquals(0, backFromApps.tabIndex)
        assertEquals(TransitionDirection.POP, backFromApps.direction)
        assertFalse(backFromApps.canGoBack)

        // StepNavState (onboarding)
        val s1 = StepNavState(listOf("PROFILE"))
        assertFalse(s1.canGoBack)
        val s2 = s1.push("PIN")
        assertEquals("PIN", s2.current)
        assertEquals(TransitionDirection.PUSH, s2.direction)
        assertTrue(s2.canGoBack)
        val s3 = s2.push("SERVER")
        assertTrue(s3.zIndex > s2.zIndex)
        val sBack = s3.pop()
        assertEquals("PIN", sBack.current)
        assertEquals(TransitionDirection.POP, sBack.direction)
        assertTrue(sBack.zIndex < s3.zIndex)
        val sCreated = s3.replaceRoot("CREATED_CODE")
        assertEquals("CREATED_CODE", sCreated.current)
        assertEquals(TransitionDirection.PUSH, sCreated.direction)
        assertFalse(sCreated.canGoBack)
        assertEquals(sCreated, sCreated.pop())
    }

    @Test
    fun themeLightAndDarkContrastMeetsWcagAA() {
        fun relativeLuminance(hex: String): Double {
            val clean = hex.removePrefix("#")
            val r = clean.substring(0, 2).toInt(16) / 255.0
            val g = clean.substring(2, 4).toInt(16) / 255.0
            val b = clean.substring(4, 6).toInt(16) / 255.0
            fun lin(c: Double) = if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
            return 0.2126 * lin(r) + 0.7152 * lin(g) + 0.0722 * lin(b)
        }

        fun contrastRatio(a: String, b: String): Double {
            val l1 = relativeLuminance(a)
            val l2 = relativeLuminance(b)
            return (maxOf(l1, l2) + 0.05) / (minOf(l1, l2) + 0.05)
        }

        // Light palette
        val lightBg = "#E6ECF4"
        val lightCard = "#FFFFFF"
        val lightNested = "#F1F5FA"
        val lightOn = "#16191D"
        val lightOnVar = "#424752"
        val lightPrimary = "#1A73E8"
        val lightTertiary = "#5A6170"

        // Chiara separazione sfondo vs container (almeno 1.15:1 tra #E6ECF4 e #FFFFFF)
        assertTrue(contrastRatio(lightBg, lightCard) >= 1.15)
        assertTrue(contrastRatio(lightBg, lightOn) >= 4.5)
        assertTrue(contrastRatio(lightBg, lightOnVar) >= 4.5)
        assertTrue(contrastRatio(lightCard, lightOn) >= 4.5)
        assertTrue(contrastRatio(lightCard, lightOnVar) >= 4.5)
        assertTrue(contrastRatio(lightCard, lightPrimary) >= 4.5)
        assertTrue(contrastRatio(lightCard, lightTertiary) >= 4.5)
        assertTrue(contrastRatio(lightNested, lightOn) >= 4.5)
        assertTrue(contrastRatio(lightNested, lightOnVar) >= 4.5)

        // Dark palette
        val darkBg = "#080A0E"
        val darkCard = "#212836"
        val darkNested = "#2C3446"
        val darkOn = "#ECEEF5"
        val darkOnVar = "#C0C6D5"
        val darkPrimary = "#A8C7FA"
        val darkTertiary = "#9BA3B6"

        // Netta separazione sfondo quasi nero vs container più chiaro
        assertTrue(contrastRatio(darkBg, darkCard) >= 1.30)
        assertTrue(contrastRatio(darkBg, darkOn) >= 4.5)
        assertTrue(contrastRatio(darkBg, darkOnVar) >= 4.5)
        assertTrue(contrastRatio(darkCard, darkOn) >= 4.5)
        assertTrue(contrastRatio(darkCard, darkOnVar) >= 4.5)
        assertTrue(contrastRatio(darkCard, darkPrimary) >= 4.5)
        assertTrue(contrastRatio(darkCard, darkTertiary) >= 4.5)
        assertTrue(contrastRatio(darkNested, darkOn) >= 4.5)
        assertTrue(contrastRatio(darkNested, darkOnVar) >= 4.5)
        assertTrue(contrastRatio(darkNested, darkPrimary) >= 4.5)
    }

    @Test
    fun personalServerGuideInfoIsCompleteAndValidHttps() {
        val expectedUrl =
            "https://github.com/Se02246/tempo-famiglia#crea-il-tuo-server-in-10-minuti-guida-per-i-genitori"
        assertEquals(expectedUrl, ServerGuideInfo.GUIDE_URL)

        val uri = URI(ServerGuideInfo.GUIDE_URL)
        assertEquals("https", uri.scheme)
        assertEquals("github.com", uri.host)
        assertEquals("crea-il-tuo-server-in-10-minuti-guida-per-i-genitori", uri.fragment)

        assertEquals("Perché un server personale?", ServerGuideInfo.CARD_TITLE)
        assertEquals("Guida: crea il tuo server", ServerGuideInfo.GUIDE_BUTTON_LABEL)
        assertEquals(4, ServerGuideInfo.BENEFITS.size)
        assertTrue(ServerGuideInfo.BENEFITS.all { it.isNotBlank() })
        assertTrue(ServerGuideInfo.LOCAL_MODE_NOTE.isNotBlank())
        assertTrue(ServerGuideInfo.LOCAL_MODE_NOTE.contains("locale"))
        assertTrue(ServerGuideInfo.LOCAL_MODE_NOTE.contains("sincronizzazione"))
    }

    @Test
    fun deviceRolePolicyBehaviorAndWidgetInParentMode() {
        // Fallback retrocompatibile per installazioni precedenti senza ruolo salvato
        assertEquals(DeviceRole.CHILD, DeviceRole.fromStorageKey(null))
        assertEquals(DeviceRole.CHILD, DeviceRole.fromStorageKey(""))
        assertEquals(DeviceRole.CHILD, DeviceRole.fromStorageKey("child"))
        assertEquals(DeviceRole.PARENT, DeviceRole.fromStorageKey("parent"))
        assertEquals(DeviceRole.PARENT, DeviceRole.fromStorageKey("PARENT"))

        // Servizio di monitoraggio: mai prima del primo avvio e mai in modalità genitore
        assertFalse(DeviceRolePolicy.shouldRunMonitoringService(DeviceRole.CHILD, isFirstRunCompleted = false))
        assertFalse(DeviceRolePolicy.shouldRunMonitoringService(DeviceRole.PARENT, isFirstRunCompleted = false))
        assertFalse(DeviceRolePolicy.shouldRunMonitoringService(DeviceRole.PARENT, isFirstRunCompleted = true))
        assertTrue(DeviceRolePolicy.shouldRunMonitoringService(DeviceRole.CHILD, isFirstRunCompleted = true))

        // Regole di modalità
        assertTrue(DeviceRolePolicy.allowsLocalMode(DeviceRole.CHILD))
        assertFalse(DeviceRolePolicy.allowsLocalMode(DeviceRole.PARENT))
        assertFalse(DeviceRolePolicy.requiresServer(DeviceRole.CHILD))
        assertTrue(DeviceRolePolicy.requiresServer(DeviceRole.PARENT))
        assertTrue(DeviceRolePolicy.showsPermissionsUi(DeviceRole.CHILD))
        assertFalse(DeviceRolePolicy.showsPermissionsUi(DeviceRole.PARENT))
        assertTrue(DeviceRolePolicy.shouldRecordUsage(DeviceRole.CHILD))
        assertFalse(DeviceRolePolicy.shouldRecordUsage(DeviceRole.PARENT))
        assertTrue(DeviceRolePolicy.shouldPushUsageDeltas(DeviceRole.CHILD))
        assertFalse(DeviceRolePolicy.shouldPushUsageDeltas(DeviceRole.PARENT))
        assertTrue(DeviceRolePolicy.shouldShowCurrentDeviceLimitCard(DeviceRole.CHILD))
        assertFalse(DeviceRolePolicy.shouldShowCurrentDeviceLimitCard(DeviceRole.PARENT))

        // Widget in modalità genitore: niente limite dispositivo locale, stato chiaro
        val cfg = SeedDefaults.defaultConfig().copy(
            globalDailyLimitMinutes = 120,
            deviceDailyLimitMinutes = 60
        )
        val summary = LimitEngine.computeEffectiveTotals(
            config = cfg,
            dayKey = "2026-12-24",
            dayOfWeek = 4,
            remoteTotals = null,
            unsyncedLocalDeltas = listOf(UsageDelta("p1", "2026-12-24", "com.epicgames.fortnite", 900, 1000L)),
            localDeviceId = "parent-phone"
        )
        val parentUnpaired = WidgetFormatter.buildModel(
            childName = "Figlio",
            config = cfg,
            summary = summary,
            isFirstRunCompleted = true,
            isPaired = false,
            isOffline = false,
            updatedTimeHm = "14:00",
            deviceRole = DeviceRole.PARENT
        )
        assertEquals("Non collegato", parentUnpaired.statusLabel)
        assertTrue(parentUnpaired.limitsSummary.contains("Totale"))
        assertFalse(parentUnpaired.limitsSummary.contains("Dispositivo"))
        assertTrue(parentUnpaired.footerText.contains("modalità genitore"))

        val parentSynced = WidgetFormatter.buildModel(
            childName = "Figlio",
            config = cfg,
            summary = summary,
            isFirstRunCompleted = true,
            isPaired = true,
            isOffline = false,
            updatedTimeHm = "14:05",
            deviceRole = DeviceRole.PARENT
        )
        assertEquals("Sincronizzato", parentSynced.statusLabel)
        assertTrue(parentSynced.footerText.contains("modalità genitore"))
    }

    @Test
    fun genericTerminologyAndGroupNaming() {
        assertEquals("Profilo", FamilyConfig().childName)
        assertEquals("Profilo", SeedDefaults.defaultConfig().childName)
        assertEquals("Profile", SeedDefaults.defaultConfig(useEnglishNames = true).childName)
        val updated = ConfigMutations.updateProfile(
            config = SeedDefaults.defaultConfig(),
            childName = "   ",
            avatarColorHex = "#1A73E8",
            warningThresholdMinutes = 10,
            nowMs = 1000L,
            deviceId = "dev1"
        )
        assertEquals("Profilo", updated.childName)

        // Etichette ruolo senza termini specifici di genere
        for (role in DeviceRole.values()) {
            val label = DeviceRolePolicy.roleLabel(role).lowercase()
            assertFalse(label.contains("bambin"))
            assertTrue(label.isNotBlank())
        }

        // Messaggi di errore con "codice gruppo" (non "codice famiglia")
        for (code in listOf(400, 401, 410)) {
            val msg = AuthValidation.mapAuthErrorMessage(code).lowercase()
            assertTrue(msg.contains("codice gruppo"))
            assertFalse(msg.contains("codice famiglia"))
        }

        // ServerGuideInfo senza riferimenti personali/bambin
        assertFalse(ServerGuideInfo.CARD_TITLE.lowercase().contains("bambin"))
        assertFalse(ServerGuideInfo.LOCAL_MODE_NOTE.lowercase().contains("bambin"))
        assertTrue(ServerGuideInfo.BENEFITS.none { it.lowercase().contains("bambin") })
    }

    @Test
    fun defaultSeedHasFourUnlimitedCategoriesWithVerifiedPackages() {
        val itCats = SeedDefaults.defaultCategories(useEnglishNames = false)
        assertEquals(4, itCats.size)
        assertEquals(listOf("giochi", "intrattenimento", "social", "utility"), itCats.map { it.id })
        assertEquals(listOf("Giochi", "Intrattenimento", "Social", "Utility"), itCats.map { it.name })
        assertTrue(itCats.all { it.enabled })
        assertTrue(itCats.all { it.dailyLimitMinutes == null })
        assertTrue(itCats.all { it.perDayLimits.isEmpty() })

        val enCats = SeedDefaults.defaultCategories(useEnglishNames = true)
        assertEquals(listOf("Games", "Entertainment", "Social", "Utility"), enCats.map { it.name })
        assertTrue(enCats.all { it.dailyLimitMinutes == null })

        // Nessun pacchetto duplicato tra categorie
        val allPkgs = itCats.flatMap { it.packages }
        assertEquals(allPkgs.size, allPkgs.toSet().size)

        // Pacchetti chiave verificati
        val byId = itCats.associateBy { it.id }
        assertTrue(byId["giochi"]!!.packages.containsAll(listOf("com.epicgames.fortnite", "com.mojang.minecraftpe", "com.roblox.client")))
        assertTrue(byId["intrattenimento"]!!.packages.containsAll(listOf("com.google.android.youtube", "com.netflix.mediaclient", "com.amazon.avod.thirdpartyclient", "com.disney.disneyplus")))
        assertTrue(byId["social"]!!.packages.containsAll(listOf("com.instagram.android", "com.facebook.katana", "com.instagram.barcelona", "com.zhiliaoapp.musically", "com.twitter.android")))
        assertTrue(byId["utility"]!!.packages.containsAll(listOf("com.whatsapp", "com.android.settings", "com.google.android.calculator", "com.google.android.deskclock")))
    }

    @Test
    fun legacyFilmMigrationOnlyForUnmodifiedSeed() {
        // Vecchio seed esatto non modificato -> migra id/nome preservando limite utente (180)
        val unmodified = testConfigWithLimits()
        val migrated = SeedDefaults.migrateLegacyFilmCategory(unmodified, useEnglishNames = false)
        assertEquals("intrattenimento", migrated.categories[1].id)
        assertEquals("Intrattenimento", migrated.categories[1].name)
        assertEquals(180, migrated.categories[1].dailyLimitMinutes)
        assertEquals(unmodified.updatedAtMs, migrated.updatedAtMs)

        // Se l'utente ha modificato il limite, il nome o le app -> NON toccare
        val modifiedLimit = unmodified.copy(
            categories = listOf(unmodified.categories[0], unmodified.categories[1].copy(dailyLimitMinutes = 90))
        )
        assertEquals("film", SeedDefaults.migrateLegacyFilmCategory(modifiedLimit).categories[1].id)

        val modifiedName = unmodified.copy(
            categories = listOf(unmodified.categories[0], unmodified.categories[1].copy(name = "Cinema"))
        )
        assertEquals("film", SeedDefaults.migrateLegacyFilmCategory(modifiedName).categories[1].id)

        val modifiedPkgs = unmodified.copy(
            categories = listOf(unmodified.categories[0], unmodified.categories[1].copy(packages = listOf("com.netflix.mediaclient")))
        )
        assertEquals("film", SeedDefaults.migrateLegacyFilmCategory(modifiedPkgs).categories[1].id)

        // Se film è defaultCategoryId o esente dal riposo -> NON toccare
        val usedAsDefault = unmodified.copy(defaultCategoryId = "film")
        assertEquals("film", SeedDefaults.migrateLegacyFilmCategory(usedAsDefault).categories[1].id)
        val usedAsExempt = unmodified.copy(downtime = DowntimeRule(exemptCategoryIds = setOf("film")))
        assertEquals("film", SeedDefaults.migrateLegacyFilmCategory(usedAsExempt).categories[1].id)
    }

    @Test
    fun usageModeSelfVsMinorAndOptionalPin() {
        assertEquals(UsageMode.MINOR, UsageMode.fromStorageKey(null))
        assertEquals(UsageMode.MINOR, UsageMode.fromStorageKey("minor"))
        assertEquals(UsageMode.SELF, UsageMode.fromStorageKey("self"))
        assertEquals(UsageMode.SELF, UsageMode.fromStorageKey("SELF"))

        assertTrue(DeviceRolePolicy.isPinOptional(UsageMode.SELF))
        assertFalse(DeviceRolePolicy.isPinOptional(UsageMode.MINOR))

        // Onboarding: SELF può completare senza PIN; MINOR richiede PIN
        assertTrue(DeviceRolePolicy.requiresOnboarding(isFirstRunCompleted = false, usageMode = UsageMode.SELF, hasPin = false))
        assertFalse(DeviceRolePolicy.requiresOnboarding(isFirstRunCompleted = true, usageMode = UsageMode.SELF, hasPin = false))
        assertFalse(DeviceRolePolicy.requiresOnboarding(isFirstRunCompleted = true, usageMode = UsageMode.SELF, hasPin = true))
        assertTrue(DeviceRolePolicy.requiresOnboarding(isFirstRunCompleted = true, usageMode = UsageMode.MINOR, hasPin = false))
        assertFalse(DeviceRolePolicy.requiresOnboarding(isFirstRunCompleted = true, usageMode = UsageMode.MINOR, hasPin = true))

        assertTrue(DeviceRolePolicy.canManageMultipleGroups(DeviceRole.PARENT))
        assertFalse(DeviceRolePolicy.canManageMultipleGroups(DeviceRole.CHILD))
    }

    @Test
    fun multiGroupRegistryAddSwitchRenameRemoveAndControlledLimit() {
        var state = GroupRegistryState()
        val g1 = ManagedGroup("g1", "I miei dispositivi", "https://tempo.esempio.it", "fam1", "dev1", "tok1", "code1")
        val g2 = ManagedGroup("g2", "Dispositivi di mio figlio", "https://tempo.esempio.it", "fam2", "dev1", "tok2", "code2")

        state = GroupRegistry.addOrUpdateGroup(state, g1)
        state = GroupRegistry.addOrUpdateGroup(state, g2)
        assertEquals(2, state.groups.size)
        assertEquals("g2", state.activeGroupId)

        // Chooser mostrato solo in modalità PARENT con 2+ gruppi e non ancora chiuso nella sessione
        assertTrue(GroupRegistry.shouldShowGroupChooserOnLaunch(DeviceRole.PARENT, state.groups.size, dismissedInSession = false))
        assertFalse(GroupRegistry.shouldShowGroupChooserOnLaunch(DeviceRole.PARENT, state.groups.size, dismissedInSession = true))
        assertFalse(GroupRegistry.shouldShowGroupChooserOnLaunch(DeviceRole.PARENT, 1, dismissedInSession = false))
        assertFalse(GroupRegistry.shouldShowGroupChooserOnLaunch(DeviceRole.CHILD, state.groups.size, dismissedInSession = false))

        // Deduplica su (serverUrl, familyId) preserva token
        val g1Dup = ManagedGroup("g1_new", "Personale", "https://tempo.esempio.it/", "fam1", "dev1", encryptedToken = "")
        state = GroupRegistry.addOrUpdateGroup(state, g1Dup, setActive = false)
        assertEquals(2, state.groups.size)
        assertEquals("tok1", state.groups.first { it.id == "g1" }.encryptedToken)
        assertEquals("Personale", state.groups.first { it.id == "g1" }.label)

        // Switch e rinomina senza perdere l'altro gruppo
        state = GroupRegistry.switchActiveGroup(state, "g1")
        assertEquals("g1", state.activeGroupId)
        state = GroupRegistry.renameGroup(state, "g2", "Tablet e telefono")
        assertEquals("Tablet e telefono", state.groups.first { it.id == "g2" }.label)
        assertEquals(2, state.groups.size)

        // Vincolo: dispositivo controllato mantiene solo il gruppo attivo
        val controlled = GroupRegistry.enforceSingleGroupForControlled(state, DeviceRole.CHILD)
        assertEquals(1, controlled.groups.size)
        assertEquals("g1", controlled.activeGroupId)

        // Rimozione gruppo attivo passa al successivo
        state = GroupRegistry.removeGroup(state, "g1")
        assertEquals(1, state.groups.size)
        assertEquals("g2", state.activeGroupId)
        state = GroupRegistry.removeGroup(state, "g2")
        assertTrue(state.groups.isEmpty())
        assertNull(state.activeGroupId)
    }

    @Test
    fun defaultSeedFiltersOnlyInstalledPackagesWithoutGhosts() {
        val installed = setOf("com.google.android.youtube", "com.whatsapp", "com.example.other")
        val cats = SeedDefaults.defaultCategories(useEnglishNames = false, installedPackages = installed)
        assertEquals(4, cats.size)
        assertTrue(cats.all { it.enabled && it.dailyLimitMinutes == null })
        val byId = cats.associateBy { it.id }
        assertTrue(byId["giochi"]!!.packages.isEmpty())
        assertTrue(byId["social"]!!.packages.isEmpty())
        assertEquals(listOf("com.google.android.youtube"), byId["intrattenimento"]!!.packages)
        assertEquals(listOf("com.whatsapp"), byId["utility"]!!.packages)

        val emptyCfg = SeedDefaults.defaultConfig(
            nowMs = 1000L,
            deviceId = "dev1",
            installedPackages = emptySet()
        )
        assertEquals(4, emptyCfg.categories.size)
        assertTrue(emptyCfg.categories.all { it.packages.isEmpty() })
    }

    @Test
    fun newlyInstalledKnownAppFollowsDefaultCategoryAndSuggestsWithoutOverridingManual() {
        var cfg = SeedDefaults.defaultConfig(
            nowMs = 1000L,
            deviceId = "dev1",
            installedPackages = emptySet()
        ).copy(defaultCategoryId = "intrattenimento")

        val tiktok = "com.zhiliaoapp.musically"
        val resolved = LimitEngine.resolveCategoryStatus(cfg, tiktok)
        assertEquals(CategoryAssignmentSource.DEFAULT, resolved.source)
        assertEquals("intrattenimento", resolved.category?.id)

        val suggested = SeedDefaults.suggestedSeedCategory(cfg, tiktok)
        assertEquals("social", suggested?.id)

        // Scelta manuale verso un'altra categoria -> nessun suggerimento
        val manualCfg = ConfigMutations.setAppAssignment(cfg, tiktok, AppAssignmentMode.Category("giochi"), 2000L, "dev1")
        assertNull(SeedDefaults.suggestedSeedCategory(manualCfg, tiktok))

        // Esenzione esplicita -> nessun suggerimento
        val exemptCfg = ConfigMutations.setAppAssignment(cfg, tiktok, AppAssignmentMode.Exempt, 2000L, "dev1")
        assertNull(SeedDefaults.suggestedSeedCategory(exemptCfg, tiktok))

        // Suggerimento ignorato -> nessun suggerimento
        assertNull(SeedDefaults.suggestedSeedCategory(cfg, tiktok, dismissedPackages = setOf(tiktok)))

        // Se la categoria seed viene eliminata -> nessun suggerimento
        val deletedSocialCfg = ConfigMutations.deleteCategory(cfg, "social", 2000L, "dev1")
        assertNull(SeedDefaults.suggestedSeedCategory(deletedSocialCfg, tiktok))
    }

    @Test
    fun removeAppAssignmentResetsInstalledAppAndDeletesUninstalledManualPackage() {
        val installed = setOf("com.instagram.android", "com.whatsapp")
        var cfg = SeedDefaults.defaultConfig(
            nowMs = 1000L,
            deviceId = "dev1",
            installedPackages = installed
        ).copy(defaultCategoryId = "utility")

        // App installata in social + override
        cfg = ConfigMutations.setAppAssignment(cfg, "com.instagram.android", AppAssignmentMode.Category("social"), 2000L, "dev1")
        cfg = ConfigMutations.setAppOverride(cfg, "com.instagram.android", 20, 2001L, "dev1")
        assertTrue(SeedDefaults.isExplicitlyConfiguredPackage(cfg, "com.instagram.android"))

        cfg = ConfigMutations.removeAppAssignment(cfg, "com.instagram.android", clearOverride = true, nowMs = 3000L, deviceId = "dev1")
        assertFalse(SeedDefaults.isExplicitlyConfiguredPackage(cfg, "com.instagram.android"))
        assertNull(cfg.appOverrides["com.instagram.android"])
        assertEquals(CategoryAssignmentSource.DEFAULT, LimitEngine.resolveCategoryStatus(cfg, "com.instagram.android").source)

        // App esente -> rimossa da exemptPackages
        cfg = ConfigMutations.setAppAssignment(cfg, "com.whatsapp", AppAssignmentMode.Exempt, 4000L, "dev1")
        assertTrue(cfg.exemptPackages.contains("com.whatsapp"))
        cfg = ConfigMutations.removeAppAssignment(cfg, "com.whatsapp", nowMs = 5000L, deviceId = "dev1")
        assertFalse(cfg.exemptPackages.contains("com.whatsapp"))

        // Package manuale non installato -> eliminabile del tutto
        val manualGhost = "com.manual.ghost"
        cfg = ConfigMutations.setAppAssignment(cfg, manualGhost, AppAssignmentMode.Category("giochi"), 6000L, "dev1")
        cfg = ConfigMutations.setAppOverride(cfg, manualGhost, 30, 6001L, "dev1")
        assertEquals(listOf(manualGhost), SeedDefaults.uninstalledConfiguredPackages(cfg, installed))

        cfg = ConfigMutations.removeAppAssignment(cfg, manualGhost, clearOverride = true, nowMs = 7000L, deviceId = "dev1")
        assertTrue(SeedDefaults.uninstalledConfiguredPackages(cfg, installed).isEmpty())

        // No-op su package non configurato
        val beforeNoOp = cfg.updatedAtMs
        cfg = ConfigMutations.removeAppAssignment(cfg, "com.not.configured", nowMs = 9999L, deviceId = "dev1")
        assertEquals(beforeNoOp, cfg.updatedAtMs)
    }

    @Test
    fun ghostSeedMigrationCleansOnlyUnmodifiedUninstalledSeedEntries() {
        val fullSeed = SeedDefaults.defaultConfig(nowMs = 1000L, deviceId = "dev1")
        val withCustom = fullSeed
            .let { ConfigMutations.setAppAssignment(it, "com.example.manual", AppAssignmentMode.Category("social"), 1100L, "dev1") }
            // TikTok spostato manualmente in giochi
            .let { ConfigMutations.setAppAssignment(it, "com.zhiliaoapp.musically", AppAssignmentMode.Category("giochi"), 1200L, "dev1") }
            // Netflix con override utente
            .let { ConfigMutations.setAppOverride(it, "com.netflix.mediaclient", 45, 1300L, "dev1") }

        val installed = setOf("com.whatsapp", "com.google.android.youtube")
        val usedOnOtherDevice = setOf("com.roblox.client")

        val cleaned = SeedDefaults.cleanupGhostSeedPackages(
            config = withCustom,
            installedPackages = installed,
            knownUsedPackages = usedOnOtherDevice,
            nowMs = 5000L,
            deviceId = "dev1"
        )
        assertTrue(cleaned.updatedAtMs >= 5000L)
        val byId = cleaned.categories.associateBy { it.id }

        // Rimossi seed fantasma non installati e non modificati
        assertFalse(byId["social"]!!.packages.contains("com.facebook.katana"))
        assertFalse(byId["social"]!!.packages.contains("com.instagram.android"))
        assertFalse(byId["giochi"]!!.packages.contains("com.epicgames.fortnite"))
        assertFalse(byId["intrattenimento"]!!.packages.contains("com.disney.disneyplus"))

        // Mantenuti installati, manuali, spostati, con override o usati altrove
        assertTrue(byId["utility"]!!.packages.contains("com.whatsapp"))
        assertTrue(byId["intrattenimento"]!!.packages.contains("com.google.android.youtube"))
        assertTrue(byId["social"]!!.packages.contains("com.example.manual"))
        assertTrue(byId["giochi"]!!.packages.contains("com.zhiliaoapp.musically"))
        assertTrue(byId["intrattenimento"]!!.packages.contains("com.netflix.mediaclient"))
        assertTrue(byId["giochi"]!!.packages.contains("com.roblox.client"))

        // Idempotenza: seconda esecuzione non modifica nulla
        val secondRun = SeedDefaults.cleanupGhostSeedPackages(
            config = cleaned,
            installedPackages = installed,
            knownUsedPackages = usedOnOtherDevice,
            nowMs = 9000L,
            deviceId = "dev1"
        )
        assertEquals(cleaned.updatedAtMs, secondRun.updatedAtMs)
        assertEquals(cleaned, secondRun)

        // Guard di sicurezza: con installedPackages vuoto, nessuna rimozione
        assertEquals(
            withCustom,
            SeedDefaults.cleanupGhostSeedPackages(withCustom, installedPackages = emptySet(), nowMs = 9999L, deviceId = "dev1")
        )

        // Compatibilità legacy film: rimuove LEGACY_FILM_PACKAGES non installati/usati
        val legacy = testConfigWithLimits(nowMs = 1000L, deviceId = "dev1")
        val legacyCleaned = SeedDefaults.cleanupGhostSeedPackages(
            config = legacy,
            installedPackages = setOf("com.netflix.mediaclient"),
            knownUsedPackages = emptySet(),
            nowMs = 2000L,
            deviceId = "dev1"
        )
        val filmCat = legacyCleaned.categories.first { it.id == "film" }
        assertEquals(listOf("com.netflix.mediaclient"), filmCat.packages)
    }

    @Test
    fun stringsXmlItalianAndEnglishAreCompleteAndConsistent() {
        val candidates = listOf(
            File("app/src/main/res"),
            File("android/app/src/main/res")
        )
        val resDir = candidates.firstOrNull { it.isDirectory }
            ?: throw AssertionError("Cartella res non trovata")
        val itFile = File(resDir, "values/strings.xml")
        val enFile = File(resDir, "values-en/strings.xml")
        assertTrue(itFile.isFile)
        assertTrue(enFile.isFile)

        val placeholderRegex = Regex("%\\d+\\$[sd]")

        fun parseRes(file: File): Pair<Map<String, String>, Map<String, Map<String, String>>> {
            val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
            doc.documentElement.normalize()
            val strings = linkedMapOf<String, String>()
            val stringNodes = doc.getElementsByTagName("string")
            for (i in 0 until stringNodes.length) {
                val el = stringNodes.item(i)
                val name = el.attributes.getNamedItem("name").nodeValue
                strings[name] = el.textContent ?: ""
            }
            val plurals = linkedMapOf<String, Map<String, String>>()
            val pluralNodes = doc.getElementsByTagName("plurals")
            for (i in 0 until pluralNodes.length) {
                val p = pluralNodes.item(i)
                val name = p.attributes.getNamedItem("name").nodeValue
                val items = linkedMapOf<String, String>()
                val children = p.childNodes
                for (j in 0 until children.length) {
                    val c = children.item(j)
                    if (c.nodeName == "item") {
                        val qty = c.attributes.getNamedItem("quantity").nodeValue
                        items[qty] = c.textContent ?: ""
                    }
                }
                plurals[name] = items
            }
            return strings to plurals
        }

        val (itStrings, itPlurals) = parseRes(itFile)
        val (enStrings, enPlurals) = parseRes(enFile)

        assertTrue(itStrings.size > 150)
        assertEquals(itStrings.keys, enStrings.keys)
        assertEquals(itPlurals.keys, enPlurals.keys)

        for ((k, itVal) in itStrings) {
            val enVal = enStrings[k]!!
            assertTrue(itVal.isNotBlank())
            assertTrue(enVal.isNotBlank())
            assertFalse(itVal.lowercase().contains("bambin"))
            assertEquals(
                placeholderRegex.findAll(itVal).map { it.value }.toSet(),
                placeholderRegex.findAll(enVal).map { it.value }.toSet()
            )
        }

        for ((k, itMap) in itPlurals) {
            val enMap = enPlurals[k]!!
            assertEquals(itMap.keys, enMap.keys)
            for ((qty, itVal) in itMap) {
                val enVal = enMap[qty]!!
                assertTrue(itVal.isNotBlank())
                assertTrue(enVal.isNotBlank())
                assertEquals(
                    placeholderRegex.findAll(itVal).map { it.value }.toSet(),
                    placeholderRegex.findAll(enVal).map { it.value }.toSet()
                )
            }
        }
    }

    @Test
    fun deviceLimitResolutionEffectiveValueAndProvenance() {
        // 1) GENERAL_UNLIMITED: né limite dispositivo né limite globale
        var cfg = SeedDefaults.defaultConfig(nowMs = 1000L, deviceId = "tablet")
        val rUnlim = LimitEngine.resolveDeviceLimit(cfg, "tablet", day, wednesday)
        assertEquals(DeviceLimitSource.GENERAL_UNLIMITED, rUnlim.source)
        assertNull(rUnlim.effectiveDeviceMinutes)
        assertNull(rUnlim.baseDeviceMinutes)
        assertNull(rUnlim.effectiveGlobalMinutes)
        assertEquals(0, rUnlim.extraDeviceMinutes)
        assertEquals(LimitEngine.effectiveDeviceLimitMinutes(cfg, "tablet", day, wednesday), rUnlim.effectiveDeviceMinutes)

        // 2) GENERAL_GLOBAL_FALLBACK: solo limite giornaliero totale impostato
        cfg = ConfigMutations.updateGlobalLimit(cfg, 180, 1100L, "tablet")
        val rGlobal = LimitEngine.resolveDeviceLimit(cfg, "tablet", day, wednesday)
        assertEquals(DeviceLimitSource.GENERAL_GLOBAL_FALLBACK, rGlobal.source)
        assertNull(rGlobal.effectiveDeviceMinutes)
        assertNull(rGlobal.baseDeviceMinutes)
        assertEquals(180, rGlobal.effectiveGlobalMinutes)
        assertEquals(LimitEngine.effectiveDeviceLimitMinutes(cfg, "tablet", day, wednesday), rGlobal.effectiveDeviceMinutes)

        // 3) GENERAL_DEVICE_DEFAULT e GENERAL_DEVICE_PER_DAY
        cfg = ConfigMutations.updateDeviceDefaultLimit(cfg, 90, mapOf(6 to 120), 1200L, "tablet")
        val rDefault = LimitEngine.resolveDeviceLimit(cfg, "tablet", day, wednesday)
        assertEquals(DeviceLimitSource.GENERAL_DEVICE_DEFAULT, rDefault.source)
        assertEquals(90, rDefault.baseDeviceMinutes)
        assertEquals(90, rDefault.effectiveDeviceMinutes)
        assertEquals(180, rDefault.effectiveGlobalMinutes)
        assertEquals(LimitEngine.effectiveDeviceLimitMinutes(cfg, "tablet", day, wednesday), rDefault.effectiveDeviceMinutes)

        val rPerDay = LimitEngine.resolveDeviceLimit(cfg, "tablet", day, 6)
        assertEquals(DeviceLimitSource.GENERAL_DEVICE_PER_DAY, rPerDay.source)
        assertEquals(120, rPerDay.baseDeviceMinutes)
        assertEquals(120, rPerDay.effectiveDeviceMinutes)
        assertEquals(LimitEngine.effectiveDeviceLimitMinutes(cfg, "tablet", day, 6), rPerDay.effectiveDeviceMinutes)

        // 4) Extra tempo giornaliero concesso al dispositivo si riflette sul valore effettivo
        cfg = ConfigMutations.grantDeviceExtraTime(cfg, day, "tablet", 15, 1300L, "tablet")
        val rWithExtra = LimitEngine.resolveDeviceLimit(cfg, "tablet", day, wednesday)
        assertEquals(DeviceLimitSource.GENERAL_DEVICE_DEFAULT, rWithExtra.source)
        assertEquals(90, rWithExtra.baseDeviceMinutes)
        assertEquals(15, rWithExtra.extraDeviceMinutes)
        assertEquals(105, rWithExtra.effectiveDeviceMinutes)
        assertEquals(LimitEngine.effectiveDeviceLimitMinutes(cfg, "tablet", day, wednesday), rWithExtra.effectiveDeviceMinutes)

        // 5) CUSTOM_DEVICE
        cfg = ConfigMutations.setDeviceLimitOverride(cfg, "phone", DeviceLimitMode.Minutes(45), 1400L, "tablet")
        cfg = ConfigMutations.grantDeviceExtraTime(cfg, day, "phone", 10, 1450L, "tablet")
        val rCustom = LimitEngine.resolveDeviceLimit(cfg, "phone", day, wednesday)
        assertEquals(DeviceLimitSource.CUSTOM_DEVICE, rCustom.source)
        assertEquals(45, rCustom.baseDeviceMinutes)
        assertEquals(10, rCustom.extraDeviceMinutes)
        assertEquals(55, rCustom.effectiveDeviceMinutes)
        assertEquals(180, rCustom.effectiveGlobalMinutes)
        assertEquals(LimitEngine.effectiveDeviceLimitMinutes(cfg, "phone", day, wednesday), rCustom.effectiveDeviceMinutes)

        // 6) UNLIMITED_DEVICE
        cfg = ConfigMutations.setDeviceLimitOverride(cfg, "studio", DeviceLimitMode.Unlimited, 1500L, "tablet")
        val rDevUnlim = LimitEngine.resolveDeviceLimit(cfg, "studio", day, wednesday)
        assertEquals(DeviceLimitSource.UNLIMITED_DEVICE, rDevUnlim.source)
        assertNull(rDevUnlim.baseDeviceMinutes)
        assertNull(rDevUnlim.effectiveDeviceMinutes)
        assertEquals(180, rDevUnlim.effectiveGlobalMinutes)
        assertEquals(LimitEngine.effectiveDeviceLimitMinutes(cfg, "studio", day, wednesday), rDevUnlim.effectiveDeviceMinutes)

        // 7) Anteprima nel modale (mode esplicito) senza mutare config
        val snapshotBefore = cfg
        val previewCustom = LimitEngine.resolveDeviceLimit(cfg, "tablet", DeviceLimitMode.Minutes(60), day, wednesday)
        assertEquals(DeviceLimitSource.CUSTOM_DEVICE, previewCustom.source)
        assertEquals(60, previewCustom.baseDeviceMinutes)
        assertEquals(15, previewCustom.extraDeviceMinutes)
        assertEquals(75, previewCustom.effectiveDeviceMinutes)

        val previewUnlimited = LimitEngine.resolveDeviceLimit(cfg, "tablet", DeviceLimitMode.Unlimited, day, wednesday)
        assertEquals(DeviceLimitSource.UNLIMITED_DEVICE, previewUnlimited.source)
        assertNull(previewUnlimited.effectiveDeviceMinutes)
        assertEquals(snapshotBefore, cfg)
    }

    @Test
    fun deviceLimitModalStringsAreExplicitAndDistinctItEn() {
        val candidates = listOf(
            File("app/src/main/res"),
            File("android/app/src/main/res")
        )
        val resDir = candidates.firstOrNull { it.isDirectory }
            ?: throw AssertionError("Cartella res non trovata")

        fun parseStrings(file: File): Map<String, String> {
            val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
            doc.documentElement.normalize()
            val out = linkedMapOf<String, String>()
            val nodes = doc.getElementsByTagName("string")
            for (i in 0 until nodes.length) {
                val el = nodes.item(i)
                out[el.attributes.getNamedItem("name").nodeValue] = el.textContent ?: ""
            }
            return out
        }

        val itMap = parseStrings(File(resDir, "values/strings.xml"))
        val enMap = parseStrings(File(resDir, "values-en/strings.xml"))

        // Etichette esatte delle 3 opzioni
        val itOpts = listOf(
            itMap["controls_device_limit_opt_general"]!!,
            itMap["controls_device_limit_opt_custom"]!!,
            itMap["controls_device_limit_opt_unlimited"]!!
        )
        assertEquals("Usa il limite generale", itOpts[0])
        assertEquals("Limite personalizzato per questo dispositivo", itOpts[1])
        assertEquals("Illimitato su questo dispositivo", itOpts[2])
        assertEquals(3, itOpts.toSet().size)

        val enOpts = listOf(
            enMap["controls_device_limit_opt_general"]!!,
            enMap["controls_device_limit_opt_custom"]!!,
            enMap["controls_device_limit_opt_unlimited"]!!
        )
        assertEquals("Use general limit", enOpts[0])
        assertEquals("Custom limit for this device", enOpts[1])
        assertEquals("Unlimited on this device", enOpts[2])
        assertEquals(3, enOpts.toSet().size)

        // Nessuna etichetta ambigua ("Predefinito" / "Limitato" / "Default" / "Limited")
        val ambiguous = setOf("predefinito", "limitato", "default", "limited")
        assertTrue(itOpts.none { it.trim().lowercase() in ambiguous })
        assertTrue(enOpts.none { it.trim().lowercase() in ambiguous })

        // Presenza e non-vuotezza di tutte le stringhe di ereditarietà, valore effettivo, provenienza, note e badge/righe
        val requiredKeys = listOf(
            "controls_device_default_title",
            "controls_device_limit_opt_general",
            "controls_device_limit_follow_val",
            "controls_device_limit_follow_per_day",
            "controls_device_limit_follow_global",
            "controls_device_limit_follow_unlim",
            "controls_device_limit_opt_custom",
            "controls_device_limit_custom_desc",
            "controls_device_limit_opt_unlimited",
            "controls_device_limit_unlim_desc",
            "controls_device_limit_effective_header",
            "controls_device_limit_effective_value_per_day",
            "controls_device_limit_effective_unlimited",
            "controls_device_limit_effective_global_only",
            "controls_device_limit_source_general_default",
            "controls_device_limit_source_general_per_day",
            "controls_device_limit_source_global_fallback",
            "controls_device_limit_source_general_unlimited",
            "controls_device_limit_source_custom",
            "controls_device_limit_source_unlimited",
            "controls_device_limit_extra_note",
            "controls_device_limit_global_note",
            "controls_device_row_badge_general",
            "controls_device_row_badge_custom",
            "controls_device_row_badge_unlimited",
            "controls_device_row_source_general",
            "controls_device_row_source_general_day",
            "controls_device_row_source_global",
            "controls_device_row_source_general_unlim",
            "controls_device_row_source_custom",
            "controls_device_row_source_unlimited"
        )
        for (key in requiredKeys) {
            assertTrue(itMap[key]?.isNotBlank() == true)
            assertTrue(enMap[key]?.isNotBlank() == true)
        }
    }

    @Test
    fun limitSliderPolicyBoundariesStepsAndZeroBlocked() {
        // Confini di normalizzazione e classificazione
        assertEquals(0, LimitSliderPolicy.SLIDER_STOPS_MINUTES.first())
        assertEquals(1440, LimitSliderPolicy.SLIDER_STOPS_MINUTES.last())
        assertEquals(69, LimitSliderPolicy.SLIDER_STOPS_MINUTES.size)
        assertTrue(LimitSliderPolicy.SLIDER_STOPS_MINUTES.zipWithNext().all { (a, b) -> a < b })

        assertEquals(0, LimitSliderPolicy.normalizeStoredLimit(0))
        assertEquals(0, LimitSliderPolicy.normalizeStoredLimit(-10))
        assertNull(LimitSliderPolicy.normalizeStoredLimit(1440))
        assertNull(LimitSliderPolicy.normalizeStoredLimit(2000))
        assertNull(LimitSliderPolicy.normalizeStoredLimit(null))
        assertEquals(90, LimitSliderPolicy.normalizeStoredLimit(90))

        assertEquals(LimitValueKind.BLOCKED, LimitSliderPolicy.classify(0))
        assertEquals(LimitValueKind.UNLIMITED, LimitSliderPolicy.classify(null))
        assertEquals(LimitValueKind.UNLIMITED, LimitSliderPolicy.classify(1440))
        assertEquals(LimitValueKind.TIMED, LimitSliderPolicy.classify(1))
        assertEquals(LimitValueKind.TIMED, LimitSliderPolicy.classify(1439))

        // Mapping stop index: valori piccoli > 0 non diventano 0 (Bloccato), 1435 non diventa 24h (Illimitato)
        val lastIdx = LimitSliderPolicy.SLIDER_STOPS_MINUTES.lastIndex
        assertEquals(0, LimitSliderPolicy.limitToStopIndex(0))
        assertEquals(lastIdx, LimitSliderPolicy.limitToStopIndex(null))
        assertEquals(lastIdx, LimitSliderPolicy.limitToStopIndex(1440))
        assertTrue(LimitSliderPolicy.limitToStopIndex(2) in 1 until lastIdx)
        assertTrue(LimitSliderPolicy.limitToStopIndex(1435) in 1 until lastIdx)
        assertEquals(0, LimitSliderPolicy.stopIndexToLimit(0))
        assertNull(LimitSliderPolicy.stopIndexToLimit(lastIdx))
        assertEquals(60, LimitSliderPolicy.stopIndexToLimit(LimitSliderPolicy.limitToStopIndex(60)))

        // stepDown / stepUp attraverso tutti i confini
        assertEquals(0, LimitSliderPolicy.stepDown(0))
        assertEquals(0, LimitSliderPolicy.stepDown(5))
        assertEquals(5, LimitSliderPolicy.stepUp(0))
        assertEquals(60, LimitSliderPolicy.stepDown(75))
        assertEquals(75, LimitSliderPolicy.stepUp(60))
        assertEquals(360, LimitSliderPolicy.stepDown(390))
        assertEquals(390, LimitSliderPolicy.stepUp(360))
        assertNull(LimitSliderPolicy.stepUp(1410))
        assertNull(LimitSliderPolicy.stepUp(null))
        assertEquals(1410, LimitSliderPolicy.stepDown(null))

        // 0 minuti blocca immediatamente su totale, dispositivo, categoria e app override
        var cfg = testConfigWithLimits(nowMs = 1000L, deviceId = "tablet")
        cfg = ConfigMutations.updateGlobalLimit(cfg, 0, 1100L, "tablet")
        val globalZero = LimitEngine.computeEffectiveTotals(cfg, day, wednesday, null, emptyList(), "tablet")
        assertEquals(0, globalZero.globalLimitSeconds)
        assertTrue(globalZero.globalBlocked)
        assertEquals(
            BlockReason.GLOBAL_LIMIT,
            LimitEngine.evaluatePackage("com.epicgames.fortnite", cfg, globalZero, wednesday, 12 * 60).reason
        )

        // Tempo extra +15m sblocca oggi anche da 0m
        cfg = ConfigMutations.grantExtraTime(cfg, day, null, 15, 1200L, "tablet")
        val globalExtra = LimitEngine.computeEffectiveTotals(cfg, day, wednesday, null, emptyList(), "tablet")
        assertEquals(15 * 60, globalExtra.globalLimitSeconds)
        assertFalse(globalExtra.globalBlocked)

        // 1440m passato alle mutazioni equivale a null (Illimitato)
        cfg = ConfigMutations.updateGlobalLimit(cfg, 1440, 1300L, "tablet")
        assertNull(cfg.globalDailyLimitMinutes)

        // Dispositivo 0m blocca subito
        cfg = ConfigMutations.setDeviceLimitOverride(cfg, "tablet", DeviceLimitMode.Minutes(0), 1400L, "tablet")
        val devZero = LimitEngine.computeEffectiveTotals(cfg, day, wednesday, null, emptyList(), "tablet")
        assertTrue(devZero.currentDeviceBlocked)
        assertEquals(
            BlockReason.DEVICE_LIMIT,
            LimitEngine.evaluatePackage("com.netflix.mediaclient", cfg, devZero, wednesday, 12 * 60).reason
        )

        // Dispositivo 1440m -> Illimitato (null in map, chiave presente)
        cfg = ConfigMutations.setDeviceLimitOverride(cfg, "tablet", DeviceLimitMode.Minutes(1440), 1450L, "tablet")
        assertTrue(cfg.deviceLimitOverrides.containsKey("tablet"))
        assertNull(cfg.deviceLimitOverrides["tablet"])
        assertEquals(DeviceLimitSource.UNLIMITED_DEVICE, LimitEngine.resolveDeviceLimit(cfg, "tablet", day, wednesday).source)

        // App override 0m blocca la singola app, 1440m rimuove l'override
        cfg = ConfigMutations.setAppOverride(cfg, "com.roblox.client", 0, 1500L, "tablet")
        assertEquals(0, cfg.appOverrides["com.roblox.client"])
        val appZero = LimitEngine.computeEffectiveTotals(cfg, day, wednesday, null, emptyList(), "tablet")
        assertEquals(
            BlockReason.APP_LIMIT,
            LimitEngine.evaluatePackage("com.roblox.client", cfg, appZero, wednesday, 12 * 60).reason
        )
        cfg = ConfigMutations.setAppOverride(cfg, "com.roblox.client", 1440, 1600L, "tablet")
        assertFalse(cfg.appOverrides.containsKey("com.roblox.client"))

        // Categoria 0m blocca subito
        val giochiZero = cfg.categories.first { it.id == "giochi" }.copy(dailyLimitMinutes = 0)
        cfg = ConfigMutations.upsertCategory(cfg, giochiZero, 1700L, "tablet")
        val catZero = LimitEngine.computeEffectiveTotals(cfg, day, wednesday, null, emptyList(), "tablet")
        assertTrue(catZero.byCategory["giochi"]!!.blocked)
        assertEquals(
            BlockReason.CATEGORY_LIMIT,
            LimitEngine.evaluatePackage("com.epicgames.fortnite", cfg, catZero, wednesday, 12 * 60).reason
        )
    }

    @Test
    fun limitMigrationNormalizesLegacyValuesPreservingSemantics() {
        val raw = FamilyConfig(
            childName = "Profilo",
            globalDailyLimitMinutes = 1440,
            deviceDailyLimitMinutes = -5,
            devicePerDayLimits = mapOf(1 to 1440, 2 to 0, 3 to 90, 4 to 2000),
            deviceLimitOverrides = mapOf(
                "dev_unlim_1440" to 1440,
                "dev_neg" to -10,
                "dev_timed" to 120,
                "dev_null" to null
            ),
            categories = listOf(
                CategoryRule(
                    id = "c1",
                    name = "Giochi",
                    dailyLimitMinutes = 1440,
                    perDayLimits = mapOf(1 to 180, 2 to 1500, 3 to -2, 4 to null)
                ),
                CategoryRule(
                    id = "c2",
                    name = "Social",
                    dailyLimitMinutes = 0
                )
            ),
            appOverrides = mapOf(
                "app.blocked" to 0,
                "app.timed" to 45,
                "app.neg" to -3,
                "app.unlim1440" to 1440,
                "app.unlimBig" to 3000
            )
        )

        val migrated = LimitSliderPolicy.migrateConfig(raw)
        assertNull(migrated.globalDailyLimitMinutes)
        assertEquals(0, migrated.deviceDailyLimitMinutes)
        assertNull(migrated.devicePerDayLimits[1])
        assertEquals(0, migrated.devicePerDayLimits[2])
        assertEquals(90, migrated.devicePerDayLimits[3])
        assertNull(migrated.devicePerDayLimits[4])

        // Chiave presente vs assente preservata
        assertTrue(migrated.deviceLimitOverrides.containsKey("dev_unlim_1440"))
        assertNull(migrated.deviceLimitOverrides["dev_unlim_1440"])
        assertEquals(0, migrated.deviceLimitOverrides["dev_neg"])
        assertEquals(120, migrated.deviceLimitOverrides["dev_timed"])
        assertTrue(migrated.deviceLimitOverrides.containsKey("dev_null"))
        assertNull(migrated.deviceLimitOverrides["dev_null"])
        assertFalse(migrated.deviceLimitOverrides.containsKey("dev_absent"))

        // Categorie
        val c1 = migrated.categories.first { it.id == "c1" }
        assertNull(c1.dailyLimitMinutes)
        assertEquals(180, c1.perDayLimits[1])
        assertNull(c1.perDayLimits[2])
        assertEquals(0, c1.perDayLimits[3])
        assertNull(c1.perDayLimits[4])
        val c2 = migrated.categories.first { it.id == "c2" }
        assertEquals(0, c2.dailyLimitMinutes)

        // App overrides: >= 1440 rimossi, < 0 clamped a 0, 0 e 1..1439 preservati
        assertEquals(0, migrated.appOverrides["app.blocked"])
        assertEquals(45, migrated.appOverrides["app.timed"])
        assertEquals(0, migrated.appOverrides["app.neg"])
        assertFalse(migrated.appOverrides.containsKey("app.unlim1440"))
        assertFalse(migrated.appOverrides.containsKey("app.unlimBig"))

        // Idempotenza
        assertEquals(migrated, LimitSliderPolicy.migrateConfig(migrated))
    }

    @Test
    fun widgetFormatterResponsiveSizeTiersAndSections() {
        assertEquals(WidgetSizeTier.SMALL, WidgetFormatter.resolveSizeTier(140, 150))
        assertEquals(WidgetSizeTier.SMALL, WidgetFormatter.resolveSizeTier(250, 90))
        assertEquals(WidgetSizeTier.MEDIUM, WidgetFormatter.resolveSizeTier(250, 150))
        assertEquals(WidgetSizeTier.LARGE, WidgetFormatter.resolveSizeTier(250, 260))

        var cfg = testConfigWithLimits(nowMs = 1000L, deviceId = "pixel")
        cfg = ConfigMutations.updateGlobalLimit(cfg, 180, 1100L, "pixel")
        cfg = ConfigMutations.updateDeviceDefaultLimit(cfg, 120, emptyMap(), 1200L, "pixel")
        val devices = listOf(
            it.mereu.tempofamiglia.domain.DeviceInfo("pixel", "Pixel", role = DeviceRole.CHILD),
            it.mereu.tempofamiglia.domain.DeviceInfo("tablet", "Tablet", role = DeviceRole.CHILD),
            it.mereu.tempofamiglia.domain.DeviceInfo("pc", "PC", role = DeviceRole.CHILD),
            it.mereu.tempofamiglia.domain.DeviceInfo("tv", "TV", role = DeviceRole.CHILD),
            it.mereu.tempofamiglia.domain.DeviceInfo("parent", "Genitore", role = DeviceRole.PARENT)
        )
        val remote = RemoteTotals(
            dayKey = day,
            byPackageSeconds = mapOf("com.epicgames.fortnite" to 1800, "com.netflix.mediaclient" to 900),
            byDeviceSeconds = mapOf("pixel" to 1200, "tablet" to 900, "pc" to 600)
        )
        val summary = LimitEngine.computeEffectiveTotals(cfg, day, wednesday, remote, emptyList(), "pixel")

        val small = WidgetFormatter.buildModel(
            childName = "Profilo",
            config = cfg,
            summary = summary,
            isFirstRunCompleted = true,
            isPaired = true,
            isOffline = false,
            updatedTimeHm = "14:00",
            devices = devices,
            currentDeviceId = "pixel",
            currentDeviceName = "Pixel",
            dayKey = day,
            dayOfWeek = wednesday,
            sizeTier = WidgetSizeTier.SMALL
        )
        assertFalse(small.showDevicesSection)
        assertFalse(small.showCategoriesSection)
        assertEquals("Tempo totale", small.totalSection.title)
        assertTrue(small.totalSection.valueLabel.contains("45m / 3h"))

        val medium = WidgetFormatter.buildModel(
            childName = "Profilo",
            config = cfg,
            summary = summary,
            isFirstRunCompleted = true,
            isPaired = true,
            isOffline = false,
            updatedTimeHm = "14:00",
            devices = devices,
            currentDeviceId = "pixel",
            currentDeviceName = "Pixel",
            dayKey = day,
            dayOfWeek = wednesday,
            sizeTier = WidgetSizeTier.MEDIUM
        )
        assertTrue(medium.showDevicesSection)
        assertFalse(medium.showCategoriesSection)
        assertEquals(3, medium.deviceRows.size)
        assertEquals(1, medium.deviceOverflowCount) // tv escluso dal cap 3, parent ignorato
        assertTrue(medium.deviceRows.first().isCurrentDevice)
        assertTrue(medium.deviceRows.first().name.contains("Pixel"))

        val large = WidgetFormatter.buildModel(
            childName = "Profilo",
            config = cfg,
            summary = summary,
            isFirstRunCompleted = true,
            isPaired = true,
            isOffline = false,
            updatedTimeHm = "14:00",
            devices = devices,
            currentDeviceId = "pixel",
            currentDeviceName = "Pixel",
            dayKey = day,
            dayOfWeek = wednesday,
            sizeTier = WidgetSizeTier.LARGE
        )
        assertTrue(large.showDevicesSection)
        assertTrue(large.showCategoriesSection)
        assertTrue(large.rows.isNotEmpty())

        // Caso 0 minuti -> Bloccato (0m) nel widget
        val zeroCfg = ConfigMutations.updateGlobalLimit(cfg, 0, 2000L, "pixel")
        val zeroSummary = LimitEngine.computeEffectiveTotals(zeroCfg, day, wednesday, remote, emptyList(), "pixel")
        val zeroModel = WidgetFormatter.buildModel(
            childName = "Profilo",
            config = zeroCfg,
            summary = zeroSummary,
            isFirstRunCompleted = true,
            isPaired = true,
            isOffline = false,
            updatedTimeHm = "14:05",
            sizeTier = WidgetSizeTier.SMALL
        )
        assertTrue(zeroModel.totalSection.isBlocked)
        assertEquals(100, zeroModel.totalSection.progressPercent)
        assertEquals("Bloccato (0m)", zeroModel.totalSection.valueLabel)
    }

    @Test
    fun round22StringsAndHierarchyConsistencyItEn() {
        val candidates = listOf(
            File("app/src/main/res"),
            File("android/app/src/main/res")
        )
        val resDir = candidates.firstOrNull { it.isDirectory }
            ?: throw AssertionError("Cartella res non trovata")

        fun parseStrings(file: File): Map<String, String> {
            val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
            doc.documentElement.normalize()
            val out = linkedMapOf<String, String>()
            val nodes = doc.getElementsByTagName("string")
            for (i in 0 until nodes.length) {
                val el = nodes.item(i)
                out[el.attributes.getNamedItem("name").nodeValue] = el.textContent ?: ""
            }
            return out
        }

        val itMap = parseStrings(File(resDir, "values/strings.xml"))
        val enMap = parseStrings(File(resDir, "values-en/strings.xml"))

        val round22Keys = listOf(
            "common_blocked",
            "limit_slider_blocked_value",
            "limit_slider_unlimited_value",
            "limit_slider_scale_min",
            "limit_slider_scale_mid",
            "limit_slider_scale_max",
            "limit_slider_app_unlimited",
            "limit_slider_device_unlimited",
            "hierarchy_rule_banner",
            "hierarchy_level_1_total",
            "hierarchy_level_2_devices",
            "hierarchy_level_3_categories",
            "scope_all_devices",
            "scope_each_device",
            "scope_this_device_only",
            "scope_named_device_only",
            "scope_all_devices_by_category",
            "scope_category_named",
            "scope_today_only",
            "scope_profile_and_local_security",
            "controls_blocked_badge",
            "breadcrumb_apps",
            "breadcrumb_devices",
            "breadcrumb_categories",
            "breadcrumb_stats_day",
            "breadcrumb_controls_category",
            "breadcrumb_controls_device",
            "detail_subtitle_app_edit",
            "detail_subtitle_category_edit",
            "detail_subtitle_device_edit_this",
            "detail_subtitle_device_edit_other",
            "detail_subtitle_stats_category",
            "detail_subtitle_stats_device_this",
            "detail_subtitle_stats_device_other",
            "detail_subtitle_stats_app",
            "detail_subtitle_stats_day",
            "widget_section_total",
            "widget_section_devices",
            "widget_section_categories",
            "widget_all_devices",
            "widget_blocked_short",
            "widget_device_fallback"
        )
        for (key in round22Keys) {
            assertTrue(itMap[key]?.isNotBlank() == true)
            assertTrue(enMap[key]?.isNotBlank() == true)
        }
        assertTrue(itMap["breadcrumb_apps"]!!.contains(">"))
        assertTrue(enMap["breadcrumb_apps"]!!.contains(">"))
        assertTrue(itMap["limit_slider_scale_min"]!!.contains("Bloccato"))
        assertTrue(enMap["limit_slider_scale_min"]!!.contains("Blocked"))
        assertTrue(itMap["limit_slider_scale_max"]!!.contains("24h"))
        assertTrue(enMap["limit_slider_scale_max"]!!.contains("24h"))
    }

    @Test
    fun globalLimitExemptCategoryDoesNotCountOrBlockButOtherLimitsHold() {
        var cfg = testConfigWithLimits(nowMs = 1000L, deviceId = "tablet")
        cfg = ConfigMutations.updateGlobalLimit(cfg, 60, 1100L, "tablet")
        cfg = ConfigMutations.updateDeviceDefaultLimit(cfg, 45, emptyMap(), 1200L, "tablet")
        cfg = ConfigMutations.updateGlobalExemptions(cfg, setOf("film"), emptySet(), 1300L, "tablet")
        cfg = ConfigMutations.updateDowntime(
            cfg,
            DowntimeRule(
                enabled = true,
                startMinutes = 21 * 60,
                endMinutes = 7 * 60,
                daysOfWeek = setOf(1, 2, 3, 4, 5, 6, 7),
                exemptCategoryIds = emptySet()
            ),
            1400L,
            "tablet"
        )

        // 120m in Film (exempt from global limit) + 30m in Giochi (counts toward global)
        val deltas = listOf(
            UsageDelta("f1", day, "com.netflix.mediaclient", 120 * 60, 1500L, synced = false),
            UsageDelta("g1", day, "com.epicgames.fortnite", 30 * 60, 1500L, synced = false)
        )
        val summary = LimitEngine.computeEffectiveTotals(cfg, day, wednesday, null, deltas, "tablet")
        assertEquals(150 * 60, summary.totalSeconds)
        assertEquals(30 * 60, summary.globalCountedSeconds)
        assertEquals(30 * 60, summary.globalRemainingSeconds)
        assertFalse(summary.globalBlocked)

        // Force global limit reached via another 30m in Giochi (globalCounted = 60m)
        val reachedDeltas = deltas + UsageDelta("g2", day, "com.mojang.minecraftpe", 30 * 60, 1600L, synced = false)
        val reachedSummary = LimitEngine.computeEffectiveTotals(cfg, day, wednesday, null, reachedDeltas, "tablet")
        assertTrue(reachedSummary.globalBlocked)
        assertEquals(60 * 60, reachedSummary.globalCountedSeconds)

        // Set device limit unlimited so we isolate global vs category vs downtime
        val devUnlimCfg = ConfigMutations.updateDeviceDefaultLimit(cfg, null, emptyMap(), 1700L, "tablet")
        val devUnlimSummary = LimitEngine.computeEffectiveTotals(devUnlimCfg, day, wednesday, null, reachedDeltas, "tablet")
        assertTrue(devUnlimSummary.globalBlocked)

        // Film is NOT blocked by GLOBAL_LIMIT (120m used < 180m Film category limit)
        val netflixOk = LimitEngine.evaluatePackage("com.netflix.mediaclient", devUnlimCfg, devUnlimSummary, wednesday, 15 * 60)
        assertFalse(netflixOk.blocked)
        assertFalse(netflixOk.warning)

        // Giochi IS blocked by GLOBAL_LIMIT
        val fortniteBlocked = LimitEngine.evaluatePackage("com.epicgames.fortnite", devUnlimCfg, devUnlimSummary, wednesday, 15 * 60)
        assertTrue(fortniteBlocked.blocked)
        assertEquals(BlockReason.GLOBAL_LIMIT, fortniteBlocked.reason)

        // Film STILL gets blocked by its own CATEGORY_LIMIT (180m)
        val filmOverDeltas = reachedDeltas + UsageDelta("f2", day, "com.amazon.avod.thirdpartyclient", 60 * 60, 1800L, synced = false)
        val filmOverSummary = LimitEngine.computeEffectiveTotals(devUnlimCfg, day, wednesday, null, filmOverDeltas, "tablet")
        val netflixCatBlocked = LimitEngine.evaluatePackage("com.netflix.mediaclient", devUnlimCfg, filmOverSummary, wednesday, 15 * 60)
        assertTrue(netflixCatBlocked.blocked)
        assertEquals(BlockReason.CATEGORY_LIMIT, netflixCatBlocked.reason)

        // Film STILL gets blocked by DEVICE_LIMIT when not exempt from device limit
        val devLimitSummary = LimitEngine.computeEffectiveTotals(cfg, day, wednesday, null, deltas, "tablet")
        assertTrue(devLimitSummary.currentDeviceBlocked)
        val netflixDevBlocked = LimitEngine.evaluatePackage("com.netflix.mediaclient", cfg, devLimitSummary, wednesday, 15 * 60)
        assertTrue(netflixDevBlocked.blocked)
        assertEquals(BlockReason.DEVICE_LIMIT, netflixDevBlocked.reason)

        // Film STILL gets blocked by DOWNTIME (because downtime.exemptCategoryIds is empty)
        val netflixDowntime = LimitEngine.evaluatePackage("com.netflix.mediaclient", devUnlimCfg, devUnlimSummary, wednesday, 22 * 60)
        assertTrue(netflixDowntime.blocked)
        assertEquals(BlockReason.DOWNTIME, netflixDowntime.reason)
    }

    @Test
    fun globalLimitExemptSingleAppInsideNonExemptCategory() {
        var cfg = testConfigWithLimits(nowMs = 1000L, deviceId = "tablet")
        cfg = ConfigMutations.updateGlobalLimit(cfg, 30, 1100L, "tablet")
        // Roblox is inside Giochi (not exempt as category), but exempted individually from global limit
        cfg = ConfigMutations.updateGlobalExemptions(cfg, emptySet(), setOf("com.roblox.client"), 1200L, "tablet")
        cfg = ConfigMutations.setAppOverride(cfg, "com.roblox.client", 45, 1300L, "tablet")

        val deltas = listOf(
            UsageDelta("r1", day, "com.roblox.client", 40 * 60, 1400L, synced = false),
            UsageDelta("f1", day, "com.epicgames.fortnite", 25 * 60, 1400L, synced = false)
        )
        val summary = LimitEngine.computeEffectiveTotals(cfg, day, wednesday, null, deltas, "tablet")
        // Global only counts Fortnite (25m < 30m)
        assertEquals(65 * 60, summary.totalSeconds)
        assertEquals(25 * 60, summary.globalCountedSeconds)
        assertFalse(summary.globalBlocked)
        // Category Giochi STILL counts both Roblox + Fortnite = 65m >= 60m!
        assertEquals(65 * 60, summary.byCategory["giochi"]!!.usedSeconds)
        assertTrue(summary.byCategory["giochi"]!!.blocked)

        // Now raise Giochi category limit to 120m and hit global limit with Fortnite
        val bigGiochi = cfg.categories.first { it.id == "giochi" }.copy(dailyLimitMinutes = 120)
        cfg = ConfigMutations.upsertCategory(cfg, bigGiochi, 1500L, "tablet")
        val deltas2 = deltas + UsageDelta("f2", day, "com.epicgames.fortnite", 5 * 60, 1600L, synced = false)
        val summary2 = LimitEngine.computeEffectiveTotals(cfg, day, wednesday, null, deltas2, "tablet")
        assertTrue(summary2.globalBlocked)
        assertEquals(30 * 60, summary2.globalCountedSeconds)

        // Fortnite blocked by GLOBAL_LIMIT; Roblox allowed (exempt from global, 40m < 45m app limit)
        assertEquals(BlockReason.GLOBAL_LIMIT, LimitEngine.evaluatePackage("com.epicgames.fortnite", cfg, summary2, wednesday, 15 * 60).reason)
        assertFalse(LimitEngine.evaluatePackage("com.roblox.client", cfg, summary2, wednesday, 15 * 60).blocked)
        assertFalse(summary2.byPackage["com.roblox.client"]!!.blocked)
        assertTrue(summary2.byPackage["com.epicgames.fortnite"]!!.blocked)

        // Roblox STILL blocked by its own APP_LIMIT at 45m
        val deltas3 = deltas2 + UsageDelta("r2", day, "com.roblox.client", 5 * 60, 1700L, synced = false)
        val summary3 = LimitEngine.computeEffectiveTotals(cfg, day, wednesday, null, deltas3, "tablet")
        val robloxAppBlocked = LimitEngine.evaluatePackage("com.roblox.client", cfg, summary3, wednesday, 15 * 60)
        assertTrue(robloxAppBlocked.blocked)
        assertEquals(BlockReason.APP_LIMIT, robloxAppBlocked.reason)
    }

    @Test
    fun deviceLimitExemptCategoryAndSingleAppWithRemoteAndLocalTotals() {
        var cfg = testConfigWithLimits(nowMs = 1000L, deviceId = "tablet")
        cfg = ConfigMutations.updateGlobalLimit(cfg, 90, 1100L, "tablet")
        cfg = ConfigMutations.updateDeviceDefaultLimit(cfg, 60, emptyMap(), 1200L, "tablet")
        cfg = ConfigMutations.updateDeviceDefaultExemptions(cfg, setOf("film"), setOf("com.roblox.client"), 1300L, "tablet")

        // Remote totals with exact byDevicePackageSeconds
        val remoteExact = RemoteTotals(
            dayKey = day,
            byPackageSeconds = mapOf(
                "com.netflix.mediaclient" to 50 * 60,
                "com.roblox.client" to 20 * 60,
                "com.epicgames.fortnite" to 20 * 60
            ),
            byDeviceSeconds = mapOf("tablet" to 90 * 60),
            byDevicePackageSeconds = mapOf(
                "tablet" to mapOf(
                    "com.netflix.mediaclient" to 50 * 60,
                    "com.roblox.client" to 20 * 60,
                    "com.epicgames.fortnite" to 20 * 60
                )
            )
        )
        val localDeltas = listOf(
            UsageDelta("l1", day, "com.epicgames.fortnite", 10 * 60, 1400L, synced = false),
            UsageDelta("l2", day, "com.roblox.client", 15 * 60, 1400L, synced = false)
        )
        val summary = LimitEngine.computeEffectiveTotals(cfg, day, wednesday, remoteExact, localDeltas, "tablet")
        // Device counts only Fortnite (20m remote + 10m local = 30m)
        assertEquals(115 * 60, summary.currentDeviceUsedSeconds)
        assertEquals(30 * 60, summary.currentDeviceCountedSeconds)
        assertEquals(30 * 60, summary.currentDeviceRemainingSeconds)
        assertFalse(summary.currentDeviceBlocked)
        // Global STILL counts all (90m + 25m = 115m >= 90m)
        assertTrue(summary.globalBlocked)
        assertEquals(115 * 60, summary.globalCountedSeconds)

        // With global limit removed (and giochi limit still 60m), roblox is blocked by CATEGORY_LIMIT, not DEVICE_LIMIT
        val noGlobalCfg = ConfigMutations.updateGlobalLimit(cfg, null, 1500L, "tablet")
        val moreFortnite = localDeltas + UsageDelta("l3", day, "com.epicgames.fortnite", 30 * 60, 1600L, synced = false)
        val s2 = LimitEngine.computeEffectiveTotals(noGlobalCfg, day, wednesday, remoteExact, moreFortnite, "tablet")
        assertTrue(s2.currentDeviceBlocked)
        assertEquals(60 * 60, s2.currentDeviceCountedSeconds)
        assertEquals(BlockReason.DEVICE_LIMIT, LimitEngine.evaluatePackage("com.epicgames.fortnite", noGlobalCfg, s2, wednesday, 15 * 60).reason)
        assertFalse(LimitEngine.evaluatePackage("com.netflix.mediaclient", noGlobalCfg, s2, wednesday, 15 * 60).blocked)
        assertEquals(BlockReason.CATEGORY_LIMIT, LimitEngine.evaluatePackage("com.roblox.client", noGlobalCfg, s2, wednesday, 15 * 60).reason)

        // When giochi category limit is raised (120m), roblox (exempt from device limit) is allowed
        val raisedGiochiCfg = ConfigMutations.upsertCategory(
            noGlobalCfg,
            noGlobalCfg.categories.first { it.id == "giochi" }.copy(dailyLimitMinutes = 120),
            1650L,
            "tablet"
        )
        val s2Raised = LimitEngine.computeEffectiveTotals(raisedGiochiCfg, day, wednesday, remoteExact, moreFortnite, "tablet")
        assertTrue(s2Raised.currentDeviceBlocked)
        assertEquals(BlockReason.DEVICE_LIMIT, LimitEngine.evaluatePackage("com.epicgames.fortnite", raisedGiochiCfg, s2Raised, wednesday, 15 * 60).reason)
        assertFalse(LimitEngine.evaluatePackage("com.roblox.client", raisedGiochiCfg, s2Raised, wednesday, 15 * 60).blocked)

        // Legacy remote fallback (no byDevicePackageSeconds, only byDeviceCategorySeconds)
        val remoteLegacy = RemoteTotals(
            dayKey = day,
            byPackageSeconds = mapOf("com.netflix.mediaclient" to 40 * 60, "com.epicgames.fortnite" to 25 * 60),
            byDeviceSeconds = mapOf("tablet" to 65 * 60),
            byDeviceCategorySeconds = mapOf("tablet" to mapOf("film" to 40 * 60, "giochi" to 25 * 60))
        )
        val sLegacy = LimitEngine.computeEffectiveTotals(noGlobalCfg, day, wednesday, remoteLegacy, emptyList(), "tablet")
        assertEquals(65 * 60, sLegacy.currentDeviceUsedSeconds)
        assertEquals(25 * 60, sLegacy.currentDeviceCountedSeconds)
        assertFalse(sLegacy.currentDeviceBlocked)
    }

    @Test
    fun perDeviceCustomExemptionsOverrideAndInheritFallback() {
        var cfg = testConfigWithLimits(nowMs = 1000L, deviceId = "dev_a")
        cfg = ConfigMutations.updateDeviceDefaultLimit(cfg, 60, emptyMap(), 1100L, "dev_a")
        cfg = ConfigMutations.updateDeviceDefaultExemptions(cfg, setOf("film"), emptySet(), 1200L, "dev_a")

        // dev_b explicitly overrides with EMPTY exemptions (must NOT inherit "film")
        cfg = ConfigMutations.setDeviceExemptionsOverride(cfg, "dev_b", LimitExemptions(), 1300L, "dev_a")
        // dev_c explicitly overrides with giochi exempt (must NOT inherit "film")
        cfg = ConfigMutations.setDeviceExemptionsOverride(cfg, "dev_c", LimitExemptions(categoryIds = setOf("giochi")), 1400L, "dev_a")

        assertFalse(LimitEngine.hasCustomDeviceExemptions(cfg, "dev_a"))
        assertTrue(LimitEngine.hasCustomDeviceExemptions(cfg, "dev_b"))
        assertTrue(LimitEngine.hasCustomDeviceExemptions(cfg, "dev_c"))

        assertTrue(LimitEngine.isPackageExemptFromDeviceLimit(cfg, "dev_a", "com.netflix.mediaclient"))
        assertFalse(LimitEngine.isPackageExemptFromDeviceLimit(cfg, "dev_b", "com.netflix.mediaclient"))
        assertFalse(LimitEngine.isPackageExemptFromDeviceLimit(cfg, "dev_c", "com.netflix.mediaclient"))
        assertTrue(LimitEngine.isPackageExemptFromDeviceLimit(cfg, "dev_c", "com.epicgames.fortnite"))

        // Atomic setDeviceOverride sets both limit mode and exemptions
        cfg = ConfigMutations.setDeviceOverride(
            cfg,
            "dev_b",
            DeviceLimitMode.Minutes(45),
            LimitExemptions(packages = setOf("com.netflix.mediaclient")),
            1500L,
            "dev_a"
        )
        assertEquals(45, cfg.deviceLimitOverrides["dev_b"])
        assertTrue(LimitEngine.isPackageExemptFromDeviceLimit(cfg, "dev_b", "com.netflix.mediaclient"))

        // Reset exemptions override to null -> falls back to general
        cfg = ConfigMutations.setDeviceExemptionsOverride(cfg, "dev_b", null, 1600L, "dev_a")
        assertFalse(LimitEngine.hasCustomDeviceExemptions(cfg, "dev_b"))
        assertTrue(LimitEngine.isPackageExemptFromDeviceLimit(cfg, "dev_b", "com.netflix.mediaclient"))
    }

    @Test
    fun alwaysFreeAppsAndZeroMinuteLimitsWithExemptions() {
        var cfg = testConfigWithLimits(nowMs = 1000L, deviceId = "tablet")
        cfg = ConfigMutations.setAppAssignment(cfg, "com.example.freeapp", AppAssignmentMode.Exempt, 1100L, "tablet")
        cfg = ConfigMutations.updateGlobalLimit(cfg, 0, 1200L, "tablet")
        cfg = ConfigMutations.updateDeviceDefaultLimit(cfg, 0, emptyMap(), 1300L, "tablet")
        cfg = ConfigMutations.updateGlobalExemptions(cfg, setOf("film"), emptySet(), 1400L, "tablet")
        cfg = ConfigMutations.updateDeviceDefaultExemptions(cfg, setOf("film"), emptySet(), 1500L, "tablet")
        cfg = ConfigMutations.updateDowntime(
            cfg,
            DowntimeRule(enabled = true, startMinutes = 0, endMinutes = 0, daysOfWeek = setOf(1, 2, 3, 4, 5, 6, 7)),
            1600L,
            "tablet"
        )

        val deltas = listOf(UsageDelta("free1", day, "com.example.freeapp", 60 * 60, 1700L, synced = false))
        val summary = LimitEngine.computeEffectiveTotals(cfg, day, wednesday, null, deltas, "tablet")
        assertEquals(0, summary.globalCountedSeconds)
        assertEquals(0, summary.currentDeviceCountedSeconds)
        assertTrue(summary.globalBlocked)
        assertTrue(summary.currentDeviceBlocked)

        // Always-free app is exempt from global, device, AND downtime
        assertFalse(LimitEngine.evaluatePackage("com.example.freeapp", cfg, summary, wednesday, 15 * 60).blocked)
        assertTrue(LimitEngine.isPackageExemptFromGlobalLimit(cfg, "com.example.freeapp"))
        assertTrue(LimitEngine.isPackageExemptFromDeviceLimit(cfg, "tablet", "com.example.freeapp"))

        // Exempt category "film" works even when both global & device limits are 0m (outside downtime)
        val noDowntime = ConfigMutations.updateDowntime(cfg, DowntimeRule(enabled = false), 1800L, "tablet")
        val noDtSummary = LimitEngine.computeEffectiveTotals(noDowntime, day, wednesday, null, deltas, "tablet")
        assertFalse(LimitEngine.evaluatePackage("com.netflix.mediaclient", noDowntime, noDtSummary, wednesday, 15 * 60).blocked)
        assertTrue(LimitEngine.evaluatePackage("com.epicgames.fortnite", noDowntime, noDtSummary, wednesday, 15 * 60).blocked)
    }

    @Test
    fun categoryEditorExemptionShortcutsDeleteAndMigration() {
        var cfg = testConfigWithLimits(nowMs = 1000L, deviceId = "tablet")
        val film = cfg.categories.first { it.id == "film" }

        // Enable both shortcuts via upsertCategory
        cfg = ConfigMutations.upsertCategory(cfg, film, 1100L, "tablet", exemptFromGlobal = true, exemptFromDevice = true)
        assertTrue(cfg.globalExemptCategoryIds.contains("film"))
        assertTrue(cfg.deviceExemptCategoryIds.contains("film"))

        // Disable only global shortcut
        cfg = ConfigMutations.upsertCategory(cfg, film, 1200L, "tablet", exemptFromGlobal = false, exemptFromDevice = true)
        assertFalse(cfg.globalExemptCategoryIds.contains("film"))
        assertTrue(cfg.deviceExemptCategoryIds.contains("film"))

        // Legacy film migration does NOT rename when film is referenced in exemptions
        val legacyFilm = FamilyConfig(
            categories = listOf(
                CategoryRule(
                    id = "film",
                    name = "Film",
                    icon = "film",
                    colorHex = "#E37400",
                    enabled = true,
                    dailyLimitMinutes = 180,
                    packages = listOf("com.netflix.mediaclient", "com.amazon.avod.thirdpartyclient")
                )
            ),
            globalExemptCategoryIds = setOf("film")
        )
        assertEquals("film", SeedDefaults.migrateLegacyFilmCategory(legacyFilm).categories.first().id)

        // Migration preserves all exemptions & exemptPackages
        cfg = ConfigMutations.updateGlobalExemptions(cfg, setOf("film"), setOf("com.example.p1"), 1300L, "tablet")
        cfg = ConfigMutations.setDeviceExemptionsOverride(cfg, "dev1", LimitExemptions(setOf("film"), setOf("com.example.p2")), 1400L, "tablet")
        cfg = ConfigMutations.setAppAssignment(cfg, "com.example.free", AppAssignmentMode.Exempt, 1500L, "tablet")
        val migrated = LimitSliderPolicy.migrateConfig(cfg.copy(globalDailyLimitMinutes = 1440))
        assertNull(migrated.globalDailyLimitMinutes)
        assertEquals(setOf("film"), migrated.globalExemptCategoryIds)
        assertEquals(setOf("com.example.p1"), migrated.globalExemptPackages)
        assertEquals(setOf("film"), migrated.deviceExemptCategoryIds)
        assertEquals(setOf("com.example.p2"), migrated.deviceExemptionsByDevice["dev1"]?.packages)
        assertTrue(migrated.exemptPackages.contains("com.example.free"))

        // removeAppAssignment cleans up global/device/per-device exemption packages
        cfg = ConfigMutations.removeAppAssignment(cfg, "com.example.p1", nowMs = 1600L, deviceId = "tablet")
        assertFalse(cfg.globalExemptPackages.contains("com.example.p1"))
        cfg = ConfigMutations.removeAppAssignment(cfg, "com.example.p2", nowMs = 1700L, deviceId = "tablet")
        assertFalse(cfg.deviceExemptionsByDevice["dev1"]!!.packages.contains("com.example.p2"))

        // deleteCategory cleans up category from global, general device, and per-device exemptions
        cfg = ConfigMutations.deleteCategory(cfg, "film", 1800L, "tablet")
        assertFalse(cfg.globalExemptCategoryIds.contains("film"))
        assertFalse(cfg.deviceExemptCategoryIds.contains("film"))
        assertFalse(cfg.deviceExemptionsByDevice["dev1"]!!.categoryIds.contains("film"))
    }

    @Test
    fun widgetFormatterUsesCountedSecondsWhenLimitsHaveExemptions() {
        var cfg = testConfigWithLimits(nowMs = 1000L, deviceId = "pixel")
        cfg = ConfigMutations.updateGlobalLimit(cfg, 60, 1100L, "pixel")
        cfg = ConfigMutations.updateDeviceDefaultLimit(cfg, 60, emptyMap(), 1200L, "pixel")
        cfg = ConfigMutations.updateGlobalExemptions(cfg, setOf("film"), emptySet(), 1300L, "pixel")
        cfg = ConfigMutations.updateDeviceDefaultExemptions(cfg, setOf("film"), emptySet(), 1400L, "pixel")

        val remote = RemoteTotals(
            dayKey = day,
            byPackageSeconds = mapOf("com.netflix.mediaclient" to 50 * 60, "com.epicgames.fortnite" to 20 * 60),
            byDeviceSeconds = mapOf("pixel" to 70 * 60),
            byDevicePackageSeconds = mapOf(
                "pixel" to mapOf("com.netflix.mediaclient" to 50 * 60, "com.epicgames.fortnite" to 20 * 60)
            )
        )
        val summary = LimitEngine.computeEffectiveTotals(cfg, day, wednesday, remote, emptyList(), "pixel")
        val model = WidgetFormatter.buildModel(
            childName = "Profilo",
            config = cfg,
            summary = summary,
            isFirstRunCompleted = true,
            isPaired = true,
            isOffline = false,
            updatedTimeHm = "16:00",
            devices = listOf(it.mereu.tempofamiglia.domain.DeviceInfo("pixel", "Pixel", role = DeviceRole.CHILD)),
            currentDeviceId = "pixel",
            currentDeviceName = "Pixel",
            dayKey = day,
            dayOfWeek = wednesday,
            sizeTier = WidgetSizeTier.MEDIUM
        )
        assertFalse(model.totalSection.isBlocked)
        assertEquals("20m / 1h", model.totalSection.valueLabel)
        assertFalse(model.deviceRows.first().isBlocked)
        assertEquals("20m / 1h", model.deviceRows.first().timeLabel)
    }

    @Test
    fun round23ExemptionStringsItEnConsistent() {
        val candidates = listOf(
            File("app/src/main/res"),
            File("android/app/src/main/res")
        )
        val resDir = candidates.firstOrNull { it.isDirectory }
            ?: throw AssertionError("Cartella res non trovata")

        fun parseStrings(file: File): Map<String, String> {
            val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
            doc.documentElement.normalize()
            val out = linkedMapOf<String, String>()
            val nodes = doc.getElementsByTagName("string")
            for (i in 0 until nodes.length) {
                val el = nodes.item(i)
                out[el.attributes.getNamedItem("name").nodeValue] = el.textContent ?: ""
            }
            return out
        }

        val itMap = parseStrings(File(resDir, "values/strings.xml"))
        val enMap = parseStrings(File(resDir, "values-en/strings.xml"))

        val round23Keys = listOf(
            "controls_global_exempt_categories_title",
            "controls_global_exempt_apps_title",
            "controls_global_exempt_scope",
            "controls_device_exempt_categories_title",
            "controls_device_exempt_apps_title",
            "controls_device_exempt_scope",
            "controls_device_modal_exempt_header",
            "controls_device_modal_exempt_inherited",
            "controls_device_modal_exempt_custom",
            "controls_device_modal_exempt_reset",
            "controls_device_modal_exempt_custom_badge",
            "controls_cat_exempt_header",
            "controls_cat_exempt_global_title",
            "controls_cat_exempt_global_desc",
            "controls_cat_exempt_device_title",
            "controls_cat_exempt_device_desc",
            "controls_cat_badge_exempt_both",
            "controls_cat_badge_exempt_global",
            "controls_cat_badge_exempt_device",
            "exempt_picker_none_selected",
            "exempt_picker_categories_empty",
            "exempt_picker_apps_empty",
            "exempt_picker_always_free_note",
            "exempt_picker_always_free_badge",
            "exempt_picker_saved_snack",
            "exempt_time_excluded_note",
            "exempt_time_excluded_short"
        )
        for (key in round23Keys) {
            assertTrue(itMap[key]?.isNotBlank() == true)
            assertTrue(enMap[key]?.isNotBlank() == true)
        }
    }

    @Test
    fun downtimeSingleAppExemptionSemanticsAndOtherLimitsHold() {
        var cfg = testConfigWithLimits(nowMs = 1000L, deviceId = "tablet")
        cfg = ConfigMutations.updateGlobalLimit(cfg, 60, 1100L, "tablet")
        cfg = ConfigMutations.updateDeviceDefaultLimit(cfg, 45, emptyMap(), 1200L, "tablet")
        cfg = ConfigMutations.setAppAssignment(cfg, "com.example.free", AppAssignmentMode.Exempt, 1300L, "tablet")
        cfg = ConfigMutations.setAppOverride(cfg, "com.roblox.client", 20, 1350L, "tablet")
        cfg = ConfigMutations.updateDowntime(
            cfg,
            DowntimeRule(
                enabled = true,
                startMinutes = 21 * 60,
                endMinutes = 7 * 60,
                daysOfWeek = setOf(1, 2, 3, 4, 5, 6, 7),
                exemptCategoryIds = setOf("film", "nonexistent_cat"),
                exemptPackages = setOf("  com.roblox.client  ", " ", "com.example.standalone")
            ),
            1400L,
            "tablet"
        )

        // updateDowntime cleans invalid category ids and trims/removes blank packages
        assertEquals(setOf("film"), cfg.downtime.exemptCategoryIds)
        assertEquals(setOf("com.roblox.client", "com.example.standalone"), cfg.downtime.exemptPackages)

        // No limits reached yet, during downtime (22:00)
        val lightSummary = LimitEngine.computeEffectiveTotals(cfg, day, wednesday, null, emptyList(), "tablet")
        assertTrue(LimitEngine.isPackageExemptFromDowntime(cfg, "com.roblox.client"))
        assertTrue(LimitEngine.isPackageExemptFromDowntime(cfg, "com.example.standalone"))
        assertTrue(LimitEngine.isPackageExemptFromDowntime(cfg, "com.netflix.mediaclient"))
        assertTrue(LimitEngine.isPackageExemptFromDowntime(cfg, "com.example.free"))
        assertFalse(LimitEngine.isPackageExemptFromDowntime(cfg, "com.epicgames.fortnite"))

        assertFalse(LimitEngine.evaluatePackage("com.roblox.client", cfg, lightSummary, wednesday, 22 * 60).blocked)
        assertFalse(LimitEngine.evaluatePackage("com.example.standalone", cfg, lightSummary, wednesday, 22 * 60).blocked)
        assertFalse(LimitEngine.evaluatePackage("com.netflix.mediaclient", cfg, lightSummary, wednesday, 22 * 60).blocked)
        assertFalse(LimitEngine.evaluatePackage("com.example.free", cfg, lightSummary, wednesday, 22 * 60).blocked)
        val fortniteNight = LimitEngine.evaluatePackage("com.epicgames.fortnite", cfg, lightSummary, wednesday, 22 * 60)
        assertTrue(fortniteNight.blocked)
        assertEquals(BlockReason.DOWNTIME, fortniteNight.reason)

        // Exempt-at-night app STILL counts toward and gets blocked by APP_LIMIT (20m)
        val appLimitDeltas = listOf(UsageDelta("r1", day, "com.roblox.client", 20 * 60, 1500L, synced = false))
        val appLimitSummary = LimitEngine.computeEffectiveTotals(cfg, day, wednesday, null, appLimitDeltas, "tablet")
        assertEquals(20 * 60, appLimitSummary.globalCountedSeconds)
        assertEquals(20 * 60, appLimitSummary.currentDeviceCountedSeconds)
        val robloxAppBlocked = LimitEngine.evaluatePackage("com.roblox.client", cfg, appLimitSummary, wednesday, 22 * 60)
        assertTrue(robloxAppBlocked.blocked)
        assertEquals(BlockReason.APP_LIMIT, robloxAppBlocked.reason)

        // Exempt-at-night app STILL gets blocked by DEVICE_LIMIT (45m) during downtime
        val noAppLimitCfg = ConfigMutations.setAppOverride(cfg, "com.roblox.client", null, 1600L, "tablet")
        val devDeltas = listOf(UsageDelta("r2", day, "com.roblox.client", 45 * 60, 1700L, synced = false))
        val devSummary = LimitEngine.computeEffectiveTotals(noAppLimitCfg, day, wednesday, null, devDeltas, "tablet")
        assertTrue(devSummary.currentDeviceBlocked)
        val robloxDevBlocked = LimitEngine.evaluatePackage("com.roblox.client", noAppLimitCfg, devSummary, wednesday, 22 * 60)
        assertTrue(robloxDevBlocked.blocked)
        assertEquals(BlockReason.DEVICE_LIMIT, robloxDevBlocked.reason)

        // Exempt-at-night app STILL gets blocked by GLOBAL_LIMIT (60m) during downtime
        val noDevCfg = ConfigMutations.updateDeviceDefaultLimit(noAppLimitCfg, null, emptyMap(), 1800L, "tablet")
        val bigGiochi = noDevCfg.categories.first { it.id == "giochi" }.copy(dailyLimitMinutes = 120)
        val raisedGiochiCfg = ConfigMutations.upsertCategory(noDevCfg, bigGiochi, 1850L, "tablet")
        val globalDeltas = listOf(UsageDelta("r3", day, "com.roblox.client", 60 * 60, 1900L, synced = false))
        val globalSummary = LimitEngine.computeEffectiveTotals(raisedGiochiCfg, day, wednesday, null, globalDeltas, "tablet")
        assertTrue(globalSummary.globalBlocked)
        val robloxGlobalBlocked = LimitEngine.evaluatePackage("com.roblox.client", raisedGiochiCfg, globalSummary, wednesday, 22 * 60)
        assertTrue(robloxGlobalBlocked.blocked)
        assertEquals(BlockReason.GLOBAL_LIMIT, robloxGlobalBlocked.reason)

        // Exempt-at-night app STILL gets blocked by CATEGORY_LIMIT (60m) during downtime
        val catOnlyCfg = ConfigMutations.updateGlobalLimit(noDevCfg, null, 2000L, "tablet")
        val catSummary = LimitEngine.computeEffectiveTotals(catOnlyCfg, day, wednesday, null, globalDeltas, "tablet")
        val robloxCatBlocked = LimitEngine.evaluatePackage("com.roblox.client", catOnlyCfg, catSummary, wednesday, 22 * 60)
        assertTrue(robloxCatBlocked.blocked)
        assertEquals(BlockReason.CATEGORY_LIMIT, robloxCatBlocked.reason)

        // setAppDowntimeExempt toggles cleanly and is idempotent when unchanged
        val sameCfg = ConfigMutations.setAppDowntimeExempt(cfg, "com.roblox.client", true, 2100L, "tablet")
        assertEquals(cfg.updatedAtMs, sameCfg.updatedAtMs)
        val toggledOff = ConfigMutations.setAppDowntimeExempt(cfg, "com.roblox.client", false, 2200L, "tablet")
        assertFalse(toggledOff.downtime.exemptPackages.contains("com.roblox.client"))

        // migrateConfig preserves downtime.exemptPackages
        val migrated = LimitSliderPolicy.migrateConfig(cfg.copy(globalDailyLimitMinutes = 1440))
        assertEquals(setOf("com.roblox.client", "com.example.standalone"), migrated.downtime.exemptPackages)

        // removeAppAssignment cleans up downtime.exemptPackages
        val removed = ConfigMutations.removeAppAssignment(cfg, "com.example.standalone", nowMs = 2300L, deviceId = "tablet")
        assertFalse(removed.downtime.exemptPackages.contains("com.example.standalone"))
    }

    @Test
    fun controlsDetailNavigationStackPushPopTabSwitchAndPredictiveBack() {
        assertEquals(
            listOf(
                ControlsSection.GLOBAL_LIMIT,
                ControlsSection.DEVICE_LIMIT,
                ControlsSection.CATEGORIES,
                ControlsSection.DOWNTIME,
                ControlsSection.EXTRA_TIME,
                ControlsSection.PROFILE_PIN,
                ControlsSection.GROUPS_SERVER
            ),
            ControlsSection.entries
        )

        val onControls = MainNavState<ControlsSection>().selectTab(1)
        assertEquals(1, onControls.tabIndex)
        assertNull(onControls.currentDetail)
        assertTrue(onControls.canGoBack)

        val inGlobal = onControls.pushDetail(ControlsSection.GLOBAL_LIMIT)
        assertEquals(ControlsSection.GLOBAL_LIMIT, inGlobal.currentDetail)
        assertEquals(TransitionDirection.PUSH, inGlobal.direction)
        assertTrue(inGlobal.zIndex > onControls.zIndex)
        assertTrue(inGlobal.canGoBack)

        // Duplicate push of same section is a no-op
        assertEquals(inGlobal, inGlobal.pushDetail(ControlsSection.GLOBAL_LIMIT))

        // popBack returns to Controls index first, then Today
        val backToControls = inGlobal.popBack()
        assertEquals(1, backToControls.tabIndex)
        assertNull(backToControls.currentDetail)
        assertEquals(TransitionDirection.POP, backToControls.direction)
        assertTrue(backToControls.canGoBack)

        val backToToday = backToControls.popBack()
        assertEquals(0, backToToday.tabIndex)
        assertNull(backToToday.currentDetail)
        assertFalse(backToToday.canGoBack)

        // Re-selecting Controls tab while inside a detail pops back to Controls index
        val inDowntime = onControls.pushDetail(ControlsSection.DOWNTIME)
        val reselectPop = inDowntime.selectTab(1)
        assertEquals(1, reselectPop.tabIndex)
        assertNull(reselectPop.currentDetail)
        assertEquals(TransitionDirection.POP, reselectPop.direction)

        // Switching to another tab clears detail stack with coherent direction
        val toApps = inDowntime.selectTab(2)
        assertEquals(2, toApps.tabIndex)
        assertNull(toApps.currentDetail)
        assertEquals(TransitionDirection.PUSH, toApps.direction)

        val toToday = inDowntime.selectTab(0)
        assertEquals(0, toToday.tabIndex)
        assertNull(toToday.currentDetail)
        assertEquals(TransitionDirection.POP, toToday.direction)
    }

    @Test
    fun round24And25StringsAndExtraButtonFixConsistentItEn() {
        val candidates = listOf(
            File("app/src/main/res"),
            File("android/app/src/main/res")
        )
        val resDir = candidates.firstOrNull { it.isDirectory }
            ?: throw AssertionError("Cartella res non trovata")

        fun parseStrings(file: File): Map<String, String> {
            val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
            doc.documentElement.normalize()
            val out = linkedMapOf<String, String>()
            val nodes = doc.getElementsByTagName("string")
            for (i in 0 until nodes.length) {
                val el = nodes.item(i)
                out[el.attributes.getNamedItem("name").nodeValue] = el.textContent ?: ""
            }
            return out
        }

        val itMap = parseStrings(File(resDir, "values/strings.xml"))
        val enMap = parseStrings(File(resDir, "values-en/strings.xml"))

        // Fix pulsante Extra: solo "Extra" senza "+" duplicato
        assertEquals("Extra", itMap["today_extra_short"])
        assertEquals("Extra", enMap["today_extra_short"])

        val requiredKeys = listOf(
            "controls_downtime_exempt_categories_title",
            "controls_downtime_exempt_apps_title",
            "controls_downtime_exempt_scope",
            "apps_badge_exempt_night",
            "apps_sheet_night_exempt_header",
            "apps_sheet_night_exempt_title",
            "apps_sheet_night_exempt_badge",
            "apps_sheet_night_exempt_badge_cat",
            "apps_sheet_night_exempt_always_free",
            "apps_sheet_night_exempt_via_category",
            "apps_sheet_night_exempt_active_desc",
            "apps_sheet_night_exempt_inactive_desc",
            "controls_card_global_title",
            "controls_card_device_title",
            "controls_card_categories_title",
            "controls_card_downtime_title",
            "controls_card_extra_title",
            "controls_card_profile_title",
            "controls_card_groups_title",
            "scope_groups_and_server",
            "breadcrumb_controls_section",
            "controls_open_section_cd",
            "controls_detail_sub_global",
            "controls_detail_sub_device",
            "controls_detail_sub_categories",
            "controls_detail_sub_downtime",
            "controls_detail_sub_extra",
            "controls_detail_sub_profile",
            "controls_detail_sub_groups",
            "controls_summary_value_used",
            "controls_summary_device_general_this",
            "controls_summary_device_general_count",
            "controls_summary_categories",
            "controls_summary_categories_limited",
            "controls_summary_downtime_on",
            "controls_summary_downtime_off",
            "controls_summary_downtime_active_now",
            "controls_summary_downtime_exempt_count",
            "controls_summary_extra_granted",
            "controls_summary_extra_none",
            "controls_summary_profile_pin_on",
            "controls_summary_profile_pin_off",
            "controls_summary_groups_connected",
            "controls_summary_groups_local",
            "controls_summary_groups_unpaired",
            "controls_extra_categories_header",
            "controls_extra_devices_header",
            "controls_extra_reset_header",
            "controls_groups_open_devices_btn",
            "controls_groups_sync_status_card"
        )
        for (key in requiredKeys) {
            assertTrue(itMap[key]?.isNotBlank() == true)
            assertTrue(enMap[key]?.isNotBlank() == true)
        }
        assertTrue(itMap["breadcrumb_controls_section"]!!.contains(">"))
        assertTrue(enMap["breadcrumb_controls_section"]!!.contains(">"))
    }

    @Test
    fun permanentHistoryPreservesOldRecordsAndMigratesLegacyDeltas() {
        val cfg = SeedDefaults.defaultConfig(deviceId = "tab")
        val existing = listOf(
            it.mereu.tempofamiglia.domain.DailyUsageRecord("2024-01-15", "tab", "com.roblox.client", "giochi", 1200),
            it.mereu.tempofamiglia.domain.DailyUsageRecord("2026-12-24", "tab", "com.epicgames.fortnite", "giochi", 600)
        )
        val pruned = StatsEngine.pruneRecords(existing, "2026-12-24")
        assertEquals(2, pruned.size)
        assertEquals("2024-01-15", pruned.first().dayKey)

        // Legacy deltas: covered pair skipped (no double count), uncovered pair migrated
        val legacyDeltas = listOf(
            UsageDelta("dup", "2026-12-24", "com.epicgames.fortnite", 600, 1000L, categoryId = "giochi"),
            UsageDelta("new", "2026-11-01", "com.google.android.youtube", 900, 1000L, categoryId = null)
        )
        val migrated = StatsEngine.migrateLegacyDataToRecords(existing, legacyDeltas, cfg, "tab")
        assertEquals(3, migrated.size)
        val yt = migrated.first { it.packageName == "com.google.android.youtube" }
        assertEquals("intrattenimento", yt.categoryId)
        assertEquals(900, yt.seconds)
        val fn = migrated.first { it.packageName == "com.epicgames.fortnite" }
        assertEquals(600, fn.seconds)
    }

    @Test
    fun statsPeriodsArbitraryRangesAndExactCrossDimensionSlicing() {
        val cfg = SeedDefaults.defaultConfig(deviceId = "tab")
        val records = listOf(
            it.mereu.tempofamiglia.domain.DailyUsageRecord("2026-12-10", "tab", "com.roblox.client", "giochi", 1000),
            it.mereu.tempofamiglia.domain.DailyUsageRecord("2026-12-15", "phone", "com.google.android.youtube", "intrattenimento", 500),
            it.mereu.tempofamiglia.domain.DailyUsageRecord("2026-12-20", "tab", "com.roblox.client", "giochi", 1800),
            it.mereu.tempofamiglia.domain.DailyUsageRecord("2026-12-24", "phone", "com.instagram.android", "social", 1200)
        )
        val allReport = StatsEngine.buildLocalStatsReport(
            records = records,
            unsyncedDeltas = emptyList(),
            config = cfg,
            deviceId = "tab",
            deviceName = "Tablet",
            todayKey = "2026-12-24",
            period = StatsPeriod.ALL
        )
        assertTrue(allReport.allTime)
        assertEquals("2026-12-10", allReport.earliestDayKey)
        assertEquals(4500, allReport.totalSeconds)
        assertNull(allReport.previousPeriod)

        // Slice to 7 days (2026-12-18..2026-12-24): only 2026-12-20 (1800) and 2026-12-24 (1200)
        val s7 = StatsEngine.sliceReport(allReport, StatsPeriod.DAYS_7)
        assertEquals(7, s7.days)
        assertEquals(3000, s7.totalSeconds)
        assertEquals(1800, s7.byCategory["giochi"]!!.byDevice["tab"])
        assertNull(s7.byCategory["intrattenimento"])
        // Previous 7 days (2026-12-11..2026-12-17): 2026-12-15 (500)
        assertEquals(500, s7.previousPeriod!!.totalSeconds)

        // Arbitrary range
        val custom = StatsEngine.sliceReportByDateRange(allReport, "2026-12-10", "2026-12-16")
        assertEquals(7, custom.days)
        assertEquals(1500, custom.totalSeconds)

        // Filter by category and device
        val filtered = StatsEngine.filterReport(allReport, categoryId = "giochi", deviceId = "tab")
        assertEquals(2800, filtered.totalSeconds)
        assertEquals(1, filtered.byDevice.size)
        assertEquals(1, filtered.byCategory.size)
    }

    @Test
    fun statsPeriodComparisonAndChartBucketingDayWeekMonth() {
        val cmpUp = StatsEngine.computeComparison(1500, 1000)
        assertEquals(500, cmpUp.deltaSeconds)
        assertEquals(50, cmpUp.deltaPercent)

        val cmpDown = StatsEngine.computeComparison(600, 1200)
        assertEquals(-600, cmpDown.deltaSeconds)
        assertEquals(-50, cmpDown.deltaPercent)

        val cmpZeroPrev = StatsEngine.computeComparison(300, 0)
        assertNull(cmpZeroPrev.deltaPercent)

        // Nice Y axis presets
        assertEquals(1200, StatsEngine.niceYAxisMaxSeconds(900))
        assertEquals(3600, StatsEngine.niceYAxisMaxSeconds(2500))
        assertEquals(10800, StatsEngine.niceYAxisMaxSeconds(8000))

        // DAY granularity (7 days)
        val keys7 = StatsEngine.lastDayKeys("2026-12-24", 7)
        val days7 = keys7.map { k -> DayStatsEntry(k, 600) }
        val pts7 = StatsEngine.buildChartPoints(days7, previousDailyTotals = List(7) { 300 })
        assertEquals(7, pts7.size)
        assertEquals(ChartGranularity.DAY, pts7.first().granularity)
        assertEquals(300, pts7.first().previousTotalSeconds)

        // WEEK granularity (90 days -> 13 buckets)
        val keys90 = StatsEngine.lastDayKeys("2026-12-24", 90)
        val days90 = keys90.map { k -> DayStatsEntry(k, 100) }
        val pts90 = StatsEngine.buildChartPoints(days90)
        assertEquals(ChartGranularity.WEEK, pts90.first().granularity)
        assertEquals(13, pts90.size)
        assertEquals("2026-12-24", pts90.last().endDayKey)
        assertEquals(9000, pts90.sumOf { it.totalSeconds })

        // MONTH granularity (365 days)
        val keys365 = StatsEngine.lastDayKeys("2026-12-24", 365)
        val days365 = keys365.map { k -> DayStatsEntry(k, 60) }
        val pts365 = StatsEngine.buildChartPoints(days365)
        assertEquals(ChartGranularity.MONTH, pts365.first().granularity)
        assertTrue(pts365.size in 12..13)
        assertEquals(365 * 60, pts365.sumOf { it.totalSeconds })

        assertEquals("0 KB", StatsEngine.formatStorageSize(0))
        assertEquals("< 1 KB", StatsEngine.formatStorageSize(500))
        assertEquals("2 KB", StatsEngine.formatStorageSize(2048))
    }

    @Test
    fun statsCsvAndJsonExportEscapingAndAccuracy() {
        val cfg = SeedDefaults.defaultConfig(deviceId = "d1")
        val records = listOf(
            it.mereu.tempofamiglia.domain.DailyUsageRecord("2026-12-20", "d1", "com.roblox.client", "giochi", 900)
        )
        val report = StatsEngine.buildLocalStatsReport(records, emptyList(), cfg, "d1", "Tab, \"Kids\"", "2026-12-24", StatsPeriod.ALL)
        val csv = StatsEngine.exportToCsv(
            report,
            categoryNameResolver = { "Giochi" },
            deviceNameResolver = { "Tab, \"Kids\"" },
            appNameResolver = { "Roblox" }
        )
        assertTrue(csv.startsWith("date,device_id,device_name,category_id,category_name,package_name,app_name,seconds,minutes\n"))
        assertTrue(csv.contains("\"Tab, \"\"Kids\"\"\""))
        assertTrue(csv.contains("15.00"))

        val json = StatsEngine.exportToJson(
            report,
            exportedAtMs = 123456L,
            categoryNameResolver = { "Giochi" },
            deviceNameResolver = { "Tab, \"Kids\"" },
            appNameResolver = { "Roblox" }
        )
        assertTrue(json.contains("\"exportedAtMs\": 123456"))
        assertTrue(json.contains("\"Tab, \\\"Kids\\\"\""))
        assertTrue(json.contains("\"seconds\": 900"))
    }

    @Test
    fun round26InteractiveChartsAndPermanentHistoryStringsItEn() {
        val resDir = listOf(File("android/app/src/main/res"), File("app/src/main/res")).firstOrNull { it.isDirectory }
            ?: throw AssertionError("Cartella res non trovata")
        fun parseStrings(file: File): Map<String, String> {
            val content = file.readText(Charsets.UTF_8)
            val re = Regex("""<string\s+name="([^"]+)"[^>]*>(.*?)</string>""", setOf(RegexOption.DOT_MATCHES_ALL))
            return re.findAll(content).associate { it.groupValues[1] to it.groupValues[2] }
        }
        val itMap = parseStrings(File(resDir, "values/strings.xml"))
        val enMap = parseStrings(File(resDir, "values-en/strings.xml"))
        val requiredKeys = listOf(
            "common_days_range_90",
            "common_period_all",
            "chart_no_data",
            "chart_daily_average",
            "chart_compare_toggle",
            "chart_vs_previous_total",
            "chart_scrub_hint",
            "chart_prev_point_cd",
            "chart_next_point_cd",
            "chart_bucket_meta",
            "chart_point_compare",
            "chart_open_day_detail",
            "chart_open_period_days",
            "chart_legend_average",
            "chart_legend_previous",
            "stats_period_total_label",
            "stats_trend_period",
            "stats_by_device_label",
            "stats_daily_history_label",
            "stats_categories_on_device_label",
            "stats_top_apps_label",
            "stats_app_summary_label",
            "breadcrumb_stats_history",
            "history_open_full_title",
            "history_open_full_desc",
            "history_open_full_cd",
            "history_title",
            "history_permanent_note",
            "history_storage_badge",
            "history_filter_header",
            "history_preset_1y",
            "history_preset_custom",
            "history_from_date",
            "history_to_date",
            "history_filter_all_categories",
            "history_filter_all_devices",
            "history_export_header",
            "history_export_desc",
            "history_export_csv",
            "history_export_json",
            "history_export_success_server",
            "history_export_success_local",
            "history_export_error",
            "history_days_header",
            "history_days_empty",
            "history_day_meta",
            "history_show_more",
            "history_delete_header",
            "history_delete_desc_pin",
            "history_delete_desc_no_pin",
            "history_delete_range_btn",
            "history_delete_all_btn",
            "history_delete_all_confirm_title",
            "history_delete_range_confirm_title",
            "history_delete_all_confirm_msg",
            "history_delete_range_confirm_msg",
            "history_delete_done",
            "history_delete_err_offline"
        )
        val placeholderRe = Regex("""%\d+\$[sd]""")
        for (key in requiredKeys) {
            val itVal = itMap[key]
            val enVal = enMap[key]
            assertTrue(!itVal.isNullOrBlank())
            assertTrue(!enVal.isNullOrBlank())
            val itPh = placeholderRe.findAll(itVal!!).map { it.value }.toSet()
            val enPh = placeholderRe.findAll(enVal!!).map { it.value }.toSet()
            assertEquals(itPh, enPh)
        }
    }

    @Test
    fun uncategorizedAndNewAppsCountInTotalAndDeviceButNotCategories() {
        val dynamicLaunchers = setOf("com.custom.oem.home")
        assertTrue(LimitEngine.isUsageTrackedPackage("com.example.newapp", launcherPackages = dynamicLaunchers))
        assertTrue(LimitEngine.isUsageTrackedPackage("com.example.uncat", launcherPackages = dynamicLaunchers))
        assertTrue(LimitEngine.isUsageTrackedPackage("com.example.freeapp", launcherPackages = dynamicLaunchers))
        assertTrue(LimitEngine.isUsageTrackedPackage("com.epicgames.fortnite", launcherPackages = dynamicLaunchers))

        assertFalse(LimitEngine.isUsageTrackedPackage("com.custom.oem.home", launcherPackages = dynamicLaunchers))
        assertFalse(LimitEngine.isUsageTrackedPackage("com.sec.android.app.launcher", launcherPackages = dynamicLaunchers))
        assertFalse(LimitEngine.isUsageTrackedPackage("com.android.systemui", launcherPackages = dynamicLaunchers))
        assertFalse(LimitEngine.isUsageTrackedPackage("android", launcherPackages = dynamicLaunchers))
        assertFalse(LimitEngine.isUsageTrackedPackage("com.google.android.inputmethod.latin", launcherPackages = dynamicLaunchers))
        assertFalse(LimitEngine.isUsageTrackedPackage("it.mereu.tempofamiglia", launcherPackages = dynamicLaunchers))

        var cfg = testConfigWithLimits(nowMs = 1000L, deviceId = "tablet")
        cfg = ConfigMutations.updateGlobalLimit(cfg, 60, 1100L, "tablet")
        cfg = ConfigMutations.updateDeviceDefaultLimit(cfg, 60, emptyMap(), 1200L, "tablet")
        val deltas = listOf(
            UsageDelta("u1", day, "com.example.uncat", 25 * 60, 1300L, synced = false, categoryId = null),
            UsageDelta("u2", day, "com.example.newapp", 15 * 60, 1400L, synced = false, categoryId = null)
        )
        val summary = LimitEngine.computeEffectiveTotals(
            config = cfg,
            dayKey = day,
            dayOfWeek = wednesday,
            remoteTotals = null,
            unsyncedLocalDeltas = deltas,
            localDeviceId = "tablet",
            launcherPackages = dynamicLaunchers
        )
        assertEquals(40 * 60, summary.totalSeconds)
        assertEquals(40 * 60, summary.globalCountedSeconds)
        assertEquals(40 * 60, summary.currentDeviceUsedSeconds)
        assertEquals(40 * 60, summary.currentDeviceCountedSeconds)
        assertEquals(40 * 60, summary.uncategorizedSeconds)
        assertEquals(25 * 60, summary.byPackage["com.example.uncat"]!!.usedSeconds)
        assertEquals(15 * 60, summary.byPackage["com.example.newapp"]!!.usedSeconds)
        assertEquals(0, summary.byCategory["giochi"]!!.usedSeconds)
        assertEquals(0, summary.byCategory["film"]!!.usedSeconds)
        assertFalse(summary.byCategory.containsKey(StatsEngine.UNCATEGORIZED_CATEGORY_ID))
    }

    @Test
    fun globalAndDeviceLimitsBlockUncategorizedAppsWhileHomeSelfAndExemptStayFree() {
        val dynamicLaunchers = setOf("com.custom.oem.home")
        var cfg = testConfigWithLimits(nowMs = 1000L, deviceId = "tablet")
        cfg = ConfigMutations.updateGlobalLimit(cfg, 60, 1100L, "tablet")
        cfg = ConfigMutations.updateDeviceDefaultLimit(cfg, 45, emptyMap(), 1200L, "tablet")
        cfg = ConfigMutations.setAppAssignment(cfg, "com.example.alwaysfree", AppAssignmentMode.Exempt, 1300L, "tablet")
        cfg = ConfigMutations.updateGlobalExemptions(cfg, emptySet(), setOf("com.example.gexempt"), 1400L, "tablet")
        cfg = ConfigMutations.updateDeviceDefaultExemptions(cfg, emptySet(), setOf("com.example.dexempt"), 1500L, "tablet")

        // Device limit (45m) reached purely from uncategorized apps; always-free (30m) adds to displayed total/device/uncategorized only
        val deltasDev = listOf(
            UsageDelta("d1", day, "com.example.uncat1", 45 * 60, 1600L, synced = false),
            UsageDelta("d2", day, "com.example.alwaysfree", 30 * 60, 1700L, synced = false)
        )
        val summaryDev = LimitEngine.computeEffectiveTotals(
            config = cfg,
            dayKey = day,
            dayOfWeek = wednesday,
            remoteTotals = null,
            unsyncedLocalDeltas = deltasDev,
            localDeviceId = "tablet",
            launcherPackages = dynamicLaunchers
        )
        assertEquals(75 * 60, summaryDev.totalSeconds)
        assertEquals(45 * 60, summaryDev.globalCountedSeconds)
        assertEquals(75 * 60, summaryDev.currentDeviceUsedSeconds)
        assertEquals(45 * 60, summaryDev.currentDeviceCountedSeconds)
        assertEquals(75 * 60, summaryDev.uncategorizedSeconds)
        assertFalse(summaryDev.globalBlocked)
        assertTrue(summaryDev.currentDeviceBlocked)
        assertTrue(summaryDev.byPackage["com.example.uncat1"]!!.blocked)
        assertFalse(summaryDev.byPackage["com.example.alwaysfree"]!!.blocked)

        val blockedDev = LimitEngine.evaluatePackage(
            "com.example.uncat2",
            cfg,
            summaryDev,
            wednesday,
            15 * 60,
            launcherPackages = dynamicLaunchers
        )
        assertTrue(blockedDev.blocked)
        assertEquals(BlockReason.DEVICE_LIMIT, blockedDev.reason)

        // Home/launcher, Tempo Famiglia, always-free and device-exempt apps remain allowed
        assertFalse(LimitEngine.evaluatePackage("com.custom.oem.home", cfg, summaryDev, wednesday, 15 * 60, launcherPackages = dynamicLaunchers).blocked)
        assertFalse(LimitEngine.evaluatePackage("com.sec.android.app.launcher", cfg, summaryDev, wednesday, 15 * 60, launcherPackages = dynamicLaunchers).blocked)
        assertFalse(LimitEngine.evaluatePackage("it.mereu.tempofamiglia", cfg, summaryDev, wednesday, 15 * 60, launcherPackages = dynamicLaunchers).blocked)
        assertFalse(LimitEngine.evaluatePackage("com.example.alwaysfree", cfg, summaryDev, wednesday, 15 * 60, launcherPackages = dynamicLaunchers).blocked)
        assertFalse(LimitEngine.evaluatePackage("com.example.dexempt", cfg, summaryDev, wednesday, 15 * 60, launcherPackages = dynamicLaunchers).blocked)

        // Global limit (60m) reached on higher device limit
        val cfgGlobalOnly = ConfigMutations.updateDeviceDefaultLimit(cfg, 180, emptyMap(), 1800L, "tablet")
        val deltasGlobal = listOf(
            UsageDelta("g1", day, "com.example.uncat1", 60 * 60, 1900L, synced = false)
        )
        val summaryGlobal = LimitEngine.computeEffectiveTotals(
            config = cfgGlobalOnly,
            dayKey = day,
            dayOfWeek = wednesday,
            remoteTotals = null,
            unsyncedLocalDeltas = deltasGlobal,
            localDeviceId = "tablet",
            launcherPackages = dynamicLaunchers
        )
        assertTrue(summaryGlobal.globalBlocked)
        assertTrue(summaryGlobal.byPackage["com.example.uncat1"]!!.blocked)
        val blockedGlobal = LimitEngine.evaluatePackage(
            "com.example.brandnew",
            cfgGlobalOnly,
            summaryGlobal,
            wednesday,
            15 * 60,
            launcherPackages = dynamicLaunchers
        )
        assertTrue(blockedGlobal.blocked)
        assertEquals(BlockReason.GLOBAL_LIMIT, blockedGlobal.reason)
        assertFalse(LimitEngine.evaluatePackage("com.example.gexempt", cfgGlobalOnly, summaryGlobal, wednesday, 15 * 60, launcherPackages = dynamicLaunchers).blocked)
        assertFalse(LimitEngine.evaluatePackage("com.custom.oem.home", cfgGlobalOnly, summaryGlobal, wednesday, 15 * 60, launcherPackages = dynamicLaunchers).blocked)
        assertFalse(LimitEngine.evaluatePackage("it.mereu.tempofamiglia", cfgGlobalOnly, summaryGlobal, wednesday, 15 * 60, launcherPackages = dynamicLaunchers).blocked)
    }

    @Test
    fun statsEngineIncludesUncategorizedEntryAndExportsWithoutDuplicates() {
        val cfg = SeedDefaults.defaultConfig(deviceId = "tab")
        val records = listOf(
            it.mereu.tempofamiglia.domain.DailyUsageRecord("2026-12-16", "tab", "com.example.olduncat", null, 300),
            it.mereu.tempofamiglia.domain.DailyUsageRecord("2026-12-24", "tab", "com.example.mixed", null, 600),
            it.mereu.tempofamiglia.domain.DailyUsageRecord("2026-12-24", "tab", "com.example.mixed", "utility", 400),
            it.mereu.tempofamiglia.domain.DailyUsageRecord("2026-12-24", "tab", "com.roblox.client", "giochi", 500)
        )
        val reportAll = StatsEngine.buildLocalStatsReport(
            records = records,
            unsyncedDeltas = emptyList(),
            config = cfg,
            deviceId = "tab",
            deviceName = "Tablet",
            todayKey = "2026-12-24",
            period = StatsPeriod.ALL
        )
        assertEquals(1800, reportAll.totalSeconds)
        assertEquals(900, reportAll.byCategory[StatsEngine.UNCATEGORIZED_CATEGORY_ID]!!.totalSeconds)
        assertEquals("Senza categoria", reportAll.byCategory[StatsEngine.UNCATEGORIZED_CATEGORY_ID]!!.name)
        assertEquals(400, reportAll.byCategory["utility"]!!.totalSeconds)
        assertEquals(500, reportAll.byCategory["giochi"]!!.totalSeconds)
        assertEquals(1000, reportAll.byPackage["com.example.mixed"]!!.totalSeconds)

        // Slice to 7 days: previousPeriod (2026-12-11..2026-12-17) includes uncategorized 300s
        val s7 = StatsEngine.sliceReport(reportAll, StatsPeriod.DAYS_7)
        assertEquals(1500, s7.totalSeconds)
        assertEquals(600, s7.byCategory[StatsEngine.UNCATEGORIZED_CATEGORY_ID]!!.totalSeconds)
        assertEquals(600, s7.daysList.last().byCategory[StatsEngine.UNCATEGORIZED_CATEGORY_ID])
        assertEquals(600, s7.byDevice["tab"]!!.byCategory[StatsEngine.UNCATEGORIZED_CATEGORY_ID])
        assertEquals(300, s7.previousPeriod!!.byCategory[StatsEngine.UNCATEGORIZED_CATEGORY_ID])

        // Filter specifically by uncategorized
        val filtered = StatsEngine.filterReport(reportAll, categoryId = StatsEngine.UNCATEGORIZED_CATEGORY_ID)
        assertEquals(900, filtered.totalSeconds)
        assertEquals(1, filtered.byCategory.size)
        assertTrue(filtered.byCategory.containsKey(StatsEngine.UNCATEGORIZED_CATEGORY_ID))

        // Export CSV & JSON keep categoryId empty/null while categoryName is "Senza categoria"
        val csv = StatsEngine.exportToCsv(
            s7,
            categoryNameResolver = { id -> if (id == StatsEngine.UNCATEGORIZED_CATEGORY_ID) "Senza categoria" else id },
            deviceNameResolver = { "Tablet" },
            appNameResolver = { it }
        )
        assertTrue(csv.contains(",,Senza categoria,com.example.mixed,"))
        val json = StatsEngine.exportToJson(
            s7,
            exportedAtMs = 999L,
            categoryNameResolver = { id -> if (id == StatsEngine.UNCATEGORIZED_CATEGORY_ID) "Senza categoria" else id },
            deviceNameResolver = { "Tablet" },
            appNameResolver = { it }
        )
        assertTrue(json.contains("\"categoryId\": null"))
        assertTrue(json.contains("\"categoryName\": \"Senza categoria\""))
    }

    @Test
    fun round27UncategorizedStringsItEnConsistent() {
        val resDir = listOf(File("android/app/src/main/res"), File("app/src/main/res")).firstOrNull { it.isDirectory }
            ?: throw AssertionError("Cartella res non trovata")
        fun parseStrings(file: File): Map<String, String> {
            val content = file.readText(Charsets.UTF_8)
            val re = Regex("""<string\s+name="([^"]+)"[^>]*>(.*?)</string>""", setOf(RegexOption.DOT_MATCHES_ALL))
            return re.findAll(content).associate { it.groupValues[1] to it.groupValues[2] }
        }
        val itMap = parseStrings(File(resDir, "values/strings.xml"))
        val enMap = parseStrings(File(resDir, "values-en/strings.xml"))
        val requiredKeys = listOf(
            "stats_uncategorized",
            "today_uncategorized_desc",
            "detail_subtitle_stats_uncategorized",
            "stats_app_uncategorized_badge",
            "stats_app_always_free_badge",
            "controls_default_category_none_desc"
        )
        val placeholderRe = Regex("""%\d+\$[sd]""")
        for (key in requiredKeys) {
            val itVal = itMap[key]
            val enVal = enMap[key]
            assertTrue(!itVal.isNullOrBlank())
            assertTrue(!enVal.isNullOrBlank())
            val itPh = placeholderRe.findAll(itVal!!).map { it.value }.toSet()
            val enPh = placeholderRe.findAll(enVal!!).map { it.value }.toSet()
            assertEquals(itPh, enPh)
        }
    }

    @Test
    fun round28UnlimitedCountingPolicyResolvesAppCategoryAndDevice() {
        var cfg = testConfigWithLimits(nowMs = 1000L, deviceId = "tablet")
        val giochi = cfg.categories.first { it.id == "giochi" }.copy(dailyLimitMinutes = null)
        cfg = ConfigMutations.upsertCategory(cfg, giochi, 1100L, "tablet", exemptFromGlobal = false, exemptFromDevice = false)
        cfg = ConfigMutations.updateGlobalLimit(cfg, 60, 1200L, "tablet")
        cfg = ConfigMutations.updateDeviceDefaultLimit(cfg, 45, emptyMap(), 1300L, "tablet")

        // App in unlimited category with no app limit
        val appDefault = UnlimitedCountingPolicy.resolveApp(cfg, "com.roblox.client")
        assertTrue(appDefault.isUnlimited)
        assertFalse(appDefault.isAlwaysFree)
        assertEquals("giochi", appDefault.assignedCategory?.id)
        assertTrue(appDefault.countsInGlobal)
        assertTrue(appDefault.countsInDevice)
        assertTrue(appDefault.countsInCategory)

        // Exempt app from global/device/category individually
        cfg = ConfigMutations.setAppExemptions(
            cfg,
            "com.roblox.client",
            exemptFromGlobal = true,
            exemptFromDevice = false,
            exemptFromCategory = true,
            nowMs = 1400L,
            deviceId = "tablet"
        )
        val appCustom = UnlimitedCountingPolicy.resolveApp(cfg, "com.roblox.client")
        assertFalse(appCustom.countsInGlobal)
        assertFalse(appCustom.globalExemptViaCategory)
        assertTrue(appCustom.countsInDevice)
        assertFalse(appCustom.countsInCategory)

        // Idempotent call keeps updatedAtMs
        val unchanged = ConfigMutations.setAppExemptions(
            cfg,
            "com.roblox.client",
            exemptFromGlobal = true,
            exemptFromDevice = false,
            exemptFromCategory = true,
            nowMs = 1500L,
            deviceId = "tablet"
        )
        assertEquals(cfg.updatedAtMs, unchanged.updatedAtMs)

        // App with own limit is NOT unlimited
        cfg = ConfigMutations.setAppOverride(cfg, "com.roblox.client", 20, 1600L, "tablet")
        assertFalse(UnlimitedCountingPolicy.resolveApp(cfg, "com.roblox.client").isUnlimited)

        // Unassigned app has null assignedCategory
        val uncatApp = UnlimitedCountingPolicy.resolveApp(cfg, "com.example.uncat")
        assertTrue(uncatApp.isUnlimited)
        assertNull(uncatApp.assignedCategory)
        assertTrue(uncatApp.countsInGlobal)
        assertTrue(uncatApp.countsInDevice)
        assertFalse(uncatApp.countsInCategory)

        // Always-free app never counts anywhere
        cfg = ConfigMutations.setAppAssignment(cfg, "com.example.free", AppAssignmentMode.Exempt, 1700L, "tablet")
        val freeApp = UnlimitedCountingPolicy.resolveApp(cfg, "com.example.free")
        assertTrue(freeApp.isAlwaysFree)
        assertFalse(freeApp.countsInGlobal)
        assertFalse(freeApp.countsInDevice)
        assertFalse(freeApp.countsInCategory)

        // Category exemptions propagate to apps via *ExemptViaCategory
        val film = cfg.categories.first { it.id == "film" }.copy(dailyLimitMinutes = null)
        cfg = ConfigMutations.upsertCategory(cfg, film, 1800L, "tablet", exemptFromGlobal = true, exemptFromDevice = true)
        val catBoth = UnlimitedCountingPolicy.resolveCategory(cfg, cfg.categories.first { it.id == "film" })
        assertTrue(catBoth.isUnlimited)
        assertFalse(catBoth.countsInGlobal)
        assertFalse(catBoth.countsInDevice)

        val appInExemptCat = UnlimitedCountingPolicy.resolveApp(cfg, "com.netflix.mediaclient")
        assertTrue(appInExemptCat.globalExemptViaCategory)
        assertTrue(appInExemptCat.deviceExemptViaCategory)
        assertFalse(appInExemptCat.countsInGlobal)
        assertFalse(appInExemptCat.countsInDevice)
        assertTrue(appInExemptCat.countsInCategory)

        // All 4 category combinations
        val c1 = ConfigMutations.upsertCategory(cfg, giochi, 1850L, "tablet", exemptFromGlobal = false, exemptFromDevice = false)
        assertTrue(UnlimitedCountingPolicy.resolveCategory(c1, c1.categories.first { it.id == "giochi" }).countsInGlobal)
        assertTrue(UnlimitedCountingPolicy.resolveCategory(c1, c1.categories.first { it.id == "giochi" }).countsInDevice)
        val c2 = ConfigMutations.upsertCategory(cfg, giochi, 1860L, "tablet", exemptFromGlobal = true, exemptFromDevice = false)
        assertFalse(UnlimitedCountingPolicy.resolveCategory(c2, c2.categories.first { it.id == "giochi" }).countsInGlobal)
        assertTrue(UnlimitedCountingPolicy.resolveCategory(c2, c2.categories.first { it.id == "giochi" }).countsInDevice)
        val c3 = ConfigMutations.upsertCategory(cfg, giochi, 1870L, "tablet", exemptFromGlobal = false, exemptFromDevice = true)
        assertTrue(UnlimitedCountingPolicy.resolveCategory(c3, c3.categories.first { it.id == "giochi" }).countsInGlobal)
        assertFalse(UnlimitedCountingPolicy.resolveCategory(c3, c3.categories.first { it.id == "giochi" }).countsInDevice)

        // Device unlimited states (general vs custom vs limited)
        cfg = ConfigMutations.setDeviceOverride(cfg, "tablet", DeviceLimitMode.Unlimited, null, 1900L, "tablet", exemptFromGlobal = true)
        val devExempt = UnlimitedCountingPolicy.resolveDevice(cfg, "tablet", day, wednesday)
        assertTrue(devExempt.isUnlimited)
        assertFalse(devExempt.countsInGlobal)

        val devLimited = UnlimitedCountingPolicy.resolveDevice(cfg, "phone", day, wednesday)
        assertFalse(devLimited.isUnlimited)
        assertTrue(devLimited.countsInGlobal)

        cfg = ConfigMutations.updateDeviceDefaultLimit(cfg, null, emptyMap(), 2000L, "tablet")
        val devGeneralUnlim = UnlimitedCountingPolicy.resolveDevice(cfg, "phone", day, wednesday)
        assertTrue(devGeneralUnlim.isUnlimited)
        assertTrue(devGeneralUnlim.countsInGlobal)

        val devOverridePreview = UnlimitedCountingPolicy.resolveDevice(
            cfg, "phone", DeviceLimitMode.Unlimited, day, wednesday, exemptFromGlobalOverride = true
        )
        assertTrue(devOverridePreview.isUnlimited)
        assertFalse(devOverridePreview.countsInGlobal)
    }

    @Test
    fun round28GlobalExemptDeviceAndCategoryExemptPackageEnforcedProperly() {
        var cfg = testConfigWithLimits(nowMs = 1000L, deviceId = "tab-exempt")
        cfg = ConfigMutations.updateGlobalLimit(cfg, 30, 1100L, "tab-exempt")
        cfg = ConfigMutations.updateDeviceDefaultLimit(cfg, null, emptyMap(), 1200L, "tab-exempt")
        val giochi = cfg.categories.first { it.id == "giochi" }.copy(dailyLimitMinutes = 30)
        cfg = ConfigMutations.upsertCategory(cfg, giochi, 1300L, "tab-exempt", exemptFromGlobal = false, exemptFromDevice = false)
        cfg = ConfigMutations.setDeviceOverride(cfg, "tab-exempt", DeviceLimitMode.Unlimited, null, 1400L, "tab-exempt", exemptFromGlobal = true)
        cfg = ConfigMutations.setAppExemptions(cfg, "com.roblox.client", exemptFromCategory = true, nowMs = 1500L, deviceId = "tab-exempt")
        cfg = ConfigMutations.setAppOverride(cfg, "com.roblox.client", 40, 1550L, "tab-exempt")
        cfg = ConfigMutations.updateDowntime(
            cfg,
            DowntimeRule(enabled = true, startMinutes = 22 * 60, endMinutes = 6 * 60, daysOfWeek = setOf(1, 2, 3, 4, 5, 6, 7)),
            1600L,
            "tab-exempt"
        )

        // With RemoteTotals.byDevicePackageSeconds + unsynced local delta on exempt device
        val remote = RemoteTotals(
            dayKey = day,
            totalSeconds = 50 * 60,
            byPackageSeconds = mapOf(
                "com.roblox.client" to 35 * 60,
                "com.epicgames.fortnite" to 15 * 60
            ),
            byDeviceSeconds = mapOf(
                "tab-exempt" to 35 * 60,
                "phone-counted" to 15 * 60
            ),
            byDevicePackageSeconds = mapOf(
                "tab-exempt" to mapOf("com.roblox.client" to 35 * 60),
                "phone-counted" to mapOf("com.epicgames.fortnite" to 15 * 60)
            )
        )
        val localDeltas = listOf(
            UsageDelta("e1", day, "com.epicgames.fortnite", 15 * 60, 1700L, synced = false)
        )
        val sumExemptDev = LimitEngine.computeEffectiveTotals(cfg, day, wednesday, remote, localDeltas, "tab-exempt")
        // Total displayed includes everything: 50 + 15 = 65m
        assertEquals(65 * 60, sumExemptDev.totalSeconds)
        // Global counted excludes tab-exempt completely -> only phone-counted 15m
        assertEquals(15 * 60, sumExemptDev.globalCountedSeconds)
        assertFalse(sumExemptDev.globalBlocked)
        // Category giochi: used = 35 + 30 = 65m, counted excludes roblox (35m) -> counted = 30m -> category blocked!
        val gTotal = sumExemptDev.byCategory["giochi"]!!
        assertEquals(65 * 60, gTotal.usedSeconds)
        assertEquals(30 * 60, gTotal.countedSeconds)
        assertTrue(gTotal.blocked)
        // Roblox is exempt from category limit (and tab-exempt is exempt from global), app limit is 40m (used 35m) -> allowed!
        assertFalse(LimitEngine.evaluatePackage("com.roblox.client", cfg, sumExemptDev, wednesday, 14 * 60).blocked)
        assertFalse(sumExemptDev.byPackage["com.roblox.client"]!!.blocked)
        // Fortnite is NOT exempt from category -> blocked by CATEGORY_LIMIT!
        val fnDecision = LimitEngine.evaluatePackage("com.epicgames.fortnite", cfg, sumExemptDev, wednesday, 14 * 60)
        assertTrue(fnDecision.blocked)
        assertEquals(BlockReason.CATEGORY_LIMIT, fnDecision.reason)
        assertEquals(30 * 60, fnDecision.usedSeconds)
        // Downtime still blocks exempt device & category-exempt app
        val nightDecision = LimitEngine.evaluatePackage("com.roblox.client", cfg, sumExemptDev, wednesday, 23 * 60)
        assertTrue(nightDecision.blocked)
        assertEquals(BlockReason.DOWNTIME, nightDecision.reason)

        // App limit still blocks roblox at 40m even though exempt from category & device exempt from global
        val extraRoblox = listOf(UsageDelta("e2", day, "com.roblox.client", 5 * 60, 1750L, synced = false))
        val sumAppBlocked = LimitEngine.computeEffectiveTotals(cfg, day, wednesday, remote, localDeltas + extraRoblox, "tab-exempt")
        val robloxAppDec = LimitEngine.evaluatePackage("com.roblox.client", cfg, sumAppBlocked, wednesday, 14 * 60)
        assertTrue(robloxAppDec.blocked)
        assertEquals(BlockReason.APP_LIMIT, robloxAppDec.reason)

        // Non-exempt device still gets blocked when global limit is reached (30m)
        val sumCountedDev = LimitEngine.computeEffectiveTotals(cfg, day, wednesday, remote, localDeltas, "phone-counted")
        assertEquals(30 * 60, sumCountedDev.globalCountedSeconds)
        assertTrue(sumCountedDev.globalBlocked)
        val countedGlobalDec = LimitEngine.evaluatePackage("com.example.other", cfg, sumCountedDev, wednesday, 14 * 60)
        assertTrue(countedGlobalDec.blocked)
        assertEquals(BlockReason.GLOBAL_LIMIT, countedGlobalDec.reason)

        // Fallback path when RemoteTotals lacks byDevicePackageSeconds
        val remoteLegacy = RemoteTotals(
            dayKey = day,
            totalSeconds = 50 * 60,
            byPackageSeconds = mapOf("com.roblox.client" to 35 * 60, "com.epicgames.fortnite" to 15 * 60),
            byDeviceSeconds = mapOf("tab-exempt" to 35 * 60, "phone-counted" to 15 * 60)
        )
        val sumLegacy = LimitEngine.computeEffectiveTotals(cfg, day, wednesday, remoteLegacy, emptyList(), "phone-counted")
        assertEquals(15 * 60, sumLegacy.globalCountedSeconds)

        // removeAppAssignment cleans up categoryExemptPackages, migrateConfig preserves new fields
        val migrated = LimitSliderPolicy.migrateConfig(cfg.copy(globalDailyLimitMinutes = 1440))
        assertEquals(setOf("tab-exempt"), migrated.globalExemptDeviceIds)
        assertEquals(setOf("com.roblox.client"), migrated.categoryExemptPackages)
        val removed = ConfigMutations.removeAppAssignment(cfg, "com.roblox.client", nowMs = 2000L, deviceId = "tab-exempt")
        assertFalse(removed.categoryExemptPackages.contains("com.roblox.client"))
        // setDeviceGlobalExempt toggle & idempotence
        val toggledOff = ConfigMutations.setDeviceGlobalExempt(cfg, "tab-exempt", false, 2100L, "tab-exempt")
        assertFalse(toggledOff.globalExemptDeviceIds.contains("tab-exempt"))
        assertEquals(toggledOff.updatedAtMs, ConfigMutations.setDeviceGlobalExempt(toggledOff, "tab-exempt", false, 2200L, "tab-exempt").updatedAtMs)
    }

    @Test
    fun round28UnlimitedCountingStringsAndPluralsConsistentItEn() {
        val resDir = listOf(File("android/app/src/main/res"), File("app/src/main/res")).firstOrNull { it.isDirectory }
            ?: throw AssertionError("Cartella res non trovata")
        fun parseStrings(file: File): Map<String, String> {
            val content = file.readText(Charsets.UTF_8)
            val re = Regex("""<string\s+name="([^"]+)"[^>]*>(.*?)</string>""", setOf(RegexOption.DOT_MATCHES_ALL))
            return re.findAll(content).associate { it.groupValues[1] to it.groupValues[2] }
        }
        val itText = File(resDir, "values/strings.xml").readText(Charsets.UTF_8)
        val enText = File(resDir, "values-en/strings.xml").readText(Charsets.UTF_8)
        val itMap = parseStrings(File(resDir, "values/strings.xml"))
        val enMap = parseStrings(File(resDir, "values-en/strings.xml"))
        val requiredKeys = listOf(
            "unlimited_counting_header",
            "unlimited_counting_app_desc",
            "unlimited_counting_category_desc",
            "unlimited_counting_device_desc",
            "unlimited_count_in_total_title",
            "unlimited_count_in_total_on",
            "unlimited_count_in_total_off",
            "unlimited_count_in_device_title",
            "unlimited_count_in_device_on",
            "unlimited_count_in_device_off",
            "unlimited_count_in_category_title",
            "unlimited_count_in_category_on",
            "unlimited_count_in_category_off",
            "unlimited_count_exempt_via_category",
            "unlimited_count_always_free_note",
            "unlimited_status_counts_total",
            "unlimited_status_exempt_total",
            "unlimited_status_cat_counts_both",
            "unlimited_status_cat_exempt_total",
            "unlimited_status_cat_exempt_device",
            "unlimited_status_cat_exempt_both",
            "unlimited_status_app_counts_all",
            "unlimited_status_app_exempt_all",
            "unlimited_status_app_counts_total_exempt_cat",
            "unlimited_status_app_counts_total_exempt_dev_cat",
            "unlimited_status_app_exempt_total_counts_cat",
            "unlimited_status_app_exempt_total_and_cat",
            "apps_badge_exempt_category",
            "controls_global_exempt_devices_note"
        )
        val placeholderRe = Regex("""%\d+\$[sd]""")
        for (key in requiredKeys) {
            val itVal = itMap[key]
            val enVal = enMap[key]
            assertTrue(!itVal.isNullOrBlank())
            assertTrue(!enVal.isNullOrBlank())
            val itPh = placeholderRe.findAll(itVal!!).map { it.value }.toSet()
            val enPh = placeholderRe.findAll(enVal!!).map { it.value }.toSet()
            assertEquals(itPh, enPh)
        }
        assertTrue(itText.contains("<plurals name=\"exempt_devices_count\">"))
        assertTrue(enText.contains("<plurals name=\"exempt_devices_count\">"))
        assertEquals("Illimitato, conta nel totale", itMap["unlimited_status_counts_total"])
        assertEquals("Illimitato, esente dal totale", itMap["unlimited_status_exempt_total"])
        assertEquals("Unlimited, counts in total", enMap["unlimited_status_counts_total"])
        assertEquals("Unlimited, exempt from total", enMap["unlimited_status_exempt_total"])
    }

    @Test
    fun round30UsageProgressPolicyProportionalAllLevelsAndStates() {
        // Disabled
        val disabled = UsageProgressPolicy.compute(usedSeconds = 1800, limitSeconds = 3600, enabled = false)
        assertEquals(UsageProgressStatus.DISABLED, disabled.status)
        assertEquals(0f, disabled.fraction)
        assertEquals(0, disabled.percent)
        assertNull(disabled.remainingSeconds)

        // Unlimited: 0s -> 0%, >0s -> stub 15%
        val unlimZero = UsageProgressPolicy.compute(usedSeconds = 0, limitSeconds = null)
        assertEquals(UsageProgressStatus.UNLIMITED, unlimZero.status)
        assertEquals(0f, unlimZero.fraction)
        assertEquals(0, unlimZero.percent)
        assertNull(unlimZero.remainingSeconds)

        val unlimActive = UsageProgressPolicy.compute(usedSeconds = 120, limitSeconds = null)
        assertEquals(UsageProgressStatus.UNLIMITED, unlimActive.status)
        assertEquals(0.15f, unlimActive.fraction)
        assertEquals(15, unlimActive.percent)
        assertNull(unlimActive.remainingSeconds)

        // 0s / 1h -> 0%
        val zeroOfLimit = UsageProgressPolicy.compute(usedSeconds = 0, limitSeconds = 3600)
        assertEquals(UsageProgressStatus.NORMAL, zeroOfLimit.status)
        assertEquals(0f, zeroOfLimit.fraction)
        assertEquals(0, zeroOfLimit.percent)
        assertEquals(3600, zeroOfLimit.remainingSeconds)

        // 10s / 1h -> >0 fraction, clamped to min 1%
        val tiny = UsageProgressPolicy.compute(usedSeconds = 10, limitSeconds = 3600)
        assertEquals(UsageProgressStatus.NORMAL, tiny.status)
        assertTrue(tiny.fraction > 0f && tiny.fraction < 0.01f)
        assertEquals(1, tiny.percent)
        assertEquals(3590, tiny.remainingSeconds)

        // 25% and 50% proportional
        val q = UsageProgressPolicy.compute(usedSeconds = 900, limitSeconds = 3600)
        assertEquals(UsageProgressStatus.NORMAL, q.status)
        assertTrue(kotlin.math.abs(q.fraction - 0.25f) < 0.001f)
        assertEquals(25, q.percent)

        val half = UsageProgressPolicy.compute(usedSeconds = 1800, limitSeconds = 3600)
        assertEquals(UsageProgressStatus.NORMAL, half.status)
        assertTrue(kotlin.math.abs(half.fraction - 0.5f) < 0.001f)
        assertEquals(50, half.percent)

        // Warning threshold
        val warn = UsageProgressPolicy.compute(usedSeconds = 3000, limitSeconds = 3600, warningThresholdSeconds = 600)
        assertEquals(UsageProgressStatus.WARNING, warn.status)
        assertEquals(600, warn.remainingSeconds)
        assertEquals(83, warn.percent)

        // 59m59s / 60m -> never 100% while remaining > 0
        val almost = UsageProgressPolicy.compute(usedSeconds = 3599, limitSeconds = 3600, warningThresholdSeconds = 600)
        assertEquals(UsageProgressStatus.WARNING, almost.status)
        assertEquals(99, almost.percent)
        assertEquals(1, almost.remainingSeconds)
        assertTrue(almost.fraction > 0.99f && almost.fraction < 1f)

        // Blocked at exact limit & over-limit clamped
        val exact = UsageProgressPolicy.compute(usedSeconds = 3600, limitSeconds = 3600)
        assertEquals(UsageProgressStatus.BLOCKED, exact.status)
        assertEquals(1f, exact.fraction)
        assertEquals(100, exact.percent)
        assertEquals(0, exact.remainingSeconds)

        val over = UsageProgressPolicy.compute(usedSeconds = 5400, limitSeconds = 3600)
        assertEquals(UsageProgressStatus.BLOCKED, over.status)
        assertEquals(1f, over.fraction)
        assertEquals(100, over.percent)
        assertEquals(0, over.remainingSeconds)

        // Zero-blocked (limit = 0)
        val zeroBlocked = UsageProgressPolicy.compute(usedSeconds = 0, limitSeconds = 0)
        assertEquals(UsageProgressStatus.BLOCKED, zeroBlocked.status)
        assertEquals(1f, zeroBlocked.fraction)
        assertEquals(100, zeroBlocked.percent)
        assertEquals(0, zeroBlocked.remainingSeconds)

        // End-to-end across total, device, category, and app with Round 28 exemptions (exempt time never dilutes progress)
        var cfg = testConfigWithLimits(nowMs = 1000L, deviceId = "phone")
        cfg = ConfigMutations.updateGlobalLimit(cfg, 60, 1100L, "phone")
        cfg = ConfigMutations.updateDeviceDefaultLimit(cfg, 60, emptyMap(), 1200L, "phone")
        cfg = ConfigMutations.updateGlobalExemptions(cfg, setOf("film"), emptySet(), 1300L, "phone")
        cfg = ConfigMutations.updateDeviceDefaultExemptions(cfg, setOf("film"), emptySet(), 1400L, "phone")
        cfg = ConfigMutations.setAppExemptions(cfg, "com.roblox.client", exemptFromCategory = true, nowMs = 1500L, deviceId = "phone")
        cfg = ConfigMutations.setAppOverride(cfg, "com.epicgames.fortnite", 40, 1600L, "phone")

        val remote = RemoteTotals(
            dayKey = day,
            byPackageSeconds = mapOf(
                "com.netflix.mediaclient" to 20 * 60, // exempt from global & device
                "com.epicgames.fortnite" to 20 * 60,  // counted everywhere
                "com.roblox.client" to 10 * 60        // exempt from category, counted in global & device
            ),
            byDeviceSeconds = mapOf("phone" to 50 * 60),
            byDevicePackageSeconds = mapOf(
                "phone" to mapOf(
                    "com.netflix.mediaclient" to 20 * 60,
                    "com.epicgames.fortnite" to 20 * 60,
                    "com.roblox.client" to 10 * 60
                )
            )
        )
        val sum = LimitEngine.computeEffectiveTotals(cfg, day, wednesday, remote, emptyList(), "phone")
        val totalProg = UsageProgressPolicy.compute(sum.globalCountedSeconds, sum.globalLimitSeconds)
        val devProg = UsageProgressPolicy.compute(sum.currentDeviceCountedSeconds, sum.currentDeviceLimitSeconds)
        val giochi = sum.byCategory["giochi"]!!
        val catProg = UsageProgressPolicy.compute(giochi.countedSeconds, giochi.limitSeconds)
        val fn = sum.byPackage["com.epicgames.fortnite"]!!
        val appProg = UsageProgressPolicy.compute(fn.usedSeconds, fn.limitSeconds)

        // 30m counted / 60m limit = 50% (NOT diluted by 20m exempt Netflix)
        assertEquals(50, totalProg.percent)
        assertTrue(kotlin.math.abs(totalProg.fraction - 0.5f) < 0.001f)
        assertEquals(50, devProg.percent)
        // Giochi: 20m counted / 60m limit (testConfigWithLimits has giochi=60m) = 33% (NOT inflated by 10m exempt Roblox)
        assertEquals(20 * 60, giochi.countedSeconds)
        assertEquals(30 * 60, giochi.usedSeconds)
        assertEquals(33, catProg.percent)
        // Fortnite override: 20m / 40m = 50%
        assertEquals(50, appProg.percent)
    }

    @Test
    fun round30RealtimePendingDeltaAdvancesProportionallyWithoutDoubleCount() {
        var cfg = testConfigWithLimits(nowMs = 1000L, deviceId = "phone")
        cfg = ConfigMutations.updateGlobalLimit(cfg, 10, 1100L, "phone") // 600s
        cfg = ConfigMutations.updateDeviceDefaultLimit(cfg, 10, emptyMap(), 1200L, "phone") // 600s
        cfg = ConfigMutations.setAppOverride(cfg, "com.epicgames.fortnite", 5, 1300L, "phone") // 300s

        val acc = UsageAccumulator(initialElapsedMs = 0L)
        acc.account(nowElapsedMs = 0L, activePackage = "com.epicgames.fortnite", activeDayKey = day, isManaged = true, categoryId = "giochi")
        // Advance 10s in 2s ticks before flush
        for (t in 1..5) {
            acc.account(nowElapsedMs = t * 2_000L, activePackage = "com.epicgames.fortnite", activeDayKey = day, isManaged = true, categoryId = "giochi")
        }
        val preview10 = acc.pendingDeltaPreview(nowWallMs = 10_000L)!!
        assertEquals(10, preview10.seconds)

        val sumLive = LimitEngine.computeEffectiveTotals(cfg, day, wednesday, null, listOf(preview10), "phone")
        val progLiveGlobal = UsageProgressPolicy.compute(sumLive.globalCountedSeconds, sumLive.globalLimitSeconds)
        val progLiveApp = UsageProgressPolicy.compute(sumLive.byPackage["com.epicgames.fortnite"]!!.usedSeconds, sumLive.byPackage["com.epicgames.fortnite"]!!.limitSeconds)
        assertEquals(10, sumLive.globalCountedSeconds)
        assertEquals(10, sumLive.currentDeviceCountedSeconds)
        assertEquals(10, sumLive.byCategory["giochi"]!!.countedSeconds)
        assertEquals(10, sumLive.byPackage["com.epicgames.fortnite"]!!.usedSeconds)
        assertTrue(progLiveGlobal.fraction > 0.01f)
        assertTrue(progLiveApp.fraction > 0.03f)

        // Advance another 5s (total 15s) and flush atomically into deltas + new pendingDeltaPreview
        acc.account(nowElapsedMs = 15_000L, activePackage = "com.epicgames.fortnite", activeDayKey = day, isManaged = true, categoryId = "giochi")
        val flushed = acc.flushIfReady(minWholeSeconds = 5, nowWallMs = 15_000L, force = false)!!
        val nextPreview = acc.pendingDeltaPreview(nowWallMs = 15_000L)
        assertEquals(15, flushed.seconds)
        assertNull(nextPreview)

        val unsyncedAfterFlush = listOfNotNull(flushed, nextPreview)
        val sumAfterFlush = LimitEngine.computeEffectiveTotals(cfg, day, wednesday, null, unsyncedAfterFlush, "phone")
        assertEquals(15, sumAfterFlush.globalCountedSeconds)
        assertEquals(15, sumAfterFlush.currentDeviceCountedSeconds)
        assertEquals(15, sumAfterFlush.byCategory["giochi"]!!.countedSeconds)
        assertEquals(15, sumAfterFlush.byPackage["com.epicgames.fortnite"]!!.usedSeconds)
    }

    @Test
    fun round30WidgetFormatterRestoredLayoutAndNoGapBarRegression() {
        var cfg = testConfigWithLimits(nowMs = 1000L, deviceId = "pixel")
        cfg = ConfigMutations.updateGlobalLimit(cfg, 60, 1100L, "pixel")
        cfg = ConfigMutations.updateDeviceDefaultLimit(cfg, 60, emptyMap(), 1200L, "pixel")
        cfg = ConfigMutations.updateGlobalExemptions(cfg, setOf("film"), emptySet(), 1300L, "pixel")
        cfg = ConfigMutations.updateDeviceDefaultExemptions(cfg, setOf("film"), emptySet(), 1400L, "pixel")
        cfg = ConfigMutations.setAppExemptions(cfg, "com.roblox.client", exemptFromCategory = true, nowMs = 1500L, deviceId = "pixel")

        val remote = RemoteTotals(
            dayKey = day,
            byPackageSeconds = mapOf(
                "com.netflix.mediaclient" to 30 * 60, // exempt from global & device
                "com.epicgames.fortnite" to 20 * 60,  // counted in giochi
                "com.roblox.client" to 10 * 60        // exempt from giochi, counted in global & device
            ),
            byDeviceSeconds = mapOf("pixel" to 60 * 60),
            byDevicePackageSeconds = mapOf(
                "pixel" to mapOf(
                    "com.netflix.mediaclient" to 30 * 60,
                    "com.epicgames.fortnite" to 20 * 60,
                    "com.roblox.client" to 10 * 60
                )
            )
        )
        val summary = LimitEngine.computeEffectiveTotals(cfg, day, wednesday, remote, emptyList(), "pixel")
        val model = WidgetFormatter.buildModel(
            childName = "Profilo",
            config = cfg,
            summary = summary,
            isFirstRunCompleted = true,
            isPaired = true,
            isOffline = false,
            updatedTimeHm = "17:00",
            devices = listOf(it.mereu.tempofamiglia.domain.DeviceInfo("pixel", "Pixel", role = DeviceRole.CHILD)),
            currentDeviceId = "pixel",
            currentDeviceName = "Pixel",
            dayKey = day,
            dayOfWeek = wednesday,
            sizeTier = WidgetSizeTier.LARGE
        )

        // Total: 30m counted / 60m = 50%
        assertEquals(50, model.totalSection.progressPercent)
        assertFalse(model.totalSection.isBlocked)

        // Device: 30m counted / 60m = 50%
        val devRow = model.deviceRows.first()
        assertEquals(50, devRow.progressPercent)
        assertFalse(devRow.isBlocked)

        // Category Giochi: uses countedSeconds (20m) / 60m = 33% (fixes v1.23 usedSeconds bug!)
        val giochiRow = model.rows.first { it.name == "Giochi" }
        assertEquals(33, giochiRow.progressPercent)
        assertTrue(giochiRow.timeLabel.contains("20m / 1h"))

        // Category Film (limit 3h): 30m / 180m = 17%
        val filmRow = model.rows.first { it.name == "Film" }
        assertEquals(17, filmRow.progressPercent)

        // Unlimited category with usage -> 15% stub; without usage -> 0%
        val unlimFilmRule = cfg.categories.first { it.id == "film" }.copy(dailyLimitMinutes = null)
        val unlimCfg = ConfigMutations.upsertCategory(cfg, unlimFilmRule, 2000L, "pixel")
        val unlimSummary = LimitEngine.computeEffectiveTotals(unlimCfg, day, wednesday, remote, emptyList(), "pixel")
        val unlimModel = WidgetFormatter.buildModel(
            childName = "Profilo",
            config = unlimCfg,
            summary = unlimSummary,
            isFirstRunCompleted = true,
            isPaired = true,
            isOffline = false,
            updatedTimeHm = "17:01",
            sizeTier = WidgetSizeTier.LARGE
        )
        assertEquals(15, unlimModel.rows.first { it.name == "Film" }.progressPercent)

        val emptyUnlimSummary = LimitEngine.computeEffectiveTotals(unlimCfg, day, wednesday, null, emptyList(), "pixel")
        val emptyUnlimModel = WidgetFormatter.buildModel(
            childName = "Profilo",
            config = unlimCfg,
            summary = emptyUnlimSummary,
            isFirstRunCompleted = true,
            isPaired = true,
            isOffline = false,
            updatedTimeHm = "17:02",
            sizeTier = WidgetSizeTier.LARGE
        )
        assertEquals(0, emptyUnlimModel.rows.first { it.name == "Film" }.progressPercent)

        // Verify source files guard against regression of gap bug & Round 29 segmented bars
        val srcRoot = listOf(File("android/app/src/main"), File("app/src/main")).firstOrNull { it.isDirectory }
            ?: throw AssertionError("Cartella src/main non trovata")
        val commonComponents = File(srcRoot, "java/it/mereu/tempofamiglia/ui/components/CommonComponents.kt").readText(Charsets.UTF_8)
        val barFn = commonComponents.substringAfter("fun HorizontalUsageBar").substringBefore("\n@Composable")
        assertTrue(barFn.contains("Canvas"))
        assertFalse(barFn.contains("LinearProgressIndicator"))
        assertFalse(commonComponents.contains("fun UsageLimitBar"))

        val widgetXml = File(srcRoot, "res/layout/widget_tempo_famiglia.xml").readText(Charsets.UTF_8)
        assertTrue(widgetXml.contains("<ProgressBar"))
        assertTrue(widgetXml.contains("@drawable/widget_progress_bar"))
        assertFalse(widgetXml.contains("widget_total_legend"))
        assertFalse(widgetXml.contains("widget_dev_1_detail"))
        assertFalse(widgetXml.contains("widget_row_1_detail"))
    }

    @Test
    fun round31ChartScaleProportionalAndNoGhostColumn() {
        assertEquals(600, StatsEngine.niceYAxisMaxSeconds(0))
        assertEquals(120, StatsEngine.niceYAxisMaxSeconds(30))
        assertEquals(240, StatsEngine.niceYAxisMaxSeconds(180))
        assertEquals(360, StatsEngine.niceYAxisMaxSeconds(300))
        assertEquals(600, StatsEngine.niceYAxisMaxSeconds(600))
        assertEquals(1200, StatsEngine.niceYAxisMaxSeconds(900))
        assertEquals(1800, StatsEngine.niceYAxisMaxSeconds(1500))
        assertEquals(3600, StatsEngine.niceYAxisMaxSeconds(2500))
        assertEquals(10800, StatsEngine.niceYAxisMaxSeconds(8000))
        assertEquals(100800, StatsEngine.niceYAxisMaxSeconds(90000))

        // Every yAxisMax / 2 is an exact whole minute
        val samples = listOf(0, 30, 180, 300, 600, 900, 1500, 2500, 8000, 90000)
        for (s in samples) {
            val max = StatsEngine.niceYAxisMaxSeconds(s)
            assertEquals(0, (max / 2) % 60)
        }

        // 3m (180s) on its own nice axis (4m = 240s) is 75%, never 10% on 30m
        assertTrue(kotlin.math.abs(StatsEngine.barHeightFraction(180, StatsEngine.niceYAxisMaxSeconds(180)) - 0.75f) < 0.001f)
        // Exact proportionality
        assertTrue(kotlin.math.abs(StatsEngine.barHeightFraction(180, 600) - 0.30f) < 0.001f)
        assertTrue(kotlin.math.abs(StatsEngine.barHeightFraction(600, 600) - 1.0f) < 0.001f)
        assertEquals(0f, StatsEngine.barHeightFraction(0, 600))

        // Verify StatsCharts.kt has no full-height ghost selection column
        val srcRoot = listOf(File("android/app/src/main"), File("app/src/main")).firstOrNull { it.isDirectory }
            ?: throw AssertionError("Cartella src/main non trovata")
        val statsCharts = File(srcRoot, "java/it/mereu/tempofamiglia/ui/components/StatsCharts.kt").readText(Charsets.UTF_8)
        assertFalse(statsCharts.contains("scrubLineColor"))
        assertFalse(statsCharts.contains("Size(slotW, h)"))
    }

    @Test
    fun round31ChartDayLabelsCompleteNotTruncated() {
        assertEquals("Oggi", StatsEngine.formatChartDayLabel("2026-12-25", "2026-12-25", "Oggi", "Ieri"))
        assertEquals("Ieri", StatsEngine.formatChartDayLabel("2026-12-24", "2026-12-25", "Oggi", "Ieri"))
        assertEquals("23/12", StatsEngine.formatChartDayLabel("2026-12-23", "2026-12-25", "Oggi", "Ieri"))

        assertEquals("Today", StatsEngine.formatChartDayLabel("2026-12-25", "2026-12-25", "Today", "Yesterday"))
        assertEquals("24/12", StatsEngine.formatChartDayLabel("2026-12-24", "2026-12-25", "Today", "Yesterday"))
        assertEquals("23/12", StatsEngine.formatChartDayLabel("2026-12-23", "2026-12-25", "Today", "Yesterday"))

        val resDir = listOf(File("android/app/src/main/res"), File("app/src/main/res")).firstOrNull { it.isDirectory }
            ?: throw AssertionError("Cartella res non trovata")
        fun parseStrings(file: File): Map<String, String> {
            val content = file.readText(Charsets.UTF_8)
            val re = Regex("""<string\s+name="([^"]+)"[^>]*>(.*?)</string>""", setOf(RegexOption.DOT_MATCHES_ALL))
            return re.findAll(content).associate { it.groupValues[1] to it.groupValues[2] }
        }
        val itMap = parseStrings(File(resDir, "values/strings.xml"))
        val enMap = parseStrings(File(resDir, "values-en/strings.xml"))
        assertFalse(itMap["common_today_short"] == "Ogg")
        assertFalse(itMap["common_yesterday_short"] == "Ier")
        assertFalse(enMap["common_today_short"] == "Tod")
        assertFalse(enMap["common_yesterday_short"] == "Yes")
        assertEquals("Oggi", itMap["common_today_short"])
        assertEquals("Ieri", itMap["common_yesterday_short"])
        assertEquals("Today", enMap["common_today_short"])
        assertEquals("Yesterday", enMap["common_yesterday_short"])
    }

    @Test
    fun round31SectionHeaderContrastLightAndDark() {
        fun relativeLuminance(hex: String): Double {
            val clean = hex.removePrefix("#")
            val r = clean.substring(0, 2).toInt(16) / 255.0
            val g = clean.substring(2, 4).toInt(16) / 255.0
            val b = clean.substring(4, 6).toInt(16) / 255.0
            fun lin(c: Double) = if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
            return 0.2126 * lin(r) + 0.7152 * lin(g) + 0.0722 * lin(b)
        }
        fun contrastRatio(a: String, b: String): Double {
            val l1 = relativeLuminance(a)
            val l2 = relativeLuminance(b)
            return (maxOf(l1, l2) + 0.05) / (minOf(l1, l2) + 0.05)
        }
        fun extractColor(block: String, key: String): String {
            val m = Regex("""\b$key\s*=\s*Color\(0xFF([0-9A-Fa-f]{6})\)""").find(block)
                ?: throw AssertionError("Colore $key non trovato")
            return "#" + m.groupValues[1]
        }

        val srcRoot = listOf(File("android/app/src/main"), File("app/src/main")).firstOrNull { it.isDirectory }
            ?: throw AssertionError("Cartella src/main non trovata")
        val themeText = File(srcRoot, "java/it/mereu/tempofamiglia/ui/theme/Theme.kt").readText(Charsets.UTF_8)
        val lightExt = themeText.substringAfter("private val LightExtendedColors").substringBefore("private val DarkExtendedColors")
        val darkExt = themeText.substringAfter("private val DarkExtendedColors").substringBefore("val LocalTempoExtendedColors")
        val lightScheme = themeText.substringAfter("private val TempoLightColorScheme").substringBefore("private val TempoDarkColorScheme")
        val darkScheme = themeText.substringAfter("private val TempoDarkColorScheme").substringBefore("private val TempoTypography")

        val lightBg = extractColor(lightScheme, "background")
        val lightCard = extractColor(lightExt, "cardContainer")
        val lightHeader = extractColor(lightExt, "sectionHeaderText")
        assertTrue(contrastRatio(lightBg, lightHeader) >= 4.5)
        assertTrue(contrastRatio(lightCard, lightHeader) >= 4.5)
        assertTrue(contrastRatio(lightBg, lightHeader) >= 10.0)
        assertTrue(contrastRatio(lightCard, lightHeader) >= 10.0)

        val darkBg = extractColor(darkScheme, "background")
        val darkCard = extractColor(darkExt, "cardContainer")
        val darkHeader = extractColor(darkExt, "sectionHeaderText")
        assertTrue(contrastRatio(darkBg, darkHeader) >= 4.5)
        assertTrue(contrastRatio(darkCard, darkHeader) >= 4.5)
        assertTrue(contrastRatio(darkBg, darkHeader) >= 10.0)
        assertTrue(contrastRatio(darkCard, darkHeader) >= 10.0)

        val commonComponents = File(srcRoot, "java/it/mereu/tempofamiglia/ui/components/CommonComponents.kt").readText(Charsets.UTF_8)
        val sectionFn = commonComponents.substringAfter("fun SectionHeader").substringBefore("\n@Composable")
        assertTrue(sectionFn.contains("TempoTheme.extended.sectionHeaderText"))
        assertTrue(sectionFn.contains("heading()"))

        val lightThemeXml = File(srcRoot, "res/values/themes.xml").readText(Charsets.UTF_8)
        val nightThemeXml = File(srcRoot, "res/values-night/themes.xml").readText(Charsets.UTF_8)
        assertTrue(lightThemeXml.contains("android:forceDarkAllowed"))
        assertTrue(lightThemeXml.contains("false"))
        assertTrue(nightThemeXml.contains("android:forceDarkAllowed"))
        assertTrue(nightThemeXml.contains("false"))
    }

    @Test
    fun round31CategoryDeviceBarAndCoherentDayNumbers() {
        val cfg = SeedDefaults.defaultConfig(deviceId = "pixel9")
        val today = "2026-12-25"
        val records = listOf(
            it.mereu.tempofamiglia.domain.DailyUsageRecord(today, "pixel9", "com.google.android.youtube", "intrattenimento", 180),
            it.mereu.tempofamiglia.domain.DailyUsageRecord(today, "pixel9", "com.roblox.client", "giochi", 120)
        )
        val report = StatsEngine.buildLocalStatsReport(
            records = records,
            unsyncedDeltas = emptyList(),
            config = cfg,
            deviceId = "pixel9",
            deviceName = "Pixel 9",
            todayKey = today,
            period = StatsPeriod.DAYS_7
        )
        assertEquals(300, report.byDevice["pixel9"]!!.totalSeconds)
        assertEquals(180, report.byCategory["intrattenimento"]!!.byDevice["pixel9"])

        val catPoints = StatsEngine.buildCategoryChartPoints(report, "intrattenimento")
        val todayPt = catPoints.last()
        assertEquals(180, todayPt.totalSeconds)
        assertEquals(180, todayPt.byCategory["intrattenimento"])
        assertEquals(180, todayPt.byDevice["pixel9"])
        assertNotEquals(300, todayPt.byDevice["pixel9"])

        // Legacy fallback (without records) must NOT expose unfiltered device total (300)
        val legacyPoints = StatsEngine.buildCategoryChartPoints(report.copy(records = emptyList()), "intrattenimento")
        assertEquals(180, legacyPoints.last().byDevice["pixel9"])
        assertNotEquals(300, legacyPoints.last().byDevice["pixel9"])

        // App chart points stay aligned to app seconds (180)
        val appPoints = StatsEngine.buildAppChartPoints(report, "com.google.android.youtube")
        assertEquals(180, appPoints.last().totalSeconds)
        assertEquals(180, appPoints.last().byDevice["pixel9"])

        // 1) Category limit 1h/day over 7d = 7h (25200s): 3m -> PERIOD_LIMIT, < 2%
        val barCatLimit = StatsEngine.computeCategoryDeviceBar(
            deviceCategorySeconds = 180,
            categoryPeriodTotalSeconds = 180,
            deviceCount = 1,
            categoryPeriodLimitSeconds = 25200,
            devicePeriodLimitSeconds = null,
            devicePeriodTotalSeconds = 300
        )
        assertEquals(BreakdownBarReference.PERIOD_LIMIT, barCatLimit.referenceType)
        assertTrue(barCatLimit.fraction < 0.02f)

        // 2) Unlimited category, 1 device, device total 5m (300s): 3m -> DEVICE_TOTAL_SHARE, 60%
        val barDevShare = StatsEngine.computeCategoryDeviceBar(
            deviceCategorySeconds = 180,
            categoryPeriodTotalSeconds = 180,
            deviceCount = 1,
            categoryPeriodLimitSeconds = null,
            devicePeriodLimitSeconds = null,
            devicePeriodTotalSeconds = 300
        )
        assertEquals(BreakdownBarReference.DEVICE_TOTAL_SHARE, barDevShare.referenceType)
        assertTrue(kotlin.math.abs(barDevShare.fraction - 0.60f) < 0.001f)
        assertEquals(60, barDevShare.percent)

        // 3) Unlimited category, 2 devices (3m and 7m): CATEGORY_SHARE 30% and 70%
        val barMultiA = StatsEngine.computeCategoryDeviceBar(180, 600, 2, null, null, 300)
        val barMultiB = StatsEngine.computeCategoryDeviceBar(420, 600, 2, null, null, 500)
        assertEquals(BreakdownBarReference.CATEGORY_SHARE, barMultiA.referenceType)
        assertEquals(BreakdownBarReference.CATEGORY_SHARE, barMultiB.referenceType)
        assertTrue(kotlin.math.abs(barMultiA.fraction - 0.30f) < 0.001f)
        assertTrue(kotlin.math.abs(barMultiB.fraction - 0.70f) < 0.001f)

        // 4) Unlimited category, 1 device with device limit 2h/day over 7d (50400s): DEVICE_PERIOD_LIMIT, < 1%
        val barDevLimit = StatsEngine.computeCategoryDeviceBar(180, 180, 1, null, 50400, 180)
        assertEquals(BreakdownBarReference.DEVICE_PERIOD_LIMIT, barDevLimit.referenceType)
        assertTrue(barDevLimit.fraction < 0.01f)

        // 5) Everything unlimited, 1 device only 3m: UNLIMITED_NO_LIMIT, stub 15% (never 100%)
        val barUnlimOnly = StatsEngine.computeCategoryDeviceBar(180, 180, 1, null, null, 180)
        assertEquals(BreakdownBarReference.UNLIMITED_NO_LIMIT, barUnlimOnly.referenceType)
        assertTrue(kotlin.math.abs(barUnlimOnly.fraction - 0.15f) < 0.001f)
        assertNull(barUnlimOnly.percent)
    }

    @Test
    fun round31StringsItEnConsistent() {
        val resDir = listOf(File("android/app/src/main/res"), File("app/src/main/res")).firstOrNull { it.isDirectory }
            ?: throw AssertionError("Cartella res non trovata")
        fun parseStrings(file: File): Map<String, String> {
            val content = file.readText(Charsets.UTF_8)
            val re = Regex("""<string\s+name="([^"]+)"[^>]*>(.*?)</string>""", setOf(RegexOption.DOT_MATCHES_ALL))
            return re.findAll(content).associate { it.groupValues[1] to it.groupValues[2] }
        }
        val itMap = parseStrings(File(resDir, "values/strings.xml"))
        val enMap = parseStrings(File(resDir, "values-en/strings.xml"))
        val requiredKeys = listOf(
            "stats_bar_ref_cat_limit",
            "stats_bar_ref_cat_limit_blocked",
            "stats_bar_ref_dev_limit",
            "stats_bar_ref_dev_limit_blocked",
            "stats_bar_ref_cat_share",
            "stats_bar_ref_dev_total_share",
            "stats_bar_ref_dev_cat_share",
            "stats_bar_ref_unlimited_cat_only",
            "stats_bar_ref_unlimited_dev_only"
        )
        val placeholderRe = Regex("""%\d+\$[sd]""")
        for (key in requiredKeys) {
            val itVal = itMap[key]
            val enVal = enMap[key]
            assertTrue(!itVal.isNullOrBlank())
            assertTrue(!enVal.isNullOrBlank())
            val itPh = placeholderRe.findAll(itVal!!).map { it.value }.toSet()
            val enPh = placeholderRe.findAll(enVal!!).map { it.value }.toSet()
            assertEquals(itPh, enPh)
        }
    }

    @Test
    fun round32SectionHeaderVisibilityAndScaffoldContrast() {
        val srcRoot = listOf(File("android/app/src/main"), File("app/src/main")).firstOrNull { it.isDirectory }
            ?: throw AssertionError("Cartella src/main non trovata")

        val mainActivity = File(srcRoot, "java/it/mereu/tempofamiglia/MainActivity.kt").readText(Charsets.UTF_8)
        assertTrue(mainActivity.contains("isForceDarkAllowed = false"))

        val themeText = File(srcRoot, "java/it/mereu/tempofamiglia/ui/theme/Theme.kt").readText(Charsets.UTF_8)
        assertTrue(themeText.contains("LocalContentColor provides colorScheme.onBackground"))

        val commonComponents = File(srcRoot, "java/it/mereu/tempofamiglia/ui/components/CommonComponents.kt").readText(Charsets.UTF_8)
        val sectionFn = commonComponents.substringAfter("fun SectionHeader").substringBefore("\n@Composable")
        assertTrue(sectionFn.contains("luminance()"))
        assertTrue(sectionFn.contains("LocalContentColor provides titleColor"))
        assertTrue(sectionFn.contains("TempoTheme.extended.sectionHeaderText"))
        assertTrue(sectionFn.contains("color = titleColor"))
        assertTrue(sectionFn.contains("style = MaterialTheme.typography.titleMedium.copy"))
        assertTrue(sectionFn.contains("heading()"))

        val statsDetail = File(srcRoot, "java/it/mereu/tempofamiglia/ui/screens/StatsDetailView.kt").readText(Charsets.UTF_8)
        assertTrue(statsDetail.contains(".background(MaterialTheme.colorScheme.background)"))
        assertTrue(statsDetail.contains("headlineColor = MaterialTheme.colorScheme.onSurface"))

        val scaffoldFiles = listOf(
            "java/it/mereu/tempofamiglia/ui/TempoFamigliaApp.kt",
            "java/it/mereu/tempofamiglia/ui/screens/TodayScreen.kt",
            "java/it/mereu/tempofamiglia/ui/screens/StatsDetailView.kt",
            "java/it/mereu/tempofamiglia/ui/screens/ControlsScreen.kt",
            "java/it/mereu/tempofamiglia/ui/screens/ControlsDetailScreen.kt",
            "java/it/mereu/tempofamiglia/ui/screens/AppsScreen.kt",
            "java/it/mereu/tempofamiglia/ui/screens/DevicesScreen.kt",
            "java/it/mereu/tempofamiglia/ui/screens/OnboardingScreen.kt",
            "java/it/mereu/tempofamiglia/ui/screens/GroupChooserScreen.kt"
        )
        for (relPath in scaffoldFiles) {
            val content = File(srcRoot, relPath).readText(Charsets.UTF_8)
            assertTrue(content.contains("contentColor = MaterialTheme.colorScheme.onBackground"))
        }
    }

    @Test
    fun round32PeriodLimitDenominatorLabelsAndMath() {
        val baseCfg = SeedDefaults.defaultConfig(deviceId = "pixel9")
        val catUniform = CategoryRule(
            id = "intrattenimento",
            name = "Intrattenimento",
            enabled = true,
            dailyLimitMinutes = 25,
            packages = listOf("com.google.android.youtube")
        )
        val cfgUniform = baseCfg.copy(categories = listOf(catUniform))
        val days7 = StatsEngine.lastDayKeys("2026-12-25", 7)

        // 25m * 7 = 175m = 2h 55m (10500s) uniform daily limit
        val sum7 = StatsEngine.computeCategoryPeriodLimitSummary(catUniform, cfgUniform, days7)!!
        assertEquals(10500, sum7.totalLimitSeconds)
        assertEquals(7, sum7.periodDays)
        assertEquals(1500, sum7.uniformDailyLimitSeconds)
        assertEquals("2h 55m", LimitEngine.formatDuration(sum7.totalLimitSeconds))
        assertEquals("25m", LimitEngine.formatDuration(sum7.uniformDailyLimitSeconds!!))

        // 3m (180s) / 2h 55m (10500s) = 1.71% -> rounds to 2%
        val bar7 = StatsEngine.computeCategoryDeviceBar(
            deviceCategorySeconds = 180,
            categoryPeriodTotalSeconds = 180,
            deviceCount = 1,
            categoryPeriodLimitSeconds = sum7.totalLimitSeconds,
            devicePeriodLimitSeconds = null,
            devicePeriodTotalSeconds = 180,
            periodDays = sum7.periodDays,
            uniformDailyLimitSeconds = sum7.uniformDailyLimitSeconds
        )
        assertEquals(BreakdownBarReference.PERIOD_LIMIT, bar7.referenceType)
        assertEquals(2, bar7.percent)
        assertEquals(7, bar7.periodDays)
        assertEquals(1500, bar7.uniformDailyLimitSeconds)

        // Varying per-day limits -> uniformDailyLimitSeconds must be null
        val catVarying = catUniform.copy(perDayLimits = mapOf(6 to 40, 7 to 40)) // weekend higher
        val cfgVarying = baseCfg.copy(categories = listOf(catVarying))
        val sumVarying = StatsEngine.computeCategoryPeriodLimitSummary(catVarying, cfgVarying, days7)!!
        assertEquals(7, sumVarying.periodDays)
        assertNull(sumVarying.uniformDailyLimitSeconds)

        // 1-day period
        val sum1 = StatsEngine.computeCategoryPeriodLimitSummary(catUniform, cfgUniform, listOf("2026-12-25"))!!
        assertEquals(1500, sum1.totalLimitSeconds)
        assertEquals(1, sum1.periodDays)
        assertEquals(1500, sum1.uniformDailyLimitSeconds)

        // Device period limit summary
        val cfgDevLimit = baseCfg.copy(deviceDailyLimitMinutes = 30)
        val devSum7 = StatsEngine.computeDevicePeriodLimitSummary("pixel9", cfgDevLimit, days7)!!
        assertEquals(12600, devSum7.totalLimitSeconds)
        assertEquals(7, devSum7.periodDays)
        assertEquals(1800, devSum7.uniformDailyLimitSeconds)

        // Strings IT & EN placeholder parity and clear period wording
        val resDir = listOf(File("android/app/src/main/res"), File("app/src/main/res")).firstOrNull { it.isDirectory }
            ?: throw AssertionError("Cartella res non trovata")
        fun parseStrings(file: File): Map<String, String> {
            val content = file.readText(Charsets.UTF_8)
            val re = Regex("""<string\s+name="([^"]+)"[^>]*>(.*?)</string>""", setOf(RegexOption.DOT_MATCHES_ALL))
            return re.findAll(content).associate { it.groupValues[1] to it.groupValues[2] }
        }
        val itMap = parseStrings(File(resDir, "values/strings.xml"))
        val enMap = parseStrings(File(resDir, "values-en/strings.xml"))
        val newKeys = listOf(
            "stats_bar_ref_cat_limit",
            "stats_bar_ref_cat_limit_daily",
            "stats_bar_ref_cat_limit_1d",
            "stats_bar_ref_dev_limit",
            "stats_bar_ref_dev_limit_daily",
            "stats_bar_ref_dev_limit_1d"
        )
        val placeholderRe = Regex("""%\d+\$[sd]""")
        for (key in newKeys) {
            val itVal = itMap[key]
            val enVal = enMap[key]
            assertTrue(!itVal.isNullOrBlank())
            assertTrue(!enVal.isNullOrBlank())
            val itPh = placeholderRe.findAll(itVal!!).map { it.value }.toSet()
            val enPh = placeholderRe.findAll(enVal!!).map { it.value }.toSet()
            assertEquals(itPh, enPh)
        }
        assertTrue(itMap["stats_bar_ref_cat_limit"]!!.contains("giorni"))
        assertTrue(itMap["stats_bar_ref_cat_limit_daily"]!!.contains("/giorno"))
        assertTrue(enMap["stats_bar_ref_cat_limit"]!!.contains("-day"))
        assertTrue(enMap["stats_bar_ref_cat_limit_daily"]!!.contains("/day"))
    }

    @Test
    fun round32DayBoundaryAttributionEuropeRomeAndLiveDeltas() {
        // Winter CET (UTC+1): 22:59:59Z -> 23:59:59 Rome (2026-12-24); 23:00:00Z -> 00:00:00 Rome (2026-12-25)
        assertEquals("2026-12-24", StatsEngine.romeDayKeyForEpochMs(java.time.Instant.parse("2026-12-24T22:59:59Z").toEpochMilli()))
        assertEquals("2026-12-25", StatsEngine.romeDayKeyForEpochMs(java.time.Instant.parse("2026-12-24T23:00:00Z").toEpochMilli()))
        // Summer CEST (UTC+2): 21:59:59Z -> 23:59:59 Rome (2026-07-10); 22:00:00Z -> 00:00:00 Rome (2026-07-11)
        assertEquals("2026-07-10", StatsEngine.romeDayKeyForEpochMs(java.time.Instant.parse("2026-07-10T21:59:59Z").toEpochMilli()))
        assertEquals("2026-07-11", StatsEngine.romeDayKeyForEpochMs(java.time.Instant.parse("2026-07-10T22:00:00Z").toEpochMilli()))

        // UsageAccumulator sub-second remainder across midnight must NOT leak today's time into yesterday
        val acc = UsageAccumulator(initialElapsedMs = 0L)
        acc.account(600L, "com.google.android.youtube", "2026-12-24", isManaged = true, categoryId = "intrattenimento")
        assertEquals("2026-12-24", acc.accDayKey)
        assertEquals(600L, acc.accumulatedMs)
        // Day flips to 2026-12-25 while only 600ms (< 1s) accumulated on yesterday
        acc.account(2_600L, "com.google.android.youtube", "2026-12-25", isManaged = true, categoryId = "intrattenimento")
        assertEquals("2026-12-25", acc.accDayKey)
        assertEquals(2_000L, acc.accumulatedMs)

        // rolloverDayIfNeeded flushes yesterday's whole seconds cleanly and moves accumulator to today
        val acc2 = UsageAccumulator(initialElapsedMs = 0L)
        acc2.account(3_000L, "com.google.android.youtube", "2026-12-24", isManaged = true, categoryId = "intrattenimento")
        val flushedYesterday = acc2.rolloverDayIfNeeded(
            nowElapsedMs = 4_000L,
            nextPackage = "com.google.android.youtube",
            nextDayKey = "2026-12-25",
            prevManaged = true,
            nowWallMs = 10_000L,
            nextCategoryId = "intrattenimento"
        )
        assertEquals("2026-12-24", flushedYesterday!!.dayKey)
        assertEquals(4, flushedYesterday.seconds)
        assertEquals("2026-12-25", acc2.accDayKey)
        acc2.account(9_000L, "com.google.android.youtube", "2026-12-25", isManaged = true, categoryId = "intrattenimento")
        val flushedToday = acc2.flushIfReady(minWholeSeconds = 1, nowWallMs = 15_000L, force = true)!!
        assertEquals("2026-12-25", flushedToday.dayKey)
        assertEquals(5, flushedToday.seconds)

        // mergeCachedReportWithLiveUsage: stale cached report (todayKey = yesterday 2026-12-24)
        // re-anchored to today (2026-12-25) with remoteTotals + unsynced local delta + pendingDelta, zero double count
        val cfg = SeedDefaults.defaultConfig(deviceId = "pixel9")
        val staleYesterday = StatsEngine.buildReportFromRecords(
            records = listOf(
                it.mereu.tempofamiglia.domain.DailyUsageRecord("2026-12-24", "pixel9", "com.google.android.youtube", "intrattenimento", 120)
            ),
            config = cfg,
            deviceId = "pixel9",
            deviceName = "Pixel 9",
            todayKey = "2026-12-24",
            fromKey = "2026-12-18",
            toKey = "2026-12-24",
            allTime = false,
            isLocalOnly = false
        )
        val syncedTodayDelta = UsageDelta("d-synced", "2026-12-25", "com.google.android.youtube", 60, 1000L, synced = true, categoryId = "intrattenimento")
        val unsyncedTodayDelta = UsageDelta("d-unsynced", "2026-12-25", "com.google.android.youtube", 90, 2000L, synced = false, categoryId = "intrattenimento")
        val pendingTodayDelta = UsageDelta("in_flight", "2026-12-25", "com.google.android.youtube", 30, 3000L, synced = false, categoryId = "intrattenimento")
        val remoteToday = RemoteTotals(
            dayKey = "2026-12-25",
            totalSeconds = 60,
            byPackageSeconds = mapOf("com.google.android.youtube" to 60),
            byDeviceSeconds = mapOf("pixel9" to 60),
            byDevicePackageSeconds = mapOf("pixel9" to mapOf("com.google.android.youtube" to 60))
        )

        val mergedAll = StatsEngine.mergeCachedReportWithLiveUsage(
            cached = staleYesterday,
            todayKey = "2026-12-25",
            unsyncedLocalDeltas = listOf(syncedTodayDelta, unsyncedTodayDelta, pendingTodayDelta),
            config = cfg,
            localDeviceId = "pixel9",
            localDeviceName = "Pixel 9",
            remoteTotals = remoteToday
        )
        val merged7 = StatsEngine.sliceReport(mergedAll, StatsPeriod.DAYS_7)
        val yestEntry = merged7.daysList.first { it.dayKey == "2026-12-24" }
        val todayEntry = merged7.daysList.first { it.dayKey == "2026-12-25" }
        assertEquals("2026-12-25", merged7.todayKey)
        assertEquals(120, yestEntry.totalSeconds)
        // 60 (remote) + 90 (unsynced) + 30 (pending) = 180; synced 60 is NOT double-counted
        assertEquals(180, todayEntry.totalSeconds)
        assertEquals(180, todayEntry.byCategory["intrattenimento"])
        assertEquals(180, todayEntry.byDevice["pixel9"])

        // Parity with LimitEngine.computeEffectiveTotals
        val liveSummary = LimitEngine.computeEffectiveTotals(
            config = cfg,
            dayKey = "2026-12-25",
            dayOfWeek = 5,
            remoteTotals = remoteToday,
            unsyncedLocalDeltas = listOf(syncedTodayDelta, unsyncedTodayDelta, pendingTodayDelta),
            localDeviceId = "pixel9"
        )
        assertEquals(liveSummary.totalSeconds, todayEntry.totalSeconds)
    }
}
