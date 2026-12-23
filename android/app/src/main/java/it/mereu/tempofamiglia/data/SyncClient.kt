package it.mereu.tempofamiglia.data

import it.mereu.tempofamiglia.domain.DeviceInfo
import it.mereu.tempofamiglia.domain.FamilyConfig
import it.mereu.tempofamiglia.domain.HistoryDay
import it.mereu.tempofamiglia.domain.PermissionSnapshot
import it.mereu.tempofamiglia.domain.RemoteTotals
import it.mereu.tempofamiglia.domain.StatsReport
import it.mereu.tempofamiglia.domain.UrlPolicy
import it.mereu.tempofamiglia.domain.UsageDelta
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

sealed class ApiResult<out T> {
    data class Ok<T>(val data: T) : ApiResult<T>()
    data class Err(val code: Int, val message: String, val body: JSONObject? = null) : ApiResult<Nothing>()
}

data class PairingResponse(
    val familyId: String,
    val email: String,
    val deviceId: String,
    val deviceToken: String,
    val config: FamilyConfig,
    val configVersion: Int,
    val today: String,
    val totals: RemoteTotals? = null
)

data class PairingCodeResponse(
    val code: String,
    val expiresAtMs: Long,
    val ttlSeconds: Int
)

data class TodayResponse(
    val today: String,
    val totals: RemoteTotals,
    val history7Days: List<HistoryDay>
)

data class DeltasSyncResponse(
    val accepted: Int,
    val duplicates: Int,
    val rejected: Int,
    val totals: RemoteTotals
)

data class ConfigSyncResponse(
    val accepted: Boolean,
    val conflict: Boolean,
    val config: FamilyConfig,
    val configVersion: Int
)

class SyncClient {

    private fun normalizeBaseUrl(raw: String): String = raw.trim().trimEnd('/')

