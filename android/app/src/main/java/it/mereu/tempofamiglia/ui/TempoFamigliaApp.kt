package it.mereu.tempofamiglia.ui

import androidx.annotation.StringRes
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import it.mereu.tempofamiglia.R
import it.mereu.tempofamiglia.data.AppRepository
import it.mereu.tempofamiglia.domain.ControlsSection
import it.mereu.tempofamiglia.domain.DeviceRole
import it.mereu.tempofamiglia.domain.DeviceRolePolicy
import it.mereu.tempofamiglia.domain.ExtraTimeTarget
import it.mereu.tempofamiglia.domain.GroupRegistry
import it.mereu.tempofamiglia.domain.MainNavState
import it.mereu.tempofamiglia.domain.ManagedGroupSummary
import it.mereu.tempofamiglia.domain.TransitionDirection
import it.mereu.tempofamiglia.domain.UsageMode
import it.mereu.tempofamiglia.engine.MonitorForegroundService
import it.mereu.tempofamiglia.engine.PermissionHelper
import it.mereu.tempofamiglia.ui.components.ExtraTimeBottomSheet
import it.mereu.tempofamiglia.ui.components.ForgotPinDialog
import it.mereu.tempofamiglia.ui.components.PermissionsChecklistDialog
import it.mereu.tempofamiglia.ui.components.PinVerifyDialog
import it.mereu.tempofamiglia.ui.components.PredictiveBackEffect
import it.mereu.tempofamiglia.ui.components.predictiveBackOffset
import it.mereu.tempofamiglia.ui.components.pushPopContentTransform
import it.mereu.tempofamiglia.ui.components.rememberPredictiveBackState
import it.mereu.tempofamiglia.ui.screens.AddGroupDialog
import it.mereu.tempofamiglia.ui.screens.AppsScreen
import it.mereu.tempofamiglia.ui.screens.ControlsDetailScreen
import it.mereu.tempofamiglia.ui.screens.ControlsScreen
import it.mereu.tempofamiglia.ui.screens.DevicesScreen
import it.mereu.tempofamiglia.ui.screens.GroupChooserScreen
import it.mereu.tempofamiglia.ui.screens.GroupSwitcherBottomSheet
import it.mereu.tempofamiglia.ui.screens.OnboardingScreen
import it.mereu.tempofamiglia.ui.screens.RemoveGroupConfirmDialog
import it.mereu.tempofamiglia.ui.screens.RenameGroupDialog
import it.mereu.tempofamiglia.ui.screens.StatsDestination
import it.mereu.tempofamiglia.ui.screens.StatsDetailView
import it.mereu.tempofamiglia.ui.screens.TodayScreen
import it.mereu.tempofamiglia.ui.theme.TempoTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class MainTab(
    @StringRes val labelResId: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    TODAY(R.string.tab_today, Icons.Rounded.Home, Icons.Outlined.Home),
    CONTROLS(R.string.tab_controls, Icons.Rounded.Settings, Icons.Outlined.Settings),
    APPS(R.string.tab_apps, Icons.AutoMirrored.Rounded.List, Icons.AutoMirrored.Outlined.List),
    DEVICES(R.string.tab_devices, Icons.Rounded.Phone, Icons.Outlined.Phone)
}

private sealed interface MainDetail {
    data class Stats(val destination: StatsDestination) : MainDetail
    data class Control(val section: ControlsSection) : MainDetail
}

private sealed interface MainPageKey {
    data class Tab(val tab: MainTab) : MainPageKey
    data class Stats(val destination: StatsDestination) : MainPageKey
    data class Control(val section: ControlsSection) : MainPageKey
}

