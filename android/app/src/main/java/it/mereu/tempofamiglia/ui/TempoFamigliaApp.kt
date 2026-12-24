package it.mereu.tempofamiglia.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.unit.dp
import it.mereu.tempofamiglia.data.AppRepository
import it.mereu.tempofamiglia.domain.ExtraTimeTarget
import it.mereu.tempofamiglia.domain.MainNavState
import it.mereu.tempofamiglia.domain.TransitionDirection
import it.mereu.tempofamiglia.engine.PermissionHelper
import it.mereu.tempofamiglia.ui.components.ExtraTimeBottomSheet
import it.mereu.tempofamiglia.ui.components.ForgotPinDialog
import it.mereu.tempofamiglia.ui.components.PermissionsChecklistDialog
import it.mereu.tempofamiglia.ui.components.PinVerifyDialog
import it.mereu.tempofamiglia.ui.components.PredictiveBackEffect
import it.mereu.tempofamiglia.ui.components.predictiveBackOffset
import it.mereu.tempofamiglia.ui.components.pushPopContentTransform
import it.mereu.tempofamiglia.ui.components.rememberPredictiveBackState
import it.mereu.tempofamiglia.ui.screens.AppsScreen
import it.mereu.tempofamiglia.ui.screens.ControlsScreen
import it.mereu.tempofamiglia.ui.screens.DevicesScreen
import it.mereu.tempofamiglia.ui.screens.OnboardingScreen
import it.mereu.tempofamiglia.ui.screens.StatsDestination
import it.mereu.tempofamiglia.ui.screens.StatsDetailView
import it.mereu.tempofamiglia.ui.screens.TodayScreen
import it.mereu.tempofamiglia.ui.theme.TempoTheme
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

private sealed interface MainPageKey {
    data class Tab(val tab: MainTab) : MainPageKey
    data class Stats(val destination: StatsDestination) : MainPageKey
}

private fun MainNavState<StatsDestination>.currentKey(): MainPageKey {
    val detail = currentDetail
    return if (detail != null) MainPageKey.Stats(detail)
    else MainPageKey.Tab(MainTab.entries[tabIndex.coerceIn(0, MainTab.entries.lastIndex)])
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
    var navState by remember { mutableStateOf(MainNavState<StatsDestination>()) }
    var parentUnlockedUntilMs by remember { mutableLongStateOf(0L) }
    var pendingPinAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var showForgotPinDialog by remember { mutableStateOf(false) }
    var showPermissionsDialog by remember { mutableStateOf(false) }
    var extraTimeTarget by remember { mutableStateOf<Pair<ExtraTimeTarget, String>?>(null) }
    var permissions by remember { mutableStateOf(PermissionHelper.snapshot(context)) }
    val predictiveBackState = rememberPredictiveBackState()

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

    val showOnboarding = !snapshot.isFirstRunCompleted || !repo.store.hasPin()

    AnimatedContent(
        targetState = showOnboarding,
        contentKey = { it },
        transitionSpec = {
            pushPopContentTransform(
                direction = if (!targetState) TransitionDirection.PUSH else TransitionDirection.POP,
                targetZIndex = if (!targetState) 1f else 0f
            )
        },
        label = "root_onboarding_transition"
    ) { isOnboarding ->
        if (isOnboarding) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
            ) {
                OnboardingScreen(
                    repo = repo,
                    onCompleted = {
                        permissions = PermissionHelper.snapshot(context)
                        showPermissionsDialog = !permissions.allCoreGranted
                    }
                )
            }
        } else {
            val summary = remember(snapshot.config, snapshot.deltas, snapshot.remoteTotals, snapshot.todayDayKey) {
                repo.currentSummary(snapshot)
            }
            val activeTab = MainTab.entries[navState.tabIndex.coerceIn(0, MainTab.entries.lastIndex)]
            val activeRouteKey = navState.currentKey()

            PredictiveBackEffect(
                enabled = navState.canGoBack,
                currentRouteKey = activeRouteKey,
                state = predictiveBackState,
                onBackCommitted = {
                    navState = navState.popBack()
                }
            )

            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                bottomBar = {
                    Column {
                        HorizontalDivider(
                            thickness = 1.dp,
                            color = TempoTheme.extended.cardBorder
                        )
                        NavigationBar(
                            containerColor = TempoTheme.extended.navBarContainer,
                            tonalElevation = 0.dp
                        ) {
                            MainTab.entries.forEach { tab ->
                                val selected = tab == activeTab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = {
                                        navState = navState.selectTab(tab.ordinal)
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
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .background(MaterialTheme.colorScheme.background)
                ) {
                    AnimatedContent(
                        targetState = navState,
                        contentKey = { it.currentKey() },
                        transitionSpec = {
                            pushPopContentTransform(
                                direction = targetState.direction,
                                targetZIndex = targetState.zIndex
                            )
                        },
                        label = "main_nav_transition"
                    ) { pageState ->
                        val pageKey = pageState.currentKey()
                        val isActivePage = pageKey == activeRouteKey
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.background)
                                .predictiveBackOffset(
                                    state = predictiveBackState,
                                    routeKey = pageKey,
                                    isActiveRoute = isActivePage
                                )
                        ) {
                            when (pageKey) {
                                is MainPageKey.Stats -> StatsDetailView(
                                    destination = pageKey.destination,
                                    repo = repo,
                                    snapshot = snapshot,
                                    summary = summary,
                                    onBack = { navState = navState.popBack() },
                                    onNavigate = { next -> navState = navState.pushDetail(next) }
                                )

                                is MainPageKey.Tab -> when (pageKey.tab) {
                                    MainTab.TODAY -> TodayScreen(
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
                                        onOpenDetail = { next -> navState = navState.pushDetail(next) },
                                        onNavigateDevices = { navState = navState.selectTab(MainTab.DEVICES.ordinal) }
                                    )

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
                    }
                }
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
