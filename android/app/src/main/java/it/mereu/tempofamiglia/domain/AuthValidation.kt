package it.mereu.tempofamiglia.domain

/**
 * Validazione pura per l'accesso email + codice OTP (senza password).
 */
object AuthValidation {

    private val EMAIL_REGEX = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]{2,}$")

    fun normalizeEmail(raw: String): String =
        raw.trim().lowercase()

    fun isValidEmail(raw: String): Boolean {
        if (raw.contains('\r') || raw.contains('\n')) return false
        val clean = normalizeEmail(raw)
        return clean.isNotEmpty() && clean.length <= 254 && EMAIL_REGEX.matches(clean)
    }

    fun sanitizeOtpInput(raw: String): String =
        raw.filter { it.isDigit() }.take(6)

    fun isValidOtpCode(raw: String): Boolean {
        val clean = raw.trim()
        return clean.length == 6 && clean.all { it.isDigit() }
    }

    fun mapAuthErrorMessage(httpCode: Int, serverMessage: String = ""): String = when (httpCode) {
        400 -> serverMessage.ifBlank { "Controlla email e codice inseriti." }
        401 -> "Codice non valido o già utilizzato."
        403 -> "Accesso non consentito."
        410 -> "Codice scaduto. Richiedine uno nuovo."
        429 -> serverMessage.ifBlank { "Troppi tentativi. Attendi qualche minuto e riprova." }
        503 -> "Servizio email temporaneamente non disponibile. Riprova più tardi."
        -1, 0 -> "Server non raggiungibile. Controlla la connessione internet."
        else -> serverMessage.ifBlank { "Errore di connessione (codice $httpCode)." }
    }
}
