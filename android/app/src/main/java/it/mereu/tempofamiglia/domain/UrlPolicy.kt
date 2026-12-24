package it.mereu.tempofamiglia.domain

import java.net.URI

enum class UrlValidationIssue {
    BLANK,
    WHITESPACE,
    QUERY,
    FRAGMENT,
    INVALID_URI,
    CREDENTIALS,
    MISSING_HOST,
    INVALID_PORT,
    HTTP_NOT_LOOPBACK,
    UNSUPPORTED_SCHEME
}

enum class HealthErrorKind {
    INVALID_URL,
    SSL,
    TIMEOUT,
    UNKNOWN_HOST,
    REFUSED,
    UNREACHABLE,
    NOT_FOUND,
    SERVER_ERROR,
    OTHER
}

/**
 * Policy URL server: HTTPS obbligatorio in produzione.
 * HTTP in chiaro è consentito SOLO verso loopback (localhost / 127.0.0.1 / ::1) per test locali.
 */
object UrlPolicy {

    fun normalizeServerUrl(rawUrl: String): String =
        rawUrl.trim().trimEnd('/')

    fun isLoopbackHost(host: String?): Boolean {
        val clean = host?.trim()?.lowercase()?.removePrefix("[")?.removeSuffix("]") ?: return false
        return clean == "localhost" || clean == "127.0.0.1" || clean == "::1"
    }

    fun validateServerUrlIssue(rawUrl: String): UrlValidationIssue? {
        val trimmed = normalizeServerUrl(rawUrl)
        if (trimmed.isBlank()) return UrlValidationIssue.BLANK
        if (trimmed.any { it.isWhitespace() }) return UrlValidationIssue.WHITESPACE
        if (trimmed.contains('?')) return UrlValidationIssue.QUERY
        if (trimmed.contains('#')) return UrlValidationIssue.FRAGMENT
        val uri = try {
            URI(trimmed)
        } catch (_: Throwable) {
            return UrlValidationIssue.INVALID_URI
        }
        if (uri.rawUserInfo != null || (uri.rawAuthority?.contains('@') == true)) {
            return UrlValidationIssue.CREDENTIALS
        }
        if (uri.rawQuery != null) return UrlValidationIssue.QUERY
        if (uri.rawFragment != null) return UrlValidationIssue.FRAGMENT
        val scheme = uri.scheme?.lowercase() ?: ""
        val host = uri.host
        if (host.isNullOrBlank()) return UrlValidationIssue.MISSING_HOST
        if (uri.port != -1 && uri.port !in 1..65535) return UrlValidationIssue.INVALID_PORT
        return when (scheme) {
            "https" -> null
            "http" -> if (isLoopbackHost(host)) null else UrlValidationIssue.HTTP_NOT_LOOPBACK
            else -> UrlValidationIssue.UNSUPPORTED_SCHEME
        }
    }

    fun classifyHealthError(httpCode: Int, rawMessage: String = ""): HealthErrorKind = when (httpCode) {
        0 -> HealthErrorKind.INVALID_URL
        -1 -> {
            val lower = rawMessage.lowercase()
            when {
                lower.contains("ssl") || lower.contains("cert") || lower.contains("handshake") || lower.contains("trust") ->
                    HealthErrorKind.SSL
                lower.contains("timeout") || lower.contains("timed out") ->
                    HealthErrorKind.TIMEOUT
                lower.contains("unknownhost") || lower.contains("unable to resolve") || lower.contains("nodename") ->
                    HealthErrorKind.UNKNOWN_HOST
                lower.contains("refused") || lower.contains("connectexception") ->
                    HealthErrorKind.REFUSED
                else -> HealthErrorKind.UNREACHABLE
            }
        }
        404 -> HealthErrorKind.NOT_FOUND
        in 500..599 -> HealthErrorKind.SERVER_ERROR
        else -> HealthErrorKind.OTHER
    }

    /**
     * Restituisce null se l'URL è valido, altrimenti un messaggio di errore in italiano.
     */
    fun validateServerUrl(rawUrl: String): String? = when (validateServerUrlIssue(rawUrl)) {
        null -> null
        UrlValidationIssue.BLANK -> "Inserisci l'indirizzo del server di sincronizzazione."
        UrlValidationIssue.WHITESPACE -> "L'URL del server non può contenere spazi."
        UrlValidationIssue.QUERY -> "L'URL del server non deve contenere parametri query (?...)."
        UrlValidationIssue.FRAGMENT -> "L'URL del server non deve contenere frammenti (#...)."
        UrlValidationIssue.INVALID_URI -> "URL server non valido."
        UrlValidationIssue.CREDENTIALS -> "L'URL del server non deve contenere credenziali (utente:password@)."
        UrlValidationIssue.MISSING_HOST -> "URL server non valido: host mancante."
        UrlValidationIssue.INVALID_PORT -> "Porta server non valida."
        UrlValidationIssue.HTTP_NOT_LOOPBACK -> "Per sicurezza usa HTTPS (http:// è consentito solo per localhost/127.0.0.1 in test locali)."
        UrlValidationIssue.UNSUPPORTED_SCHEME -> "L'URL deve iniziare con https:// (oppure http://localhost per test locali)."
    }

    fun formatHealthOkMessage(app: String?, version: String?): String {
        val cleanApp = app?.trim().orEmpty()
        val cleanVer = version?.trim().orEmpty()
        val verLabel = if (cleanVer.isEmpty()) {
            ""
        } else if (cleanVer.startsWith("v", ignoreCase = true)) {
            cleanVer
        } else {
            "v$cleanVer"
        }
        return when {
            cleanApp.isNotEmpty() && verLabel.isNotEmpty() -> "Server raggiungibile ($cleanApp $verLabel)"
            cleanApp.isNotEmpty() -> "Server raggiungibile ($cleanApp)"
            verLabel.isNotEmpty() -> "Server raggiungibile ($verLabel)"
            else -> "Server Tempo Famiglia raggiungibile"
        }
    }

    fun mapHealthErrorMessage(httpCode: Int, rawMessage: String = ""): String = when (classifyHealthError(httpCode, rawMessage)) {
        HealthErrorKind.INVALID_URL -> rawMessage.ifBlank { "Indirizzo server non valido." }
        HealthErrorKind.SSL -> "Errore certificato HTTPS. Verifica che il server abbia un certificato SSL valido."
        HealthErrorKind.TIMEOUT -> "Timeout: il server non ha risposto in tempo."
        HealthErrorKind.UNKNOWN_HOST -> "Dominio non trovato. Controlla l'indirizzo inserito e la connessione internet."
        HealthErrorKind.REFUSED -> "Connessione rifiutata dal server. Verifica che il servizio sia avviato."
        HealthErrorKind.UNREACHABLE -> "Server non raggiungibile. Controlla indirizzo e connessione internet."
        HealthErrorKind.NOT_FOUND -> "Endpoint /health non trovato (HTTP 404). Verifica che l'indirizzo punti a un server Tempo Famiglia."
        HealthErrorKind.SERVER_ERROR -> "Errore interno del server (HTTP $httpCode). Riprova più tardi."
        HealthErrorKind.OTHER -> rawMessage.ifBlank { "Risposta non valida dal server (HTTP $httpCode)." }
    }
}