    private fun request(
        baseUrl: String,
        method: String,
        path: String,
        token: String? = null,
        body: JSONObject? = null,
        timeoutMs: Int = 8_000
    ): ApiResult<JSONObject> {
        val cleanBase = normalizeBaseUrl(baseUrl)
        val validationError = UrlPolicy.validateServerUrl(cleanBase)
        if (validationError != null) {
            return ApiResult.Err(0, validationError)
        }
        var conn: HttpURLConnection? = null
        return try {
            val url = URL("$cleanBase$path")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                useCaches = false
                setRequestProperty("Accept", "application/json")
                if (!token.isNullOrBlank()) {
                    setRequestProperty("Authorization", "Bearer $token")
                }
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
            }
            if (body != null) {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(body.toString())
                    writer.flush()
                }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = if (stream != null) {
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            } else {
                ""
            }
            val json = if (text.isNotBlank()) {
                runCatching { JSONObject(text) }.getOrNull() ?: JSONObject()
            } else {
                JSONObject()
            }
            if (code in 200..299) {
                ApiResult.Ok(json)
            } else {
                val msg = json.optString("error").ifBlank { "Errore HTTP $code" }
                ApiResult.Err(code, msg, json)
            }
        } catch (t: Throwable) {
            ApiResult.Err(-1, t.message ?: t.javaClass.simpleName)
        } finally {
            conn?.disconnect()
        }
    }

    fun health(baseUrl: String): ApiResult<Boolean> =
        when (val r = request(baseUrl, "GET", "/health")) {
            is ApiResult.Ok -> ApiResult.Ok(r.data.optBoolean("ok", false))
            is ApiResult.Err -> r
        }

    fun requestEmailCode(baseUrl: String, email: String): ApiResult<Int> {
        val body = JSONObject().apply {
            put("email", email)
        }
        return when (val r = request(baseUrl, "POST", "/api/auth/request-code", body = body)) {
            is ApiResult.Ok -> ApiResult.Ok(r.data.optInt("ttlSeconds", 600))
            is ApiResult.Err -> r
        }
    }

    fun verifyEmailCode(
        baseUrl: String,
        email: String,
        code: String,
        deviceId: String,
        deviceName: String,
        config: FamilyConfig,
        permissions: PermissionSnapshot,
        appVersion: String
    ): ApiResult<PairingResponse> {
        val body = JSONObject().apply {
            put("email", email)
            put("code", code)
            put("deviceId", deviceId)
            put("deviceName", deviceName)
            put("appVersion", appVersion)
            put("config", JsonCodec.configToJson(config))
            put("permissions", JsonCodec.permissionsToJson(permissions))
        }
        return when (val r = request(baseUrl, "POST", "/api/auth/verify-code", body = body)) {
            is ApiResult.Ok -> ApiResult.Ok(parsePairing(r.data))
            is ApiResult.Err -> r
        }
    }

    fun requestPinResetCode(baseUrl: String, token: String): ApiResult<Int> =
        when (val r = request(baseUrl, "POST", "/api/auth/pin-reset/request-code", token = token, body = JSONObject())) {
            is ApiResult.Ok -> ApiResult.Ok(r.data.optInt("ttlSeconds", 600))
            is ApiResult.Err -> r
        }

    fun verifyPinResetCode(baseUrl: String, token: String, code: String): ApiResult<Boolean> {
        val body = JSONObject().apply { put("code", code) }
        return when (val r = request(baseUrl, "POST", "/api/auth/pin-reset/verify-code", token = token, body = body)) {
            is ApiResult.Ok -> ApiResult.Ok(r.data.optBoolean("authorized", false))
            is ApiResult.Err -> r
        }
    }

    fun fetchStats(baseUrl: String, token: String, days: Int = 30): ApiResult<StatsReport> =
        when (val r = request(baseUrl, "GET", "/api/stats?days=$days", token = token)) {
            is ApiResult.Ok -> ApiResult.Ok(JsonCodec.statsReportFromJson(r.data))
            is ApiResult.Err -> r
        }

    fun createFamily(
        baseUrl: String,
        deviceId: String,
        deviceName: String,
        config: FamilyConfig,
        permissions: PermissionSnapshot,
        appVersion: String
    ): ApiResult<PairingResponse> {
        val body = JSONObject().apply {
            put("deviceId", deviceId)
            put("deviceName", deviceName)
            put("appVersion", appVersion)
            put("config", JsonCodec.configToJson(config))
            put("permissions", JsonCodec.permissionsToJson(permissions))
        }
        return when (val r = request(baseUrl, "POST", "/api/families", body = body)) {
            is ApiResult.Ok -> ApiResult.Ok(parsePairing(r.data))
            is ApiResult.Err -> r
        }
    }

    fun generatePairingCode(baseUrl: String, token: String): ApiResult<PairingCodeResponse> =
        when (val r = request(baseUrl, "POST", "/api/pairing/code", token = token, body = JSONObject())) {
            is ApiResult.Ok -> ApiResult.Ok(
                PairingCodeResponse(
                    code = r.data.optString("code", ""),
                    expiresAtMs = r.data.optLong("expiresAtMs", 0L),
                    ttlSeconds = r.data.optInt("ttlSeconds", 600)
                )
            )
            is ApiResult.Err -> r
        }

    fun redeemPairingCode(
        baseUrl: String,
        code: String,
        deviceId: String,
        deviceName: String,
        permissions: PermissionSnapshot,
        appVersion: String
    ): ApiResult<PairingResponse> {
        val body = JSONObject().apply {
            put("code", code)
            put("deviceId", deviceId)
            put("deviceName", deviceName)
            put("appVersion", appVersion)
            put("permissions", JsonCodec.permissionsToJson(permissions))
        }
        return when (val r = request(baseUrl, "POST", "/api/pairing/redeem", body = body)) {
            is ApiResult.Ok -> ApiResult.Ok(parsePairing(r.data))
            is ApiResult.Err -> r
        }
    }

    fun fetchConfig(baseUrl: String, token: String): ApiResult<FamilyConfig> =
        when (val r = request(baseUrl, "GET", "/api/config", token = token)) {
            is ApiResult.Ok -> {
                val cfgObj = r.data.optJSONObject("config") ?: return ApiResult.Err(-2, "Configurazione mancante.")
                ApiResult.Ok(JsonCodec.configFromJson(cfgObj))
            }
            is ApiResult.Err -> r
        }

    fun pushConfig(baseUrl: String, token: String, config: FamilyConfig): ApiResult<ConfigSyncResponse> {
        val body = JSONObject().apply {
            put("config", JsonCodec.configToJson(config))
            put("updatedAtMs", config.updatedAtMs)
            put("updatedByDeviceId", config.updatedByDeviceId)
        }
        return when (val r = request(baseUrl, "PUT", "/api/config", token = token, body = body)) {
            is ApiResult.Ok -> {
                val cfgObj = r.data.optJSONObject("config") ?: JsonCodec.configToJson(config)
                ApiResult.Ok(
                    ConfigSyncResponse(
                        accepted = true,
                        conflict = false,
                        config = JsonCodec.configFromJson(cfgObj),
                        configVersion = r.data.optInt("configVersion", 1)
                    )
                )
            }
            is ApiResult.Err -> {
                if (r.code == 409 && r.body?.optJSONObject("config") != null) {
                    ApiResult.Ok(
                        ConfigSyncResponse(
                            accepted = false,
                            conflict = true,
                            config = JsonCodec.configFromJson(r.body.getJSONObject("config")),
                            configVersion = r.body.optInt("configVersion", 1)
                        )
                    )
                } else {
                    r
                }
            }
        }
    }

    fun pushDeltas(baseUrl: String, token: String, deltas: List<UsageDelta>): ApiResult<DeltasSyncResponse> {
        val body = JSONObject().apply {
            put("deltas", JSONArray().apply {
                deltas.forEach { d ->
                    put(JSONObject().apply {
                        put("eventId", d.eventId)
                        put("dayKey", d.dayKey)
                        put("packageName", d.packageName)
                        put("seconds", d.seconds)
                        put("recordedAtMs", d.recordedAtMs)
                        if (d.categoryId != null) put("categoryId", d.categoryId)
                    })
                }
            })
        }
        return when (val r = request(baseUrl, "POST", "/api/usage/deltas", token = token, body = body)) {
            is ApiResult.Ok -> {
                val totalsObj = r.data.optJSONObject("totals") ?: JSONObject()
                ApiResult.Ok(
                    DeltasSyncResponse(
                        accepted = r.data.optInt("accepted", 0),
                        duplicates = r.data.optInt("duplicates", 0),
                        rejected = r.data.optInt("rejected", 0),
                        totals = JsonCodec.remoteTotalsFromServerJson(totalsObj)
                    )
                )
            }
            is ApiResult.Err -> r
        }
    }

    fun fetchToday(baseUrl: String, token: String): ApiResult<TodayResponse> =
        when (val r = request(baseUrl, "GET", "/api/usage/today", token = token)) {
            is ApiResult.Ok -> {
                val totalsObj = r.data.optJSONObject("totals") ?: JSONObject()
                ApiResult.Ok(
                    TodayResponse(
                        today = r.data.optString("today", ""),
                        totals = JsonCodec.remoteTotalsFromServerJson(totalsObj),
                        history7Days = JsonCodec.historyFromJson(r.data.optJSONArray("history7Days"))
                    )
                )
            }
            is ApiResult.Err -> r
        }

    fun resetToday(baseUrl: String, token: String): ApiResult<RemoteTotals> =
        when (val r = request(baseUrl, "POST", "/api/usage/reset-today", token = token, body = JSONObject())) {
            is ApiResult.Ok -> {
                val totalsObj = r.data.optJSONObject("totals") ?: JSONObject()
                ApiResult.Ok(JsonCodec.remoteTotalsFromServerJson(totalsObj))
            }
            is ApiResult.Err -> r
        }

    fun sendHeartbeat(
        baseUrl: String,
        token: String,
        deviceName: String,
        permissions: PermissionSnapshot,
        appVersion: String
    ): ApiResult<List<DeviceInfo>> {
        val body = JSONObject().apply {
            put("deviceName", deviceName)
            put("appVersion", appVersion)
            put("permissions", JsonCodec.permissionsToJson(permissions))
        }
        return when (val r = request(baseUrl, "POST", "/api/devices/heartbeat", token = token, body = body)) {
            is ApiResult.Ok -> ApiResult.Ok(JsonCodec.devicesFromServerJson(r.data.optJSONArray("devices")))
            is ApiResult.Err -> r
        }
    }

    fun renameDevice(baseUrl: String, token: String, deviceId: String, newName: String): ApiResult<List<DeviceInfo>> {
        val body = JSONObject().apply { put("deviceName", newName) }
        return when (val r = request(baseUrl, "PATCH", "/api/devices/$deviceId", token = token, body = body)) {
            is ApiResult.Ok -> ApiResult.Ok(JsonCodec.devicesFromServerJson(r.data.optJSONArray("devices")))
            is ApiResult.Err -> r
        }
    }

    fun removeDevice(baseUrl: String, token: String, deviceId: String): ApiResult<List<DeviceInfo>> =
        when (val r = request(baseUrl, "DELETE", "/api/devices/$deviceId", token = token)) {
            is ApiResult.Ok -> ApiResult.Ok(JsonCodec.devicesFromServerJson(r.data.optJSONArray("devices")))
            is ApiResult.Err -> r
        }

    private fun parsePairing(obj: JSONObject): PairingResponse = PairingResponse(
        familyId = obj.optString("familyId", ""),
        email = obj.optString("email", ""),
        deviceId = obj.optString("deviceId", ""),
        deviceToken = obj.optString("deviceToken", ""),
        config = JsonCodec.configFromJson(obj.optJSONObject("config") ?: JSONObject()),
        configVersion = obj.optInt("configVersion", 1),
        today = obj.optString("today", ""),
        totals = obj.optJSONObject("totals")?.let { JsonCodec.remoteTotalsFromServerJson(it) }
    )
}
