package it.mereu.tempofamiglia.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import it.mereu.tempofamiglia.data.AppRepository
import it.mereu.tempofamiglia.domain.ExtraTimeTarget
import it.mereu.tempofamiglia.engine.PermissionHelper
import it.mereu.tempofamiglia.ui.components.ExtraTimeBottomSheet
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class MainTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    TODAY("Oggi", Icons.Rounded.Home, Icons.Outlined.Home),
    CONTROLS("Controlli", Icons.Rounded.Settings, Icons.Outlined.Settings),
    APPS("App", Icons.AutoMirrored.Rounded.List, Icons.AutoMirrored.Outlined.List),
    DEVICES("Dispositivi", Icons.Rounded.Phone, Icons.Outlined.Phone)
}

private const val PARENT_SESSION_TIMEOUT_MS = 5 * 60 * 1000L

@Composable
fun TempoFamigliaApp(
    repo: AppRepository,
    onRequestNotificationPermission: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val snapshot by repo.state.collectAsState()
    var activeTab by remember { mutableStateOf(MainTab.TODAY) }
    var parentUnlockedUntilMs by remember { mutableLongStateOf(0L) }
    var pendingPinAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var showForgotPinDialog by remember { mutableStateOf(false) }
    var showPermissionsDialog by remember { mutableStateOf(false) }
    var extraTimeTarget by remember { mutableStateOf<Pair<ExtraTimeTarget, String>?>(null) }
    var statsDestination by remember { mutableStateOf<StatsDestination?>(null) }
    var permissions by remember { mutableStateOf(PermissionHelper.snapshot(context)) }

    fun showSnackbar(message: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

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
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surfaceContainer
            ) {
                MainTab.entries.forEach { tab ->
                    val selected = tab == activeTab
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            activeTab = tab
                            statsDestination = null
                        },
                        icon = {
                            Icon(
                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = tab.label
                            )
                        },
                        label = {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            selectedTextColor = MaterialTheme.colorScheme.onSurface,
                            indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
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
                    onOpenForgotPin = { showForgotPinDialog = true },
                    onShowMessage = ::showSnackbar
                )

                MainTab.APPS -> AppsScreen(
                    repo = repo,
                    snapshot = snapshot,
                    requirePin = ::requirePin,
                    onShowMessage = ::showSnackbar
                )

                MainTab.DEVICES -> DevicesScreen(
                    repo = repo,
                    snapshot = snapshot,
                    requirePin = ::requirePin,
                    onShowMessage = ::showSnackbar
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
                showSnackbar("Nuovo PIN genitore salvato.")
            },
            onDismiss = { showForgotPinDialog = false }
        )
    }

    extraTimeTarget?.let { (target, label) ->
        ExtraTimeBottomSheet(
            targetName = label,
            onGrant = { mins ->
                repo.grantExtraTime(target, mins)
                showSnackbar("Aggiunti +$mins min a $label.")
            },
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
