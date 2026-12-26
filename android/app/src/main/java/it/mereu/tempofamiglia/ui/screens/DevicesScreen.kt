package it.mereu.tempofamiglia.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.mereu.tempofamiglia.R
import it.mereu.tempofamiglia.data.ApiResult
import it.mereu.tempofamiglia.data.AppRepository
import it.mereu.tempofamiglia.data.ServerDefaults
import it.mereu.tempofamiglia.data.StoreSnapshot
import it.mereu.tempofamiglia.domain.AuthValidation
import it.mereu.tempofamiglia.domain.DeviceInfo
import it.mereu.tempofamiglia.domain.DeviceRole
import it.mereu.tempofamiglia.domain.DeviceRolePolicy
import it.mereu.tempofamiglia.domain.LimitEngine
import it.mereu.tempofamiglia.domain.ManagedGroupSummary
import it.mereu.tempofamiglia.domain.ServerGuideInfo
import it.mereu.tempofamiglia.domain.UrlPolicy
import it.mereu.tempofamiglia.domain.UsageMode
import it.mereu.tempofamiglia.ui.UiStrings
import it.mereu.tempofamiglia.ui.components.ChildAvatar
import it.mereu.tempofamiglia.ui.components.ElevatedHeroCard
import it.mereu.tempofamiglia.ui.components.OutlinedSectionCard
import it.mereu.tempofamiglia.ui.components.PersonalServerBenefitsCard
import it.mereu.tempofamiglia.ui.components.SectionHeader
import it.mereu.tempofamiglia.ui.components.StatusBadge
import it.mereu.tempofamiglia.ui.components.SurfaceCard
import it.mereu.tempofamiglia.ui.theme.TempoTheme
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DevicesScreen(
    repo: AppRepository,
    snapshot: StoreSnapshot,
    requirePin: (() -> Unit) -> Unit,
    onOpenAddGroup: () -> Unit,
    onRenameGroup: (ManagedGroupSummary) -> Unit,
    onRemoveGroup: (ManagedGroupSummary) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ext = TempoTheme.extended

    val isParentMode = snapshot.deviceRole == DeviceRole.PARENT
    val isSelfMode = snapshot.usageMode == UsageMode.SELF && !isParentMode

    var familyCodeInput by remember { mutableStateOf("") }
    var revealedCode by remember(snapshot.activeGroupId) { mutableStateOf<String?>(null) }
    var newCodeDialogValue by remember { mutableStateOf<String?>(null) }
    var showRegenerateConfirm by remember { mutableStateOf(false) }
    var editingServer by remember { mutableStateOf(false) }
    var serverUrlInput by remember(snapshot.serverUrl) { mutableStateOf(snapshot.serverUrl) }
    var verifiedServerUrl by remember { mutableStateOf<String?>(null) }
    var checkingServer by remember { mutableStateOf(false) }
    var healthOk by remember { mutableStateOf(false) }
    var healthMessage by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var showSignOutConfirm by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var removeTarget by remember { mutableStateOf<DeviceInfo?>(null) }

    val timeFmt = remember { SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()) }
    val normalizedServerInput = UrlPolicy.normalizeServerUrl(serverUrlInput)
    val serverInputError = if (serverUrlInput.isBlank()) null else UiStrings.urlValidationError(context, normalizedServerInput)
    val isEditorServerVerified = verifiedServerUrl != null && verifiedServerUrl == normalizedServerInput

    fun copyToClipboard(text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.onb_clipboard_group_code), text))
        onShowMessage(context.getString(R.string.devices_code_copied))
    }

    fun triggerSync() {
        busy = true
        scope.launch {
            val ok = repo.syncNow()
            busy = false
            if (ok) {
                onShowMessage(context.getString(R.string.devices_sync_done))
            } else {
                onShowMessage(repo.state.value.syncStatus.lastError ?: context.getString(R.string.auth_err_unreachable))
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.devices_title), style = MaterialTheme.typography.titleLarge) },
                actions = {
                    if (snapshot.isPaired) {
                        IconButton(
                            onClick = { triggerSync() },
                            enabled = !busy
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.devices_sync_now_cd)
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            ElevatedHeroCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val roleLabel = UiStrings.usageRoleLabel(context, snapshot.usageMode, snapshot.deviceRole)
                    ListItem(
                        leadingContent = {
                            Icon(
                                imageVector = Icons.Rounded.Phone,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        headlineContent = {
                            Text(snapshot.deviceName, style = MaterialTheme.typography.titleMedium)
                        },
                        supportingContent = {
                            Text(
                                stringResource(R.string.devices_role_id, roleLabel, snapshot.deviceId),
                                style = MaterialTheme.typography.bodySmall
                            )
                        },
                        trailingContent = {
                            val badgeText = stringResource(
                                when {
                                    snapshot.isPaired -> R.string.status_connected
                                    isParentMode -> R.string.status_unpaired
                                    else -> R.string.status_local
                                }
                            )
                            StatusBadge(
                                text = badgeText,
                                textColor = if (snapshot.isPaired) ext.onSuccessContainer
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                backgroundColor = if (snapshot.isPaired) ext.successContainer
                                else MaterialTheme.colorScheme.surfaceContainerHighest
                            )
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )

                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val lastSyncText = if (snapshot.syncStatus.lastSyncAtMs > 0L) {
                            stringResource(R.string.devices_last_sync, timeFmt.format(Date(snapshot.syncStatus.lastSyncAtMs)))
                        } else {
                            stringResource(R.string.devices_never_synced)
                        }
                        Text(
                            lastSyncText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (snapshot.isPaired && snapshot.serverUrl.isNotBlank()) {
                            Text(
                                stringResource(R.string.devices_server_line, snapshot.serverUrl),
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (snapshot.syncStatus.lastError != null) {
                            Text(
                                stringResource(R.string.devices_connection_error, snapshot.syncStatus.lastError),
                                style = MaterialTheme.typography.bodySmall,
                                color = ext.warning
                            )
                        }
                        val unsyncedCount = snapshot.deltas.count { !it.synced }
                        if (unsyncedCount > 0) {
                            StatusBadge(
                                text = pluralStringResource(R.plurals.offline_queue_count, unsyncedCount, unsyncedCount),
                                textColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                backgroundColor = MaterialTheme.colorScheme.primaryContainer
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { requirePin { renameTarget = snapshot.deviceId to snapshot.deviceName } },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.common_rename))
                        }
                        Button(
                            onClick = { triggerSync() },
                            enabled = !busy && snapshot.isPaired,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            if (busy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(if (busy) R.string.common_wait else R.string.devices_sync_btn))
                        }
                    }
                }
            }

            // Gestione multi-gruppo (solo in modalità genitore/gestore)
            if (DeviceRolePolicy.canManageMultipleGroups(snapshot.deviceRole)) {
                SectionHeader(
                    title = stringResource(R.string.groups_switch_title),
                    trailing = {
                        FilledTonalButton(
                            onClick = onOpenAddGroup,
                            modifier = Modifier.heightIn(min = 40.dp)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.common_add))
                        }
                    }
                )
                SurfaceCard {
                    if (snapshot.managedGroups.isEmpty()) {
                        Text(
                            stringResource(R.string.devices_create_desc),
                            modifier = Modifier.padding(16.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        snapshot.managedGroups.forEachIndexed { idx, group ->
                            val isActive = group.id == snapshot.activeGroupId
                            val syncText = if (group.lastSyncAtMs > 0L) {
                                stringResource(R.string.groups_last_sync, timeFmt.format(Date(group.lastSyncAtMs)))
                            } else {
                                stringResource(R.string.groups_never_synced)
                            }
                            ListItem(
                                modifier = Modifier.clickable {
                                    if (!isActive) {
                                        scope.launch {
                                            repo.switchGroup(group.id)
                                            onShowMessage(context.getString(R.string.groups_switched_snack, group.label))
                                        }
                                    }
                                },
                                leadingContent = {
                                    ChildAvatar(
                                        name = group.label,
                                        colorHex = if (isActive) "#1A73E8" else "#4E5E7A",
                                        size = 38.dp
                                    )
                                },
                                headlineContent = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            group.label,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (isActive) {
                                            StatusBadge(
                                                text = stringResource(R.string.groups_active_badge),
                                                textColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                                backgroundColor = MaterialTheme.colorScheme.primaryContainer
                                            )
                                        }
                                    }
                                },
                                supportingContent = {
                                    Text(
                                        "${group.serverUrl} · $syncText",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                trailingContent = {
                                    Row {
                                        IconButton(onClick = { onRenameGroup(group) }) {
                                            Icon(Icons.Rounded.Edit, contentDescription = stringResource(R.string.common_rename))
                                        }
                                        IconButton(onClick = { onRemoveGroup(group) }) {
                                            Icon(
                                                Icons.Rounded.Delete,
                                                contentDescription = stringResource(R.string.common_unlink),
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                },
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                            )
                            if (idx < snapshot.managedGroups.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant
                                )
                            }
                        }
                    }
                }
            }

            SectionHeader(title = stringResource(R.string.devices_server_section))
            SurfaceCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        stringResource(R.string.server_explanation),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (snapshot.isPaired) {
                        Text(
                            stringResource(R.string.devices_server_connected),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            snapshot.serverUrl,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold
                            )
                        )
                        Text(
                            stringResource(R.string.devices_server_change_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (!editingServer) {
                        Text(
                            if (snapshot.serverUrl.isNotBlank()) stringResource(R.string.devices_server_current, snapshot.serverUrl)
                            else stringResource(R.string.devices_server_none),
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = if (snapshot.serverUrl.isNotBlank()) FontFamily.Monospace else FontFamily.Default
                            ),
                            color = if (snapshot.serverUrl.isNotBlank()) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (healthMessage != null) {
                            HealthStatusCard(ok = healthOk, message = healthMessage!!)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    requirePin {
                                        serverUrlInput = snapshot.serverUrl
                                        verifiedServerUrl = null
                                        healthOk = false
                                        healthMessage = null
                                        editingServer = true
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) {
                                Text(
                                    stringResource(
                                        if (snapshot.serverUrl.isNotBlank()) R.string.devices_server_change_btn
                                        else R.string.devices_server_configure_btn
                                    )
                                )
                            }
                            if (snapshot.serverUrl.isNotBlank()) {
                                FilledTonalButton(
                                    onClick = {
                                        val targetUrl = UrlPolicy.normalizeServerUrl(snapshot.serverUrl)
                                        val vErr = UiStrings.urlValidationError(context, targetUrl)
                                        if (vErr != null) {
                                            verifiedServerUrl = null
                                            healthOk = false
                                            healthMessage = vErr
                                            return@FilledTonalButton
                                        }
                                        checkingServer = true
                                        healthMessage = null
                                        scope.launch {
                                            when (val r = repo.checkServerHealth(targetUrl)) {
                                                is ApiResult.Ok -> {
                                                    verifiedServerUrl = targetUrl
                                                    healthOk = true
                                                    healthMessage = UiStrings.healthOkMessage(
                                                        context,
                                                        r.data.app,
                                                        r.data.version
                                                    )
                                                }
                                                is ApiResult.Err -> {
                                                    verifiedServerUrl = null
                                                    healthOk = false
                                                    healthMessage = UiStrings.healthErrorMessage(context, r.code, r.message)
                                                }
                                            }
                                            checkingServer = false
                                        }
                                    },
                                    enabled = !checkingServer && !busy,
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text(
                                        stringResource(
                                            if (checkingServer) R.string.common_verifying else R.string.common_verify
                                        )
                                    )
                                }
                            }
                        }
                    } else {
                        OutlinedTextField(
                            value = serverUrlInput,
                            onValueChange = {
                                serverUrlInput = it
                                val nextNorm = UrlPolicy.normalizeServerUrl(it)
                                if (nextNorm != verifiedServerUrl) {
                                    healthOk = false
                                    healthMessage = null
                                }
                            },
                            label = { Text(stringResource(R.string.onb_server_url_label)) },
                            placeholder = { Text(ServerDefaults.PLACEHOLDER_SERVER_URL) },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                autoCorrectEnabled = false
                            ),
                            isError = serverInputError != null,
                            supportingText = {
                                Text(
                                    serverInputError
                                        ?: stringResource(R.string.onb_server_url_example, ServerDefaults.PLACEHOLDER_SERVER_URL)
                                )
                            },
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (healthMessage != null) {
                            HealthStatusCard(ok = healthOk, message = healthMessage!!)
                        }
                        FilledTonalButton(
                            onClick = {
                                val targetUrl = UrlPolicy.normalizeServerUrl(serverUrlInput)
                                serverUrlInput = targetUrl
                                val vErr = UiStrings.urlValidationError(context, targetUrl)
                                if (vErr != null) {
                                    verifiedServerUrl = null
                                    healthOk = false
                                    healthMessage = vErr
                                    return@FilledTonalButton
                                }
                                checkingServer = true
                                healthMessage = null
                                scope.launch {
                                    when (val r = repo.checkServerHealth(targetUrl)) {
                                        is ApiResult.Ok -> {
                                            verifiedServerUrl = targetUrl
                                            healthOk = true
                                            healthMessage = UiStrings.healthOkMessage(
                                                context,
                                                r.data.app,
                                                r.data.version
                                            )
                                        }
                                        is ApiResult.Err -> {
                                            verifiedServerUrl = null
                                            healthOk = false
                                            healthMessage = UiStrings.healthErrorMessage(context, r.code, r.message)
                                        }
                                    }
                                    checkingServer = false
                                }
                            },
                            enabled = !checkingServer && !busy && serverUrlInput.isNotBlank(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Text(
                                stringResource(
                                    if (checkingServer) R.string.onb_verifying_server
                                    else R.string.onb_verify_server
                                )
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    repo.store.setServerUrl(normalizedServerInput)
                                    editingServer = false
                                    onShowMessage(context.getString(R.string.devices_server_saved))
                                },
                                enabled = isEditorServerVerified && !checkingServer,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) { Text(stringResource(R.string.devices_server_save_btn)) }
                            OutlinedButton(
                                onClick = {
                                    editingServer = false
                                    serverUrlInput = snapshot.serverUrl
                                    verifiedServerUrl = null
                                    healthOk = false
                                    healthMessage = null
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) { Text(stringResource(R.string.common_cancel)) }
                        }
                    }
                }
            }

            PersonalServerBenefitsCard(
                enabled = !busy,
                showLocalModeNote = DeviceRolePolicy.allowsLocalMode(snapshot.deviceRole),
                onOpenGuideFailed = {
                    onShowMessage(context.getString(R.string.server_no_browser_short, ServerGuideInfo.GUIDE_URL))
                }
            )

            SectionHeader(title = stringResource(R.string.devices_group_section))
            SurfaceCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (snapshot.isPaired) {
                        Text(
                            stringResource(R.string.devices_group_connected),
                            style = MaterialTheme.typography.titleSmall
                        )
                        if (snapshot.hasFamilyCode) {
                            val displayCode = revealedCode ?: AuthValidation.maskFamilyCode("saved")
                            SurfaceCard(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        stringResource(R.string.onb_group_code_label),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Text(
                                        text = displayCode,
                                        style = MaterialTheme.typography.titleLarge.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FilledTonalButton(
                                            onClick = {
                                                if (revealedCode != null) {
                                                    revealedCode = null
                                                } else {
                                                    requirePin {
                                                        val code = repo.getSavedFamilyCode()
                                                        if (code.isNotBlank()) revealedCode = code
                                                    }
                                                }
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                        ) {
                                            Text(
                                                stringResource(
                                                    when {
                                                        revealedCode != null -> R.string.devices_hide_btn
                                                        snapshot.hasPin -> R.string.devices_show_pin_btn
                                                        else -> R.string.devices_show_btn
                                                    }
                                                )
                                            )
                                        }
                                        FilledTonalButton(
                                            onClick = {
                                                requirePin {
                                                    val code = repo.getSavedFamilyCode()
                                                    if (code.isNotBlank()) copyToClipboard(code)
                                                }
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                        ) {
                                            Text(
                                                stringResource(
                                                    if (snapshot.hasPin) R.string.devices_copy_pin_btn
                                                    else R.string.devices_copy_btn
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            Text(
                                stringResource(R.string.devices_no_local_code),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Text(
                            stringResource(R.string.devices_group_code_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        OutlinedButton(
                            onClick = { requirePin { showRegenerateConfirm = true } },
                            enabled = !busy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) { Text(stringResource(R.string.devices_regen_btn)) }

                        OutlinedButton(
                            onClick = { requirePin { showSignOutConfirm = true } },
                            enabled = !busy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f))
                        ) { Text(stringResource(R.string.devices_sign_out_btn)) }
                    } else {
                        val hasServer = snapshot.serverUrl.isNotBlank()
                        Text(
                            stringResource(
                                if (hasServer) R.string.devices_create_desc
                                else R.string.devices_configure_server_first
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = {
                                requirePin {
                                    busy = true
                                    scope.launch {
                                        when (val r = repo.createFamily(snapshot.serverUrl, snapshot.deviceName)) {
                                            is ApiResult.Ok -> {
                                                val formatted = AuthValidation.formatFamilyCode(r.data.familyCode)
                                                    ?: r.data.familyCode
                                                newCodeDialogValue = formatted
                                                onShowMessage(context.getString(R.string.devices_group_created_snack))
                                            }
                                            is ApiResult.Err -> {
                                                onShowMessage(UiStrings.authErrorMessage(context, r.code, r.message))
                                            }
                                        }
                                        busy = false
                                    }
                                }
                            },
                            enabled = !busy && hasServer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                        ) {
                            Text(
                                stringResource(
                                    if (busy) R.string.onb_creating_group
                                    else R.string.onb_create_group
                                )
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        OutlinedTextField(
                            value = familyCodeInput,
                            onValueChange = { familyCodeInput = it },
                            label = { Text(stringResource(R.string.onb_group_code_label)) },
                            placeholder = { Text(stringResource(R.string.onb_group_code_placeholder)) },
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Characters,
                                autoCorrectEnabled = false
                            ),
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth()
                        )
                        FilledTonalButton(
                            onClick = {
                                requirePin {
                                    if (!AuthValidation.isValidFamilyCode(familyCodeInput)) {
                                        onShowMessage(context.getString(R.string.repo_err_invalid_group_code))
                                        return@requirePin
                                    }
                                    busy = true
                                    scope.launch {
                                        when (val r = repo.joinFamily(snapshot.serverUrl, familyCodeInput, snapshot.deviceName)) {
                                            is ApiResult.Ok -> {
                                                familyCodeInput = ""
                                                revealedCode = null
                                                onShowMessage(context.getString(R.string.devices_group_joined_snack))
                                            }
                                            is ApiResult.Err -> {
                                                onShowMessage(UiStrings.authErrorMessage(context, r.code, r.message))
                                            }
                                        }
                                        busy = false
                                    }
                                }
                            },
                            enabled = !busy && hasServer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Text(
                                stringResource(
                                    if (busy) R.string.onb_connecting
                                    else R.string.onb_join_group_btn
                                )
                            )
                        }
                    }
                }
            }

            val childDevices = snapshot.devices.filter { dev ->
                val effRole = if (dev.deviceId == snapshot.deviceId) snapshot.deviceRole else dev.role
                effRole == DeviceRole.CHILD
            }
            val parentDevices = snapshot.devices.filter { dev ->
                val effRole = if (dev.deviceId == snapshot.deviceId) snapshot.deviceRole else dev.role
                effRole == DeviceRole.PARENT
            }

            SectionHeader(
                title = stringResource(
                    if (isSelfMode) R.string.devices_list_controlled_self
                    else R.string.devices_list_controlled_minor
                )
            )
            if (childDevices.isEmpty()) {
                SurfaceCard {
                    Text(
                        stringResource(
                            if (isSelfMode) R.string.devices_list_empty_self
                            else R.string.devices_list_empty_minor
                        ),
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                val neverText = stringResource(R.string.devices_never)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    childDevices.forEach { dev ->
                        val isSelf = dev.deviceId == snapshot.deviceId
                        val lastSeen = if (dev.lastSeenAtMs > 0) timeFmt.format(Date(dev.lastSeenAtMs)) else neverText
                        SurfaceCard {
                            Column(modifier = Modifier.padding(bottom = 8.dp)) {
                                ListItem(
                                    leadingContent = {
                                        Icon(
                                            imageVector = Icons.Rounded.Phone,
                                            contentDescription = null,
                                            tint = if (isSelf) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    },
                                    headlineContent = {
                                        Text(
                                            if (isSelf) stringResource(R.string.common_this_suffix, dev.deviceName)
                                            else dev.deviceName,
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                    },
                                    supportingContent = {
                                        Text(
                                            stringResource(
                                                R.string.devices_last_contact,
                                                lastSeen,
                                                LimitEngine.formatDuration(dev.todaySeconds)
                                            ),
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    },
                                    trailingContent = {
                                        if (dev.revokedPermissions.isEmpty()) {
                                            StatusBadge(
                                                stringResource(R.string.devices_protected),
                                                ext.onSuccessContainer,
                                                ext.successContainer
                                            )
                                        } else {
                                            StatusBadge(
                                                pluralStringResource(
                                                    R.plurals.permissions_ko_badge,
                                                    dev.revokedPermissions.size,
                                                    dev.revokedPermissions.size
                                                ),
                                                MaterialTheme.colorScheme.onErrorContainer,
                                                MaterialTheme.colorScheme.errorContainer
                                            )
                                        }
                                    },
                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                                )

                                if (dev.revokedPermissions.isNotEmpty()) {
                                    Text(
                                        stringResource(
                                            R.string.devices_revoked_perms,
                                            dev.revokedPermissions.joinToString(", ")
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.padding(horizontal = 16.dp)
                                    )
                                }

                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    TextButton(
                                        onClick = { requirePin { renameTarget = dev.deviceId to dev.deviceName } },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) { Text(stringResource(R.string.common_rename)) }
                                    TextButton(
                                        onClick = { requirePin { removeTarget = dev } },
                                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text(
                                            stringResource(
                                                if (isSelf) R.string.common_unlink else R.string.common_remove
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (parentDevices.isNotEmpty()) {
                val neverText = stringResource(R.string.devices_never)
                SectionHeader(title = stringResource(R.string.devices_list_parent))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    parentDevices.forEach { dev ->
                        val isSelf = dev.deviceId == snapshot.deviceId
                        val lastSeen = if (dev.lastSeenAtMs > 0) timeFmt.format(Date(dev.lastSeenAtMs)) else neverText
                        SurfaceCard {
                            Column(modifier = Modifier.padding(bottom = 8.dp)) {
                                ListItem(
                                    leadingContent = {
                                        Icon(
                                            imageVector = Icons.Rounded.Phone,
                                            contentDescription = null,
                                            tint = if (isSelf) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    },
                                    headlineContent = {
                                        Text(
                                            if (isSelf) stringResource(R.string.common_this_suffix, dev.deviceName)
                                            else dev.deviceName,
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                    },
                                    supportingContent = {
                                        Text(
                                            stringResource(R.string.devices_last_contact_parent, lastSeen),
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    },
                                    trailingContent = {
                                        StatusBadge(
                                            stringResource(R.string.role_minor_parent_short),
                                            MaterialTheme.colorScheme.onPrimaryContainer,
                                            MaterialTheme.colorScheme.primaryContainer
                                        )
                                    },
                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                                )
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    TextButton(
                                        onClick = { requirePin { renameTarget = dev.deviceId to dev.deviceName } },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) { Text(stringResource(R.string.common_rename)) }
                                    TextButton(
                                        onClick = { requirePin { removeTarget = dev } },
                                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text(
                                            stringResource(
                                                if (isSelf) R.string.common_unlink else R.string.common_remove
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            OutlinedSectionCard {
                ListItem(
                    leadingContent = {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    },
                    headlineContent = {
                        Text(stringResource(R.string.devices_privacy_title), style = MaterialTheme.typography.titleSmall)
                    },
                    supportingContent = {
                        Text(
                            stringResource(R.string.devices_privacy_body),
                            style = MaterialTheme.typography.bodySmall
                        )
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )
            }

            Spacer(Modifier.height(8.dp))
        }
    }

    if (showRegenerateConfirm) {
        AlertDialog(
            onDismissRequest = { showRegenerateConfirm = false },
            containerColor = TempoTheme.extended.dialogContainer,
            title = { Text(stringResource(R.string.devices_regen_confirm_title)) },
            text = { Text(stringResource(R.string.devices_regen_confirm_msg)) },
            confirmButton = {
                Button(
                    onClick = {
                        showRegenerateConfirm = false
                        busy = true
                        scope.launch {
                            when (val r = repo.regenerateFamilyCode()) {
                                is ApiResult.Ok -> {
                                    revealedCode = null
                                    newCodeDialogValue = r.data
                                    onShowMessage(context.getString(R.string.devices_regen_done))
                                }
                                is ApiResult.Err -> {
                                    onShowMessage(UiStrings.authErrorMessage(context, r.code, r.message))
                                }
                            }
                            busy = false
                        }
                    }
                ) { Text(stringResource(R.string.devices_regen_action)) }
            },
            dismissButton = {
                TextButton(onClick = { showRegenerateConfirm = false }) { Text(stringResource(R.string.common_cancel)) }
            }
        )
    }

    newCodeDialogValue?.let { generatedCode ->
        AlertDialog(
            onDismissRequest = { newCodeDialogValue = null },
            containerColor = TempoTheme.extended.dialogContainer,
            title = { Text(stringResource(R.string.devices_save_code_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        stringResource(R.string.devices_save_code_msg),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = generatedCode,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        copyToClipboard(generatedCode)
                        newCodeDialogValue = null
                    }
                ) { Text(stringResource(R.string.devices_copy_and_close)) }
            },
            dismissButton = {
                TextButton(onClick = { newCodeDialogValue = null }) { Text(stringResource(R.string.common_close)) }
            }
        )
    }

    if (showSignOutConfirm) {
        AlertDialog(
            onDismissRequest = { showSignOutConfirm = false },
            containerColor = TempoTheme.extended.dialogContainer,
            icon = { Icon(Icons.Rounded.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text(stringResource(R.string.devices_sign_out_title)) },
            text = { Text(stringResource(R.string.devices_sign_out_msg)) },
            confirmButton = {
                Button(
                    onClick = {
                        showSignOutConfirm = false
                        revealedCode = null
                        editingServer = false
                        verifiedServerUrl = null
                        healthOk = false
                        healthMessage = null
                        busy = true
                        scope.launch {
                            repo.signOutCurrentDevice()
                            busy = false
                            onShowMessage(
                                context.getString(
                                    if (snapshot.deviceRole == DeviceRole.PARENT) {
                                        R.string.devices_signed_out_parent
                                    } else {
                                        R.string.devices_signed_out_local
                                    }
                                )
                            )
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) { Text(stringResource(R.string.common_sign_out)) }
            },
            dismissButton = {
                TextButton(onClick = { showSignOutConfirm = false }) { Text(stringResource(R.string.common_cancel)) }
            }
        )
    }

    renameTarget?.let { (devId, currentName) ->
        var newName by remember { mutableStateOf(currentName) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = TempoTheme.extended.dialogContainer,
            icon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
            title = { Text(stringResource(R.string.devices_rename_title)) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text(stringResource(R.string.devices_rename_label)) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        renameTarget = null
                        scope.launch {
                            when (val r = repo.renameRemoteDevice(devId, newName)) {
                                is ApiResult.Ok -> onShowMessage(context.getString(R.string.devices_rename_done))
                                is ApiResult.Err -> onShowMessage(context.getString(R.string.devices_rename_error, r.message))
                            }
                        }
                    }
                ) { Text(stringResource(R.string.common_save)) }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text(stringResource(R.string.common_cancel)) }
            }
        )
    }

    removeTarget?.let { dev ->
        AlertDialog(
            onDismissRequest = { removeTarget = null },
            containerColor = TempoTheme.extended.dialogContainer,
            icon = { Icon(Icons.Rounded.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text(stringResource(R.string.devices_remove_title, dev.deviceName)) },
            text = { Text(stringResource(R.string.devices_remove_msg)) },
            confirmButton = {
                Button(
                    onClick = {
                        removeTarget = null
                        scope.launch {
                            when (val r = repo.removeRemoteDevice(dev.deviceId)) {
                                is ApiResult.Ok -> onShowMessage(context.getString(R.string.devices_remove_done))
                                is ApiResult.Err -> onShowMessage(context.getString(R.string.devices_remove_error, r.message))
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) { Text(stringResource(R.string.common_remove)) }
            },
            dismissButton = {
                TextButton(onClick = { removeTarget = null }) { Text(stringResource(R.string.common_cancel)) }
            }
        )
    }
}

@Composable
private fun HealthStatusCard(ok: Boolean, message: String) {
    val ext = TempoTheme.extended
    val container = if (ok) ext.successContainer else MaterialTheme.colorScheme.errorContainer
    val onContainer = if (ok) ext.onSuccessContainer else MaterialTheme.colorScheme.onErrorContainer
    SurfaceCard(containerColor = container, contentColor = onContainer) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                contentDescription = stringResource(
                    if (ok) R.string.onb_server_verified_cd else R.string.onb_server_error_cd
                ),
                tint = if (ok) ext.success else MaterialTheme.colorScheme.error,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = onContainer,
                fontWeight = FontWeight.Medium
            )
        }
    }
}
