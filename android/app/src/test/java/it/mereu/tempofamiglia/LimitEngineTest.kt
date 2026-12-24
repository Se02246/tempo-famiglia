package it.mereu.tempofamiglia

import it.mereu.tempofamiglia.domain.AppAssignmentMode
import it.mereu.tempofamiglia.domain.AuthValidation
import it.mereu.tempofamiglia.domain.BlockDecision
import it.mereu.tempofamiglia.domain.BlockReason
import it.mereu.tempofamiglia.domain.CategoryAssignmentSource
import it.mereu.tempofamiglia.domain.ConfigMutations
import it.mereu.tempofamiglia.domain.DeviceLimitMode
import it.mereu.tempofamiglia.domain.DowntimeRule
import it.mereu.tempofamiglia.domain.ForegroundEventResolver
import it.mereu.tempofamiglia.domain.LimitEngine
import it.mereu.tempofamiglia.domain.MainNavState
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
import it.mereu.tempofamiglia.domain.StatsEngine
import it.mereu.tempofamiglia.domain.StepNavState
import it.mereu.tempofamiglia.domain.TransitionDirection
import it.mereu.tempofamiglia.domain.UrlPolicy
import it.mereu.tempofamiglia.domain.UsageAccumulator
import it.mereu.tempofamiglia.domain.UsageDelta
import it.mereu.tempofamiglia.domain.UsageStatSnapshot
import it.mereu.tempofamiglia.domain.WidgetFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URI

class LimitEngineTest {

    private val day = "2026-12-23"
    private val wednesday = 3

    @Test
    fun crossDeviceCategorySumBlocksAllAppsInCategory() {
        val cfg = SeedDefaults.defaultConfig(nowMs = 1000L, deviceId = "tablet")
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
        var cfg = SeedDefaults.defaultConfig(nowMs = 1000L, deviceId = "tablet")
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
        var cfg = SeedDefaults.defaultConfig(nowMs = 1000L, deviceId = "tablet")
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
        var cfg = SeedDefaults.defaultConfig(nowMs = 1000L, deviceId = "tablet")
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
        var cfg = SeedDefaults.defaultConfig(nowMs = 1000L, deviceId = "tablet")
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
        var cfg = SeedDefaults.defaultConfig(nowMs = 1000L, deviceId = "tablet")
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
        var cfg = SeedDefaults.defaultConfig(nowMs = 1000L, deviceId = "tablet")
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
        var cfg = SeedDefaults.defaultConfig(nowMs = 1000L, deviceId = "tablet")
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
        assertTrue(AuthValidation.mapAuthErrorMessage(410).contains("codice famiglia"))
        assertTrue(AuthValidation.mapAuthErrorMessage(429).contains("Troppi tentativi"))
        assertTrue(AuthValidation.mapAuthErrorMessage(-1).contains("raggiungibile"))
    }

    @Test
    fun statsEngineAggregationsPruningAndWidgetFormatter() {
        val cfg = SeedDefaults.defaultConfig(nowMs = 1000L, deviceId = "tablet").copy(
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
        // Record vecchio (>90 giorni) deve essere potato automaticamente
        records = StatsEngine.foldDeltaIntoRecords(
            records,
            UsageDelta("old", "2025-01-01", "com.roblox.client", 900, 1000L, categoryId = "giochi"),
            deviceId = "tablet",
            resolvedCategoryId = "giochi",
            todayKey = "2026-12-23"
        )
        assertEquals(2, records.size)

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
}
