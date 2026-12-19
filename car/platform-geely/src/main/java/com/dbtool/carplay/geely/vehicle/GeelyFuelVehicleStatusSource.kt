package com.dbtool.carplay.geely.vehicle

import android.content.Context
import android.os.SystemClock
import com.dbtool.carplay.api.vehicle.CarVehicleReadSafety
import com.dbtool.carplay.api.vehicle.CarVehicleStatusField
import com.dbtool.carplay.api.vehicle.CarVehicleStatusSnapshot
import com.dbtool.carplay.api.vehicle.CarVehicleStatusSource
import com.dbtool.carplay.api.vehicle.CarVehicleStatusSubscription
import com.dbtool.carplay.api.vehicle.GuardedVehicleStatusSource
import com.dbtool.carplay.ecarx.vehicle.EcarxIpkSignalReader
import java.lang.reflect.Method
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt

/**
 * Geely ICE-only, read-only vehicle inputs for CarPlay iAP2 VehicleStatus.
 * Uses the same authorized XUI `car_service` signal reader as [GeelyLocalFuelStatusSource]
 * so normal-privilege head-unit installs can read fuel range, low-fuel warning, outside
 * temperature, and night mode without requiring `CAR_VENDOR_EXTENSION`.
 * When [CarVehicleStatusField.INSIDE_TEMPERATURE] is requested, also polls XUI `ISensor`
 * (`SENSOR_TYPE_TEMPERATURE_INDOOR = 0x100c00`) via reflection (never touches `Customize`).
 */
class GeelyFuelVehicleStatusSource(
    context: Context,
    private val log: (String) -> Unit = {},
) : CarVehicleStatusSource {
    private val context = context.applicationContext ?: context

    private val protection = CarVehicleReadSafety.forProcess(this.context)
    private val guarded = GuardedVehicleStatusSource(object : CarVehicleStatusSource {
        override fun open(fields: Set<CarVehicleStatusField>): CarVehicleStatusSubscription {
            val cabinTemp = AtomicReference<Int?>(null)
            val wantsCabinTemp = CarVehicleStatusField.INSIDE_TEMPERATURE in fields
            val lease = GeelyVehicleStatusLease(
                fields = fields,
                clientFactory = {
                    GeelyProtectedVehicleClient(protection) {
                        InstrumentVehicleStatusClient(fields, cabinTemp, wantsCabinTemp)
                    }
                },
                worker = GeelyVehicleExecutor(),
                nowMillis = SystemClock::elapsedRealtime,
                log = log,
                requireFuelAvailability = false,
            )
            if (!wantsCabinTemp) return lease
            return object : CarVehicleStatusSubscription {
                override fun latest(): CarVehicleStatusSnapshot {
                    val base = lease.latest()
                    return base.copy(insideTemperatureC = cabinTemp.get())
                }

                override fun close() {
                    cabinTemp.set(null)
                    lease.close()
                }
            }
        }
    }, protection)

    override val enabled: Boolean get() = guarded.enabled
    override fun forSession(): CarVehicleStatusSource = guarded.forSession()
    override fun open(fields: Set<CarVehicleStatusField>): CarVehicleStatusSubscription = guarded.open(fields)

    private inner class InstrumentVehicleStatusClient(
        fields: Set<CarVehicleStatusField>,
        private val cabinTemp: AtomicReference<Int?>,
        private val wantsCabinTemp: Boolean,
    ) : GeelyVehiclePropertyClient {
        private val reader = EcarxIpkSignalReader(
            context,
            GeelyVehicleStatusMapping.signalsFor(fields).map { it.expectedId }.toSet(),
        )
        private var indoorSensor: Pair<Any, Method>? = null
        private var indoorSensorInitFailed = false

        override fun read(signals: Set<GeelyVehicleSignal>): Map<GeelyVehicleSignal, GeelyVehicleReading> {
            if (wantsCabinTemp) {
                cabinTemp.set(readCabinTempC())
            }
            return signals.associateWith { signal ->
                val id = signal.expectedId
                val property = reader.readInt(id)?.let { value ->
                    GeelyVehicleProperty(
                        propertyId = id,
                        areaId = 1,
                        value = value,
                        receiptTimeMillis = SystemClock.elapsedRealtime(),
                        hasStatus = true,
                        status = 0,
                    )
                }
                GeelyVehicleReading(id, property)
            }
        }

        private fun readCabinTempC(): Int? {
            if (indoorSensorInitFailed) return null
            return runCatching {
                val pair = indoorSensor ?: initIndoorSensor().also { indoorSensor = it }
                val raw = (pair.second.invoke(pair.first, SENSOR_TYPE_TEMPERATURE_INDOOR) as? Number)?.toFloat()
                validCabinTempC(raw)
            }.onFailure { error ->
                if (indoorSensor == null) {
                    indoorSensorInitFailed = true
                    log("XUI indoor temp sensor unavailable: ${error.javaClass.simpleName}: ${error.message}")
                }
            }.getOrNull()
        }

        private fun initIndoorSensor(): Pair<Any, Method> {
            val create = Class.forName("com.ecarx.xui.adaptapi.car.Car", true, context.classLoader)
                .getMethod("create", Context::class.java)
            val car = checkNotNull(create.invoke(null, context))
            val getSensorManager = create.returnType.getMethod("getSensorManager")
            val sensor = checkNotNull(getSensorManager.invoke(car))
            val getter = getSensorManager.returnType.getMethod("getSensorLatestValue", Int::class.javaPrimitiveType)
            return sensor to getter
        }

        override fun close() {
            cabinTemp.set(null)
            indoorSensor = null
            reader.close()
        }
    }

    internal companion object {
        const val SENSOR_TYPE_TEMPERATURE_INDOOR = 0x100c00

        /** Accept only (-40°C, 90°C) excluding unready 0.0f / NaN / Inf. */
        fun validCabinTempC(raw: Float?): Int? {
            if (raw == null || raw.isNaN() || raw.isInfinite()) return null
            if (raw == 0.0f) return null
            if (raw <= -40.0f || raw >= 90.0f) return null
            return raw.roundToInt()
        }
    }
}
