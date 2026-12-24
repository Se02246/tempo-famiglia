package it.mereu.tempofamiglia.domain

/**
 * Informazioni e link alla guida pubblica per la creazione del server personale.
 * Usate sia nella schermata di onboarding (passo SERVER) sia in Dispositivi.
 */
object ServerGuideInfo {
    const val GUIDE_URL: String =
        "https://github.com/Se02246/tempo-famiglia#crea-il-tuo-server-in-10-minuti-guida-per-i-genitori"

    const val CARD_TITLE: String = "Perché un server personale?"

    const val GUIDE_BUTTON_LABEL: String = "Guida: crea il tuo server"

    const val LOCAL_MODE_NOTE: String =
        "Senza server l'app funziona comunque in locale su un solo dispositivo, senza sincronizzazione."

    val BENEFITS: List<String> = listOf(
        "Limiti per categoria davvero condivisi tra tutti i dispositivi (es. 1 ora di Giochi totale, non per dispositivo).",
        "I dati restano tuoi: nessun server centrale, nessuna pubblicità, codice open source.",
        "Cambi un limite da un dispositivo e vale subito ovunque.",
        "Gratis: lo installi dove vuoi seguendo la guida."
    )
}
