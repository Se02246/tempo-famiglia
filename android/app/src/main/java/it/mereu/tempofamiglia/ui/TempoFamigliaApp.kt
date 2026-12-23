package it.mereu.tempofamiglia.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.mereu.tempofamiglia.data.AppRepository
import it.mereu.tempofamiglia.domain.ExtraTimeTarget
import it.mereu.tempofamiglia.engine.PermissionHelper
import it.mereu.tempofamiglia.ui.components.ExtraTimeDialog
import it.mereu.tempofamiglia.ui.components.ForgotPinDialog
import it.mereu.tempofamiglia.ui.components.PermissionsChecklistDialog
import it.mereu.tempofamiglia.ui.components.PinVerifyDialog
import it.mereu.tempofamiglia.ui.screens.AppsScreen
import it.mereu.tempofamiglia.ui.screens.ControlsScreen
import it.mereu.tempofamiglia.ui.screens.DevicesScreen
import it.mereu.tempofamiglia.ui.screens.OnboardingScreen
import it.mereu.tempofamiglia.ui.screens.StatsDestination
import it.mereu.tempofamiglia.ui.screens.StatsDetailView
import it.mereu.tempofamiglia.ui.screens.TodayScreen
import it.mereu.tempofamiglia.ui.theme.TempoColors
import kotlinx.coroutines.delay

enum class MainTab(val label: String) {
    TODAY("Oggi"),
    CONTROLS("Controlli"),
    APPS("App"),
    DEVICES("Dispositivi")
}

private const val PARENT_SESSION_TIMEOUT_MS = 5 * 60 * 1000L

