package com.dbtool.carplay.geely.vehicle

import android.content.Context
import android.os.SystemClock
import com.dbtool.carplay.api.vehicle.CarVehicleStatusField
import com.dbtool.carplay.api.vehicle.CarVehicleStatusSource
import com.dbtool.carplay.api.vehicle.CarVehicleStatusSubscription
import com.dbtool.carplay.api.vehicle.CarVehicleReadSafety
import com.dbtool.carplay.api.vehicle.GuardedVehicleStatusSource
import com.dbtool.carplay.ecarx.vehicle.EcarxIpkSignalReader

/**
 * Geely ICE-only, read-only vehicle inputs for CarPlay iAP2 VehicleStatus.
 * Uses the same authorized XUI `car_service` signal reader as [GeelyLocalFuelStatusSource]
 * so normal-privilege head-unit installs can read fuel range, low-fuel warning, outside
 * temperature, and night mode without requiring `CAR_VENDOR_EXTENSION`.
 */
class GeelyFuelVehicleStatusSource(
    context: Context,
    private val log: (String) -> Unit = {},
) : CarVehicleStatusSource {
    private val context = context.applicationContext ?: context

    private val protection = CarVehicleReadSafety.forProcess(this.context)
    private val guarded = GuardedVehicleStatusSource(object : CarVehicleStatusSource {
        override fun open(fields: Set<CarVehicleStatusField>): CarVehicleStatusSubscription =
            GeelyVehicleStatusLease(
                fields = fields,
                clientFactory = {
                    GeelyProtectedVehicleClient(protection) {
                        InstrumentVehicleStatusClient(fields)
                    }
                },
                worker = GeelyVehicleExecutor(),
                nowMillis = SystemClock::elapsedRealtime,
                log = log,
                requireFuelAvailability = false,
            )
    }, protection)

    override val enabled: Boolean get() = guarded.enabled
    override fun forSession(): CarVehicleStatusSource = guarded.forSession()
    override fun open(fields: Set<CarVehicleStatusField>): CarVehicleStatusSubscription = guarded.open(fields)

    private inner class InstrumentVehicleStatusClient(
        fields: Set<CarVehicleStatusField>,
    ) : GeelyVehiclePropertyClient {
        private val reader = EcarxIpkSignalReader(
            context,
            GeelyVehicleStatusMapping.signalsFor(fields).map { it.expectedId }.toSet(),
        )

        override fun read(signals: Set<GeelyVehicleSignal>): Map<GeelyVehicleSignal, GeelyVehicleReading> =
            signals.associateWith { signal ->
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

        override fun close() = reader.close()
    }
}
