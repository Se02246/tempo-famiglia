package it.mereu.tempofamiglia.domain

data class ManagedGroup(
    val id: String,
    val label: String,
    val serverUrl: String,
    val familyId: String,
    val deviceId: String,
    val encryptedToken: String = "",
    val encryptedFamilyCode: String = "",
    val lastSyncAtMs: Long = 0L,
    val lastConfigPushedAtMs: Long = 0L
)

data class ManagedGroupSummary(
    val id: String,
    val label: String,
    val serverUrl: String,
    val familyId: String,
    val lastSyncAtMs: Long = 0L
)

data class GroupRegistryState(
    val groups: List<ManagedGroup> = emptyList(),
    val activeGroupId: String? = null
) {
    val activeGroup: ManagedGroup?
        get() = activeGroupId?.let { id -> groups.firstOrNull { it.id == id } } ?: groups.firstOrNull()
}

object GroupRegistry {

    fun safeGroupId(raw: String): String =
        raw.trim().replace(Regex("[^a-zA-Z0-9_-]"), "_").take(80).ifEmpty { "grp_default" }

    fun buildGroupId(serverUrl: String, familyId: String): String {
        val cleanUrl = serverUrl.trim().trimEnd('/').lowercase()
            .replace(Regex("^https?://"), "")
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(32)
        val cleanFam = safeGroupId(familyId).take(32)
        return safeGroupId("grp_${cleanUrl}_$cleanFam")
    }

    fun addOrUpdateGroup(
        state: GroupRegistryState,
        group: ManagedGroup,
        setActive: Boolean = true
    ): GroupRegistryState {
        val normUrl = group.serverUrl.trim().trimEnd('/').lowercase()
        val cleanLabel = group.label.trim().take(48).ifEmpty { group.familyId.take(24).ifEmpty { "Gruppo" } }
        val existingIdx = state.groups.indexOfFirst {
            it.id == group.id ||
                (it.serverUrl.trim().trimEnd('/').lowercase() == normUrl && it.familyId == group.familyId && group.familyId.isNotBlank())
        }
        val nextList = if (existingIdx >= 0) {
            val prev = state.groups[existingIdx]
            val merged = group.copy(
                id = prev.id,
                label = group.label.trim().take(48).ifEmpty { prev.label },
                encryptedToken = group.encryptedToken.ifBlank { prev.encryptedToken },
                encryptedFamilyCode = group.encryptedFamilyCode.ifBlank { prev.encryptedFamilyCode },
                lastSyncAtMs = if (group.lastSyncAtMs > 0L) group.lastSyncAtMs else prev.lastSyncAtMs,
                lastConfigPushedAtMs = if (group.lastConfigPushedAtMs > 0L) group.lastConfigPushedAtMs else prev.lastConfigPushedAtMs
            )
            state.groups.toMutableList().apply { set(existingIdx, merged) }
        } else {
            state.groups + group.copy(label = cleanLabel)
        }
        val resolvedId = if (existingIdx >= 0) state.groups[existingIdx].id else group.id
        val nextActiveId = when {
            setActive -> resolvedId
            state.activeGroupId != null && nextList.any { it.id == state.activeGroupId } -> state.activeGroupId
            else -> resolvedId
        }
        return GroupRegistryState(groups = nextList, activeGroupId = nextActiveId)
    }

    fun switchActiveGroup(state: GroupRegistryState, groupId: String): GroupRegistryState {
        if (state.groups.none { it.id == groupId }) return state
        return state.copy(activeGroupId = groupId)
    }

    fun renameGroup(state: GroupRegistryState, groupId: String, newLabel: String): GroupRegistryState {
        val cleaned = newLabel.trim().take(48)
        if (cleaned.isEmpty()) return state
        val next = state.groups.map {
            if (it.id == groupId) it.copy(label = cleaned) else it
        }
        return state.copy(groups = next)
    }

    fun removeGroup(state: GroupRegistryState, groupId: String): GroupRegistryState {
        val next = state.groups.filterNot { it.id == groupId }
        val nextActive = when {
            next.isEmpty() -> null
            state.activeGroupId == groupId -> next.first().id
            next.any { it.id == state.activeGroupId } -> state.activeGroupId
            else -> next.first().id
        }
        return GroupRegistryState(groups = next, activeGroupId = nextActive)
    }

    fun enforceSingleGroupForControlled(state: GroupRegistryState, role: DeviceRole): GroupRegistryState {
        if (role != DeviceRole.CHILD || state.groups.size <= 1) return state
        val keep = state.activeGroup ?: return GroupRegistryState()
        return GroupRegistryState(groups = listOf(keep), activeGroupId = keep.id)
    }

    fun shouldShowGroupChooserOnLaunch(
        role: DeviceRole,
        groupCount: Int,
        dismissedInSession: Boolean
    ): Boolean = role == DeviceRole.PARENT && groupCount >= 2 && !dismissedInSession
}
