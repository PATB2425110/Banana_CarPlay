package com.dbtool.carplay.api.vehicle

import android.content.Context

/** Dedicated preferences: an old settings draft/import cannot silently re-enable a tripped reader. */
class CarVehicleReadSafety private constructor(context: Context, preferencesName: String) : CarVehicleReadProtection {
    private val prefs = runCatching {
        (context.applicationContext ?: context)
            .getSharedPreferences(preferencesName, Context.MODE_PRIVATE)
    }.getOrNull()
    private val policy = VehicleReadSafetyPolicy(object : VehicleReadSafetyStore {
        override fun load(): VehicleReadSafetyState {
            val values = prefs ?: return VehicleReadSafetyState(disabledReason = "保护存储不可用，车辆读取已关闭")
            // 迁移：旧版默认 false，新版默认 true。首次加载新版时强制开启。
            if (preferencesName == "car_local_fuel_read_safety" && !values.getBoolean("migrated_v2", false)) {
                values.edit().putBoolean("enabled", true).putBoolean("migrated_v2", true).commit()
            }
            return VehicleReadSafetyState(
                enabled = values.getBoolean("enabled", preferencesName == "car_local_fuel_read_safety"),
                interruptedSession = values.getBoolean("active_reading", false),
                disabledReason = values.getString("disabled_reason", null),
            )
        }
        override fun save(state: VehicleReadSafetyState): Boolean {
            val editor = prefs?.edit() ?: return false
            return editor.putBoolean("enabled", state.enabled)
                .putBoolean("active_reading", state.interruptedSession)
                .putString("disabled_reason", state.disabledReason).commit()
        }
    })

    override fun state() = policy.state()
    fun setEnabled(enabled: Boolean) = policy.setEnabled(enabled)
    override fun beginSession() = policy.beginSession()
    override fun endSession(token: Long) = policy.endSession(token)
    override fun trip(reason: String) = policy.trip(reason)
    override fun observe(listener: (VehicleReadSafetyState) -> Unit) = policy.observe(listener)

    companion object {
        @Volatile private var instance: CarVehicleReadSafety? = null
        @Volatile private var localFuelInstance: CarVehicleReadSafety? = null
        @Synchronized fun forProcess(context: Context): CarVehicleReadSafety =
            instance ?: CarVehicleReadSafety(context, "car_vehicle_read_safety").also { instance = it }

        @Synchronized fun forLocalFuel(context: Context): CarVehicleReadSafety =
            localFuelInstance ?: CarVehicleReadSafety(context, "car_local_fuel_read_safety")
                .also { localFuelInstance = it }

        /** No exception is swallowed: preserve the existing crash handler/Android termination. */
        @Synchronized fun installCrashProtection(context: Context) {
            val safety = forProcess(context) // Recover before platform/controller can create a source.
            val localFuel = forLocalFuel(context)
            if (crashProtectionInstalled) return
            val previous = Thread.getDefaultUncaughtExceptionHandler()
            try {
                Thread.setDefaultUncaughtExceptionHandler(VehicleReadCrashHandler(safety, previous, localFuel))
                crashProtectionInstalled = true
            } catch (error: Throwable) {
                safety.trip("无法安装车辆读取崩溃保护，读取保持关闭")
                localFuel.trip("无法安装车辆读取崩溃保护，读取保持关闭")
                throw error
            }
        }
        private var crashProtectionInstalled = false
    }
}

/** Chaining is in finally: even protection/storage/classification failure must not mask a crash. */
internal class VehicleReadCrashHandler(
    private val safety: CarVehicleReadProtection,
    private val previous: Thread.UncaughtExceptionHandler?,
    private val localFuel: CarVehicleReadProtection? = null,
) : Thread.UncaughtExceptionHandler {
    override fun uncaughtException(thread: Thread, error: Throwable) {
        try {
            if (VehicleReadCrashClassifier.isVehicleReadFailure(thread.name, error)) {
                val reason = "车辆读取相关异常，已自动关闭：${error.javaClass.simpleName}"
                if (thread.name != "geely-local-fuel") safety.trip(reason)
                if (localFuel?.state()?.interruptedSession == true) localFuel.trip(reason)
            }
        } catch (_: Throwable) {
            // The active-reading marker is the fallback if persisting an explicit trip fails.
        } finally {
            if (previous != null) previous.uncaughtException(thread, error) else throw error
        }
    }
}

object VehicleReadCrashClassifier {
    fun isVehicleReadFailure(threadName: String, error: Throwable): Boolean {
        if (threadName in setOf("geely-vehicle-status", "geely-standard-car-sdk", "geely-local-fuel")) return true
        val seen = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Throwable, Boolean>())
        var current: Throwable? = error
        repeat(16) {
            val value = current ?: return false
            if (!seen.add(value)) return false
            if (value.stackTrace.any { it.className.startsWith("com.dbtool.carplay.geely.vehicle.") }) return true
            current = value.cause
        }
        return false
    }
}
