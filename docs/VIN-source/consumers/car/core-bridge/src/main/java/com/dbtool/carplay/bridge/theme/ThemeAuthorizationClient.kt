package com.dbtool.carplay.bridge.theme

import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * 主题授权网络层。
 *
 * 契约与 `license_center` / `themes.py` 一致：
 *
 * | 方法 | 端点 |
 * |---|---|
 * | [createScanSession] | `POST /api/license/scan/create` |
 * | [pollScanStatus] | `GET /api/license/scan/status/<sessionId>` |
 * | [redeem] | `POST /api/theme/redeem` |
 * | [entitlementState] | `POST /api/theme/entitlement` |
 *
 * 四个方法都是 `suspend`，阻塞 IO 全部在 [Dispatchers.IO] 上执行；调用方在
 * 主线程直接调用即可，不会阻塞 UI。失败不抛异常：创建会话返回 null、轮询
 * 返回 [ThemeScanStatus.UNKNOWN]、兑换返回 [ThemeRedeemOutcome.Failure]、
 * 查询授权返回 null。失败只打一条带 `code` 的 `Log.w`，不弹 Toast。
 */
class ThemeAuthorizationClient(
    private val baseUrl: String = BASE_URL,
    private val deviceId: String,
    private val appVersion: String,
) {

    private var transport: ThemeHttpTransport = HttpUrlConnectionThemeHttpTransport()
    private var ioDispatcher: CoroutineDispatcher = Dispatchers.IO

    /**
     * 单测入口。
     *
     * 公开构造器只保留任务书要求的三个参数；transport / dispatcher 是内部
     * 可替换点，便于在不碰真网络的情况下验证请求语义。
     */
    internal constructor(
        baseUrl: String = BASE_URL,
        deviceId: String,
        appVersion: String,
        transport: ThemeHttpTransport,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ) : this(baseUrl = baseUrl, deviceId = deviceId, appVersion = appVersion) {
        this.transport = transport
        this.ioDispatcher = ioDispatcher
    }

    /** 创建扫码会话；成功返回会话 id 与二维码 PNG 地址，失败返回 null。 */
    suspend fun createScanSession(vin: String, themeId: String): ThemeScanSession? =
        withContext(ioDispatcher) {
            val cleanVin = normalizeVinForRequest(vin)
            if (cleanVin == null) {
                logFailure("createScanSession", ThemeErrorCodes.VIN_REQUIRED)
                return@withContext null
            }
            val cleanTheme = themeId.trim()
            if (cleanTheme.isEmpty()) {
                logFailure("createScanSession", ThemeErrorCodes.THEME_ID_INVALID)
                return@withContext null
            }

            runCatching {
                val body = JSONObject()
                    .put("productId", PRODUCT_ID)
                    .put("deviceId", deviceId)
                    .put("version", appVersion)
                    .put("vin", cleanVin)
                    .put("themeId", cleanTheme)
                val response = transport.postJson("$baseUrl/api/license/scan/create", body.toString())
                decodeScanSession(response)
            }.getOrElse { error ->
                logFailure("createScanSession", ThemeErrorCodes.INTERNAL_ERROR, error)
                null
            }
        }

    /** 查询扫码会话状态；网络/协议异常统一返回 [ThemeScanStatus.UNKNOWN]。 */
    suspend fun pollScanStatus(sessionId: String): ThemeScanStatus = withContext(ioDispatcher) {
        val id = sessionId.trim()
        if (id.isEmpty()) {
            logFailure("pollScanStatus", ThemeErrorCodes.SESSION_INVALID)
            return@withContext ThemeScanStatus.UNKNOWN
        }
        runCatching {
            val response = transport.getJson(
                "$baseUrl/api/license/scan/status/${encodePath(id)}",
            )
            decodeScanStatus(response)
        }.getOrElse { error ->
            logFailure("pollScanStatus", ThemeErrorCodes.INTERNAL_ERROR, error)
            ThemeScanStatus.UNKNOWN
        }
    }

    /** 兑换授权码；成功返回服务端确认的 themeId，失败保留服务端 `code`。 */
    suspend fun redeem(vin: String, code: String): ThemeRedeemOutcome = withContext(ioDispatcher) {
        val cleanVin = normalizeVinForRequest(vin)
        if (cleanVin == null) {
            logFailure("redeem", ThemeErrorCodes.VIN_REQUIRED)
            return@withContext ThemeRedeemOutcome.Failure(ThemeErrorCodes.VIN_REQUIRED)
        }
        val cleanCode = code.trim()
        if (cleanCode.isEmpty()) {
            logFailure("redeem", ThemeErrorCodes.CODE_REQUIRED)
            return@withContext ThemeRedeemOutcome.Failure(ThemeErrorCodes.CODE_REQUIRED)
        }

        runCatching {
            val body = JSONObject()
                .put("vin", cleanVin)
                .put("code", cleanCode)
                .put("deviceId", deviceId)
            val response = transport.postJson("$baseUrl/api/theme/redeem", body.toString())
            decodeRedeem(response)
        }.getOrElse { error ->
            logFailure("redeem", ThemeErrorCodes.INTERNAL_ERROR, error)
            ThemeRedeemOutcome.Failure(ThemeErrorCodes.INTERNAL_ERROR)
        }
    }

    /** 查询授权状态；成功返回服务端 `state`（`active` / `grace` / `none` 等），异常返回 null。 */
    suspend fun entitlementState(vin: String, themeId: String): String? = withContext(ioDispatcher) {
        val cleanVin = normalizeVinForRequest(vin)
        if (cleanVin == null) {
            logFailure("entitlementState", ThemeErrorCodes.VIN_REQUIRED)
            return@withContext null
        }
        val cleanTheme = themeId.trim()
        if (cleanTheme.isEmpty()) {
            logFailure("entitlementState", ThemeErrorCodes.THEME_ID_INVALID)
            return@withContext null
        }

        runCatching {
            val body = JSONObject()
                .put("vin", cleanVin)
                .put("themeId", cleanTheme)
                .put("action", "status")
            val response = transport.postJson("$baseUrl/api/theme/entitlement", body.toString())
            decodeEntitlementState(response)
        }.getOrElse { error ->
            logFailure("entitlementState", ThemeErrorCodes.INTERNAL_ERROR, error)
            null
        }
    }

    /** 服务端二维码地址；单独留给界面/测试核对拼接规则。 */
    internal fun qrImageUrl(sessionId: String): String =
        buildQrImageUrl(baseUrl, sessionId)

    // ------------------------------------------------------------------ 解码

    private fun decodeScanSession(response: ThemeAuthHttpResponse): ThemeScanSession? {
        if (response.status == 0) {
            logFailure("createScanSession", ThemeErrorCodes.NETWORK_UNAVAILABLE)
            return null
        }
        val json = parseJson(response.body)
        if (response.status != HttpURLConnection.HTTP_OK || json?.optBoolean("success") != true) {
            logFailure(
                "createScanSession",
                errorCodeOf(json) ?: fallbackCode(response.status),
            )
            return null
        }
        val sessionId = json.stringOrNull("sessionId")
        if (sessionId.isNullOrBlank()) {
            logFailure("createScanSession", ThemeErrorCodes.SESSION_INVALID)
            return null
        }
        val scanUrl = json.stringOrNull("scanUrl")
        val qrUrl = scanUrl?.takeIf {
            it.startsWith("https://") || it.startsWith("http://")
        } ?: buildQrImageUrl(baseUrl, sessionId)
        return ThemeScanSession(sessionId = sessionId, qrUrl = qrUrl)
    }

    private fun decodeScanStatus(response: ThemeAuthHttpResponse): ThemeScanStatus {
        if (response.status == 0) {
            logFailure("pollScanStatus", ThemeErrorCodes.NETWORK_UNAVAILABLE)
            return ThemeScanStatus.UNKNOWN
        }
        val json = parseJson(response.body)
        if (response.status != HttpURLConnection.HTTP_OK || json?.optBoolean("success") != true) {
            logFailure(
                "pollScanStatus",
                errorCodeOf(json) ?: fallbackCode(response.status),
            )
            return ThemeScanStatus.UNKNOWN
        }
        return parseScanStatus(json.stringOrNull("status"))
    }

    private fun decodeRedeem(response: ThemeAuthHttpResponse): ThemeRedeemOutcome {
        if (response.status == 0) {
            logFailure("redeem", ThemeErrorCodes.NETWORK_UNAVAILABLE)
            return ThemeRedeemOutcome.Failure(ThemeErrorCodes.NETWORK_UNAVAILABLE)
        }
        val json = parseJson(response.body)
        return mapRedeemResponse(
            httpStatus = response.status,
            success = json?.optBoolean("success") == true,
            themeId = json?.stringOrNull("themeId"),
            errorCode = json?.stringOrNull("code"),
        ).also { outcome ->
            if (outcome is ThemeRedeemOutcome.Failure) {
                logFailure("redeem", outcome.code ?: fallbackCode(response.status))
            }
        }
    }

    private fun decodeEntitlementState(response: ThemeAuthHttpResponse): String? {
        if (response.status == 0) {
            logFailure("entitlementState", ThemeErrorCodes.NETWORK_UNAVAILABLE)
            return null
        }
        val json = parseJson(response.body)
        val outcome = mapEntitlementState(
            httpStatus = response.status,
            success = json?.optBoolean("success") == true,
            state = json?.stringOrNull("state"),
            errorCode = json?.stringOrNull("code"),
        )
        if (outcome == null) {
            logFailure(
                "entitlementState",
                errorCodeOf(json) ?: fallbackCode(response.status),
            )
        }
        return outcome
    }

    // ------------------------------------------------------------------ 工具

    private fun logFailure(operation: String, code: String?, error: Throwable? = null) {
        val suffix = error?.let { " cause=${it.javaClass.simpleName}" }.orEmpty()
        // 单测环境里的 android.util.Log 是 stub：日志失败不能反过来影响业务结果。
        runCatching { Log.w(TAG, "$operation 失败 code=${code ?: "UNKNOWN"}$suffix") }
    }

    companion object {
        const val BASE_URL: String = "https://p.sosun.cc"
        const val PRODUCT_ID: String = "dbplay"

        private const val TAG = "ThemeAuth"

        internal fun normalizeVinForRequest(raw: String?): String? {
            val text = raw?.trim()?.uppercase().orEmpty()
            return text.takeIf { VIN_RE.matches(it) }
        }

        /** 服务端状态字符串 → 枚举；未知值必须是 [ThemeScanStatus.UNKNOWN]，不能当成功。 */
        internal fun parseScanStatus(raw: String?): ThemeScanStatus = when (raw?.trim()?.lowercase()) {
            "waiting" -> ThemeScanStatus.WAITING
            "binding" -> ThemeScanStatus.BINDING
            "bound" -> ThemeScanStatus.BOUND
            "expired" -> ThemeScanStatus.EXPIRED
            "failed" -> ThemeScanStatus.FAILED
            else -> ThemeScanStatus.UNKNOWN
        }

        /**
         * 兑换响应映射。失败时**优先返回服务端 `code`**，读不到才用 HTTP 状态兜底。
         */
        internal fun mapRedeemResponse(
            httpStatus: Int,
            success: Boolean,
            themeId: String?,
            errorCode: String?,
        ): ThemeRedeemOutcome {
            if (httpStatus == HttpURLConnection.HTTP_OK && success) {
                val id = themeId?.trim().orEmpty()
                return if (id.isEmpty()) {
                    ThemeRedeemOutcome.Failure(ThemeErrorCodes.REDEEM_FAILED)
                } else {
                    ThemeRedeemOutcome.Success(id)
                }
            }

            val code = errorCode?.trim()?.takeIf { it.isNotEmpty() }
                ?: when {
                    httpStatus == 0 -> ThemeErrorCodes.NETWORK_UNAVAILABLE
                    httpStatus >= 500 -> ThemeErrorCodes.SERVER_ERROR
                    httpStatus == HttpURLConnection.HTTP_UNAUTHORIZED ||
                        httpStatus == HttpURLConnection.HTTP_FORBIDDEN -> ThemeErrorCodes.FORBIDDEN
                    httpStatus == HttpURLConnection.HTTP_NOT_FOUND -> ThemeErrorCodes.NOT_FOUND
                    else -> ThemeErrorCodes.HTTP_ERROR
                }
            return ThemeRedeemOutcome.Failure(code)
        }

        /** 授权状态解析；`success:false` / 空 state / 非 200 一律 null。 */
        internal fun mapEntitlementState(
            httpStatus: Int,
            success: Boolean,
            state: String?,
            @Suppress("UNUSED_PARAMETER") errorCode: String?,
        ): String? {
            if (httpStatus != HttpURLConnection.HTTP_OK || !success) return null
            return state?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        }

        internal fun buildQrImageUrl(baseUrl: String, sessionId: String): String {
            val root = baseUrl.trimEnd('/')
            return "$root/api/theme/scan/qr/${encodePath(sessionId.trim())}.png"
        }

        private fun fallbackCode(httpStatus: Int): String = when {
            httpStatus == HttpURLConnection.HTTP_UNAUTHORIZED ||
                httpStatus == HttpURLConnection.HTTP_FORBIDDEN -> ThemeErrorCodes.FORBIDDEN
            httpStatus == HttpURLConnection.HTTP_NOT_FOUND -> ThemeErrorCodes.NOT_FOUND
            httpStatus >= 500 -> ThemeErrorCodes.SERVER_ERROR
            else -> ThemeErrorCodes.HTTP_ERROR
        }

        private fun encodePath(value: String): String =
            URLEncoder.encode(value, "UTF-8")

        private val VIN_RE = Regex("^[A-HJ-NPR-Z0-9]{17}$")
    }
}

