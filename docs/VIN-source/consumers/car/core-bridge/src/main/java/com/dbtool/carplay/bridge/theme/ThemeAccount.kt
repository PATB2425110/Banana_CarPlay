package com.dbtool.carplay.bridge.theme

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.provider.Settings
import android.util.Log
import java.util.UUID

/**
 * 主题授权的「这台车是谁」。
 *
 * 服务端的 `scan/create` / `redeem` 都要 `deviceId` + `vin`：
 *
 * - **deviceId**：设备指纹。优先 `Settings.Secure.ANDROID_ID`；它为空或
 *   `unknown` 时退回 `Build.SERIAL`；两者都没有时本地生成一个随机串并
 *   **持久化**，保证后续每次调用都返回同一个值（幂等）。
 * - **vin**：只读 `dbplay_vin_cache` 里已有的缓存（与 `CarVinReader` /
 *   `ClusterThemeRepository` 同一份），并按 17 位 VIN 字符集重新校验。
 *   本类**不**主动去车机总线/属性里读 VIN —— 那是 `CarVinReader` 的职责，
 *   这里再开一条读取链只会多一份不一致的缓存。
 *
 * 纯 JVM 单测只碰 [resolveDeviceId] / [normalizeVin] 这类无 Android 依赖的
 * 纯函数；[deviceId] / [vin] 的上下文读取在真机上才算数。
 */
object ThemeAccount {

    private const val TAG = "ThemeAccount"

    internal const val PREFS_DEVICE = "dbplay_theme_device"
    internal const val KEY_DEVICE_ID = "device_id"
    internal const val PREFS_VIN = "dbplay_vin_cache"
    internal const val KEY_VIN = "vin"

    /** VIN 字符集：不含 I / O / Q（与 GB 16735 一致）。 */
    private val VIN_RE = Regex("^[A-HJ-NPR-Z0-9]{17}$")

    /**
     * 不可用的设备标识占位值。
     *
     * `Build.SERIAL` 在 Android 8+ 没有 READ_PHONE_STATE 时返回 `"unknown"`，
     * 部分 ROM 会返回 `"null"` / `"0"`；这些都不能当设备指纹。
     */
    private val UNUSABLE_IDS = setOf("", "unknown", "null", "0", "-1")

    /** 稳定的设备标识（幂等：同一个 Context 反复调用结果不变）。 */
    @Suppress("DEPRECATION")
    fun deviceId(context: Context): String {
        val appContext = context.applicationContext
        val store = SharedPrefsDeviceIdStore(
            appContext.getSharedPreferences(PREFS_DEVICE, Context.MODE_PRIVATE),
        )
        val androidId = runCatching {
            Settings.Secure.getString(appContext.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull()
        return resolveDeviceId(
            androidId = androidId,
            serial = runCatching { Build.SERIAL }.getOrNull(),
            store = store,
        )
    }

    /**
     * 已缓存的 VIN；没有缓存、或缓存值不是合法 17 位 VIN 时返回 null。
     *
     * 校验前先 `trim` + 转大写：车机属性偶尔带换行/空格，直接按长度判断
     * 会把"看起来是 17 位"的脏值送去服务端。
     */
    fun vin(context: Context): String? {
        val raw = runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS_VIN, Context.MODE_PRIVATE)
                .getString(KEY_VIN, null)
        }.getOrNull()
        return normalizeVin(raw)
    }

    // ------------------------------------------------------------------ 纯函数

    /**
     * VIN 规范化：`trim` + 大写 + 17 位字符集校验。
     *
     * 不合法返回 null（调用方据此显示「未识别到车辆 VIN，无法授权」）。
     */
    internal fun normalizeVin(raw: String?): String? {
        val text = raw?.trim()?.uppercase().orEmpty()
        return text.takeIf { VIN_RE.matches(it) }
    }

    /**
     * deviceId 决策（纯函数，单测入口）。
     *
     * 顺序：
     * 1. 本地已持久化的值 —— 只要不是占位词就原样返回（保证幂等，哪怕
     *    这次系统又给出了新的 ANDROID_ID 也不改变已有指纹）；
     * 2. `ANDROID_ID`（长度 ≥ 8 且不是 unknown / 全 0）；
     * 3. `Build.SERIAL`；
     * 4. 新生成 16 位十六进制并立刻写回。
     */
    internal fun resolveDeviceId(
        androidId: String?,
        serial: String?,
        store: DeviceIdStore,
    ): String {
        val saved = store.read()?.trim()
        if (saved != null && isUsableId(saved)) return saved

        val android = androidId?.trim()
        if (android != null && isUsableAndroidId(android)) {
            store.write(android)
            return android
        }

        val fromSerial = serial?.trim()
        if (fromSerial != null && isUsableSerial(fromSerial)) {
            store.write(fromSerial)
            return fromSerial
        }

        val generated = UUID.randomUUID().toString().replace("-", "").take(16)
        runCatching { store.write(generated) }.onFailure {
            runCatching { Log.w(TAG, "设备标识持久化失败：${it.javaClass.simpleName}") }
        }
        return generated
    }

    /** 持久化逻辑的 SharedPreferences 入口；单测可直接传内存实现。 */
    internal fun resolveDeviceId(
        androidId: String?,
        serial: String?,
        prefs: SharedPreferences,
    ): String = resolveDeviceId(androidId, serial, SharedPrefsDeviceIdStore(prefs))

    private fun isUsableId(raw: String?): Boolean =
        raw != null && raw.trim().lowercase() !in UNUSABLE_IDS

    private fun isUsableAndroidId(raw: String?): Boolean {
        val text = raw?.trim().orEmpty()
        if (text.length < 8 || text.lowercase() in UNUSABLE_IDS) return false
        return text.any { it != '0' }
    }

    private fun isUsableSerial(raw: String?): Boolean =
        raw != null && raw.trim().lowercase() !in UNUSABLE_IDS

    /** 设备标识的持久化抽象（单测用内存实现，不依赖 Android）。 */
    internal interface DeviceIdStore {
        fun read(): String?
        fun write(value: String)
    }

    private class SharedPrefsDeviceIdStore(
        private val prefs: SharedPreferences,
    ) : DeviceIdStore {
        override fun read(): String? = prefs.getString(KEY_DEVICE_ID, null)

        override fun write(value: String) {
            prefs.edit().putString(KEY_DEVICE_ID, value).apply()
        }
    }
}
