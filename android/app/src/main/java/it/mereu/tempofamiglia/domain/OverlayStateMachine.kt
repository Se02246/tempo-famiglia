package it.mereu.tempofamiglia.domain

/**
 * Macchina a stati pura per l'overlay di blocco.
 *
 * Risolve il bug critico di auto-chiusura:
 * quando un'app è bloccata, un cambio di foreground verso il launcher o un'altra app
 * NON deve mai chiudere l'overlay; l'overlay resta visibile finché:
 * 1) l'utente tocca "Torna alla Home",
 * 2) il genitore concede tempo extra / azzera / cambia configurazione e quel package risulta sbloccato,
 * 3) lo schermo si spegne.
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

    fun onForegroundEvaluation(packageName: String, decision: BlockDecision): OverlayAction {
        if (decision.blocked) {
            val changed = activeBlockedPackage != packageName ||
                activeDecision?.reason != decision.reason ||
                activeDecision?.categoryId != decision.categoryId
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
        return OverlayAction.Keep
    }

    fun onReevaluateActive(decisionForActivePackage: BlockDecision): OverlayAction {
        val pkg = activeBlockedPackage ?: return OverlayAction.Keep
        return if (!decisionForActivePackage.blocked) {
            clear()
            OverlayAction.Dismiss
        } else {
            val updated = decisionForActivePackage.copy(packageName = pkg)
            val changed = activeDecision?.reason != updated.reason ||
                activeDecision?.categoryId != updated.categoryId
            activeDecision = updated
            if (changed) OverlayAction.Show(updated) else OverlayAction.Keep
        }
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