/** 扫码会话：`sessionId` 用于轮询，`qrUrl` 是服务端 PNG 地址。 */
data class ThemeScanSession(
    val sessionId: String,
    val qrUrl: String,
)

enum class ThemeScanStatus {
    WAITING,
    BINDING,
    BOUND,
    EXPIRED,
    FAILED,
    UNKNOWN,
}

/** 兑换结果。失败带服务端 `code`；连接层失败时为本地兜底码。 */
sealed interface ThemeRedeemOutcome {
    data class Success(val themeId: String) : ThemeRedeemOutcome
    data class Failure(val code: String?) : ThemeRedeemOutcome
}

/** 与界面 `themeRedeemErrorMessage(code)` 共用的错误码。 */
object ThemeErrorCodes {
    const val VIN_REQUIRED: String = "VIN_REQUIRED"
    const val THEME_ID_INVALID: String = "THEME_ID_INVALID"
    const val SESSION_INVALID: String = "SESSION_INVALID"
    const val CODE_REQUIRED: String = "CODE_REQUIRED"
    const val REDEEM_FAILED: String = "REDEEM_FAILED"
    const val NETWORK_UNAVAILABLE: String = "NETWORK_UNAVAILABLE"
    const val FORBIDDEN: String = "FORBIDDEN"
    const val NOT_FOUND: String = "NOT_FOUND"
    const val SERVER_ERROR: String = "SERVER_ERROR"
    const val HTTP_ERROR: String = "HTTP_ERROR"
    const val INTERNAL_ERROR: String = "INTERNAL_ERROR"
}

