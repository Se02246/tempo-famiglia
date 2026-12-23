package it.mereu.tempofamiglia.domain

import java.net.URI

/**
 * Policy URL server: HTTPS obbligatorio in produzione.
 * HTTP in chiaro è consentito SOLO verso loopback (localhost / 127.0.0.1 / ::1) per test locali.
 */
object UrlPolicy {

    fun isLoopbackHost(host: String?): Boolean {
        val clean = host?.trim()?.lowercase()?.removePrefix("[")?.removeSuffix("]") ?: return false
        return clean == "localhost" || clean == "127.0.0.1" || clean == "::1"
    }

    /**
     * Restituisce null se l'URL è valido, altrimenti un messaggio di errore in italiano.
     */
    fun validateServerUrl(rawUrl: String): String? {
        val trimmed = rawUrl.trim().trimEnd('/')
        if (trimmed.isBlank()) {
            return "URL server non configurato."
        }
        val uri = try {
            URI(trimmed)
        } catch (_: Throwable) {
            return "URL server non valido."
        }
        val scheme = uri.scheme?.lowercase() ?: ""
        val host = uri.host
        if (host.isNullOrBlank()) {
            return "URL server non valido: host mancante."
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
}