private fun MainNavState<MainDetail>.currentKey(): MainPageKey =
    when (val detail = currentDetail) {
        is MainDetail.Stats -> MainPageKey.Stats(detail.destination)
        is MainDetail.Control -> MainPageKey.Control(detail.section)
        null -> MainPageKey.Tab(MainTab.entries[tabIndex.coerceIn(0, MainTab.entries.lastIndex)])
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
    var navState by remember { mutableStateOf(MainNavState<MainDetail>()) }
    var parentUnlockedUntilMs by remember { mutableLongStateOf(0L) }
    var pendingPinAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var showForgotPinDialog by remember { mutableStateOf(false) }
    var showPermissionsDialog by remember { mutableStateOf(false) }
    var extraTimeTarget by remember { mutableStateOf<Pair<ExtraTimeTarget, String>?>(null) }
    var permissions by remember { mutableStateOf(PermissionHelper.snapshot(context)) }
    var groupChooserDismissed by remember { mutableStateOf(false) }
    var showGroupSwitcher by remember { mutableStateOf(false) }
    var showAddGroupDialog by remember { mutableStateOf(false) }
    var renameGroupTarget by remember { mutableStateOf<ManagedGroupSummary?>(null) }
    var removeGroupTarget by remember { mutableStateOf<ManagedGroupSummary?>(null) }
    val predictiveBackState = rememberPredictiveBackState()

    val isSelfMode = snapshot.usageMode == UsageMode.SELF && snapshot.deviceRole == DeviceRole.CHILD

    fun showSnackbar(message: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            if (DeviceRolePolicy.showsPermissionsUi(repo.state.value.deviceRole)) {
                permissions = PermissionHelper.snapshot(context)
            }
            if (parentUnlockedUntilMs > 0L && System.currentTimeMillis() > parentUnlockedUntilMs) {
                parentUnlockedUntilMs = 0L
            }
            delay(2500L)
        }
    }

    LaunchedEffect(snapshot.isFirstRunCompleted, snapshot.isPaired, snapshot.deviceRole, snapshot.activeGroupId) {
        if (snapshot.isFirstRunCompleted && snapshot.isPaired && snapshot.deviceRole == DeviceRole.PARENT) {
            while (true) {
                repo.syncNow()
                delay(30_000L)
            }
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

    fun requireFreshPin(action: () -> Unit) {
        if (!repo.store.hasPin()) {
            action()
        } else {
            pendingPinAction = action
        }
    }

    val showOnboarding = DeviceRolePolicy.requiresOnboarding(
        isFirstRunCompleted = snapshot.isFirstRunCompleted,
        usageMode = snapshot.usageMode,
        hasPin = snapshot.hasPin
    )
    val showGroupChooser = !showOnboarding && GroupRegistry.shouldShowGroupChooserOnLaunch(
        role = snapshot.deviceRole,
        groupCount = snapshot.managedGroups.size,
        dismissedInSession = groupChooserDismissed
    )

    val rootStage = when {
        showOnboarding -> 0
        showGroupChooser -> 1
        else -> 2
    }

    AnimatedContent(
        targetState = rootStage,
        contentKey = { it },
        transitionSpec = {
            pushPopContentTransform(
                direction = if (targetState > initialState) TransitionDirection.PUSH else TransitionDirection.POP,
                targetZIndex = targetState.toFloat()
            )
        },
        label = "root_onboarding_transition"
    ) { stage ->
        when (stage) {
            0 -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
            ) {
                OnboardingScreen(
                    repo = repo,
                    onCompleted = {
                        groupChooserDismissed = true
                        val currentRole = repo.state.value.deviceRole
                        if (DeviceRolePolicy.shouldRunMonitoringService(currentRole, true)) {
                            MonitorForegroundService.startSafely(context)
                            permissions = PermissionHelper.snapshot(context)
                            showPermissionsDialog = !permissions.allCoreGranted
                        } else {
                            MonitorForegroundService.stopSafely(context)
                            showPermissionsDialog = false
                        }
                    }
                )
            }

            1 -> GroupChooserScreen(
                groups = snapshot.managedGroups,
                activeGroupId = snapshot.activeGroupId,
                onSelectGroup = { group ->
                    scope.launch {
                        repo.switchGroup(group.id)
                        groupChooserDismissed = true
                    }
                },
                onAddGroup = {
                    requirePin { showAddGroupDialog = true }
                }
            )

            else -> {
                val summary = remember(snapshot.config, snapshot.deltas, snapshot.pendingDelta, snapshot.remoteTotals, snapshot.todayDayKey, snapshot.activeGroupId) {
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
                    contentColor = MaterialTheme.colorScheme.onBackground,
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
                                    val labelText = stringResource(tab.labelResId)
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = {
                                            navState = navState.selectTab(tab.ordinal)
                                        },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = labelText
                                            )
                                        },
                                        label = {
                                            Text(
                                                text = labelText,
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
                                        requireFreshPin = ::requireFreshPin,
                                        onShowMessage = ::showSnackbar,
                                        onBack = { navState = navState.popBack() },
                                        onNavigate = { next -> navState = navState.pushDetail(MainDetail.Stats(next)) }
                                    )

                                    is MainPageKey.Control -> ControlsDetailScreen(
                                        section = pageKey.section,
                                        repo = repo,
                                        snapshot = snapshot,
                                        summary = summary,
                                        permissions = permissions,
                                        parentUnlocked = parentUnlocked,
                                        requirePin = ::requirePin,
                                        onBack = { navState = navState.popBack() },
                                        onRequestExtraTime = { target, label ->
                                            requirePin { extraTimeTarget = target to label }
                                        },
                                        onOpenPermissions = { showPermissionsDialog = true },
                                        onOpenForgotPin = { showForgotPinDialog = true },
                                        onOpenAddGroup = { requirePin { showAddGroupDialog = true } },
                                        onRenameGroup = { g -> requirePin { renameGroupTarget = g } },
                                        onRemoveGroup = { g -> requirePin { removeGroupTarget = g } },
                                        onOpenDevicesTab = { navState = navState.selectTab(MainTab.DEVICES.ordinal) },
                                        onShowMessage = ::showSnackbar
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
                                            onOpenGroupSwitcher = { showGroupSwitcher = true },
                                            onOpenPermissions = { showPermissionsDialog = true },
                                            onRequestExtraTime = { target, label ->
                                                requirePin { extraTimeTarget = target to label }
                                            },
                                            onOpenDetail = { next -> navState = navState.pushDetail(MainDetail.Stats(next)) },
                                            onNavigateDevices = { navState = navState.selectTab(MainTab.DEVICES.ordinal) }
                                        )

                                        MainTab.CONTROLS -> ControlsScreen(
                                            snapshot = snapshot,
                                            summary = summary,
                                            permissions = permissions,
                                            parentUnlocked = parentUnlocked,
                                            requirePin = ::requirePin,
                                            onOpenSection = { section ->
                                                navState = navState.pushDetail(MainDetail.Control(section))
                                            }
                                        )

                                        MainTab.APPS -> AppsScreen(
                                            repo = repo,
                                            snapshot = snapshot,
                                            summary = summary,
                                            requirePin = ::requirePin,
                                            onShowMessage = ::showSnackbar
                                        )

                                        MainTab.DEVICES -> DevicesScreen(
                                            repo = repo,
                                            snapshot = snapshot,
                                            requirePin = ::requirePin,
                                            onOpenAddGroup = { requirePin { showAddGroupDialog = true } },
                                            onRenameGroup = { g -> requirePin { renameGroupTarget = g } },
                                            onRemoveGroup = { g -> requirePin { removeGroupTarget = g } },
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
    }

    pendingPinAction?.let { action ->
        PinVerifyDialog(
            isSelfMode = isSelfMode,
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
            isSelfMode = isSelfMode,
            onVerifyAndSetPin = { familyCode, newPin -> repo.verifyFamilyCodeAndSetNewPin(familyCode, newPin) },
            onSuccess = {
                parentUnlockedUntilMs = System.currentTimeMillis() + PARENT_SESSION_TIMEOUT_MS
                showSnackbar(
                    context.getString(
                        if (isSelfMode) R.string.pin_saved_new_self else R.string.pin_saved_new_minor
                    )
                )
            },
            onDismiss = { showForgotPinDialog = false }
        )
    }

    extraTimeTarget?.let { (target, label) ->
        ExtraTimeBottomSheet(
            targetName = label,
            onGrant = { mins ->
                repo.grantExtraTime(target, mins)
                showSnackbar(context.getString(R.string.extra_time_added_snack, mins, label))
            },
            onDismiss = { extraTimeTarget = null }
        )
    }

    if (showPermissionsDialog && DeviceRolePolicy.showsPermissionsUi(snapshot.deviceRole)) {
        PermissionsChecklistDialog(
            permissions = permissions,
            isSelfMode = isSelfMode,
            onRefresh = { permissions = PermissionHelper.snapshot(context) },
            onRequestNotificationPermission = onRequestNotificationPermission,
            onDismiss = { showPermissionsDialog = false }
        )
    }

    if (showGroupSwitcher) {
        GroupSwitcherBottomSheet(
            groups = snapshot.managedGroups,
            activeGroupId = snapshot.activeGroupId,
            onSelectGroup = { group ->
                scope.launch {
                    repo.switchGroup(group.id)
                    showSnackbar(context.getString(R.string.groups_switched_snack, group.label))
                }
            },
            onRenameGroup = { g -> requirePin { renameGroupTarget = g } },
            onRemoveGroup = { g -> requirePin { removeGroupTarget = g } },
            onAddGroup = { requirePin { showAddGroupDialog = true } },
            onDismiss = { showGroupSwitcher = false }
        )
    }

    if (showAddGroupDialog) {
        AddGroupDialog(
            repo = repo,
            defaultServerUrl = snapshot.serverUrl,
            deviceName = snapshot.deviceName,
            onGroupAdded = { label, _ ->
                groupChooserDismissed = true
                showSnackbar(context.getString(R.string.groups_added_snack, label))
            },
            onDismiss = { showAddGroupDialog = false }
        )
    }

    renameGroupTarget?.let { group ->
        RenameGroupDialog(
            currentLabel = group.label,
            onSave = { newName ->
                repo.renameGroup(group.id, newName)
                showSnackbar(context.getString(R.string.groups_renamed_snack))
            },
            onDismiss = { renameGroupTarget = null }
        )
    }

    removeGroupTarget?.let { group ->
        RemoveGroupConfirmDialog(
            groupLabel = group.label,
            onConfirm = {
                scope.launch {
                    repo.removeGroup(group.id)
                    showSnackbar(context.getString(R.string.groups_removed_snack))
                }
            },
            onDismiss = { removeGroupTarget = null }
        )
    }
}
