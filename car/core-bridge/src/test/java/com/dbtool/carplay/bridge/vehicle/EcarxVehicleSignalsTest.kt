package com.dbtool.carplay.bridge.vehicle

import java.util.concurrent.CopyOnWriteArrayList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EcarxVehicleSignalsTest {

    @Test
    fun `全部读成功时四个字段都有值`() {
        val source = FakePropertySource(
            values = mutableMapOf(
                EcarxVehicleSignals.SIGNAL_VEH_SPEED to 72,
                EcarxVehicleSignals.SIGNAL_SPEED_UNIT to 0,
                EcarxVehicleSignals.SIGNAL_ENGINE_SPEED_SAFE to 1_850,
                EcarxVehicleSignals.SIGNAL_ENGINE_SPEED to 999,
                EcarxVehicleSignals.SIGNAL_GEAR to 4,
                EcarxVehicleSignals.SIGNAL_GEAR_LEVER to EcarxVehicleSignals.GEAR_LEVER_D,
                EcarxVehicleSignals.SIGNAL_OUTSIDE_TEMP to 23,
            ),
        )
        val signals = EcarxVehicleSignals(propertySource = source, clock = { 1_234L })

        val snapshot = signals.snapshot()

        assertEquals(72, snapshot.speedKph)
        assertEquals(1_850, snapshot.rpm)
        assertEquals("D4", snapshot.gear)
        assertEquals(23, snapshot.outsideTempC)
        assertEquals(1_234L, snapshot.atElapsedMs)
        assertTrue(snapshot.hasAny)
    }

    @Test
    fun `读车速抛异常只影响车速`() {
        val source = FakePropertySource(
            values = mutableMapOf(
                EcarxVehicleSignals.SIGNAL_VEH_SPEED to 72,
                EcarxVehicleSignals.SIGNAL_SPEED_UNIT to 0,
                EcarxVehicleSignals.SIGNAL_ENGINE_SPEED_SAFE to 1_850,
                EcarxVehicleSignals.SIGNAL_ENGINE_SPEED to 999,
                EcarxVehicleSignals.SIGNAL_GEAR to 3,
                EcarxVehicleSignals.SIGNAL_GEAR_LEVER to EcarxVehicleSignals.GEAR_LEVER_N,
                EcarxVehicleSignals.SIGNAL_OUTSIDE_TEMP to 23,
            ),
            failingIds = mutableSetOf(EcarxVehicleSignals.SIGNAL_VEH_SPEED),
        )
        val signals = EcarxVehicleSignals(propertySource = source)

        val snapshot = signals.snapshot()

        assertNull(snapshot.speedKph)
        assertEquals(1_850, snapshot.rpm)
        assertEquals("N", snapshot.gear)
        assertEquals(23, snapshot.outsideTempC)
    }

    @Test
    fun `安全转速为负值时回落显示转速`() {
        val source = FakePropertySource(
            values = mutableMapOf(
                EcarxVehicleSignals.SIGNAL_ENGINE_SPEED_SAFE to -1,
                EcarxVehicleSignals.SIGNAL_ENGINE_SPEED to 1_200,
            ),
        )
        val signals = EcarxVehicleSignals(propertySource = source)

        assertEquals(1_200, signals.snapshot().rpm)
    }

    @Test
    fun `安全转速有效时优先于显示转速`() {
        val source = FakePropertySource(
            values = mutableMapOf(
                EcarxVehicleSignals.SIGNAL_ENGINE_SPEED_SAFE to 2_600,
                EcarxVehicleSignals.SIGNAL_ENGINE_SPEED to 999,
            ),
        )
        val signals = EcarxVehicleSignals(propertySource = source)

        assertEquals(2_600, signals.snapshot().rpm)
    }

    @Test
    fun `全部抛异常时返回空快照`() {
        val source = FakePropertySource(failAll = true)
        val signals = EcarxVehicleSignals(propertySource = source)

        val snapshot = signals.snapshot()

        assertNull(snapshot.speedKph)
        assertNull(snapshot.rpm)
        assertNull(snapshot.gear)
        assertNull(snapshot.outsideTempC)
        assertFalse(snapshot.hasAny)
    }

    @Test
    fun `单位为 mph 时车速换算成公里每小时并四舍五入`() {
        val source = FakePropertySource(
            values = mutableMapOf(
                EcarxVehicleSignals.SIGNAL_VEH_SPEED to 60,
                EcarxVehicleSignals.SIGNAL_SPEED_UNIT to EcarxVehicleSignals.SPEED_UNIT_MPH,
            ),
        )
        val signals = EcarxVehicleSignals(propertySource = source)

        assertEquals(97, signals.snapshot().speedKph)
    }

    @Test
    fun `实际档位和档位杆位置组合为具体显示`() {
        val known = EcarxVehicleSignals(
            propertySource = FakePropertySource(
                values = mutableMapOf(
                    EcarxVehicleSignals.SIGNAL_GEAR to 6,
                    EcarxVehicleSignals.SIGNAL_GEAR_LEVER to EcarxVehicleSignals.GEAR_LEVER_M,
                    EcarxVehicleSignals.SIGNAL_OUTSIDE_TEMP to 18,
                ),
            ),
        )
        val unknown = EcarxVehicleSignals(
            propertySource = FakePropertySource(
                values = mutableMapOf(
                    EcarxVehicleSignals.SIGNAL_GEAR to EcarxVehicleSignals.GEAR_INDICATION_R,
                    EcarxVehicleSignals.SIGNAL_GEAR_LEVER to EcarxVehicleSignals.GEAR_LEVER_R,
                    EcarxVehicleSignals.SIGNAL_OUTSIDE_TEMP to 18,
                ),
            ),
        )

        assertEquals("M6", known.snapshot().gear)
        assertEquals("R", unknown.snapshot().gear)
    }

    @Test
    fun `D 和 M 模式显示 1 到 8 挡`() {
        for (gear in 1..8) {
            val drive = EcarxVehicleSignals(
                propertySource = FakePropertySource(values = mutableMapOf(
                    EcarxVehicleSignals.SIGNAL_GEAR to gear,
                    EcarxVehicleSignals.SIGNAL_GEAR_LEVER to EcarxVehicleSignals.GEAR_LEVER_D,
                )),
            )
            val manual = EcarxVehicleSignals(
                propertySource = FakePropertySource(values = mutableMapOf(
                    EcarxVehicleSignals.SIGNAL_GEAR to gear,
                    EcarxVehicleSignals.SIGNAL_GEAR_LEVER to EcarxVehicleSignals.GEAR_LEVER_M,
                )),
            )
            assertEquals("D$gear", drive.snapshot().gear)
            assertEquals("M$gear", manual.snapshot().gear)
        }
    }

    @Test
    fun `D 档优先读 31567 实际挡位，缺失时回落 D`() {
        for (gear in 1..8) {
            val ptActual = EcarxVehicleSignals(
                propertySource = FakePropertySource(values = mutableMapOf(
                    EcarxVehicleSignals.SIGNAL_PT_GEAR_ACT to gear,
                    EcarxVehicleSignals.SIGNAL_GEAR to -1,
                    EcarxVehicleSignals.SIGNAL_GEAR_LEVER to EcarxVehicleSignals.GEAR_LEVER_D,
                )),
            )
            assertEquals("D$gear", ptActual.snapshot().gear)
        }
        val leverOnly = FakePropertySource(values = mutableMapOf(
            EcarxVehicleSignals.SIGNAL_GEAR to -1,
            EcarxVehicleSignals.SIGNAL_GEAR_LEVER to EcarxVehicleSignals.GEAR_LEVER_D,
        ))
        assertEquals("D", EcarxVehicleSignals(propertySource = leverOnly).snapshot().gear)
        val manualFallback = FakePropertySource(values = mutableMapOf(
            EcarxVehicleSignals.SIGNAL_GEAR_LEVER to EcarxVehicleSignals.GEAR_LEVER_M,
        ))
        assertEquals("M", EcarxVehicleSignals(propertySource = manualFallback).snapshot().gear)
        val recOnlyWithoutLever = FakePropertySource(values = mutableMapOf(
            EcarxVehicleSignals.SIGNAL_GEAR to 3,
        ))
        assertNull(EcarxVehicleSignals(propertySource = recOnlyWithoutLever).snapshot().gear)
    }

    @Test
    fun `沉浸卡片短退避后能从空读数恢复到 P`() {
        var now = 1_000L
        val source = FakePropertySource(values = mutableMapOf(EcarxVehicleSignals.SIGNAL_GEAR_LEVER to 0))
        val signals = EcarxVehicleSignals(source, clock = { now }, failureBackoffMillis = 1_000L)
        assertEquals("P", signals.snapshot().gear)

        now += 200
        source.values.clear()
        assertNull(signals.snapshot().gear)
        source.values[EcarxVehicleSignals.SIGNAL_GEAR_LEVER] = 0
        now += 999
        assertNull(signals.snapshot().gear)
        now += 1
        assertEquals("P", signals.snapshot().gear)
    }

    @Test
    fun `连续失败后三十秒内不再访问属性源`() {
        var now = 0L
        val source = FakePropertySource(failAll = true)
        val signals = EcarxVehicleSignals(propertySource = source, clock = { now })

        signals.snapshot()
        val callsAfterFirstFailure = source.calls.size
        // 车辆快照在失败路径共访问 ALL_SIGNAL_IDS 中的全部属性（含近光/远光）。
        val expectedCount = EcarxVehicleSignals.ALL_SIGNAL_IDS.size
        assertEquals(expectedCount, callsAfterFirstFailure)

        now = EcarxVehicleSignals.FAILURE_BACKOFF_MILLIS - 1
        assertFalse(signals.snapshot().hasAny)
        assertEquals(callsAfterFirstFailure, source.calls.size)

        now = EcarxVehicleSignals.FAILURE_BACKOFF_MILLIS
        signals.snapshot()
        assertEquals(callsAfterFirstFailure + expectedCount, source.calls.size)
    }

    @Test
    fun `近光和远光状态仅接受 0 灭 1 亮，其余视为无效`() {
        val source = FakePropertySource()
        source.values[EcarxVehicleSignals.SIGNAL_LOW_BEAM] = 1
        source.values[EcarxVehicleSignals.SIGNAL_HIGH_BEAM] = 0
        val signals = EcarxVehicleSignals(source, clock = { 100L })

        val snap1 = signals.snapshot()
        assertEquals(true, snap1.lowBeamOn)
        assertEquals(false, snap1.highBeamOn)

        source.values[EcarxVehicleSignals.SIGNAL_LOW_BEAM] = 255
        source.values[EcarxVehicleSignals.SIGNAL_HIGH_BEAM] = 1
        val snap2 = signals.snapshot()
        assertNull(snap2.lowBeamOn)
        assertEquals(true, snap2.highBeamOn)

        source.values.clear()
        source.values[EcarxVehicleSignals.SIGNAL_LOW_BEAM] = -1
        source.values[EcarxVehicleSignals.SIGNAL_NIGHT_MODE] = 0
        source.values[EcarxVehicleSignals.SIGNAL_HIGH_BEAM] = 1
        val snapNightFallback = signals.snapshot()
        assertEquals(true, snapNightFallback.lowBeamOn)
        assertEquals(true, snapNightFallback.highBeamOn)

        source.values[EcarxVehicleSignals.SIGNAL_NIGHT_MODE] = 1
        val snapDay = signals.snapshot()
        assertEquals(false, snapDay.lowBeamOn)

        source.values.clear()
        source.values[EcarxVehicleSignals.SIGNAL_HIGH_BEAM] = 0
        source.values[EcarxVehicleSignals.SIGNAL_FLASH] = 1
        val snapFlash = signals.snapshot()
        assertEquals(true, snapFlash.highBeamOn)
    }

    @Test
    fun `成功后失败计数清零`() {
        var now = 0L
        val source = FakePropertySource(failAll = true)
        val signals = EcarxVehicleSignals(propertySource = source, clock = { now })

        signals.snapshot()
        assertEquals(1, signals.failureCount)

        now = EcarxVehicleSignals.FAILURE_BACKOFF_MILLIS
        source.failAll = false
        source.values[EcarxVehicleSignals.SIGNAL_OUTSIDE_TEMP] = 20
        signals.snapshot()
        assertEquals(0, signals.failureCount)

        now += 1
        source.failAll = true
        signals.snapshot()
        assertEquals(1, signals.failureCount)
    }

    @Test
    fun `类不可用时 isAvailable 返回 false 且不抛`() {
        val unavailable = EcarxVehicleSignals(
            propertySource = FakePropertySource(available = false),
            clock = { 0L },
        )
        assertFalse(unavailable.isAvailable())

        // 本机 JVM 没有车机服务：默认反射源也必须走降级而不是抛异常。
        val nonCarMachine = EcarxVehicleSignals(clock = { 0L })
        assertFalse(nonCarMachine.isAvailable())
    }

    private class FakePropertySource(
        val values: MutableMap<Int, Int> = mutableMapOf(),
        private val failingIds: MutableSet<Int> = mutableSetOf(),
        var failAll: Boolean = false,
        private var available: Boolean = true,
    ) : PropertySource {
        val calls = CopyOnWriteArrayList<Int>()

        override fun int(id: Int): Int? {
            calls += id
            if (failAll || id in failingIds) error("fake signal failure")
            return values[id]
        }

        override fun isAvailable(): Boolean = available
    }
}
