package com.dbtool.carplay.ecarx.vehicle

import android.content.Context
import android.util.Log
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import kotlin.math.roundToInt

internal const val SENSOR_TYPE_CAR_SPEED_FROM_IPK = 0x00101A00

/** Optional, read-only subscription to the XUI instrument-cluster speed sensor. */
class EcarxIpkSpeedSource(private val context: Context) {
    /** The caller owns the returned subscription and calls both subscribe and close off the UI thread. */
    fun subscribe(onSpeedKph: (Int?) -> Unit): AutoCloseable? =
        runCatching {
            val (sensor, sensorType) = xuiInstrumentSensor(context)
            check(sensorType.getField("SENSOR_TYPE_CAR_SPEED_FROM_IPK").getInt(null) == SENSOR_TYPE_CAR_SPEED_FROM_IPK)
            val listenerType = Class.forName("${sensorType.name}\$ISensorListener", false, context.classLoader)
            subscribeIpkSpeed(sensor, sensorType, listenerType, onSpeedKph)
        }.onFailure { logSpeedFailure("XUI instrument speed unavailable", it) }.getOrNull()
}

/**
 * Process-wide lock serializing ECarX `Car.create` / `ISensor` / `CarSignalManager`
 * listener registration & unregistration. ECarX's `AbsSensorFunction` reuses an
 * unsynchronized listener list internally; concurrent registration across threads
 * throws `ConcurrentModificationException`.
 */
internal val xuiSensorLock = Any()

private var cachedInstrumentSensor: Pair<Any, Class<*>>? = null

internal fun xuiInstrumentSensor(context: Context): Pair<Any, Class<*>> = synchronized(xuiSensorLock) {
    cachedInstrumentSensor?.let { return it }
    val appContext = context.applicationContext ?: context
    val create = Class.forName("com.ecarx.xui.adaptapi.car.Car", true, appContext.classLoader)
        .getMethod("create", Context::class.java)
    // Use the SDK factory so its normal permission check applies.
    val car = checkNotNull(create.invoke(null, appContext))
    val getSensorManager = create.returnType.getMethod("getSensorManager")
    val pair = checkNotNull(getSensorManager.invoke(car)) to getSensorManager.returnType
    cachedInstrumentSensor = pair
    pair
}

internal fun subscribeIpkSpeed(
    sensor: Any,
    sensorType: Class<*>,
    listenerType: Class<*>,
    onSpeedKph: (Int?) -> Unit,
): AutoCloseable? {
    val register = sensorType.getMethod("registerListener", listenerType, Int::class.javaPrimitiveType)
    val unregister = sensorType.getMethod("unregisterListener", listenerType)
    val handler = IpkSpeedListener(onSpeedKph)
    val listener = Proxy.newProxyInstance(listenerType.classLoader, arrayOf(listenerType), handler)
    val subscription = AutoCloseable {
        if (handler.retire()) {
            runCatching { synchronized(xuiSensorLock) { unregister.invoke(sensor, listener) } }
                .onFailure { logSpeedFailure("XUI instrument speed unsubscribe failed", it) }
        }
    }
    try {
        val registered = synchronized(xuiSensorLock) {
            register.invoke(sensor, listener, SENSOR_TYPE_CAR_SPEED_FROM_IPK) == true
        }
        if (registered) return subscription
    } catch (error: Throwable) {
        subscription.close()
        throw error
    }
    subscription.close()
    return null
}

private class IpkSpeedListener(private val onSpeedKph: (Int?) -> Unit) : InvocationHandler {
    private var closed = false
    private var supported = true

    @Synchronized
    fun retire(): Boolean {
        if (closed) return false
        closed = true
        return true
    }

    @Synchronized
    override fun invoke(proxy: Any, method: Method, args: Array<out Any?>?): Any? {
        val forSpeed = !closed && args?.firstOrNull() == SENSOR_TYPE_CAR_SPEED_FROM_IPK
        return when (method.name) {
            "onSensorValueChanged" -> {
                if (forSpeed && supported) {
                    onSpeedKph((args?.getOrNull(1) as? Float)?.let(::toSpeedKph))
                }
                null
            }
            "onSensorSupportChanged" -> {
                if (forSpeed) {
                    supported = (args?.getOrNull(1) as? Enum<*>)?.name == "active"
                    if (!supported) onSpeedKph(null)
                }
                null
            }
            "equals" -> proxy === args?.firstOrNull()
            "hashCode" -> System.identityHashCode(proxy)
            "toString" -> "EcarxIpkSpeedListener"
            else -> null
        }
    }
}

private fun toSpeedKph(metersPerSecond: Float): Int? {
    // Float.MIN_VALUE is the SDK's sentinel for an unavailable speed or unit.
    if (!metersPerSecond.isFinite() || metersPerSecond < 0f || metersPerSecond == Float.MIN_VALUE) return null
    return (metersPerSecond.toDouble() * 3.6).roundToInt().takeIf { it in 0..999 }
}

private fun logSpeedFailure(message: String, error: Throwable) {
    runCatching { Log.w("EcarxIpkSpeed", message, error) }
}
