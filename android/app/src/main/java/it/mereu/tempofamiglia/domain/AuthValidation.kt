package it.mereu.tempofamiglia.domain

/**
 * Validazione, normalizzazione, formattazione e mascheramento del codice famiglia (TF-XXXX-XXXX-XXXX).
 */
object AuthValidation {

    const val FAMILY_CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
    private const val FAMILY_CODE_BODY_LEN = 12

    fun normalizeFamilyCode(raw: String): String? {
        val cleaned = raw.trim().uppercase().replace(Regex("[\\s-]+"), "")
        val body = when {
            cleaned.length == FAMILY_CODE_BODY_LEN + 2 && cleaned.startsWith("TF") -> cleaned.substring(2)
            cleaned.length == FAMILY_CODE_BODY_LEN -> cleaned
            else -> return null
        }
        if (body.any { it !in FAMILY_CODE_ALPHABET }) return null
        return "TF$body"
    }

    fun formatFamilyCode(raw: String): String? {
        val normalized = normalizeFamilyCode(raw) ?: return null
        val body = normalized.substring(2)
        return "TF-${body.substring(0, 4)}-${body.substring(4, 8)}-${body.substring(8, 12)}"
    }

    fun isValidFamilyCode(raw: String): Boolean =
        normalizeFamilyCode(raw) != null

    fun maskFamilyCode(raw: String): String {
        if (raw.isBlank()) return ""
        return "TF-••••-••••-••••"
    }

    fun mapAuthErrorMessage(httpCode: Int, serverMessage: String = ""): String = when (httpCode) {
        400 -> serverMessage.ifBlank { "Controlla il codice famiglia inserito." }
        401 -> "Codice famiglia non valido."
        403 -> "Operazione non consentita."
        410 -> serverMessage.ifBlank { "Questo metodo di accesso non è più attivo. Usa il codice famiglia." }
        429 -> serverMessage.ifBlank { "Troppi tentativi. Attendi qualche minuto e riprova." }
        -1, 0 -> "Server non raggiungibile. Controlla la connessione internet."
        else -> serverMessage.ifBlank { "Errore di connessione (codice $httpCode)." }
    }
}
