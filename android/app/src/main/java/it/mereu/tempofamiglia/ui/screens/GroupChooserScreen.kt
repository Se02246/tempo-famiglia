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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Share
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
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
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
import it.mereu.tempofamiglia.domain.AuthValidation
import it.mereu.tempofamiglia.domain.ManagedGroupSummary
import it.mereu.tempofamiglia.domain.UrlPolicy
import it.mereu.tempofamiglia.ui.UiStrings
import it.mereu.tempofamiglia.ui.components.ChildAvatar
import it.mereu.tempofamiglia.ui.components.StatusBadge
import it.mereu.tempofamiglia.ui.components.SurfaceCard
import it.mereu.tempofamiglia.ui.theme.TempoTheme
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupChooserScreen(
    groups: List<ManagedGroupSummary>,
    activeGroupId: String?,
    onSelectGroup: (ManagedGroupSummary) -> Unit,
    onAddGroup: () -> Unit
) {
    val timeFmt = remember { SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge
                    )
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
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.groups_chooser_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = stringResource(R.string.groups_chooser_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                groups.forEach { group ->
                    val isActive = group.id == activeGroupId
                    val syncText = if (group.lastSyncAtMs > 0L) {
                        stringResource(R.string.groups_last_sync, timeFmt.format(Date(group.lastSyncAtMs)))
                    } else {
                        stringResource(R.string.groups_never_synced)
                    }
                    SurfaceCard(
                        modifier = Modifier.clickable { onSelectGroup(group) },
                        border = BorderStroke(
                            width = if (isActive) 2.dp else 1.dp,
                            color = if (isActive) MaterialTheme.colorScheme.primary else TempoTheme.extended.cardBorder
                        )
                    ) {
                        ListItem(
                            leadingContent = {
                                ChildAvatar(name = group.label, colorHex = if (isActive) "#1A73E8" else "#4E5E7A", size = 44.dp)
                            },
                            headlineContent = {
                                Text(
                                    text = group.label,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            supportingContent = {
                                Column {
                                    Text(
                                        text = group.serverUrl,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = syncText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            },
                            trailingContent = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (isActive) {
                                        StatusBadge(
                                            text = stringResource(R.string.groups_active_badge),
                                            textColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                            backgroundColor = MaterialTheme.colorScheme.primaryContainer
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                        )
                    }
                }
            }

            Button(
                onClick = onAddGroup,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.groups_add_button))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupSwitcherBottomSheet(
    groups: List<ManagedGroupSummary>,
    activeGroupId: String?,
    onSelectGroup: (ManagedGroupSummary) -> Unit,
    onRenameGroup: (ManagedGroupSummary) -> Unit,
    onRemoveGroup: (ManagedGroupSummary) -> Unit,
    onAddGroup: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val timeFmt = remember { SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = TempoTheme.extended.sheetContainer,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.groups_switch_title),
                    style = MaterialTheme.typography.headlineSmall
                )
                Text(
                    text = stringResource(R.string.groups_switch_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            groups.forEachIndexed { idx, group ->
                val isActive = group.id == activeGroupId
                val syncText = if (group.lastSyncAtMs > 0L) {
                    stringResource(R.string.groups_last_sync, timeFmt.format(Date(group.lastSyncAtMs)))
                } else {
                    stringResource(R.string.groups_never_synced)
                }
                ListItem(
                    modifier = Modifier.clickable {
                        onSelectGroup(group)
                        onDismiss()
                    },
                    leadingContent = {
                        ChildAvatar(name = group.label, colorHex = if (isActive) "#1A73E8" else "#4E5E7A", size = 40.dp)
                    },
                    headlineContent = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = group.label,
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
                            text = "${group.serverUrl} · $syncText",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    trailingContent = {
                        Row {
                            IconButton(onClick = { onRenameGroup(group) }) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = stringResource(R.string.common_rename)
                                )
                            }
                            IconButton(onClick = { onRemoveGroup(group) }) {
                                Icon(
                                    imageVector = Icons.Rounded.Delete,
                                    contentDescription = stringResource(R.string.common_unlink),
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )
                if (idx < groups.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }

            Button(
                onClick = {
                    onDismiss()
                    onAddGroup()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.groups_add_button))
            }

            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .heightIn(min = 48.dp)
            ) {
                Text(stringResource(R.string.common_close))
            }
        }
    }
}

@Composable
fun AddGroupDialog(
    repo: AppRepository,
    defaultServerUrl: String,
    deviceName: String,
    onGroupAdded: (label: String, createdCode: String?) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ext = TempoTheme.extended

    val normalizedDefault = UrlPolicy.normalizeServerUrl(defaultServerUrl)
    var mode by remember { mutableIntStateOf(0) } // 0 = join existing, 1 = create new
    var serverUrlInput by remember { mutableStateOf(normalizedDefault) }
    var verifiedUrl by remember {
        mutableStateOf<String?>(if (normalizedDefault.isNotBlank() && UrlPolicy.validateServerUrlIssue(normalizedDefault) == null) normalizedDefault else null)
    }
    var checkingServer by remember { mutableStateOf(false) }
    var healthOk by remember { mutableStateOf(verifiedUrl != null) }
    var healthMessage by remember { mutableStateOf<String?>(null) }
    var groupLabel by remember { mutableStateOf("") }
    var familyCodeInput by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var createdCode by remember { mutableStateOf<String?>(null) }

    val normalizedInput = UrlPolicy.normalizeServerUrl(serverUrlInput)
    val urlIssue = if (serverUrlInput.isBlank()) null else UiStrings.urlValidationError(context, normalizedInput)
    val isServerVerified = verifiedUrl != null && verifiedUrl == normalizedInput

    if (createdCode != null) {
        val codeToShow = createdCode!!
        AlertDialog(
            onDismissRequest = {
                onGroupAdded(groupLabel.ifBlank { context.getString(R.string.groups_label_default) }, codeToShow)
                onDismiss()
            },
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
                        text = codeToShow,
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
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.onb_clipboard_group_code), codeToShow))
                        onGroupAdded(groupLabel.ifBlank { context.getString(R.string.groups_label_default) }, codeToShow)
                        onDismiss()
                    }
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.devices_copy_and_close))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        onGroupAdded(groupLabel.ifBlank { context.getString(R.string.groups_label_default) }, codeToShow)
                        onDismiss()
                    }
                ) { Text(stringResource(R.string.common_close)) }
            }
        )
        return
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = TempoTheme.extended.dialogContainer,
        title = { Text(stringResource(R.string.groups_add_dialog_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    stringResource(R.string.groups_add_dialog_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                val options = listOf(
                    0 to stringResource(R.string.groups_join_tab),
                    1 to stringResource(R.string.groups_create_tab)
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    options.forEachIndexed { index, (m, label) ->
                        SegmentedButton(
                            selected = mode == m,
                            onClick = {
                                mode = m
                                error = null
                            },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                    }
                }

                OutlinedTextField(
                    value = groupLabel,
                    onValueChange = { groupLabel = it },
                    label = { Text(stringResource(R.string.groups_label_input)) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = serverUrlInput,
                    onValueChange = {
                        serverUrlInput = it
                        error = null
                        if (UrlPolicy.normalizeServerUrl(it) != verifiedUrl) {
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
                    isError = urlIssue != null,
                    supportingText = {
                        Text(urlIssue ?: stringResource(R.string.onb_server_url_example, ServerDefaults.PLACEHOLDER_SERVER_URL))
                    },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                )

                if (!isServerVerified) {
                    FilledTonalButton(
                        onClick = {
                            val targetUrl = UrlPolicy.normalizeServerUrl(serverUrlInput)
                            serverUrlInput = targetUrl
                            val err = UiStrings.urlValidationError(context, targetUrl)
                            if (err != null) {
                                healthOk = false
                                healthMessage = err
                                return@FilledTonalButton
                            }
                            checkingServer = true
                            healthMessage = null
                            scope.launch {
                                when (val r = repo.checkServerHealth(targetUrl)) {
                                    is ApiResult.Ok -> {
                                        verifiedUrl = targetUrl
                                        healthOk = true
                                        healthMessage = UiStrings.healthOkMessage(context, r.data.app, r.data.version)
                                    }
                                    is ApiResult.Err -> {
                                        verifiedUrl = null
                                        healthOk = false
                                        healthMessage = UiStrings.healthErrorMessage(context, r.code, r.message)
                                    }
                                }
                                checkingServer = false
                            }
                        },
                        enabled = !checkingServer && !busy && serverUrlInput.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (checkingServer) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(
                            if (checkingServer) stringResource(R.string.onb_verifying_server)
                            else stringResource(R.string.onb_verify_server)
                        )
                    }
                }

                if (healthMessage != null) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (healthOk) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = if (healthOk) ext.success else MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = healthMessage!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (healthOk) ext.success else MaterialTheme.colorScheme.error
                        )
                    }
                }

                if (mode == 0) {
                    OutlinedTextField(
                        value = familyCodeInput,
                        onValueChange = {
                            familyCodeInput = it
                            error = null
                        },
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
                }

                if (error != null) {
                    Text(
                        text = error!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    error = null
                    val label = groupLabel.trim()
                    if (mode == 0) {
                        if (!AuthValidation.isValidFamilyCode(familyCodeInput)) {
                            error = context.getString(R.string.repo_err_invalid_group_code)
                            return@Button
                        }
                        busy = true
                        scope.launch {
                            when (val r = repo.joinFamily(normalizedInput, familyCodeInput, deviceName, groupLabel = label, addAsNewGroup = true)) {
                                is ApiResult.Ok -> {
                                    onGroupAdded(label.ifEmpty { r.data.config.childName }, null)
                                    onDismiss()
                                }
                                is ApiResult.Err -> {
                                    error = UiStrings.authErrorMessage(context, r.code, r.message)
                                }
                            }
                            busy = false
                        }
                    } else {
                        busy = true
                        scope.launch {
                            when (val r = repo.createFamily(normalizedInput, deviceName, groupLabel = label, useFreshConfig = true)) {
                                is ApiResult.Ok -> {
                                    val formatted = AuthValidation.formatFamilyCode(r.data.familyCode) ?: r.data.familyCode
                                    createdCode = formatted
                                }
                                is ApiResult.Err -> {
                                    error = UiStrings.authErrorMessage(context, r.code, r.message)
                                }
                            }
                            busy = false
                        }
                    }
                },
                enabled = !busy && !checkingServer && isServerVerified
            ) {
                Text(
                    when {
                        busy && mode == 0 -> stringResource(R.string.onb_connecting)
                        busy && mode == 1 -> stringResource(R.string.onb_creating_group)
                        mode == 0 -> stringResource(R.string.common_add)
                        else -> stringResource(R.string.groups_create_tab)
                    }
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) {
                Text(stringResource(R.string.common_cancel))
            }
        }
    )
}

@Composable
fun RenameGroupDialog(
    currentLabel: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(currentLabel) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TempoTheme.extended.dialogContainer,
        icon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
        title = { Text(stringResource(R.string.groups_rename_title)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.groups_rename_label)) },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleaned = name.trim()
                    if (cleaned.isNotEmpty()) onSave(cleaned)
                    onDismiss()
                }
            ) { Text(stringResource(R.string.common_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        }
    )
}

@Composable
fun RemoveGroupConfirmDialog(
    groupLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TempoTheme.extended.dialogContainer,
        icon = { Icon(Icons.Rounded.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
        title = { Text(stringResource(R.string.groups_remove_confirm_title, groupLabel)) },
        text = { Text(stringResource(R.string.groups_remove_confirm_msg)) },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm()
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) { Text(stringResource(R.string.common_unlink)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        }
    )
}
