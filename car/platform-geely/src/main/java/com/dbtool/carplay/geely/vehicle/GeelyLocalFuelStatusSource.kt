package com.dbtool.carplay.geely.vehicle

import android.content.Context
import android.os.SystemClock
import com.dbtool.carplay.api.vehicle.CarVehicleReadSafety
import com.dbtool.carplay.api.vehicle.CarVehicleStatusField
import com.dbtool.carplay.api.vehicle.CarVehicleStatusSource
import com.dbtool.carplay.api.vehicle.CarVehicleStatusSubscription
import com.dbtool.carplay.api.vehicle.GuardedVehicleStatusSource
import com.dbtool.carplay.ecarx.vehicle.EcarxIpkSignalReader

internal class GeelyLocalFuelStatusSource(
    context: Context,
    private val log: (String) -> Unit,
) : CarVehicleStatusSource {
    private val app = context.applicationContext ?: context
    private val protection = CarVehicleReadSafety.forLocalFuel(app)
    private val guarded = GuardedVehicleStatusSource(object : CarVehicleStatusSource {
        override fun open(fields: Set<CarVehicleStatusField>): CarVehicleStatusSubscription =
            GeelyVehicleStatusLease(
                fields = fields.intersect(setOf(CarVehicleStatusField.FUEL_RANGE, CarVehicleStatusField.FUEL_PERCENT)),
                clientFactory = { GeelyProtectedVehicleClient(protection) { InstrumentFuelClient() } },
                worker = GeelyVehicleExecutor("geely-local-fuel"),
                nowMillis = SystemClock::elapsedRealtime,
                log = log,
                // OSN2's XUI property wrapper carries identity and value, but no HAL timestamps.
                requireFuelAvailability = false,
            )
    }, protection)

    override val enabled: Boolean get() = guarded.enabled
    override fun forSession(): CarVehicleStatusSource = guarded.forSession()
    override fun open(fields: Set<CarVehicleStatusField>): CarVehicleStatusSubscription = guarded.open(fields)

    private inner class InstrumentFuelClient : GeelyVehiclePropertyClient {
        private val reader = EcarxIpkSignalReader(app, GeelyVehicleStatusMapping
            .signalsFor(setOf(CarVehicleStatusField.FUEL_RANGE, CarVehicleStatusField.FUEL_PERCENT)).map { it.expectedId }.toSet())

        override fun read(signals: Set<GeelyVehicleSignal>): Map<GeelyVehicleSignal, GeelyVehicleReading> =
            signals.associateWith { signal ->
                val id = signal.expectedId
                val property = reader.readInt(id)?.let { value ->
                    GeelyVehicleProperty(id, 1, value, SystemClock.elapsedRealtime())
                }
                GeelyVehicleReading(id, property)
            }

        override fun close() = reader.close()
    }
}
