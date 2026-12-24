package it.mereu.tempofamiglia.domain

/**
 * Macchina a stati pura per l'overlay di blocco.
 *
 * Risolve sia l'auto-chiusura che il mancato ri-mostrare l'overlay:
 * - quando un'app è bloccata, un cambio di foreground verso il launcher o un'altra app
 *   NON chiude l'overlay finché è realmente visibile;
 * - se l'overlay NON è più visibile (es. rimosso dal sistema o dopo Home) e l'app in foreground
 *   è ancora bloccata, restituisce sempre [OverlayAction.Show] anche se package/motivo/categoria
 *   coincidono con lo stato precedente;
 * - quando l'utente tocca "Torna alla Home", lo schermo si spegne, o un genitore concede tempo extra,
 *   l'overlay viene chiuso pulitamente.
 */
sealed class OverlayAction {
    object Keep : OverlayAction()
    data class Show(val decision: BlockDecision) : OverlayAction()
    object Dismiss : OverlayAction()
}

class OverlayStateMachine {
    var activeBlockedPackage: String? = null
        private set
    var activeDecision: BlockDecision? = null
        private set

    fun onForegroundEvaluation(
        packageName: String,
        decision: BlockDecision,
        isOverlayVisible: Boolean = true
    ): OverlayAction {
        if (decision.blocked) {
            val changed = activeBlockedPackage != packageName ||
                activeDecision?.reason != decision.reason ||
                activeDecision?.categoryId != decision.categoryId ||
                !isOverlayVisible
            activeBlockedPackage = packageName
            activeDecision = decision
            return if (changed) OverlayAction.Show(decision) else OverlayAction.Keep
        }

        // Non bloccato: chiude SOLO se il package attualmente visualizzato come bloccato
        // è lo stesso ed è ora tornato consentito (es. tempo extra o cambio regola).
        if (activeBlockedPackage != null && activeBlockedPackage == packageName) {
            clear()
            return OverlayAction.Dismiss
        }
        // Evita stato bloccato stantio se l'overlay è già sparito e siamo su un'app consentita (es. Home)
        if (activeBlockedPackage != null && !isOverlayVisible) {
            clear()
            return OverlayAction.Keep
        }
        return OverlayAction.Keep
    }

    fun onReevaluateActive(
        decisionForActivePackage: BlockDecision,
        isOverlayVisible: Boolean = true
    ): OverlayAction {
        val pkg = activeBlockedPackage ?: return OverlayAction.Keep
        if (!decisionForActivePackage.blocked) {
            clear()
            return OverlayAction.Dismiss
        }
        if (!isOverlayVisible) {
            clear()
            return OverlayAction.Keep
        }
        val updated = decisionForActivePackage.copy(packageName = pkg)
        val changed = activeDecision?.reason != updated.reason ||
            activeDecision?.categoryId != updated.categoryId
        activeDecision = updated
        return if (changed) OverlayAction.Show(updated) else OverlayAction.Keep
    }

    fun onOverlayNotVisible() {
        clear()
    }

    fun onUserDismissToHome(): OverlayAction {
        if (activeBlockedPackage == null) return OverlayAction.Keep
        clear()
        return OverlayAction.Dismiss
    }

    fun onScreenOff(): OverlayAction {
        if (activeBlockedPackage == null) return OverlayAction.Keep
        clear()
        return OverlayAction.Dismiss
    }

    private fun clear() {
        activeBlockedPackage = null
        activeDecision = null
    }
}
