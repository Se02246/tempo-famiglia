package it.mereu.tempofamiglia.domain

import java.net.URI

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

    /**
     * Restituisce null se l'URL è valido, altrimenti un messaggio di errore in italiano.
     */
    fun validateServerUrl(rawUrl: String): String? {
        val trimmed = normalizeServerUrl(rawUrl)
        if (trimmed.isBlank()) {
            return "Inserisci l'indirizzo del server di sincronizzazione."
        }
        if (trimmed.any { it.isWhitespace() }) {
            return "L'URL del server non può contenere spazi."
        }
        if (trimmed.contains('?')) {
            return "L'URL del server non deve contenere parametri query (?...)."
        }
        if (trimmed.contains('#')) {
            return "L'URL del server non deve contenere frammenti (#...)."
        }
        val uri = try {
            URI(trimmed)
        } catch (_: Throwable) {
            return "URL server non valido."
        }
        if (uri.rawUserInfo != null || (uri.rawAuthority?.contains('@') == true)) {
            return "L'URL del server non deve contenere credenziali (utente:password@)."
        }
        if (uri.rawQuery != null) {
            return "L'URL del server non deve contenere parametri query (?...)."
        }
        if (uri.rawFragment != null) {
            return "L'URL del server non deve contenere frammenti (#...)."
        }
        val scheme = uri.scheme?.lowercase() ?: ""
        val host = uri.host
        if (host.isNullOrBlank()) {
            return "URL server non valido: host mancante."
        }
        if (uri.port != -1 && uri.port !in 1..65535) {
            return "Porta server non valida."
        }
        return when (scheme) {
            "https" -> null
            "http" -> {
                if (isLoopbackHost(host)) null
                else "Per sicurezza usa HTTPS (http:// è consentito solo per localhost/127.0.0.1 in test locali)."
            }
            else -> "L'URL deve iniziare con https:// (oppure http://localhost per test locali)."
        }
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

    fun mapHealthErrorMessage(httpCode: Int, rawMessage: String = ""): String = when (httpCode) {
        0 -> rawMessage.ifBlank { "Indirizzo server non valido." }
        -1 -> {
            val lower = rawMessage.lowercase()
            when {
                lower.contains("ssl") || lower.contains("cert") || lower.contains("handshake") || lower.contains("trust") ->
                    "Errore certificato HTTPS. Verifica che il server abbia un certificato SSL valido."
                lower.contains("timeout") || lower.contains("timed out") ->
                    "Timeout: il server non ha risposto in tempo."
                lower.contains("unknownhost") || lower.contains("unable to resolve") || lower.contains("nodename") ->
                    "Dominio non trovato. Controlla l'indirizzo inserito e la connessione internet."
                lower.contains("refused") || lower.contains("connectexception") ->
                    "Connessione rifiutata dal server. Verifica che il servizio sia avviato."
                else -> "Server non raggiungibile. Controlla indirizzo e connessione internet."
            }
        }
        404 -> "Endpoint /health non trovato (HTTP 404). Verifica che l'indirizzo punti a un server Tempo Famiglia."
        in 500..599 -> "Errore interno del server (HTTP $httpCode). Riprova più tardi."
        else -> rawMessage.ifBlank { "Risposta non valida dal server (HTTP $httpCode)." }
    }
}