@Composable
fun TempoFamigliaApp(
    repo: AppRepository,
    onRequestNotificationPermission: () -> Unit
) {
    val context = LocalContext.current
    val snapshot by repo.state.collectAsState()
    var activeTab by remember { mutableStateOf(MainTab.TODAY) }
    var parentUnlockedUntilMs by remember { mutableLongStateOf(0L) }
    var pendingPinAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var showForgotPinDialog by remember { mutableStateOf(false) }
    var showPermissionsDialog by remember { mutableStateOf(false) }
    var extraTimeTarget by remember { mutableStateOf<Pair<ExtraTimeTarget, String>?>(null) }
    var statsDestination by remember { mutableStateOf<StatsDestination?>(null) }
    var permissions by remember { mutableStateOf(PermissionHelper.snapshot(context)) }

    // Aggiorna stato permessi e scadenza sessione genitore periodicamente
    LaunchedEffect(Unit) {
        while (true) {
            permissions = PermissionHelper.snapshot(context)
            if (parentUnlockedUntilMs > 0L && System.currentTimeMillis() > parentUnlockedUntilMs) {
                parentUnlockedUntilMs = 0L
            }
            delay(2500L)
        }
    }

    val parentUnlocked = parentUnlockedUntilMs > System.currentTimeMillis()

    fun requirePin(action: () -> Unit) {
        if (parentUnlocked || !repo.store.hasPin()) {
            parentUnlockedUntilMs = System.currentTimeMillis() + PARENT_SESSION_TIMEOUT_MS
            action()
        } else {
            pendingPinAction = action
        }
    }

    if (!snapshot.isFirstRunCompleted || !repo.store.hasPin()) {
        OnboardingScreen(
            repo = repo,
            onCompleted = {
                permissions = PermissionHelper.snapshot(context)
                showPermissionsDialog = !permissions.allCoreGranted
            }
        )
        return
    }

    val summary = remember(snapshot.config, snapshot.deltas, snapshot.remoteTotals, snapshot.todayDayKey) {
        repo.currentSummary(snapshot)
    }

    BackHandler(enabled = activeTab == MainTab.TODAY && statsDestination != null) {
        statsDestination = null
    }

    Scaffold(
        containerColor = TempoColors.Background,
        bottomBar = {
            NavigationBar(
                containerColor = TempoColors.Background,
                tonalElevation = 2.dp
            ) {
                MainTab.entries.forEach { tab ->
                    val selected = tab == activeTab
                    val tint = if (selected) TempoColors.Primary else TempoColors.TextSecondary
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            activeTab = tab
                            statsDestination = null
                        },
                        icon = { NavTabIcon(tab = tab, tint = tint) },
                        label = {
                            Text(
                                tab.label,
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = TempoColors.Primary,
                            selectedTextColor = TempoColors.Primary,
                            indicatorColor = TempoColors.PrimaryContainer,
                            unselectedIconColor = TempoColors.TextSecondary,
                            unselectedTextColor = TempoColors.TextSecondary
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            when (activeTab) {
                MainTab.TODAY -> {
                    val dest = statsDestination
                    if (dest != null) {
                        StatsDetailView(
                            destination = dest,
                            repo = repo,
                            snapshot = snapshot,
                            summary = summary,
                            onBack = { statsDestination = null },
                            onNavigate = { next -> statsDestination = next }
                        )
                    } else {
                        TodayScreen(
                            repo = repo,
                            snapshot = snapshot,
                            summary = summary,
                            permissions = permissions,
                            parentUnlocked = parentUnlocked,
                            onToggleParentLock = {
                                if (parentUnlocked) parentUnlockedUntilMs = 0L
                                else requirePin {}
                            },
                            onOpenPermissions = { showPermissionsDialog = true },
                            onRequestExtraTime = { target, label ->
                                requirePin { extraTimeTarget = target to label }
                            },
                            onOpenDetail = { next -> statsDestination = next },
                            onNavigateDevices = { activeTab = MainTab.DEVICES }
                        )
                    }
                }

                MainTab.CONTROLS -> ControlsScreen(
                    repo = repo,
                    snapshot = snapshot,
                    summary = summary,
                    permissions = permissions,
                    parentUnlocked = parentUnlocked,
                    requirePin = ::requirePin,
                    onRequestExtraTime = { target, label ->
                        requirePin { extraTimeTarget = target to label }
                    },
                    onOpenPermissions = { showPermissionsDialog = true },
                    onOpenForgotPin = { showForgotPinDialog = true }
                )

                MainTab.APPS -> AppsScreen(
                    repo = repo,
                    snapshot = snapshot,
                    requirePin = ::requirePin
                )

                MainTab.DEVICES -> DevicesScreen(
                    repo = repo,
                    snapshot = snapshot,
                    requirePin = ::requirePin
                )
            }
        }
    }

    pendingPinAction?.let { action ->
        PinVerifyDialog(
            verifyPin = { repo.store.verifyPin(it) },
            getLockoutRemainingSeconds = { repo.store.getPinLockoutRemainingSeconds() },
            onForgotPin = { showForgotPinDialog = true },
            onSuccess = {
                parentUnlockedUntilMs = System.currentTimeMillis() + PARENT_SESSION_TIMEOUT_MS
                val toRun = action
                pendingPinAction = null
                toRun()
            },
            onDismiss = { pendingPinAction = null }
        )
    }

    if (showForgotPinDialog) {
        ForgotPinDialog(
            isPaired = snapshot.isPaired,
            onVerifyAndSetPin = { familyCode, newPin -> repo.verifyFamilyCodeAndSetNewPin(familyCode, newPin) },
            onSuccess = {
                parentUnlockedUntilMs = System.currentTimeMillis() + PARENT_SESSION_TIMEOUT_MS
            },
            onDismiss = { showForgotPinDialog = false }
        )
    }

    extraTimeTarget?.let { (target, label) ->
        ExtraTimeDialog(
            targetName = label,
            onGrant = { mins -> repo.grantExtraTime(target, mins) },
            onDismiss = { extraTimeTarget = null }
        )
    }

    if (showPermissionsDialog) {
        PermissionsChecklistDialog(
            permissions = permissions,
            onRefresh = { permissions = PermissionHelper.snapshot(context) },
            onRequestNotificationPermission = onRequestNotificationPermission,
            onDismiss = { showPermissionsDialog = false }
        )
    }
}

@Composable
private fun NavTabIcon(tab: MainTab, tint: Color) {
    Canvas(modifier = Modifier.size(22.dp)) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.095f, cap = StrokeCap.Round)
        when (tab) {
            MainTab.TODAY -> {
                drawCircle(tint, radius = w * 0.36f, style = stroke)
                drawLine(tint, Offset(w * 0.5f, h * 0.28f), Offset(w * 0.5f, h * 0.52f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.5f, h * 0.52f), Offset(w * 0.67f, h * 0.6f), stroke.width, StrokeCap.Round)
            }
            MainTab.CONTROLS -> {
                val ys = listOf(0.28f, 0.5f, 0.72f)
                val xs = listOf(0.35f, 0.68f, 0.45f)
                ys.forEachIndexed { idx, y ->
                    drawLine(tint, Offset(w * 0.14f, h * y), Offset(w * 0.86f, h * y), stroke.width, StrokeCap.Round)
                    drawCircle(Color.White, radius = w * 0.11f, center = Offset(w * xs[idx], h * y))
                    drawCircle(tint, radius = w * 0.11f, center = Offset(w * xs[idx], h * y), style = stroke)
                }
            }
            MainTab.APPS -> {
                val positions = listOf(
                    Offset(0.18f, 0.18f), Offset(0.56f, 0.18f),
                    Offset(0.18f, 0.56f), Offset(0.56f, 0.56f)
                )
                positions.forEach { p ->
                    drawRoundRect(
                        tint,
                        topLeft = Offset(w * p.x, h * p.y),
                        size = Size(w * 0.26f, h * 0.26f),
                        cornerRadius = CornerRadius(w * 0.06f, w * 0.06f),
                        style = stroke
                    )
                }
            }
            MainTab.DEVICES -> {
                drawRoundRect(
                    tint,
                    topLeft = Offset(w * 0.1f, h * 0.22f),
                    size = Size(w * 0.56f, h * 0.48f),
                    cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
                    style = stroke
                )
                drawRoundRect(
                    tint,
                    topLeft = Offset(w * 0.62f, h * 0.34f),
                    size = Size(w * 0.28f, h * 0.46f),
                    cornerRadius = CornerRadius(w * 0.07f, w * 0.07f),
                    style = stroke
                )
            }
        }
    }
}