// ---------------------------------------------------------------------- HTTP

internal data class ThemeAuthHttpResponse(
    val status: Int,
    val body: String,
)

internal interface ThemeHttpTransport {
    fun postJson(url: String, jsonBody: String): ThemeAuthHttpResponse
    fun getJson(url: String): ThemeAuthHttpResponse
}

internal class HttpUrlConnectionThemeHttpTransport(
    private val connectTimeoutMillis: Int = 8_000,
    private val readTimeoutMillis: Int = 8_000,
) : ThemeHttpTransport {

    override fun postJson(url: String, jsonBody: String): ThemeAuthHttpResponse =
        request(url, method = "POST", body = jsonBody)

    override fun getJson(url: String): ThemeAuthHttpResponse =
        request(url, method = "GET", body = null)

    private fun request(url: String, method: String, body: String?): ThemeAuthHttpResponse {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = connectTimeoutMillis
                readTimeout = readTimeoutMillis
                instanceFollowRedirects = false
                setRequestProperty("Accept", "application/json")
                if (method == "POST") {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
            }
            if (body != null) {
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val bytes = stream?.use { readLimited(it, MAX_BODY_BYTES) } ?: ByteArray(0)
            ThemeAuthHttpResponse(status, bytes.toString(Charsets.UTF_8))
        } catch (error: Exception) {
            ThemeAuthHttpResponse(0, "")
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    private fun readLimited(input: InputStream, limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        var total = 0
        while (total < limit) {
            val read = input.read(buffer, 0, minOf(buffer.size, limit - total))
            if (read <= 0) break
            out.write(buffer, 0, read)
            total += read
        }
        return out.toByteArray()
    }

    private companion object {
        const val MAX_BODY_BYTES = 64 * 1024
    }
}

/** `optString` 对 JSON `null` 会返回字面量 `"null"`，这里统一收口。 */
internal fun JSONObject.stringOrNull(key: String): String? =
    optString(key).trim().takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }

private fun parseJson(body: String): JSONObject? =
    runCatching { JSONObject(body) }.getOrNull()

private fun errorCodeOf(json: JSONObject?): String? =
    json?.stringOrNull("code")
