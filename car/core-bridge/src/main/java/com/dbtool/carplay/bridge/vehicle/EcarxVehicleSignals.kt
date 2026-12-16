package com.dbtool.carplay.bridge.vehicle

import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.dbtool.carplay.api.vehicle.CarVehicleSignals
import com.dbtool.carplay.api.vehicle.CarVehicleSnapshot
import kotlin.math.roundToInt

/**
 * 把 ECarX 的 int 属性读取抽出来，测试可注入假实现。
 *
 * 默认 [isAvailable] 为 true，便于测试只关心 [int]；真实反射实现会覆写它。
 * 这是实现层的注入点，不是给 UI 使用的车辆数据契约。
 */
fun interface PropertySource {
    fun int(id: Int): Int?

    fun float(id: Int): Float? = int(id)?.toFloat()

    fun isAvailable(): Boolean = true
}

/**
 * ECarX 车辆信号读取实现。
 *
 * 链路（与 VIN 读取的厂商服务调用同源，但按本任务书使用 `car_service`）：
 * `ServiceManager.getService("car_service")` → `IECarXCar$Stub.asInterface`
 * → `getCarService("car_signal")` → `ECarXCarPropertyManagerBase`
 * → `getIntProperty(id, 1)`。
 *
 * 反射只负责建立连接和取值；所有异常都在本类边界内吞掉，读不到即返回 null。
 * [snapshot] 会同步访问 Binder，调用方必须放在后台线程。
 */
