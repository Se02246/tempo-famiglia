package it.mereu.tempofamiglia.domain

enum class UsageMode(val storageKey: String) {
    SELF("self"),
    MINOR("minor");

    companion object {
        fun fromStorageKey(raw: String?): UsageMode =
            if (raw?.trim()?.equals("self", ignoreCase = true) == true) SELF else MINOR
    }
}

enum class DeviceRole(val storageKey: String) {
    CHILD("child"),
    PARENT("parent");

    companion object {
        fun fromStorageKey(raw: String?): DeviceRole =
            if (raw?.trim()?.equals("parent", ignoreCase = true) == true) PARENT else CHILD
    }
}

object DeviceRolePolicy {
    fun shouldRunMonitoringService(role: DeviceRole, isFirstRunCompleted: Boolean): Boolean =
        isFirstRunCompleted && role == DeviceRole.CHILD

    fun allowsLocalMode(role: DeviceRole): Boolean =
        role == DeviceRole.CHILD

    fun requiresServer(role: DeviceRole): Boolean =
        role == DeviceRole.PARENT

    fun showsPermissionsUi(role: DeviceRole): Boolean =
        role == DeviceRole.CHILD

    fun shouldRecordUsage(role: DeviceRole): Boolean =
        role == DeviceRole.CHILD

    fun shouldPushUsageDeltas(role: DeviceRole): Boolean =
        role == DeviceRole.CHILD

    fun shouldShowCurrentDeviceLimitCard(role: DeviceRole): Boolean =
        role == DeviceRole.CHILD

    fun isPinOptional(usageMode: UsageMode): Boolean =
        usageMode == UsageMode.SELF

    fun requiresOnboarding(
        isFirstRunCompleted: Boolean,
        usageMode: UsageMode,
        hasPin: Boolean
    ): Boolean = !isFirstRunCompleted || (usageMode == UsageMode.MINOR && !hasPin)

    fun canManageMultipleGroups(role: DeviceRole): Boolean =
        role == DeviceRole.PARENT

    fun roleLabel(role: DeviceRole): String = when (role) {
        DeviceRole.CHILD -> "Dispositivo del minore"
        DeviceRole.PARENT -> "Dispositivo del genitore"
    }

    fun roleShortLabel(role: DeviceRole): String = when (role) {
        DeviceRole.CHILD -> "Minore"
        DeviceRole.PARENT -> "Genitore"
    }
}
