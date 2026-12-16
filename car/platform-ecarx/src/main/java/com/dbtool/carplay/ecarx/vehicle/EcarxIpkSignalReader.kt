package com.dbtool.carplay.ecarx.vehicle

import android.content.Context
import android.os.SystemClock
import android.util.Log
import java.lang.reflect.Field
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Proxy

/** Reads instrument signals through the same authorized XUI car instance as the speed sensor. */
class EcarxIpkSignalReader(
    private val context: Context,
    observedIds: Set<Int>,
    loggedIds: Set<Int> = observedIds,
    private val onSignalEvent: ((Int, Int) -> Unit)? = null,
) : AutoCloseable {
    private data class Reader(
        val sensor: Any,
        val isConnected: Method,
        val signalManager: Field,
        val propertyManager: Field,
        val getProperty: Method,
        val getPropertyId: Method,
        val getAreaId: Method,
        val getStatus: Method?,
        val getValue: Method,
    )

    private val observedIds = observedIds.toSet()
    private val loggedIds = loggedIds.toSet()
    private var reader: Reader? = null
    private var retryAt = 0L
    private var subscriptionRetryAt = 0L
    private var subscription: Subscription? = null
    private val getterRetryAt = mutableMapOf<Int, Long>()
    private val reported = mutableMapOf<Int, String>()

    @Synchronized
    fun readInt(id: Int): Int? {
        val value = try {
            val current = reader ?: connectWhenDue() ?: return null
            // The SDK can replace its manager after reconnecting. Resolve it for each read.
            val signals = current.signalManager.get(current.sensor)
            if (signals == null || (id in observedIds && current.isConnected.invoke(current.sensor) != true)) {
                retireSubscription()
                report(id, "car_signal unavailable")
                return null
            }
            if (id in observedIds) {
                observe(current, signals)
                subscription?.sample(id)?.let { return it }
                val now = SystemClock.elapsedRealtime()
                val nextGetterAt = getterRetryAt[id] ?: 0L
                if (now < nextGetterAt) return null
                getterRetryAt[id] = now + GETTER_RETRY_MS
            }
            val properties = checkNotNull(current.propertyManager.get(signals)) { "property manager unavailable" }
            val property = current.getProperty.invoke(properties, Int::class.javaObjectType, id, 1)
            val decoded = property?.let { decode(current, it, id) }
            if (decoded != null && id in observedIds) {
                subscription?.seed(id, decoded)
            }
            decoded
        } catch (error: Exception) {
            report(id, causeName(error))
            return null
        }
        report(id, "getter ${describe(id, value)}")
        return value
    }

    @Synchronized
    fun readFloat(id: Int): Float? {
        val value = try {
            val current = reader ?: connectWhenDue() ?: return null
            val signals = current.signalManager.get(current.sensor)
            if (signals == null || (id in observedIds && current.isConnected.invoke(current.sensor) != true)) {
                retireSubscription()
                return null
            }
            if (id in observedIds) {
                observe(current, signals)
                subscription?.sampleFloat(id)?.let { return it }
                val now = SystemClock.elapsedRealtime()
                val nextGetterAt = getterRetryAt[id] ?: 0L
                if (now < nextGetterAt) return null
                getterRetryAt[id] = now + GETTER_RETRY_MS
            }
            val properties = checkNotNull(current.propertyManager.get(signals)) { "property manager unavailable" }
            val property = runCatching {
                current.getProperty.invoke(properties, Float::class.javaObjectType, id, 1)
            }.getOrNull() ?: runCatching {
                current.getProperty.invoke(properties, Int::class.javaObjectType, id, 1)
            }.getOrNull()
            val decoded = property?.let { decodeNumber(current, it)?.toFloat() }
            if (decoded != null && id in observedIds) {
                subscription?.seedFloat(id, decoded)
            }
            decoded
        } catch (error: Exception) {
            report(id, causeName(error))
            return null
        }
        return value
    }

    private fun decode(reader: Reader, property: Any, id: Int): Int? {
        // 与 SDK getIntProperty 完全对齐：不检查 area/status/propertyId，
        // 只检查 property 和 value 不为 null。
        return reader.getValue.invoke(property) as? Int
    }

    private fun decodeNumber(reader: Reader, property: Any): Number? =
        reader.getValue.invoke(property) as? Number

    private fun observe(reader: Reader, manager: Any) {
        if (subscription?.manager === manager) return
        if (subscription != null) {
            retireSubscription()
            subscriptionRetryAt = 0L
        }
        val now = SystemClock.elapsedRealtime()
        if (now < subscriptionRetryAt) return
        subscriptionRetryAt = now + 5_000L

        var pending: Subscription? = null
        try {
            val managerType = reader.signalManager.type
            val callbackType = Class.forName("${managerType.name}\$CarSignalEventCallback", false, managerType.classLoader)
            val filterType = Class.forName("ecarx.car.hardware.signal.SignalFilter", false, managerType.classLoader)
            val filter = filterType.getConstructor().newInstance()
            val add = filterType.getMethod("add", Int::class.javaObjectType)
            observedIds.forEach { add.invoke(filter, it) }
            val events = Subscription(manager, managerType.getMethod("unregisterCallback", callbackType), loggedIds)
            val callback = Proxy.newProxyInstance(callbackType.classLoader, arrayOf(callbackType)) { proxy, method, args ->
                when (method.name) {
                    "onChangeEvent" -> {
                        val property = args?.firstOrNull()
                        if (property != null) {
                            try {
                                val id = reader.getPropertyId.invoke(property) as? Int
                                if (id != null && id in observedIds) {
                                    val num = decodeNumber(reader, property)
                                    val decoded = num as? Int
                                    if (decoded != null) {
                                        events.update(id, decoded)
                                        onSignalEvent?.invoke(id, decoded)
                                    } else if (num != null) {
                                        events.updateFloat(id, num.toFloat())
                                    } else {
                                        events.clear(id)
                                    }
                                }
                            } catch (error: Exception) {
                                Log.w(TAG, "XUI signal event decode: ${causeName(error)}")
                            }
                        }
                        null
                    }
                    "onErrorEvent" -> {
                        val id = args?.firstOrNull() as? Int
                        if (id != null && id in observedIds) events.clear(id)
                        null
                    }
                    "hashCode" -> System.identityHashCode(proxy)
                    "equals" -> proxy === args?.firstOrNull()
                    "toString" -> "DBPlay instrument signal listener"
                    else -> null
                }
            }
            events.callback = callback
            pending = events
            synchronized(xuiSensorLock) {
                managerType.getMethod("registerCallback", callbackType, filterType).invoke(manager, callback, filter)
            }
            subscription = events
            getterRetryAt.clear()
            Log.i(TAG, "XUI signal subscription active: $observedIds")
        } catch (error: Exception) {
            pending?.close()
            Log.w(TAG, "XUI signal subscription $observedIds: ${causeName(error)}")
        }
    }

    @Synchronized
    override fun close() {
        retireSubscription()
        getterRetryAt.clear()
        reader = null
    }

    private fun retireSubscription() {
        val retired = subscription ?: return
        subscription = null
        getterRetryAt.clear()
        retired.close()
    }

    internal class Subscription(
        val manager: Any,
        private val unregister: Method,
        private val loggedIds: Set<Int> = emptySet(),
    ) {
        private val values = mutableMapOf<Int, Int>()
        private val floatValues = mutableMapOf<Int, Float>()
        private val lastLogged = mutableMapOf<Int, String>()
        private var closed = false
        lateinit var callback: Any

        @Synchronized
        fun sample(id: Int): Int? = values[id]

        @Synchronized
        fun sampleFloat(id: Int): Float? = floatValues[id] ?: values[id]?.toFloat()

        /** Seeds initial getter value only when no live event has arrived yet. */
        @Synchronized
        fun seed(id: Int, value: Int) {
            if (!closed && id !in values) {
                values[id] = value
                floatValues[id] = value.toFloat()
            }
        }

        @Synchronized
        fun seedFloat(id: Int, value: Float) {
            if (!closed && id !in floatValues) {
                floatValues[id] = value
            }
        }

        @Synchronized
        fun update(id: Int, value: Int) {
            if (closed) return
            values[id] = value
            floatValues[id] = value.toFloat()
            logState(id, describe(id, value))
        }

        @Synchronized
        fun updateFloat(id: Int, value: Float) {
            if (closed) return
            floatValues[id] = value
            logState(id, "value=$value")
        }

        /**
         * Clears cached value on empty/error events instead of caching `null`,
         * so [readInt] can fall back to `getProperty` after backoff and recover.
         */
        @Synchronized
        fun clear(id: Int) {
            if (closed) return
            values.remove(id)
            floatValues.remove(id)
            logState(id, "empty")
        }

        private fun logState(id: Int, state: String) {
            if (id in loggedIds && lastLogged.put(id, state) != state) {
                runCatching { Log.i(TAG, "XUI signal $id: event $state") }
            }
        }

        fun close() {
            synchronized(this) {
                closed = true
                values.clear()
                lastLogged.clear()
            }
            try {
                synchronized(xuiSensorLock) { unregister.invoke(manager, callback) }
            } catch (error: Exception) {
                Log.w(TAG, "XUI signal unsubscribe: ${causeName(error)}")
            }
        }
    }

    private fun connectWhenDue(): Reader? {
        val now = SystemClock.elapsedRealtime()
        if (now < retryAt) return null
        retryAt = now + 5_000L
        val (sensor, _) = xuiInstrumentSensor(context)
        val loader = sensor.javaClass.classLoader
        val sensorBase = Class.forName("com.ecarx.xui.adaptapi.AbsCarSignal", false, loader)
        val signalManager = sensorBase.getDeclaredField("mCarSignalManager").apply { isAccessible = true }
        val propertyManager = signalManager.type.getDeclaredField("mMgr").apply { isAccessible = true }
        // The SDK's primitive getter returns zero for an absent property, which looks like P.
        val getProperty = propertyManager.type.getMethod(
            "getProperty", Class::class.java, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
        )
        val valueType = getProperty.returnType
        return Reader(
            sensor, sensorBase.getMethod("isECarXCarConnected"), signalManager, propertyManager, getProperty,
            valueType.getMethod("getPropertyId"), valueType.getMethod("getAreaId"),
            valueType.methods.firstOrNull { it.name == "getStatus" && it.parameterCount == 0 },
            valueType.getMethod("getValue"),
        ).also { reader = it }
    }

    private fun report(id: Int, state: String) {
        if (id in loggedIds && reported.put(id, state) != state) {
            runCatching { Log.i(TAG, "XUI signal $id: $state") }
        }
    }

    private companion object {
        const val TAG = "dbplay-vehicle"
        const val GETTER_RETRY_MS = 2_000L

        fun describe(id: Int, value: Int?): String = when {
            value == null -> "empty"
            id == 31062 -> "available"
            else -> "value=$value"
        }

        fun causeName(error: Exception): String {
            var cause: Throwable = error
            while (cause is InvocationTargetException && cause.targetException != null) {
                cause = cause.targetException
            }
            if (cause is Error) throw cause
            return cause.javaClass.simpleName
        }
    }
}
