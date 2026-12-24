package it.mereu.tempofamiglia.data

import it.mereu.tempofamiglia.domain.DeviceInfo
import it.mereu.tempofamiglia.domain.DeviceRole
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

data class ServerHealthInfo(
    val ok: Boolean,
    val app: String = "",
    val version: String = "",
    val timeZone: String = "",
    val today: String = ""
)

data class PairingResponse(
    val familyId: String,
    val familyCode: String = "",
    val deviceId: String,
    val deviceToken: String,
    val config: FamilyConfig,
    val configVersion: Int,
    val today: String,
    val totals: RemoteTotals? = null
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

data class DeleteHistoryResponse(
    val deletedDays: Int,
    val remainingDays: Int,
    val totals: RemoteTotals? = null
)

class SyncClient {

    private fun normalizeBaseUrl(raw: String): String = UrlPolicy.normalizeServerUrl(raw)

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

    fun health(baseUrl: String): ApiResult<ServerHealthInfo> =
        when (val r = request(baseUrl, "GET", "/health")) {
            is ApiResult.Ok -> {
                val ok = r.data.optBoolean("ok", false)
                if (!ok) {
                    ApiResult.Err(-3, "not_tempo")
                } else {
                    val app = r.data.optString("app", "").trim()
                    if (app.isNotBlank() && !app.equals("tempo-famiglia", ignoreCase = true)) {
                        ApiResult.Err(-4, app)
                    } else {
                        ApiResult.Ok(
                            ServerHealthInfo(
                                ok = true,
                                app = app,
                                version = r.data.optString("version", "").trim(),
                                timeZone = r.data.optString("timeZone", "").trim(),
                                today = r.data.optString("today", "").trim()
                            )
                        )
                    }
                }
            }
            is ApiResult.Err -> r
        }

    fun createFamily(
        baseUrl: String,
        deviceId: String,
        deviceName: String,
        config: FamilyConfig,
        permissions: PermissionSnapshot,
        appVersion: String,
        role: DeviceRole = DeviceRole.CHILD
    ): ApiResult<PairingResponse> {
        val body = JSONObject().apply {
            put("deviceId", deviceId)
            put("deviceName", deviceName)
            put("platform", "android")
            put("role", role.storageKey)
            put("appVersion", appVersion)
            put("config", JsonCodec.configToJson(config))
            put("permissions", JsonCodec.permissionsToJson(permissions))
        }
        return when (val r = request(baseUrl, "POST", "/api/families/create", body = body)) {
            is ApiResult.Ok -> ApiResult.Ok(parsePairing(r.data))
            is ApiResult.Err -> r
        }
    }

    fun joinFamily(
        baseUrl: String,
        familyCode: String,
        deviceId: String,
        deviceName: String,
        permissions: PermissionSnapshot,
        appVersion: String,
        role: DeviceRole = DeviceRole.CHILD
    ): ApiResult<PairingResponse> {
        val body = JSONObject().apply {
            put("familyCode", familyCode)
            put("deviceId", deviceId)
            put("deviceName", deviceName)
            put("platform", "android")
            put("role", role.storageKey)
            put("appVersion", appVersion)
            put("permissions", JsonCodec.permissionsToJson(permissions))
        }
        return when (val r = request(baseUrl, "POST", "/api/families/join", body = body)) {
            is ApiResult.Ok -> ApiResult.Ok(parsePairing(r.data))
            is ApiResult.Err -> r
        }
    }

    fun regenerateFamilyCode(baseUrl: String, token: String): ApiResult<String> =
        when (val r = request(baseUrl, "POST", "/api/families/regenerate-code", token = token, body = JSONObject())) {
            is ApiResult.Ok -> {
                val code = r.data.optString("familyCode", "")
                if (code.isBlank()) ApiResult.Err(-2, "missing_code")
                else ApiResult.Ok(code)
            }
            is ApiResult.Err -> r
        }

    fun verifyFamilyCode(baseUrl: String, token: String, familyCode: String): ApiResult<Boolean> {
        val body = JSONObject().apply { put("familyCode", familyCode) }
        return when (val r = request(baseUrl, "POST", "/api/families/verify-code", token = token, body = body)) {
            is ApiResult.Ok -> ApiResult.Ok(r.data.optBoolean("ok", false))
            is ApiResult.Err -> r
        }
    }

    private fun requestText(
        baseUrl: String,
        method: String,
        path: String,
        token: String? = null,
        accept: String = "*/*",
        timeoutMs: Int = 15_000
    ): ApiResult<String> {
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
                setRequestProperty("Accept", accept)
                if (!token.isNullOrBlank()) {
                    setRequestProperty("Authorization", "Bearer $token")
                }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = if (stream != null) {
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            } else {
                ""
            }
            if (code in 200..299) {
                ApiResult.Ok(text)
            } else {
                val json = runCatching { JSONObject(text) }.getOrNull()
                val msg = json?.optString("error")?.ifBlank { null } ?: "Errore HTTP $code"
                ApiResult.Err(code, msg, json)
            }
        } catch (t: Throwable) {
            ApiResult.Err(-1, t.message ?: t.javaClass.simpleName)
        } finally {
            conn?.disconnect()
        }
    }

    fun fetchStats(
        baseUrl: String,
        token: String,
        days: Int? = null,
        from: String? = null,
        to: String? = null,
        all: Boolean = false
    ): ApiResult<StatsReport> {
        val query = when {
            all -> "range=all"
            !from.isNullOrBlank() && !to.isNullOrBlank() -> "from=$from&to=$to"
            days != null -> "days=$days"
            else -> "days=30"
        }
        return when (val r = request(baseUrl, "GET", "/api/stats?$query", token = token, timeoutMs = 15_000)) {
            is ApiResult.Ok -> ApiResult.Ok(JsonCodec.statsReportFromJson(r.data))
            is ApiResult.Err -> r
        }
    }

    fun exportStats(
        baseUrl: String,
        token: String,
        format: String,
        from: String? = null,
        to: String? = null,
        all: Boolean = true
    ): ApiResult<String> {
        val fmt = if (format.equals("csv", ignoreCase = true)) "csv" else "json"
        val rangeQuery = when {
            !from.isNullOrBlank() && !to.isNullOrBlank() -> "&from=$from&to=$to"
            all -> "&range=all"
            else -> ""
        }
        val accept = if (fmt == "csv") "text/csv" else "application/json"
        return requestText(baseUrl, "GET", "/api/stats/export?format=$fmt$rangeQuery", token = token, accept = accept)
    }

    fun deleteStatsHistory(
        baseUrl: String,
        token: String,
        from: String? = null,
        to: String? = null
    ): ApiResult<DeleteHistoryResponse> {
        val body = JSONObject().apply {
            if (!from.isNullOrBlank() && !to.isNullOrBlank()) {
                put("from", from)
                put("to", to)
            }
        }
        return when (val r = request(baseUrl, "DELETE", "/api/stats/history", token = token, body = body, timeoutMs = 15_000)) {
            is ApiResult.Ok -> ApiResult.Ok(
                DeleteHistoryResponse(
                    deletedDays = r.data.optInt("deletedDays", 0),
                    remainingDays = r.data.optInt("remainingDays", 0),
                    totals = r.data.optJSONObject("totals")?.let { JsonCodec.remoteTotalsFromServerJson(it) }
                )
            )
            is ApiResult.Err -> r
        }
    }

    fun fetchConfig(baseUrl: String, token: String): ApiResult<FamilyConfig> =
        when (val r = request(baseUrl, "GET", "/api/config", token = token)) {
            is ApiResult.Ok -> {
                val cfgObj = r.data.optJSONObject("config") ?: return ApiResult.Err(-2, "missing_config")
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
                        if (d.categoryId != null) put("categoryId", d.categoryId) else put("categoryId", JSONObject.NULL)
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
        appVersion: String,
        role: DeviceRole = DeviceRole.CHILD
    ): ApiResult<List<DeviceInfo>> {
        val body = JSONObject().apply {
            put("deviceName", deviceName)
            put("role", role.storageKey)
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
        familyCode = obj.optString("familyCode", ""),
        deviceId = obj.optString("deviceId", ""),
        deviceToken = obj.optString("deviceToken", ""),
        config = JsonCodec.configFromJson(obj.optJSONObject("config") ?: JSONObject()),
        configVersion = obj.optInt("configVersion", 1),
        today = obj.optString("today", ""),
        totals = obj.optJSONObject("totals")?.let { JsonCodec.remoteTotalsFromServerJson(it) }
    )
}
