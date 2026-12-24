package it.mereu.tempofamiglia.data

import it.mereu.tempofamiglia.domain.ServerGuideInfo

/**
 * Costanti di UI/esempio per il server personale di sincronizzazione.
 * Nessun server predefinito è impostato nel codice: ogni famiglia inserisce il proprio.
 */
object ServerDefaults {
    const val PLACEHOLDER_SERVER_URL: String = "https://tempo.tuodominio.it"
    const val SERVER_GUIDE_URL: String = ServerGuideInfo.GUIDE_URL
    const val SERVER_EXPLANATION_TEXT: String =
        "Serve un server Tempo Famiglia tuo: è lui che sincronizza i dispositivi. Stesso server e stesso codice famiglia su tutti i dispositivi."
}
