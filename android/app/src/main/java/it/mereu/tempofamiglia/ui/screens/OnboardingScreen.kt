package it.mereu.tempofamiglia.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import it.mereu.tempofamiglia.R
import it.mereu.tempofamiglia.data.ApiResult
import it.mereu.tempofamiglia.data.AppRepository
import it.mereu.tempofamiglia.data.ServerDefaults
import it.mereu.tempofamiglia.domain.AuthValidation
import it.mereu.tempofamiglia.domain.DeviceRole
import it.mereu.tempofamiglia.domain.DeviceRolePolicy
import it.mereu.tempofamiglia.domain.PinCrypto
import it.mereu.tempofamiglia.domain.SeedDefaults
import it.mereu.tempofamiglia.domain.ServerGuideInfo
import it.mereu.tempofamiglia.domain.StepNavState
import it.mereu.tempofamiglia.domain.UrlPolicy
import it.mereu.tempofamiglia.domain.UsageMode
import it.mereu.tempofamiglia.ui.UiStrings
import it.mereu.tempofamiglia.ui.components.ChildAvatar
import it.mereu.tempofamiglia.ui.components.ElevatedHeroCard
import it.mereu.tempofamiglia.ui.components.PersonalServerBenefitsCard
import it.mereu.tempofamiglia.ui.components.PredictiveBackEffect
import it.mereu.tempofamiglia.ui.components.StatusBadge
import it.mereu.tempofamiglia.ui.components.SurfaceCard
import it.mereu.tempofamiglia.ui.components.predictiveBackOffset
import it.mereu.tempofamiglia.ui.components.pushPopContentTransform
import it.mereu.tempofamiglia.ui.components.rememberPredictiveBackState
import it.mereu.tempofamiglia.ui.theme.TempoTheme
import it.mereu.tempofamiglia.ui.theme.parseHexColor
import kotlinx.coroutines.launch