class EcarxVehicleSignals(
    private val propertySource: PropertySource = ReflectivePropertySource(),
    private val clock: () -> Long = { SystemClock.elapsedRealtime() },
    private val failureBackoffMillis: Long = FAILURE_BACKOFF_MILLIS,
) : CarVehicleSignals {

    private val lock = Any()
    private var consecutiveFailures = 0
    private var retryAfterMs = 0L
    private var lastRpmSourceId: Int? = null
    @Volatile
    private var loggedTiltSignals = false

    override fun isAvailable(): Boolean = synchronized(lock) {
        runCatching {
            val now = clock()
            if (isMainThread() || inBackoff(now)) {
                false
            } else {
                propertySource.isAvailable()
            }
        }.getOrDefault(false)
    }

    /**
     * 读一次完整快照。
     *
     * 各项属性分别取值，任一项失败都不影响其他项。若整次快照一项都没读到，
     * 视为本轮建链/读数失败，短暂退避后再访问 Binder；任一项读到数据即视为成功，
     * 清空失败计数并解除退避。
     */
    override fun snapshot(): CarVehicleSnapshot = synchronized(lock) {
        val now = runCatching { clock() }.getOrDefault(0L)
        if (isMainThread() || inBackoff(now)) {
            return@synchronized CarVehicleSnapshot(atElapsedMs = now)
        }

        val rawSpeed = readInt(SIGNAL_VEH_SPEED)
        val speedUnit = readInt(SIGNAL_SPEED_UNIT)
        // 转速优先读安全真实值 31612；服务端用 -1 表示无效，此时按读不到处理，
        // 继续回落仪表显示值 31534。31495 在本车 ROM 的信号表中不存在（会抛
        // Invalid property Id），已移除。
        val safeRpm = readValidRpm(SIGNAL_ENGINE_SPEED_SAFE)
        val rpm = safeRpm ?: readValidRpm(SIGNAL_ENGINE_SPEED)
        if (rpm != null) {
            val sourceId = if (safeRpm != null) SIGNAL_ENGINE_SPEED_SAFE else SIGNAL_ENGINE_SPEED
            if (sourceId != lastRpmSourceId) {
                lastRpmSourceId = sourceId
                // 仅源切换时打点；JVM 单测里 android.util.Log 不可用，降级吞掉即可。
                runCatching { Log.d(TAG, "转速源切换：signalId=$sourceId value=$rpm") }
            }
        }
        val ptGearCode = readInt(SIGNAL_PT_GEAR_ACT)
        val gearCode = readInt(SIGNAL_GEAR)
        val gearLeverCode = readInt(SIGNAL_GEAR_LEVER)
        val outsideTempC = readInt(SIGNAL_OUTSIDE_TEMP)
        val lowBeamRaw = readInt(SIGNAL_LOW_BEAM)
        val nightModeRaw = readInt(SIGNAL_NIGHT_MODE)
        val highBeamRaw = readInt(SIGNAL_HIGH_BEAM)
        val flashRaw = readInt(SIGNAL_FLASH)
        val ahbcRaw = readInt(SIGNAL_AHBC)
        // 优先使用物理近光 30694；若车机未开放（返回 -1/null），回落到环境日夜 30619（0=夜间/隧道自动近光）。
        val lowBeamOn = lampOnOrNull(lowBeamRaw) ?: nightModeOnOrNull(nightModeRaw)
        // 远光灯同时兼容手动远光 30692、手动拉远光/闪灯 30688 与自动远光 30679（AHBC）：任一为 1 即亮。
        val highBeamOn = when {
            lampOnOrNull(highBeamRaw) == true || lampOnOrNull(flashRaw) == true || lampOnOrNull(ahbcRaw) == true -> true
            lampOnOrNull(highBeamRaw) == false || lampOnOrNull(flashRaw) == false || lampOnOrNull(ahbcRaw) == false -> false
            else -> null
        }
        val rollGlobal = readFloat(SIGNAL_ROLL_ANGLE_GLOBAL)
        val rollComp = readFloat(SIGNAL_ROLL_ANGLE_COMP)
        val roadIncl = readFloat(SIGNAL_ROAD_INCLINATION)
        val pitchGlobal = readFloat(SIGNAL_PITCH_ANGLE_GLOBAL)
        val tiltRaw = rollGlobal ?: rollComp ?: roadIncl ?: pitchGlobal
        if (tiltRaw != null && !loggedTiltSignals) {
            loggedTiltSignals = true
            runCatching {
                Log.i(TAG, "车辆倾斜角信号：roll=$rollGlobal comp=$rollComp road=$roadIncl pitch=$pitchGlobal")
            }
        }
        val tiltDegrees = tiltRaw?.takeIf { it.isFinite() }?.coerceIn(-24f, 24f)

        val speedKph = rawSpeed?.let {
            if (speedUnit == SPEED_UNIT_MPH) mphToKph(it) else it
        }
        val gear = gearDisplay(ptGearCode, gearCode, gearLeverCode)
        val snapshot = CarVehicleSnapshot(
            speedKph = speedKph,
            rpm = rpm,
            gear = gear,
            outsideTempC = outsideTempC,
            lowBeamOn = lowBeamOn,
            highBeamOn = highBeamOn,
            tiltDegrees = tiltDegrees,
            atElapsedMs = now,
        )

        if (snapshot.hasAny) {
            consecutiveFailures = 0
            retryAfterMs = 0L
        } else {
            consecutiveFailures++
            retryAfterMs = now + failureBackoffMillis
        }
        snapshot
    }

    /** 当前连续失败次数；供同模块诊断与单测观察退避状态。 */
    internal val failureCount: Int
        get() = synchronized(lock) { consecutiveFailures }

    private fun readInt(id: Int): Int? =
        runCatching { propertySource.int(id) }.getOrNull()

    private fun readFloat(id: Int): Float? =
        runCatching { propertySource.float(id) }.getOrNull()

    /** 转速专用读取：负值（服务端常见的 -1 无效值）一律视为读不到。 */
    private fun readValidRpm(id: Int): Int? = readInt(id)?.takeIf { it >= 0 }

    private fun inBackoff(now: Long): Boolean = now < retryAfterMs

    /** [snapshot] / [isAvailable] 可能碰同步 Binder，主线程一律降级为空数据。 */
    private fun isMainThread(): Boolean = runCatching {
        val current = Looper.myLooper()
        current != null && current == Looper.getMainLooper()
    }.getOrDefault(false)

    /**
     * OSN2.0 档位信号语义（来自反编译 `CarSignalManager` + `Sensor.smali`）：
     * - `31538` (`SignalId_GearLvrIndcn`): 换挡杆位置（0=P, 1=R, 2=N, 3=D, 4=M）。
     * - `31567` (`SignalId_PtGearAct`, `PtGearAct1`): 动力总成实际挡位（1..12=1–12挡, 13=Drv, 0=Neut, 15=Rvs, 14=Ukwn）。
     * - `31628` (`SignalId_GearIndcnRecGearIndcn`, `GearIndcnTyp2`): 手动/推荐挡位提示（原厂 `Sensor` 仅在 M 档读取它，D 档常为 0/-1）。
     *
     * 当 D/M 档无具体数字挡位时回落 `"D"` / `"M"`，避免误显示为 `"—"`。
     */
    private fun gearDisplay(ptActualCode: Int?, recGearCode: Int?, leverCode: Int?): String? {
        return when (leverCode) {
            GEAR_LEVER_P -> "P"
            GEAR_LEVER_R -> "R"
            GEAR_LEVER_N -> "N"
            GEAR_LEVER_D -> when {
                ptActualCode != null && ptActualCode in 1..12 -> "D$ptActualCode"
                recGearCode != null && recGearCode in 1..10 -> "D$recGearCode"
                else -> "D"
            }
            GEAR_LEVER_M -> when {
                recGearCode != null && recGearCode in 1..10 -> "M$recGearCode"
                ptActualCode != null && ptActualCode in 1..12 -> "M$ptActualCode"
                else -> "M"
            }
            else -> when {
                ptActualCode == PT_GEAR_R || recGearCode == GEAR_INDICATION_R -> "R"
                ptActualCode == PT_GEAR_N || recGearCode == GEAR_INDICATION_N -> "N"
                ptActualCode == PT_GEAR_D -> "D"
                else -> null
            }
        }
    }

    private fun mphToKph(mph: Int): Int = (mph * MPH_TO_KPH).roundToInt()

    /**
     * 真实实现：每次读取都走 ECarX 的同步 Binder 接口。
     *
     * 连接在第一次需要时建立并复用；取值抛异常时丢弃连接，下一次重新建链。
     */
    private class ReflectivePropertySource : PropertySource {
        private val lock = Any()
        private var connection: Connection? = null

        override fun int(id: Int): Int? = synchronized(lock) {
            val current = runCatching { connection ?: connect() }.getOrNull()
            if (current == null) {
                connection = null
                return@synchronized null
            }

            runCatching {
                current.getIntProperty.invoke(current.manager, id, PROPERTY_AREA) as? Int
            }.getOrElse {
                // 连接失效或厂商接口异常：丢掉 manager，下一轮重新建链。
                connection = null
                logFailure("读取信号 $id 失败", it)
                null
            }
        }

        override fun isAvailable(): Boolean = synchronized(lock) {
            runCatching { connection ?: connect() }.getOrNull() != null
        }

        private fun connect(): Connection? {
            val getService = Class.forName("android.os.ServiceManager")
                .getMethod("getService", String::class.java)
            val raw = (getService.invoke(null, CAR_SERVICE) as? IBinder)
                ?: (getService.invoke(null, CAR_SERVICE_LEGACY) as? IBinder)
                ?: return null

            val car = Class.forName("ecarx.car.IECarXCar\$Stub")
                .getMethod("asInterface", IBinder::class.java)
                .invoke(null, raw) ?: return null

            val carService = findMethod(car.javaClass, "getCarService", String::class.java)
                ?.invoke(car, CAR_SIGNAL) as? IBinder ?: return null

            val managerClass = Class.forName("ecarx.car.hardware.property.ECarXCarPropertyManagerBase")
            val manager = instantiatePropertyManager(managerClass, carService) ?: return null
            val getter = findMethod(
                managerClass,
                "getIntProperty",
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
            ) ?: return null

            return Connection(manager, getter).also { connection = it }
        }

        private fun instantiatePropertyManager(cls: Class<*>, binder: IBinder): Any? {
            val handler = runCatching { Handler(Looper.getMainLooper()) }.getOrNull() ?: return null
            for (constructor in cls.declaredConstructors) {
                val candidate = runCatching {
                    constructor.isAccessible = true
                    val args = constructor.parameterTypes.map { type ->
                        when {
                            type == IBinder::class.java -> binder
                            type == Handler::class.java -> handler
                            type == Boolean::class.javaPrimitiveType -> DBG
                            type == String::class.java -> TAG
                            type == Int::class.javaPrimitiveType -> 0
                            type == Long::class.javaPrimitiveType -> 0L
                            else -> throw IllegalArgumentException("unsupported type: $type")
                        }
                    }.toTypedArray()
                    constructor.newInstance(*args)
                }.getOrNull()
                if (candidate != null) return candidate
            }
            return null
        }

        private fun findMethod(cls: Class<*>, name: String, vararg parameterTypes: Class<*>?): java.lang.reflect.Method? {
            runCatching {
                return cls.getMethod(name, *parameterTypes).also { it.isAccessible = true }
            }
            for (method in cls.methods) {
                if (method.name == name && method.parameterTypes.contentEquals(parameterTypes)) {
                    method.isAccessible = true
                    return method
                }
            }
            return null
        }

        private fun logFailure(message: String, throwable: Throwable) {
            runCatching {
                Log.d(TAG, "$message: ${throwable.javaClass.simpleName}")
            }
        }

        private data class Connection(
            val manager: Any,
            val getIntProperty: java.lang.reflect.Method,
        )
    }

    companion object {
        private const val TAG = "dbplay-vehicle"
        /**
         * ⚠️ 2026-10-21 实车（CS11）：仪表显示 `--`，读不到任何信号。
         * 从 `ecarx.car.jar` 的 `classes.dex` 里提取到的**真实** Binder 服务名是
         * `ecarxcar_service`；`car_service` 在该 dex 中根本不存在
         * （`strings classes.dex | grep -E "^car_service$"` 无输出）。
         * 之前写 `car_service` ⇒ `getService()` 返回 null ⇒ 建链必失败。
         * 保留旧名作兜底，兼容可能存在的其它机型。
         */
        private const val CAR_SERVICE = "ecarxcar_service"
        private const val CAR_SERVICE_LEGACY = "car_service"
        private const val CAR_SIGNAL = "car_signal"
        private const val PROPERTY_AREA = 1
        private const val DBG = true

        /**
         * 车速（仪表指示值）。
         * 来源：ecarx.car.jar，
         * `SignalId_VehSpdIndcdVehSpdIndcd = 31095`。
         */
        internal const val SIGNAL_VEH_SPEED = 31095

        /**
         * 车速单位。
         * 来源：ecarx.car.jar，
         * `SignalId_VehSpdIndcdVeSpdIndcdUnit = 31094`；0=km/h，1=mph。
         */
        internal const val SIGNAL_SPEED_UNIT = 31094

        /**
         * 转速 · 仪表**显示值**（`SignalId_EngSpdDispd = 31534`）。
         *
         * ⚠️ 2026-10-22 现场反馈「转速与实际不符」后查清：这是 DIM 想显示什么就报什么，
         * 不是真实发动机转速，所以偶尔会跳/对不上。
         * 保留它只作兜底。
         */
        internal const val SIGNAL_ENGINE_SPEED = 31534

        /**
         * 转速 · **安全真实发动机转速**（`SignalId_EngNSafeEngN = 31612`）。
         *
         * 2026-10-24 实测本车（CS11 ROM）：`31495` 在 `ecarx.car.jar` 信号表中不存在，
         * `getIntProperty` 抛 `Invalid property Id: 0x7b07`，导致每次都回落 31534 的显示值，
         * 仪表主题转速与实际发动机转速对不上。真实转速族是 `31612~31615`
         * （EngNSafeEngN / Chks / Cntr / Grdt），改为优先读 31612。
         * 服务端用 -1 表示无效，读不到或负值再回落 [SIGNAL_ENGINE_SPEED]。
         */
        internal const val SIGNAL_ENGINE_SPEED_SAFE = 31612

        /**
         * 动力总成实际挡位（`SignalId_PtGearAct = 31567` / `PtGearAct1`）：
         * 0=Neut, 1..12=Gear1..Gear12, 13=Drv, 14=Ukwn, 15=Rvs。
         */
        const val SIGNAL_PT_GEAR_ACT = 31567

        /**
         * 档位指示（手动/推荐档位）。
         * 来源：ecarx.car.jar，
         * `SignalId_GearIndcnRecGearIndcn = 31628`。
         */
        const val SIGNAL_GEAR = 31628

        /** `SignalId_GearLvrIndcn = 31538`: 0=P, 1=R, 2=N, 3=D, 4=M. */
        const val SIGNAL_GEAR_LEVER = 31538

        /**
         * 车外温度。
         * 来源：ecarx.car.jar，
         * `SignalId_AmbTIndcdWithUnitAmbTIndcd = 31057`。
         */
        internal const val SIGNAL_OUTSIDE_TEMP = 31057

        /** 近光灯状态反馈（`SignalId_ExtrLtgStsLoBeam = 30694`）：0=灭，1=亮。 */
        const val SIGNAL_LOW_BEAM = 30694

        /** 远光灯状态反馈（`SignalId_ExtrLtgStsHiBeam = 30692`）：0=灭，1=亮。 */
        const val SIGNAL_HIGH_BEAM = 30692

        /** 手动拉远光/超车闪灯状态反馈（`SignalId_ExtrLtgStsFlash = 30688`）：0=灭，1=亮。 */
        const val SIGNAL_FLASH = 30688

        /** 自动远光灯状态反馈（`SignalId_ExtrLtgStsAHBC = 30679`）：0=灭，1=亮。 */
        const val SIGNAL_AHBC = 30679

        /** 自适应远光状态反馈（`SignalId_ExtrLtgStsAHL = 30680`），用于日志探测。 */
        const val SIGNAL_AHL = 30680

        /** 车辆环境日夜状态（`SignalId_TwliBriSts = 30619`）：0=夜间/隧道（自动开近光），1=白天。 */
        const val SIGNAL_NIGHT_MODE = 30619

        /** 车辆全局横滚角（`SignalId_RollAgGlbVal = 31667`）。 */
        const val SIGNAL_ROLL_ANGLE_GLOBAL = 31667

        /** 车辆补偿横滚角（`SignalId_RollAgCmpRollAgCmp = 31665`）。 */
        const val SIGNAL_ROLL_ANGLE_COMP = 31665

        /** 路面坡度/倾斜角（`SignalId_RoadInclnRoadIncln = 31663`）。 */
        const val SIGNAL_ROAD_INCLINATION = 31663

        /** 车辆全局俯仰角（`SignalId_PitchAgGlbVal = 31644`）。 */
        const val SIGNAL_PITCH_ANGLE_GLOBAL = 31644

        internal fun lampOnOrNull(raw: Int?): Boolean? = when (raw) {
            0 -> false
            1 -> true
            else -> null
        }

        internal fun nightModeOnOrNull(raw: Int?): Boolean? = when (raw) {
            0 -> true
            1 -> false
            else -> null
        }

        /** [snapshot] 轮询读取的全部 XUI 信号 ID，供事件订阅一次性覆盖、避免未订阅信号走同步 IPC。 */
        val ALL_SIGNAL_IDS: Set<Int> = setOf(
            SIGNAL_VEH_SPEED,
            SIGNAL_SPEED_UNIT,
            SIGNAL_ENGINE_SPEED_SAFE,
            SIGNAL_ENGINE_SPEED,
            SIGNAL_PT_GEAR_ACT,
            SIGNAL_GEAR,
            SIGNAL_GEAR_LEVER,
            SIGNAL_OUTSIDE_TEMP,
            SIGNAL_LOW_BEAM,
            SIGNAL_HIGH_BEAM,
            SIGNAL_FLASH,
            SIGNAL_AHBC,
            SIGNAL_NIGHT_MODE,
            SIGNAL_ROLL_ANGLE_GLOBAL,
            SIGNAL_ROLL_ANGLE_COMP,
            SIGNAL_ROAD_INCLINATION,
            SIGNAL_PITCH_ANGLE_GLOBAL,
        )

        internal const val SPEED_UNIT_MPH = 1
        internal const val FAILURE_BACKOFF_MILLIS = 30_000L

        private const val MPH_TO_KPH = 1.609344

        internal const val GEAR_LEVER_P = 0
        internal const val GEAR_LEVER_R = 1
        internal const val GEAR_LEVER_N = 2
        internal const val GEAR_LEVER_D = 3
        internal const val GEAR_LEVER_M = 4
        internal const val PT_GEAR_N = 0
        internal const val PT_GEAR_D = 13
        internal const val PT_GEAR_R = 15
        internal const val GEAR_INDICATION_N = 14
        internal const val GEAR_INDICATION_R = 15
    }
}
