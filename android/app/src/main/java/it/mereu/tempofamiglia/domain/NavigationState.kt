package it.mereu.tempofamiglia.domain

/**
 * Direzione della transizione di navigazione per animazioni push/pop stile iOS.
 */
enum class TransitionDirection {
    PUSH,
    POP,
    NONE
}

/**
 * Sezioni dettaglio dedicate della schermata Controlli.
 */
enum class ControlsSection {
    GLOBAL_LIMIT,
    DEVICE_LIMIT,
    CATEGORIES,
    DOWNTIME,
    EXTRA_TIME,
    PROFILE_PIN,
    GROUPS_SERVER
}

/**
 * Stato puro di navigazione principale (tab + stack di dettaglio statistiche).
 * Indipendente da Compose così da poter essere testato sulla JVM.
 */
data class MainNavState<T>(
    val tabIndex: Int = 0,
    val detailStack: List<T> = emptyList(),
    val direction: TransitionDirection = TransitionDirection.NONE,
    val zIndex: Float = 0f
) {
    val currentDetail: T?
        get() = detailStack.lastOrNull()

    val canGoBack: Boolean
        get() = detailStack.isNotEmpty() || tabIndex != 0

    fun selectTab(newTabIndex: Int): MainNavState<T> {
        if (newTabIndex == tabIndex) {
            return if (detailStack.isNotEmpty()) {
                copy(
                    detailStack = emptyList(),
                    direction = TransitionDirection.POP,
                    zIndex = zIndex - 1f
                )
            } else {
                this
            }
        }
        val dir = if (newTabIndex > tabIndex) TransitionDirection.PUSH else TransitionDirection.POP
        val nextZ = if (dir == TransitionDirection.PUSH) zIndex + 1f else zIndex - 1f
        return MainNavState(
            tabIndex = newTabIndex,
            detailStack = emptyList(),
            direction = dir,
            zIndex = nextZ
        )
    }

    fun pushDetail(detail: T): MainNavState<T> {
        if (detailStack.lastOrNull() == detail) return this
        return copy(
            detailStack = detailStack + detail,
            direction = TransitionDirection.PUSH,
            zIndex = zIndex + 1f
        )
    }

    fun popBack(): MainNavState<T> {
        if (detailStack.isNotEmpty()) {
            return copy(
                detailStack = detailStack.dropLast(1),
                direction = TransitionDirection.POP,
                zIndex = zIndex - 1f
            )
        }
        if (tabIndex != 0) {
            return copy(
                tabIndex = 0,
                detailStack = emptyList(),
                direction = TransitionDirection.POP,
                zIndex = zIndex - 1f
            )
        }
        return this
    }
}

/**
 * Stato puro di navigazione a stack per flussi a step (es. onboarding).
 */
data class StepNavState<S>(
    val stack: List<S>,
    val direction: TransitionDirection = TransitionDirection.NONE,
    val zIndex: Float = 0f
) {
    init {
        require(stack.isNotEmpty()) { "Lo stack di step non può essere vuoto" }
    }

    val current: S
        get() = stack.last()

    val canGoBack: Boolean
        get() = stack.size > 1

    fun push(step: S): StepNavState<S> {
        if (stack.last() == step) return this
        return StepNavState(
            stack = stack + step,
            direction = TransitionDirection.PUSH,
            zIndex = zIndex + 1f
        )
    }

    fun pop(): StepNavState<S> {
        if (stack.size <= 1) return this
        return StepNavState(
            stack = stack.dropLast(1),
            direction = TransitionDirection.POP,
            zIndex = zIndex - 1f
        )
    }

    fun replaceRoot(step: S): StepNavState<S> {
        return StepNavState(
            stack = listOf(step),
            direction = TransitionDirection.PUSH,
            zIndex = zIndex + 1f
        )
    }
}