private enum class OnboardingStep {
    WHO,
    MINOR_ROLE,
    PROFILE,
    PIN,
    SERVER,
    JOIN_CODE,
    CREATED_CODE
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardingScreen(
    repo: AppRepository,
    onCompleted: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snap = repo.state.value
    val ext = TempoTheme.extended

    var stepState by remember { mutableStateOf(StepNavState(listOf(OnboardingStep.WHO))) }
    val predictiveBackState = rememberPredictiveBackState()

    var selectedUsageMode by remember { mutableStateOf<UsageMode?>(null) }
    var selectedRole by remember { mutableStateOf<DeviceRole?>(null) }
    var profileName by remember { mutableStateOf(snap.config.childName) }
    var avatarColor by remember { mutableStateOf(snap.config.avatarColorHex) }
    var deviceName by remember { mutableStateOf(snap.deviceName) }
    var pin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var skippedPin by remember { mutableStateOf(false) }
    var serverUrlInput by remember { mutableStateOf(snap.serverUrl) }
    var verifiedServerUrl by remember { mutableStateOf<String?>(null) }
    var checkingServer by remember { mutableStateOf(false) }
    var healthOk by remember { mutableStateOf(false) }
    var healthMessage by remember { mutableStateOf<String?>(null) }
    var createdServerUrl by remember { mutableStateOf("") }
    var familyCodeInput by remember { mutableStateOf("") }
    var groupLabelInput by remember { mutableStateOf("") }
    var createdFamilyCode by remember { mutableStateOf<String?>(null) }
    var copiedFeedback by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val activeUsageMode = selectedUsageMode ?: UsageMode.MINOR
    val activeRole = selectedRole ?: DeviceRole.CHILD
    val isSelfMode = activeUsageMode == UsageMode.SELF && activeRole == DeviceRole.CHILD
    val isParentMode = activeRole == DeviceRole.PARENT

    val normalizedServerUrl = UrlPolicy.normalizeServerUrl(serverUrlInput)
    val serverValidationError = if (serverUrlInput.isBlank()) null else UiStrings.urlValidationError(context, normalizedServerUrl)
    val isServerVerified = verifiedServerUrl != null && verifiedServerUrl == normalizedServerUrl

    fun copyToClipboard(text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.onb_clipboard_group_code), text))
        copiedFeedback = true
    }

    fun validatePinInputs(): Boolean {
        if (!PinCrypto.isValidPinFormat(pin)) {
            error = context.getString(R.string.pin_err_format)
            return false
        }
        if (pin != confirmPin) {
            error = context.getString(R.string.pin_err_mismatch)
            return false
        }
        return true
    }

    fun persistModeRolePinAndDevice(): Boolean {
        val cleanDevice = deviceName.trim().ifEmpty { snap.deviceName }
        if (isSelfMode && skippedPin) {
            repo.store.clearPin()
        } else {
            if (!validatePinInputs()) return false
            repo.store.setPin(pin)
        }
        repo.setUsageModeAndRole(activeUsageMode, activeRole, applyServiceState = false)
        repo.store.setDeviceName(cleanDevice)
        return true
    }

    fun persistProfileModeRolePin(): Boolean {
        if (!persistModeRolePinAndDevice()) return false
        val fallback = if (isSelfMode) {
            context.getString(R.string.common_profile_default_self)
        } else {
            context.getString(R.string.common_profile_default_minor)
        }
        val cleanName = profileName.trim().ifEmpty { fallback }
        repo.updateProfile(cleanName, avatarColor, snap.config.warningThresholdMinutes)
        return true
    }

    val currentStep = stepState.current

    PredictiveBackEffect(
        enabled = stepState.canGoBack && !busy,
        currentRouteKey = currentStep,
        state = predictiveBackState,
        onBackCommitted = {
            error = null
            stepState = stepState.pop()
        }
    )

    val topBarTitle = stringResource(
        when (currentStep) {
            OnboardingStep.WHO -> R.string.onb_title_who
            OnboardingStep.MINOR_ROLE -> R.string.onb_title_minor_role
            OnboardingStep.PROFILE -> when {
                isParentMode -> R.string.onb_title_profile_parent
                isSelfMode -> R.string.onb_title_profile_self
                else -> R.string.onb_title_profile_minor
            }
            OnboardingStep.PIN -> if (isSelfMode) R.string.onb_title_pin_self else R.string.onb_title_pin_minor
            OnboardingStep.SERVER -> R.string.onb_title_server
            OnboardingStep.JOIN_CODE -> R.string.onb_title_join
            OnboardingStep.CREATED_CODE -> R.string.onb_title_created
        }
    )
    val stepBadge = when (currentStep) {
        OnboardingStep.WHO, OnboardingStep.MINOR_ROLE -> "1/4"
        OnboardingStep.PROFILE -> "2/4"
        OnboardingStep.PIN -> "3/4"
        OnboardingStep.SERVER, OnboardingStep.JOIN_CODE -> "4/4"
        OnboardingStep.CREATED_CODE -> null
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = topBarTitle,
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                navigationIcon = {
                    if (stepState.canGoBack) {
                        IconButton(
                            onClick = {
                                if (!busy) {
                                    error = null
                                    stepState = stepState.pop()
                                }
                            },
                            enabled = !busy
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.common_back)
                            )
                        }
                    }
                },
                actions = {
                    if (stepBadge != null) {
                        StatusBadge(
                            text = stepBadge,
                            textColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            backgroundColor = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.padding(end = 12.dp)
                        )
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            AnimatedContent(
                targetState = stepState,
                contentKey = { it.current },
                transitionSpec = {
                    pushPopContentTransform(
                        direction = targetState.direction,
                        targetZIndex = targetState.zIndex
                    )
                },
                label = "onboarding_step_transition"
            ) { pageState ->
                val step = pageState.current
                val isActiveStep = step == currentStep
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .predictiveBackOffset(
                            state = predictiveBackState,
                            routeKey = step,
                            isActiveRoute = isActiveStep
                        )
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    when (step) {
                        OnboardingStep.WHO -> {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = stringResource(R.string.onb_who_heading),
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                Text(
                                    text = stringResource(R.string.onb_who_subtitle),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            RoleChoiceCard(
                                title = stringResource(R.string.onb_who_self_title),
                                badge = stringResource(R.string.onb_who_self_badge),
                                description = stringResource(R.string.onb_who_self_desc),
                                icon = Icons.Rounded.Person,
                                selected = selectedUsageMode == UsageMode.SELF,
                                onClick = {
                                    selectedUsageMode = UsageMode.SELF
                                    selectedRole = DeviceRole.CHILD
                                    profileName = context.getString(R.string.common_profile_default_self)
                                    error = null
                                }
                            )

                            RoleChoiceCard(
                                title = stringResource(R.string.onb_who_minor_title),
                                badge = stringResource(R.string.onb_who_minor_badge),
                                description = stringResource(R.string.onb_who_minor_desc),
                                icon = Icons.Rounded.Phone,
                                selected = selectedUsageMode == UsageMode.MINOR,
                                onClick = {
                                    selectedUsageMode = UsageMode.MINOR
                                    skippedPin = false
                                    profileName = context.getString(R.string.common_profile_default_minor)
                                    error = null
                                }
                            )

                            SurfaceCard(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ) {
                                Row(
                                    modifier = Modifier.padding(16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Info,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            text = stringResource(R.string.onb_who_info_title),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                        Text(
                                            text = stringResource(R.string.onb_who_info_desc),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                }
                            }

                            Button(
                                onClick = {
                                    error = null
                                    when (selectedUsageMode) {
                                        UsageMode.SELF -> {
                                            selectedRole = DeviceRole.CHILD
                                            stepState = stepState.push(OnboardingStep.PROFILE)
                                        }
                                        UsageMode.MINOR -> {
                                            stepState = stepState.push(OnboardingStep.MINOR_ROLE)
                                        }
                                        null -> Unit
                                    }
                                },
                                enabled = selectedUsageMode != null,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                            ) {
                                Text(stringResource(R.string.common_continue))
                            }
                        }

                        OnboardingStep.MINOR_ROLE -> {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = stringResource(R.string.onb_minor_heading),
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                Text(
                                    text = stringResource(R.string.onb_minor_subtitle),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            RoleChoiceCard(
                                title = stringResource(R.string.role_minor_child_label),
                                badge = stringResource(R.string.onb_badge_controlled),
                                description = stringResource(R.string.onb_child_desc),
                                icon = Icons.Rounded.Phone,
                                selected = selectedRole == DeviceRole.CHILD,
                                onClick = {
                                    selectedRole = DeviceRole.CHILD
                                    error = null
                                }
                            )

                            RoleChoiceCard(
                                title = stringResource(R.string.role_minor_parent_label),
                                badge = stringResource(R.string.onb_badge_remote),
                                description = stringResource(R.string.onb_parent_desc),
                                icon = Icons.Rounded.Person,
                                selected = selectedRole == DeviceRole.PARENT,
                                onClick = {
                                    selectedRole = DeviceRole.PARENT
                                    error = null
                                }
                            )

                            Button(
                                onClick = {
                                    error = null
                                    if (selectedRole != null) {
                                        stepState = stepState.push(OnboardingStep.PROFILE)
                                    }
                                },
                                enabled = selectedRole != null,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                            ) {
                                Text(stringResource(R.string.common_continue))
                            }
                        }

                        OnboardingStep.PROFILE -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                ChildAvatar(name = profileName.ifBlank { "P" }, colorHex = avatarColor, size = 56.dp)
                                Spacer(Modifier.width(16.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = UiStrings.usageRoleLabel(context, activeUsageMode, activeRole),
                                        style = MaterialTheme.typography.headlineSmall,
                                        color = MaterialTheme.colorScheme.onBackground
                                    )
                                    Text(
                                        text = stringResource(
                                            when {
                                                isParentMode -> R.string.onb_profile_sub_parent
                                                isSelfMode -> R.string.onb_profile_sub_self
                                                else -> R.string.onb_profile_sub_child
                                            }
                                        ),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            SurfaceCard(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ) {
                                Row(
                                    modifier = Modifier.padding(16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Info,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            text = stringResource(
                                                if (isParentMode) R.string.onb_profile_info_title_parent
                                                else R.string.onb_profile_info_title_sync
                                            ),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                        Text(
                                            text = stringResource(
                                                when {
                                                    isParentMode -> R.string.onb_profile_info_desc_parent
                                                    isSelfMode -> R.string.onb_profile_info_desc_self
                                                    else -> R.string.onb_profile_info_desc_child
                                                }
                                            ),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                }
                            }

                            SurfaceCard {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        StatusBadge(
                                            text = "2",
                                            textColor = MaterialTheme.colorScheme.onPrimary,
                                            backgroundColor = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = stringResource(R.string.onb_profile_card_title),
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                    }
                                    OutlinedTextField(
                                        value = profileName,
                                        onValueChange = { profileName = it },
                                        label = {
                                            Text(
                                                stringResource(
                                                    if (isSelfMode) R.string.onb_profile_name_self
                                                    else R.string.onb_profile_name_minor
                                                )
                                            )
                                        },
                                        singleLine = true,
                                        shape = MaterialTheme.shapes.medium,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedTextField(
                                        value = deviceName,
                                        onValueChange = { deviceName = it },
                                        label = {
                                            Text(
                                                stringResource(
                                                    when {
                                                        isParentMode -> R.string.onb_device_name_parent
                                                        isSelfMode -> R.string.onb_device_name_self
                                                        else -> R.string.onb_device_name_child
                                                    }
                                                )
                                            )
                                        },
                                        singleLine = true,
                                        shape = MaterialTheme.shapes.medium,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Text(
                                        text = stringResource(R.string.onb_avatar_color),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        SeedDefaults.CATEGORY_COLORS.take(6).forEachIndexed { idx, hex ->
                                            val selected = hex == avatarColor
                                            val colorCd = stringResource(R.string.common_avatar_color_cd, idx + 1)
                                            Box(
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .clip(CircleShape)
                                                    .clickable { avatarColor = hex }
                                                    .semantics { contentDescription = colorCd },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(36.dp)
                                                        .clip(CircleShape)
                                                        .background(parseHexColor(hex))
                                                        .border(
                                                            width = if (selected) 2.5.dp else 0.dp,
                                                            color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                                            shape = CircleShape
                                                        ),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    if (selected) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Check,
                                                            contentDescription = stringResource(R.string.common_selected),
                                                            tint = Color.White,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            Button(
                                onClick = {
                                    error = null
                                    stepState = stepState.push(OnboardingStep.PIN)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                            ) {
                                Text(stringResource(R.string.common_continue))
                            }
                        }

                        OnboardingStep.PIN -> {
                            SurfaceCard {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        StatusBadge(
                                            text = "3",
                                            textColor = MaterialTheme.colorScheme.onPrimary,
                                            backgroundColor = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = stringResource(
                                                if (isSelfMode) R.string.onb_pin_card_title_self
                                                else R.string.onb_pin_card_title_minor
                                            ),
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                    }
                                    Text(
                                        text = stringResource(
                                            if (isSelfMode) R.string.onb_pin_card_desc_self
                                            else R.string.onb_pin_card_desc_minor
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    OutlinedTextField(
                                        value = pin,
                                        onValueChange = {
                                            if (it.length <= 6 && it.all(Char::isDigit)) {
                                                pin = it
                                                error = null
                                            }
                                        },
                                        label = { Text(stringResource(R.string.onb_pin_choose)) },
                                        visualTransformation = PasswordVisualTransformation(),
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                        singleLine = true,
                                        shape = MaterialTheme.shapes.medium,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedTextField(
                                        value = confirmPin,
                                        onValueChange = {
                                            if (it.length <= 6 && it.all(Char::isDigit)) {
                                                confirmPin = it
                                                error = null
                                            }
                                        },
                                        label = { Text(stringResource(R.string.onb_pin_confirm)) },
                                        visualTransformation = PasswordVisualTransformation(),
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                        singleLine = true,
                                        shape = MaterialTheme.shapes.medium,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }

                            if (error != null) {
                                SurfaceCard(
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                                ) {
                                    Text(
                                        text = error!!,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.padding(14.dp)
                                    )
                                }
                            }

                            Button(
                                onClick = {
                                    error = null
                                    if (validatePinInputs()) {
                                        skippedPin = false
                                        stepState = stepState.push(OnboardingStep.SERVER)
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                            ) {
                                Text(
                                    stringResource(
                                        if (isSelfMode) R.string.onb_pin_continue_with
                                        else R.string.common_continue
                                    )
                                )
                            }

                            if (isSelfMode) {
                                OutlinedButton(
                                    onClick = {
                                        error = null
                                        skippedPin = true
                                        pin = ""
                                        confirmPin = ""
                                        stepState = stepState.push(OnboardingStep.SERVER)
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                ) {
                                    Text(stringResource(R.string.onb_pin_skip_self))
                                }
                            }
                        }

                        OnboardingStep.SERVER -> {
                            PersonalServerBenefitsCard(
                                enabled = !busy,
                                showLocalModeNote = DeviceRolePolicy.allowsLocalMode(activeRole),
                                onOpenGuideFailed = {
                                    error = context.getString(R.string.server_no_browser_error, ServerGuideInfo.GUIDE_URL)
                                }
                            )

                            SurfaceCard {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        StatusBadge(
                                            text = "4",
                                            textColor = MaterialTheme.colorScheme.onPrimary,
                                            backgroundColor = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = stringResource(R.string.onb_server_card_title),
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                    }
                                    Text(
                                        text = stringResource(R.string.server_explanation),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )

                                    OutlinedTextField(
                                        value = serverUrlInput,
                                        onValueChange = {
                                            serverUrlInput = it
                                            error = null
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
                                        isError = serverValidationError != null,
                                        supportingText = {
                                            Text(
                                                serverValidationError
                                                    ?: stringResource(R.string.onb_server_url_example, ServerDefaults.PLACEHOLDER_SERVER_URL)
                                            )
                                        },
                                        singleLine = true,
                                        shape = MaterialTheme.shapes.medium,
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    FilledTonalButton(
                                        onClick = {
                                            error = null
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
                                        enabled = !busy && !checkingServer && serverUrlInput.isNotBlank(),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                    ) {
                                        if (checkingServer) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(18.dp),
                                                strokeWidth = 2.dp
                                            )
                                            Spacer(Modifier.width(8.dp))
                                        }
                                        Text(
                                            stringResource(
                                                if (checkingServer) R.string.onb_verifying_server
                                                else R.string.onb_verify_server
                                            )
                                        )
                                    }

                                    if (healthMessage != null) {
                                        val container = if (healthOk) ext.successContainer else MaterialTheme.colorScheme.errorContainer
                                        val onContainer = if (healthOk) ext.onSuccessContainer else MaterialTheme.colorScheme.onErrorContainer
                                        SurfaceCard(containerColor = container, contentColor = onContainer) {
                                            Row(
                                                modifier = Modifier.padding(12.dp),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = if (healthOk) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                                                    contentDescription = stringResource(
                                                        if (healthOk) R.string.onb_server_verified_cd
                                                        else R.string.onb_server_error_cd
                                                    ),
                                                    tint = if (healthOk) ext.success else MaterialTheme.colorScheme.error,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                                Text(
                                                    text = healthMessage!!,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = onContainer,
                                                    fontWeight = FontWeight.Medium
                                                )
                                            }
                                        }
                                    }

                                    if (!isServerVerified) {
                                        Text(
                                            text = stringResource(R.string.onb_verify_first_hint),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    Button(
                                        onClick = {
                                            error = null
                                            if (!persistProfileModeRolePin()) return@Button
                                            val cleanDevice = deviceName.trim().ifEmpty { snap.deviceName }
                                            val targetUrl = normalizedServerUrl
                                            val lbl = profileName.trim()
                                            busy = true
                                            scope.launch {
                                                when (val r = repo.createFamily(targetUrl, cleanDevice, groupLabel = lbl)) {
                                                    is ApiResult.Ok -> {
                                                        val formatted = AuthValidation.formatFamilyCode(r.data.familyCode)
                                                            ?: r.data.familyCode
                                                        createdServerUrl = targetUrl
                                                        createdFamilyCode = formatted
                                                        stepState = stepState.replaceRoot(OnboardingStep.CREATED_CODE)
                                                    }
                                                    is ApiResult.Err -> {
                                                        error = UiStrings.authErrorMessage(context, r.code, r.message)
                                                    }
                                                }
                                                busy = false
                                            }
                                        },
                                        enabled = !busy && !checkingServer && isServerVerified,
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

                                    FilledTonalButton(
                                        onClick = {
                                            error = null
                                            groupLabelInput = profileName
                                            stepState = stepState.push(OnboardingStep.JOIN_CODE)
                                        },
                                        enabled = !busy && !checkingServer && isServerVerified,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                    ) {
                                        Text(stringResource(R.string.onb_join_group_btn))
                                    }
                                }
                            }

                            if (error != null) {
                                SurfaceCard(
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                                ) {
                                    Text(
                                        text = error!!,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.padding(14.dp)
                                    )
                                }
                            }

                            if (DeviceRolePolicy.allowsLocalMode(activeRole)) {
                                OutlinedButton(
                                    onClick = {
                                        error = null
                                        if (persistProfileModeRolePin()) {
                                            repo.store.setFirstRunCompleted(true)
                                            onCompleted()
                                        }
                                    },
                                    enabled = !busy,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                ) {
                                    Text(stringResource(R.string.onb_use_local_btn))
                                }
                            } else {
                                SurfaceCard(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Info,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = stringResource(R.string.onb_parent_requires_server),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        OnboardingStep.JOIN_CODE -> {
                            SurfaceCard {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.onb_join_title),
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = stringResource(R.string.onb_join_verified_server, normalizedServerUrl),
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    OutlinedTextField(
                                        value = groupLabelInput,
                                        onValueChange = { groupLabelInput = it },
                                        label = { Text(stringResource(R.string.onb_group_name_optional)) },
                                        singleLine = true,
                                        shape = MaterialTheme.shapes.medium,
                                        modifier = Modifier.fillMaxWidth()
                                    )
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
                                    Button(
                                        onClick = {
                                            error = null
                                            if (!persistModeRolePinAndDevice()) return@Button
                                            if (!AuthValidation.isValidFamilyCode(familyCodeInput)) {
                                                error = context.getString(R.string.repo_err_invalid_group_code)
                                                return@Button
                                            }
                                            val cleanDevice = deviceName.trim().ifEmpty { snap.deviceName }
                                            val targetUrl = normalizedServerUrl
                                            busy = true
                                            scope.launch {
                                                when (
                                                    val r = repo.joinFamily(
                                                        serverUrl = targetUrl,
                                                        rawFamilyCode = familyCodeInput,
                                                        deviceName = cleanDevice,
                                                        groupLabel = groupLabelInput.trim()
                                                    )
                                                ) {
                                                    is ApiResult.Ok -> {
                                                        repo.store.setFirstRunCompleted(true)
                                                        onCompleted()
                                                    }
                                                    is ApiResult.Err -> {
                                                        error = UiStrings.authErrorMessage(context, r.code, r.message)
                                                    }
                                                }
                                                busy = false
                                            }
                                        },
                                        enabled = !busy && !checkingServer && isServerVerified,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(52.dp)
                                    ) {
                                        Text(
                                            stringResource(
                                                if (busy) R.string.onb_connecting
                                                else R.string.onb_connect_device
                                            )
                                        )
                                    }
                                    TextButton(
                                        onClick = {
                                            error = null
                                            stepState = stepState.pop()
                                        },
                                        enabled = !busy,
                                        modifier = Modifier
                                            .align(Alignment.CenterHorizontally)
                                            .heightIn(min = 48.dp)
                                    ) {
                                        Text(stringResource(R.string.onb_go_back))
                                    }
                                }
                            }

                            if (error != null) {
                                SurfaceCard(
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                                ) {
                                    Text(
                                        text = error!!,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.padding(14.dp)
                                    )
                                }
                            }
                        }

                        OnboardingStep.CREATED_CODE -> {
                            val justCreated = createdFamilyCode.orEmpty()
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Spacer(Modifier.height(8.dp))
                                ChildAvatar(name = profileName.ifBlank { "P" }, colorHex = avatarColor, size = 64.dp)
                                Text(
                                    text = stringResource(R.string.onb_created_heading),
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                Text(
                                    text = stringResource(R.string.onb_created_subtitle),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )

                                ElevatedHeroCard(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(24.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.onb_created_code_label),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                        Text(
                                            text = justCreated,
                                            style = MaterialTheme.typography.headlineSmall.copy(
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            textAlign = TextAlign.Center
                                        )
                                        if (createdServerUrl.isNotBlank()) {
                                            Text(
                                                text = stringResource(R.string.onb_created_server_label, createdServerUrl),
                                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                        FilledTonalButton(
                                            onClick = { copyToClipboard(justCreated) },
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (copiedFeedback) Icons.Rounded.Check else Icons.Rounded.Share,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                stringResource(
                                                    if (copiedFeedback) R.string.onb_code_copied
                                                    else R.string.onb_copy_code
                                                )
                                            )
                                        }
                                    }
                                }

                                SurfaceCard(
                                    containerColor = ext.warningContainer,
                                    contentColor = ext.onWarningContainer
                                ) {
                                    Row(
                                        modifier = Modifier.padding(16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Warning,
                                            contentDescription = null,
                                            tint = ext.warning
                                        )
                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text(
                                                text = stringResource(R.string.onb_created_warn_title),
                                                style = MaterialTheme.typography.titleSmall,
                                                color = ext.onWarningContainer
                                            )
                                            Text(
                                                text = stringResource(R.string.onb_created_warn_desc),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = ext.onWarningContainer
                                            )
                                        }
                                    }
                                }

                                Spacer(Modifier.height(4.dp))
                                Button(
                                    onClick = {
                                        repo.store.setFirstRunCompleted(true)
                                        onCompleted()
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(52.dp)
                                ) {
                                    Text(stringResource(R.string.onb_created_done_btn))
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}

@Composable
private fun RoleChoiceCard(
    title: String,
    badge: String,
    description: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit
) {
    val ext = TempoTheme.extended
    val container = if (selected) MaterialTheme.colorScheme.primaryContainer else ext.cardContainer
    val onContainer = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    val border = BorderStroke(
        width = if (selected) 2.dp else 1.dp,
        color = if (selected) MaterialTheme.colorScheme.primary else ext.cardBorder
    )
    SurfaceCard(
        modifier = Modifier.clickable(onClick = onClick),
        containerColor = container,
        contentColor = onContainer,
        border = border
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(
                            if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.primaryContainer
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (selected) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = onContainer
                    )
                    StatusBadge(
                        text = badge,
                        textColor = if (selected) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onPrimaryContainer,
                        backgroundColor = if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.primaryContainer
                    )
                }
                if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = stringResource(R.string.common_selected),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = if (selected) onContainer.copy(alpha = 0.9f) else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
