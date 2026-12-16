# DBPlay VIN 实现 · 完整还原手册

> 适用工程：`xcertplay`（DBPlay 二开层，包名空间 `com.dbtool.carplay.*`）
> 覆盖范围：车架号（VIN）从「车机里读出来」到「被各功能消费」的全部 Kotlin 代码
> 编写日期：2026-10-19 ｜ 基线：`dev`（1.1.x）
> 本文所有代码片段均取自当前源码，可直接粘贴；**未实现的部分已明确标注**，不要当成已完成。

---

## 0. 怎么用这份文档

### 0.1 三条阅读路径

| 你要做的事 | 从哪读起 |
|---|---|
| 只想把 VIN 读出来 | §2（`CarVinReader`）→ §3（shell 兜底）→ §4（`CarShell`）→ §9（复刻步骤） |
| 想把 VIN 接到自己的上报/授权里 | §6（门面 `CarDeviceInfo`）→ §7（消费方）→ §8（三套校验口径） |
| 排查"VIN 读不到 / 读错" | §2.10（判据与常量）→ §8（口径差异）→ §11（已知坑） |

### 0.2 文件清单

| # | 文件（相对 `xcertplay/`） | 类型 | 可见性 | 职责 |
|---|---|---|---|---|
| 1 | `car/core-bridge/src/main/java/com/dbtool/carplay/bridge/developer/CarVinReader.kt` | Kotlin | `internal class` | **VIN 多级降级读取核心**（8 级） |
| 2 | `car/core-bridge/src/main/java/com/dbtool/carplay/bridge/developer/VinShellFallback.kt` | Kotlin | `internal object` | 第 8 级：app 自身 uid 的 `sh` 一次性兜底 |
| 3 | `car/core-bridge/src/main/java/com/dbtool/carplay/bridge/developer/CarShell.kt` | Kotlin | `internal object` | 带超时的 shell 执行器（VIN 与系统信息共用） |
| 4 | `car/core-bridge/src/main/java/ecarx/car/IECarXCar.java` | **Java** | `public interface` | ECarX 服务编译期 stub（Binder 事务码 1） |
| 5 | `car/core-bridge/src/main/java/ecarx/car/hardware/property/ECarXCarPropertyManagerBase.java` | **Java** | `public class` | 属性管理器编译期 stub |
| 6 | `car/core-bridge/src/main/java/ecarx/car/hardware/vehicle/ECarXCarVinManager.java` | **Java** | `public final class` | VIN 管理器编译期 stub |
| 7 | `car/core-bridge/src/main/java/ecarx/car/hardware/vehicle/PATypes.java` | **Java** | `public final class` | `PA_VIN_VinNum` 包装类 stub |
| 8 | `car/core-bridge/src/main/java/com/dbtool/carplay/bridge/developer/CarDeviceInfo.kt` | Kotlin | `internal class` | **对外门面**：`vin()` / `deviceId()` / `systemInfo()` |
| 9 | `car/core-bridge/src/main/java/com/dbtool/carplay/bridge/developer/CarVehicleProfileReporter.kt` | Kotlin | `public class` | 消费方①：启动时档案上报 |
| 10 | `car/core-bridge/src/main/java/com/dbtool/carplay/bridge/developer/CarDeviceStatusSync.kt` | Kotlin | `public class` | 消费方②：心跳（带 VIN） |
| 11 | `car/core-bridge/src/main/java/com/dbtool/carplay/bridge/developer/CarDeveloperMode.kt` | Kotlin | — | 消费方③：诊断包手动上传 |
| 12 | `car/core-bridge/src/main/java/com/dbtool/carplay/bridge/developer/CarDiagnosticPackager.kt` | Kotlin | — | 消费方④：诊断包内 `device_info.txt` / manifest |
| 13 | `car/core-bridge/src/main/java/com/dbtool/carplay/bridge/theme/ThemeAccount.kt` | Kotlin | `object` | 消费方⑤：主题授权的"这台车是谁" |
| 14 | `car/core-bridge/src/main/java/com/dbtool/carplay/bridge/theme/ThemeAuthorizationClient.kt` | Kotlin | `class` | 消费方⑤：扫码/兑换/授权查询 |
| 15 | `car/core-bridge/src/main/java/com/dbtool/carplay/bridge/theme/ClusterThemeCloud.kt` | Kotlin | — | 消费方⑥：主题目录 URL、日志脱敏 |
| 16 | `car/core-bridge/src/main/java/com/dbtool/carplay/bridge/theme/ClusterThemeRepository.kt` | Kotlin | — | 消费方⑥：只读缓存 VIN |
| 17 | `car/app/src/main/java/com/dbtool/carplay/app/CarAppController.kt` | Kotlin | — | 消费方⑦：隧道握手 VIN |
| 18 | `car/platform-geely/src/main/java/com/dbtool/carplay/geely/lynk/LynkDebugTunnel.kt` | Kotlin | `class` | 消费方⑦：握手帧构造 |
| 19 | `car/ui/src/main/java/com/dbtool/carplay/ui/screens/ThemeRedeemLogic.kt` | Kotlin | 顶层函数 | 消费方⑧：UI 打码与门禁文案 |
| 20 | `car/core-bridge/src/test/java/com/dbtool/carplay/bridge/developer/CarVinReaderTest.kt` | Kotlin | 测试 | 判据/提取的验收用例 |

### 0.3 一句话架构

```
                       ┌──────────────────────────────────────────┐
                       │ 消费方（7 处）                            │
                       │ 档案上报 / 心跳 / 诊断包 / 开发者页 /     │
                       │ 主题授权 / 主题目录 / 调试隧道            │
                       └───────────────┬──────────────────────────┘
                                       │ 只用两个入口
                    ┌──────────────────┴───────────────────┐
                    │ CarDeviceInfo.vin(briefBudget)        │  ← 唯一"主动读"的门面
                    │ 直接读 dbplay_vin_cache（其余 5 处）   │  ← 只读缓存，不再探测
                    └──────────────────┬───────────────────┘
                                       │
                    ┌──────────────────┴───────────────────┐
                    │ CarVinReader.readWithSource()         │
                    │  缓存 → 8 级降级链 → 写缓存            │
                    └──────────────────┬───────────────────┘
         ┌──────────┬──────────┬────────┼────────┬──────────┬──────────┐
      ① VHAL    ② ECarX    ③ ECarX   ④ APVP  ⑤ 属性    ⑥ getprop  ⑦ Settings
      反射      PA stub    PA 反射            ⑧ shell 兜底（VinShellFallback）
```

### 0.4 配套源码包（本手册的"实物"）

本文所有代码片段都来自 `docs/VIN-source/`，那份目录是**可直接复刻的源码快照**：

```
docs/VIN-source/
├── core/          ★ 读取层 9 个文件（完整，可直接编译）
├── consumers/     ★ 消费方 6 个文件（完整，可直接编译）
├── snippets/      ☆ 7 个大文件的 VIN 相关节选（不能单独编译）
├── export.py      从真源重新导出（幂等，可核对漂移）
└── MANIFEST.sha256 16 个文件的 SHA-256
```

用法与依赖清单见 `docs/VIN-source/00-README.md`。**唯一真源仍是 `xcertplay/car/`**，快照只是便于拷走。

---

## 1. 设计前提（先看这四条，否则复刻会跑偏）

**① 普通车机上 VIN 极难读到。** 需要 car 权限；各 OEM 属性名不一样；Android Automotive 各版本 `Car` 构造签名也不一样。早先版本只读 5 个"猜出来"的属性（`ro.product.vin` / `ro.car.vin` / `persist.sys.vin` / `ro.vin` / `gsm.serial`），**在真车机上一个都不存在**，VIN 恒为空（2026-10-07 实测）。

**② 因此必须是"多级降级 + 谁先命中算谁的"，而不是"一条正确的路"。** 任何一级抛异常都只是"这一级没读到"，绝不能中断整条链。

**③ 读取结果必须缓存。** 首次未命中会走完整条链（实测数秒，含 `logcat` 12 秒）。命中一次后写 `dbplay_vin_cache`，之后所有消费方毫秒级命中。

**④ 全链必须能被放弃。** Binder 在服务端挂死时 `transact` **不响应中断**，所以超时后只能"调用方不等了"，让守护线程自己死掉。见 §2.3。

---

## 2. 模块 A：`CarVinReader`（核心）

文件：`car/core-bridge/src/main/java/com/dbtool/carplay/bridge/developer/CarVinReader.kt`

### 2.1 类结构与依赖注入契约

**作用**：把"读 VIN"这件事收敛成一个无状态对象，外部只注入两个能力（读系统属性、shell 兜底），避免本类直接耦合 `CarSystemAdapter` / adb 会话。

```kotlin
internal class CarVinReader(
    context: Context,
    private val deps: Deps,
) {
    /** 外部依赖注入（避免本类直接耦合 CarSystemAdapter / adb 会话）。 */
    interface Deps {
        /** 读系统属性；读不到返回 null。 */
        fun systemProperty(key: String): String?

        /**
         * 通过 shell（app 自身 uid）兜底读 VIN。返回空串表示该通道不可用/没读到。
         *
         * 契约：
         * - 整体只允许一次 shell 往返（实现内部自己跑完那串命令再返回），
         *   不要"每级命令调一次"，否则一次 VIN 读取起十几个 shell 进程。
         * - 默认不许跑 `logcat -d`（实测 12s），只在 briefBudget=false 时允许。
         * - 不要在这里碰 adb 会话（AdbShellSession.ensure()）：那会擅自改系统设置。
         *
         * @param briefBudget true = 本次调用方在"首屏/自动上报"路径上，只跑快命令。
         */
        fun shellFallback(briefBudget: Boolean): String
    }

    private val appContext = context.applicationContext
```

**复刻要点**
- `context` 只取 `applicationContext`，避免持有 Activity 泄漏。
- `Deps` 是 `interface` 而非 lambda，是为了两个方法各自有独立语义、且便于单测给假实现。
- 本类**无状态**（除 `appContext`），可安全多实例；`CarDeviceInfo` 仍用 `by lazy` 复用（见 §6）。

### 2.2 结果类型

```kotlin
    /** 命中来源，写入诊断便于判断"从哪一级读到的"。 */
    data class Result(
        val vin: String,
        val source: String,
        val missReason: String = "",
    ) {
        val hit: Boolean get() = vin.isNotEmpty()
    }
```

| 字段 | 含义 | 取值示例 |
|---|---|---|
| `vin` | 规范化后的 VIN（`trim` + 大写）；未命中为 `""` | `"L6T7854ZXPZ381425"` |
| `source` | 命中来源标识 | `cache` / `vhal_info_vin` / `ecarx_pa_native` / `ecarx_pa` / `apvp` / `system_prop` / `getprop_shell` / `settings_file` / `shell_fallback` |
| `missReason` | 未命中原因（中文，仅诊断/日志） | `"所有路径均未命中（非车机 / 无 car 权限 / 无 shell 通道）"` |
| `hit` | 派生属性 | `vin.isNotEmpty()` |

### 2.3 入口方法（方法速查）

| 方法 | 作用 | 关键参数 | 返回值 |
|---|---|---|---|
| `read(briefBudget: Boolean = true)` | 只要 VIN 字符串 | `briefBudget`：是否首屏预算 | `String`（空串=未读到） |
| `readWithSource(briefBudget: Boolean = true)` | 要 VIN + 来源 | 同上 | `Result` |
| `probe(briefBudget: Boolean)` | 跑完 8 级链（**内部**，运行在守护线程上） | 同上 | `Result` |

```kotlin
    /**
     * @param briefBudget true = 调用方在"首屏 / 自动上报"路径上。
     * 只影响最后一级 shell 兜底：为 false 时才允许那条链跑 `logcat -d`（实测 12 秒）。
     */
    fun read(briefBudget: Boolean = true): String = readWithSource(briefBudget).vin

    /**
     * 读 VIN 并带上"从哪一级读到的"。
     *
     * ⚠️ 全程有 TOTAL_TIMEOUT_MILLIS 的上限，且超时不影响缓存：
     * 超时返回 miss，但已经写入过的缓存仍然服务下一次调用。
     */
    fun readWithSource(briefBudget: Boolean = true): Result {
        readCached()?.let {
            Log.i(TAG, "VIN 命中缓存: ${mask(it)}")
            return Result(it, "cache")
        }

        val box = arrayOfNulls<Result>(1)
        val worker = Thread({
            box[0] = runCatching { probe(briefBudget) }.getOrElse { t ->
                Log.d(TAG, "VIN 探测异常: ${t.javaClass.simpleName}")
                Result("", "", "探测异常：${t.javaClass.simpleName}")
            }
        }, "dbplay-vin-probe").apply { isDaemon = true }

        return try {
            worker.start()
            worker.join(TOTAL_TIMEOUT_MILLIS)
            box[0] ?: run {
                // ⚠️ 这里不能 join 第二次/不能 interrupt 等它：卡住的几乎必然是
                //    binder transact，不响应中断。直接放弃，让守护线程自己去死。
                Log.w(TAG, "VIN 探测超时（${TOTAL_TIMEOUT_MILLIS}ms），放弃本次读取")
                Result("", "", "探测超时 ${TOTAL_TIMEOUT_MILLIS}ms")
            }
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            Result("", "", "被中断")
        }
    }
```

**为什么用 `arrayOfNulls<Result>(1)` + `Thread.join(timeout)` 而不是协程/`Future.get`**
- 项目 `:car:core-bridge` 没有 coroutines 依赖（见 `ClusterThemeAsyncScope` 的存在理由），所以不能 `withTimeout`。
- `Future.get(timeout)` 超时后若不 `cancel(true)` 会泄漏线程；`cancel(true)` 又会 interrupt —— 对卡在 binder 的线程毫无作用，且会污染线程状态。裸 `Thread` + daemon 最直白。
- **daemon 是关键**：即使这线程永远卡在 `transact`，进程退出时不会拖住。

### 2.4 降级链主循环

```kotlin
    private fun probe(briefBudget: Boolean): Result {
        val steps: List<Pair<String, () -> String>> = listOf(
            "vhal_info_vin" to ::readViaCarProperty,
            "ecarx_pa_native" to ::readViaEcarxPaNative,
            "ecarx_pa" to ::readViaEcarxPa,
            "apvp" to ::readViaApvp,
            "system_prop" to ::readViaSystemProps,
            "getprop_shell" to ::readViaGetpropShell,
            "settings_file" to ::readViaSettingsAndFiles,
        )
        for ((source, step) in steps) {
            val raw = runCatching { step() }.getOrElse {
                Log.d(TAG, "VIN 路径 $source 异常: ${it.javaClass.simpleName}")
                ""
            }
            if (isValid(raw)) {
                val vin = normalize(raw)
                Log.i(TAG, "VIN 命中 $source: ${mask(vin)}")
                cache(vin)
                return Result(vin, source)
            }
        }

        // 最后一级：shell 兜底（慢，带预算与超时）
        val shellVin = runCatching { deps.shellFallback(briefBudget) }.getOrNull().orEmpty()
        if (isValid(shellVin)) {
            val vin = normalize(shellVin)
            Log.i(TAG, "VIN 命中 shell 兜底: ${mask(vin)}")
            cache(vin)
            return Result(vin, "shell_fallback")
        }

        Log.w(TAG, "所有 VIN 读取路径均未命中")
        return Result("", "", "所有路径均未命中（非车机 / 无 car 权限 / 无 shell 通道）")
    }
```

**顺序为什么是这样（不要随意调换）**

| 级 | source | 为什么在这个位置 | 典型耗时 |
|---|---|---|---|
| 1 | `vhal_info_vin` | AOSP 标准，有 car 权限就最快最准 | 100ms 级 |
| 2 | `ecarx_pa_native` | **本车机主路径**（ECarX PA 分区） | 100ms 级 |
| 3 | `ecarx_pa` | 同上，但全反射；stub 签名对不上时救场 | 100ms 级 |
| 4 | `apvp` | 部分 ECarX ROM 只暴露 APVP | 100ms 级 |
| 5 | `system_prop` | 进程内读属性，零成本 | <10ms |
| 6 | `getprop_shell` | 属性存在但 `SystemProperties` 被 SELinux 挡住时 | 每键一次进程，最多 8 次 |
| 7 | `settings_file` | `Settings.Global` + ECarX SDV 文件节点 | <20ms |
| 8 | `shell_fallback` | 慢路径（含 `logcat`），**必须最后** | 1~18s |

### 2.5 第 1 级：VHAL 反射（`readViaCarProperty`）

| 方法 | 作用 | 关键参数 | 返回值 |
|---|---|---|---|
| `readViaCarProperty()` | 读 AOSP 标准 `INFO_VIN`（`0x11100100`） | — | `String` |
| `readPropertyViaCarProperty(propId: Int)` | 通用 VHAL 属性读取 | `propId` 属性 ID | `String` |
| `createCar(carCls, iCarCls, iCar)` | 反射构造 `android.car.Car`，4 策略降级 | 三个反射句柄 | `Any?` |

```kotlin
    private fun readViaCarProperty(): String =
        readPropertyViaCarProperty(PROP_INFO_VIN)

    private fun readPropertyViaCarProperty(propId: Int): String {
        return try {
            val binder = Class.forName("android.os.ServiceManager")
                .getMethod("getService", String::class.java)
                .invoke(null, "car_service") as? IBinder ?: return ""
            val iCar = Class.forName("android.car.ICar\$Stub")
                .getMethod("asInterface", IBinder::class.java).invoke(null, binder)
            val carCls = Class.forName("android.car.Car")
            val iCarCls = Class.forName("android.car.ICar")
            val car = createCar(carCls, iCarCls, iCar) ?: return ""

            // getCarManager 必须有 Looper；用主线程 + 短超时，避免后台线程被拖住
            val out = arrayOfNulls<Any>(1)
            val latch = CountDownLatch(1)
            Handler(Looper.getMainLooper()).post {
                try {
                    out[0] = carCls.getMethod("getCarManager", String::class.java)
                        .invoke(car, "property")
                } catch (_: Throwable) {
                } finally {
                    latch.countDown()
                }
            }
            latch.await(CAR_MANAGER_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
            val cpm = out[0] ?: return ""

            val getProp = cpm.javaClass.getMethod(
                "getProperty", Class::class.java, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
            )
            val cpv = getProp.invoke(cpm, String::class.java, propId, 0) ?: return ""
            val value = cpv.javaClass.getMethod("getValue").invoke(cpv)
            value?.toString().orEmpty()
        } catch (t: Throwable) {
            Log.d(TAG, "VHAL 读属性失败（非车机/无权限）: ${t.javaClass.simpleName}")
            ""
        }
    }

    /** `Car` 构造 4 策略降级：各 Android Automotive 版本签名不同。 */
    private fun createCar(carCls: Class<*>, iCarCls: Class<*>, iCar: Any?): Any? {
        val ui = Handler(Looper.getMainLooper())
        runCatching {
            val c = carCls.getDeclaredConstructor(Context::class.java, iCarCls, Handler::class.java)
            c.isAccessible = true
            return c.newInstance(appContext, iCar, ui)
        }
        runCatching {
            val c = carCls.getDeclaredConstructor(
                Context::class.java, iCarCls, Handler::class.java, Boolean::class.javaPrimitiveType,
            )
            c.isAccessible = true
            return c.newInstance(appContext, iCar, ui, false)
        }
        // 兜底：任意构造 + 反射注入 mService
        return runCatching {
            val c = carCls.declaredConstructors[0]
            c.isAccessible = true
            val ps = c.parameterTypes
            val args = arrayOfNulls<Any>(ps.size)
            for (i in ps.indices) {
                args[i] = when {
                    ps[i] == Context::class.java -> appContext
                    ps[i] == iCarCls -> iCar
                    ps[i] == Handler::class.java -> ui
                    ps[i] == Boolean::class.javaPrimitiveType -> false
                    ps[i] == Long::class.javaPrimitiveType -> 0L
                    ps[i] == Int::class.javaPrimitiveType -> 0
                    else -> null
                }
            }
            val car = c.newInstance(*args)
            runCatching {
                val f = carCls.getDeclaredField("mService")
                f.isAccessible = true
                f.set(car, iCar)
            }
            car
        }.getOrNull()
    }
```

**复刻必读**
- `getProperty(Class, int, int)` 的第三个参数是 **areaType**，传 `0` = `GLOBAL`。`INFO_VIN` 就属于 global 区。
- `getCarManager` 内部会 `assertMainThread`（部分版本）⇒ 必须 post 到主线程并 `await(500ms)`。超时就当没读到，**不能**在后台线程直接调（会抛 `IllegalStateException`）。
- `createCar` 里 `runCatching { ... return ... }` 这种写法依赖 Kotlin 的**非局部返回**（lambda 内 `return` 直接返回外层函数）。若改成 Java 或用 `let`，语义会变。
- ⚠️ **已知缺陷（尚未修）**：AOSP 契约要求先 `car.connect()` 才能 `getCarManager`。当前实现**没有调 connect**，因此这一级在很多 ROM 上返回 `null`。补 connect 必须做成 `allowConnect` 开关且**默认 false**，否则会把心跳、会话建立这些延迟敏感路径拖 1~2 秒。

### 2.6 第 2 级：ECarX PA —— 编译期 stub 直调（`readViaEcarxPaNative`）

**这是本车机（ECarX / Flyme Auto CS11）的主路径。**

链路：
```
ServiceManager.getService("ecarxcar_service")
  → IECarXCar.getCarService("car_signal")     // Binder TX=1
  → ECarXCarPropertyManagerBase(binder, handler, true, tag)
  → ECarXCarVinManager(manager).getPA_VIN_VinNum().getData()
```

| 方法 | 作用 | 关键参数 | 返回值 |
|---|---|---|---|
| `readViaEcarxPaNative()` | 用编译期 stub 直调厂商链 | — | `String`（失败 `""`） |

```kotlin
    private fun readViaEcarxPaNative(): String {
        return try {
            val raw = runCatching {
                Class.forName("android.os.ServiceManager")
                    .getMethod("getService", String::class.java)
                    .invoke(null, ECARX_CAR_SERVICE)
            }.getOrNull()
            if (raw !is IBinder) return ""

            val car = ecarx.car.IECarXCar.Stub.asInterface(raw)
            val carService = car.getCarService(CAR_SIGNAL) ?: return ""
            val manager = ecarx.car.hardware.property.ECarXCarPropertyManagerBase(
                carService, Handler(Looper.getMainLooper()), true, "dbplay-vin",
            )
            try {
                // ⚠️ 用方法调 getPA_VIN_VinNum()，不要写成 Kotlin 属性 paVinVinNum：
                //    stub 是 Java 类，Java 的 getXxx() 只有在有对应 setter 或本身是
                //    is/get 命名且被 Kotlin 识别时才合成属性；这个全大写的
                //    getPA_VIN_VinNum 不合成，写属性名编不过。
                val paVin = ecarx.car.hardware.vehicle.ECarXCarVinManager(manager)
                    .getPA_VIN_VinNum()
                paVin?.data.orEmpty()
            } finally {
                runCatching { manager.onCarDisconnected() }
            }
        } catch (t: Throwable) {
            Log.d(TAG, "ECarX PA native 不可用: ${t.javaClass.simpleName}")
            ""
        }
    }
```

**为什么 stub 版放前面、反射版放后面**

| | stub 版 | 反射版（§2.7） |
|---|---|---|
| 编译期 | 要 `ecarx.car.*` 在 classpath | 不需要 |
| 运行时 | ROM 有真类 ⇒ 用真类；没有 ⇒ 用我们的空壳（返回 null，等价于没读到） | ROM 没有 ⇒ `Class.forName` 抛异常，降级 |
| 代价 | 模块里多一份厂商标识 | 每次多几次反射查找 |

stub 在 ROM 缺类时**静默返回 null（不抛异常）**，所以放前面没有风险；反射版则在 ROM 改了构造签名时仍能靠 `instantiateMatching` 试出来。两者都是"读不到就继续降级"。

**`finally` 里的 `manager.onCarDisconnected()` 不能省**：真实现里它会注销属性回调，不调会留下一个跨进程死亡回调。

### 2.7 第 3 级：ECarX PA —— 全反射（`readViaEcarxPa`）

| 方法 | 作用 | 关键参数 | 返回值 |
|---|---|---|---|
| `readViaEcarxPa()` | 全程 `Class.forName` 走同一条 binder 链 | — | `String` |

```kotlin
    private fun readViaEcarxPa(): String {
        return try {
            val sm = Class.forName("android.os.ServiceManager")
            val raw = sm.getMethod("getService", String::class.java)
                .invoke(null, ECARX_CAR_SERVICE)
            if (raw !is IBinder) return ""

            val stub = Class.forName("ecarx.car.IECarXCar\$Stub")
            val car = stub.getMethod("asInterface", IBinder::class.java).invoke(null, raw) ?: return ""
            val carService = car.javaClass.getMethod("getCarService", String::class.java)
                .invoke(car, CAR_SIGNAL)
            if (carService !is IBinder) return ""

            val pmClass = Class.forName("ecarx.car.hardware.property.ECarXCarPropertyManagerBase")
            val pm = instantiateMatching(pmClass, carService) ?: return ""
            val vinMgrClass = Class.forName("ecarx.car.hardware.vehicle.ECarXCarVinManager")
            val vinMgr = instantiateMatching(vinMgrClass, pm) ?: return ""
            val getPaVin = findNoArgMethod(vinMgrClass, "getPA_VIN_VinNum") ?: return ""
            val paVin = getPaVin.invoke(vinMgr) ?: return ""
            val getData = findNoArgMethod(paVin.javaClass, "getData") ?: return ""
            firstToken(getData.invoke(paVin))
        } catch (t: Throwable) {
            Log.d(TAG, "ECarX PA 反射失败: ${t.javaClass.simpleName}")
            ""
        }
    }
```

**注意**：反射版最终走 `firstToken()` 而不是 `paVin.data` —— 因为拿不到 Kotlin 合成属性，只能调 `getData()`，其返回可能是 `ByteArray`（Binder 侧常见）或带空格的字符串。

### 2.8 第 4 级：APVP 通道（`readViaApvp`）

| 方法 | 作用 | 关键参数 | 返回值 |
|---|---|---|---|
| `readViaApvp()` | best-effort 探测 4 服务名 × 3 类名 × 3 方法名 | — | `String` |

```kotlin
    /** APVP 通道：best-effort 探测若干服务名 / 类名组合。 */
    private fun readViaApvp(): String {
        val serviceNames = listOf("apvp", "ecarx_apvp", "vendor.apvp", "car_apvp")
        val managerClasses = listOf(
            "android.car.apvp.IApvpManager\$Stub",
            "com.ecarx.apvp.IApvpManager\$Stub",
            "ecarx.car.apvp.IApvpManager\$Stub",
        )
        for (serviceName in serviceNames) {
            for (managerClass in managerClasses) {
                try {
                    val sm = Class.forName("android.os.ServiceManager")
                    val raw = sm.getMethod("getService", String::class.java)
                        .invoke(null, serviceName)
                    if (raw !is IBinder) continue
                    val stub = Class.forName(managerClass)
                    val mgr = stub.getMethod("asInterface", IBinder::class.java)
                        .invoke(null, raw) ?: continue
                    for (methodName in listOf("getVin", "getProperty", "readVin")) {
                        val m = findNoArgMethod(mgr.javaClass, methodName) ?: continue
                        val value = runCatching { m.invoke(mgr) }.getOrNull() ?: continue
                        val s = firstToken(value)
                        if (isValid(s)) return s
                    }
                } catch (_: Throwable) {
                    // best-effort：这个组合不存在就试下一个
                }
            }
        }
        return ""
    }
```

**说明**：这一级是"广撒网"，命中率低但零成本（`getService` 不存在时立即返回 null）。**不要**把它的异常写进日志主路径，否则每次启动 12 条噪声。

### 2.9 第 5/6/7 级：属性、shell、Settings 与文件

| 方法 | 作用 | 关键参数 | 返回值 |
|---|---|---|---|
| `readViaSystemProps()` | 进程内读 8 个属性键 | — | `String` |
| `readViaGetpropShell()` | 逐键跑 `getprop <key>` | — | `String` |
| `readViaSettingsAndFiles()` | `Settings.Global` 2 键 + SDV 文件 | — | `String` |

```kotlin
    private fun readViaSystemProps(): String {
        for (key in VIN_PROP_KEYS) {
            val v = deps.systemProperty(key).orEmpty()
            if (isValid(v)) return v
        }
        return ""
    }

    private fun readViaGetpropShell(): String {
        for (key in VIN_PROP_KEYS) {
            val out = CarShell.getProp(key)
            if (isValid(out)) return out
        }
        return ""
    }

    private fun readViaSettingsAndFiles(): String {
        for (key in SETTINGS_KEYS) {
            val v = runCatching {
                Settings.Global.getString(appContext.contentResolver, key)
            }.getOrNull()
            if (isValid(v)) return v!!
        }
        val f = File(SDV_FLOW_VIN_FILE)
        if (f.canRead()) {
            val v = runCatching {
                BufferedReader(InputStreamReader(FileInputStream(f), StandardCharsets.UTF_8))
                    .use { it.readText() }
            }.getOrNull()
            if (isValid(v)) return v!!
        }
        return ""
    }
```

**复刻要点**
- `Settings.Global.getString` 需要 `ContentResolver`，不需要额外权限（读 global 是允许的）。
- `SDV_FLOW_VIN_FILE = "/bigdata/data/sdv-flow/v"` 是 ECarX 部分机型把 VIN 落盘的位置。`canRead()` 先判，避免 `FileNotFoundException` 刷日志。
- 这里的 `v!!` 是安全的：`isValid` 已保证非 null 且非空。

### 2.10 缓存

| 方法 | 作用 | 关键参数 | 返回值 |
|---|---|---|---|
| `readCached()` | 读 `dbplay_vin_cache` 并校验 | — | `String?` |
| `cache(vin: String)` | 写缓存（空串直接返回） | `vin` | `Unit` |

```kotlin
    private fun readCached(): String? {
        val v = runCatching {
            appContext.getSharedPreferences(PREFS_VIN_CACHE, Context.MODE_PRIVATE)
                .getString(KEY_VIN, null)
        }.getOrNull()
        return v?.takeIf { isValid(it) }?.let { normalize(it) }
    }

    private fun cache(vin: String) {
        if (vin.isEmpty()) return
        runCatching {
            appContext.getSharedPreferences(PREFS_VIN_CACHE, Context.MODE_PRIVATE)
                .edit().putString(KEY_VIN, vin).apply()
        }
    }
```

**关键约定（被 6 个消费方依赖，改了就全线断）**

| 项 | 值 |
|---|---|
| prefs 文件名 | `dbplay_vin_cache` |
| key | `vin` |
| 写入时机 | 任一级命中后立刻写（`probe` 内） |
| 读缓存时的校验 | `isValid` + `normalize`（**不做 17 位严格校验**） |
| 清缓存 | **代码里没有清缓存入口** —— VIN 终身不变，恢复出厂才该清 |

⚠️ 缓存**不做 17 位严格校验**是刻意的：某些 OEM 给的是 8~24 位非标准号，缓存要能存下来。严格 17 位校验发生在**授权链路**（§8），不在读取链路。

### 2.11 工具方法

| 方法 | 作用 | 关键参数 | 返回值 |
|---|---|---|---|
| `normalize(v)` | `trim` + 大写 | 原始串 | `String` |
| `firstToken(data)` | 把 `ByteArray`/任意对象转成"首个空格前"的串 | 任意 | `String` |
| `instantiateMatching(cls, known)` | 按参数类型试匹配构造 | `cls` 目标类、`known` 已知实例（binder） | `Any?` |
| `findNoArgMethod(cls, name)` | 找无参方法（declared → declaredMethods → methods） | `cls`、`name` | `Method?` |
| `mask(vin)` | 日志脱敏：前 3 + `***` + 后 3 | VIN | `String` |

```kotlin
    private fun normalize(v: String): String = v.trim().uppercase()

    private fun firstToken(data: Any?): String {
        if (data == null) return ""
        val s = when (data) {
            is ByteArray -> String(data, StandardCharsets.UTF_8)
            else -> data.toString()
        }.trim()
        val space = s.indexOf(' ')
        return if (space > 0) s.substring(0, space) else s
    }

    private fun instantiateMatching(cls: Class<*>, known: Any?): Any? {
        for (c in cls.declaredConstructors) {
            runCatching {
                c.isAccessible = true
                val ps = c.parameterTypes
                val args = arrayOfNulls<Any>(ps.size)
                var ok = true
                for (i in ps.indices) {
                    val p = ps[i]
                    args[i] = when {
                        known != null && p.isInstance(known) -> known
                        p == Handler::class.java -> Handler(Looper.getMainLooper())
                        p == Boolean::class.javaPrimitiveType -> true
                        p == String::class.java -> "DBPlay-VinReader"
                        p == Int::class.javaPrimitiveType -> 0
                        p == Long::class.javaPrimitiveType -> 0L
                        else -> {
                            ok = false
                            null
                        }
                    }
                    if (!ok) break
                }
                if (ok) return c.newInstance(*args)
            }
        }
        return null
    }

    private fun findNoArgMethod(cls: Class<*>, name: String): java.lang.reflect.Method? {
        runCatching {
            val m = cls.getDeclaredMethod(name)
            m.isAccessible = true
            return m
        }
        for (m in cls.declaredMethods) {
            if (m.name == name && m.parameterTypes.isEmpty()) {
                m.isAccessible = true
                return m
            }
        }
        for (m in cls.methods) {
            if (m.name == name && m.parameterTypes.isEmpty()) {
                m.isAccessible = true
                return m
            }
        }
        return null
    }

    /** 脱敏：前 3 + *** + 后 3，避免日志泄露完整车架号。 */
    private fun mask(vin: String?): String {
        if (vin == null) return "null"
        val t = vin.trim()
        if (t.length < 7) return if (t.isEmpty()) "(空)" else t
        return t.substring(0, 3) + "***" + t.substring(t.length - 3)
    }
```

**`instantiateMatching` 的设计意图**：厂商类构造可能是 `(IBinder)`、`(IBinder, Handler, boolean, String)`、甚至多一个 `long`。它按"参数类型能不能用已知值填"来试，填不了就换下一个构造器。`known` 传的是 binder，所以 `IBinder` / `Object` 形参都能命中。

### 2.12 判据与常量（`companion object`）

**这一节是全文件最该逐字复刻的部分。** 判据错了的代价不对称：漏判会把 `usage` 当成 VIN 上报，误判会让真车永远空着。

```kotlin
    companion object {
        private const val TAG = "dbplay-vin"
        private const val CAR_SIGNAL = "car_signal"

        /** ECarX 车辆服务的 Binder 名（ServiceManager.getService(...) 的 key）。 */
        private const val ECARX_CAR_SERVICE = "ecarxcar_service"

        /** VHAL 标准属性（AOSP 0x11100100）。 */
        private const val PROP_INFO_VIN = 286261504

        /** 主线程回收 getCarManager 的超时；超时即降级，不阻塞调用方。 */
        private const val CAR_MANAGER_TIMEOUT_MILLIS = 500L

        /**
         * 整条 VIN 探测链的总预算。
         * 取 6s：命中缓存是毫秒级、VHAL / ECarX PA 是百毫秒级，
         * 只有最后的 shell 兜底会跑到秒级。
         */
        const val TOTAL_TIMEOUT_MILLIS = 6_000L

        private const val PREFS_VIN_CACHE = "dbplay_vin_cache"
        private const val KEY_VIN = "vin"

        /** ECarX SDV 文件节点（部分车机把 VIN 落在这）。VinShellFallback 也用它。 */
        const val SDV_FLOW_VIN_FILE = "/bigdata/data/sdv-flow/v"

        /**
         * VIN 属性键。
         * ⚠️ sys.vehicle.hardware.vin.code 是实测在 25 款 ECarX 车机上有效的键，排第一。
         */
        val VIN_PROP_KEYS = listOf(
            "sys.vehicle.hardware.vin.code",
            "persist.sys.vehicle.vin",
            "persist.ecarx.vin",
            "persist.sys.vin",
            "ro.vehicle.vin",
            "ro.vin",
            "ro.boot.vin",
            "ro.hardware.vin",
        )

        /** Settings.Global 里可能存 VIN 的键（ECarX / 部分 OEM 会写）。 */
        val SETTINGS_KEYS = listOf("Car_Vin", "ACCOUNT_DEVICE_ID")

        /** 明显占位词 / 命令帮助文本（全量小写比较）。 */
        private val FALSE_POSITIVES = setOf(
            "commands", "usage", "help", "error", "invalid", "failed",
            "permission", "denied", "unknown", "null", "n/a",
        )

        /** dumpsys 输出里的字段名黑名单（全量小写匹配）。 */
        private val FIELD_NAME_BLACKLIST = setOf(
            "vehicleid", "vehicle", "make", "model", "modelyear", "year",
            "brand", "series", "trim", "status", "result", "output",
            "service", "manager", "android", "binder", "native",
        )

        private val VIN_CHARS = Pattern.compile("^[A-Za-z0-9_-]+$")

        /**
         * VIN 合法性：标准 17 位；容错 8~24 位（部分 OEM 非标准）。
         */
        fun isValid(v: String?): Boolean {
            val t = v?.trim().orEmpty()
            if (t.isEmpty()) return false
            val low = t.lowercase()
            if (low in FALSE_POSITIVES) return false
            if (low in FIELD_NAME_BLACKLIST) return false
            for (fp in FALSE_POSITIVES) {
                if (low.contains(fp)) return false
            }
            if (low.contains("00000000")) return false
            if (!VIN_CHARS.matcher(t).matches()) return false
            return t.length in 8..24
        }

        /** 从一段长文本（dumpsys / cmd / logcat 输出）里挖出第一个合法 VIN。 */
        fun extractVinCandidate(text: String?): String? {
            val t = text?.trim().orEmpty()
            if (t.isEmpty()) return null
            // ⚠️ 必须用 matcher(...) 迭代，不能写 VIN_CANDIDATE.findAll(t)：
            //    Pattern 是 java.util.regex.Pattern，只有 Kotlin 的 Regex 才带 findAll。
            val matcher = VIN_CANDIDATE.matcher(t)
            while (matcher.find()) {
                val candidate = matcher.group()
                if (isValid(candidate)) return candidate
            }
            return null
        }

        /** 候选词：恰好 17 位字母数字。 */
        private val VIN_CANDIDATE = Pattern.compile("[A-Za-z0-9]{17}")
    }
```

**为什么 `isValid` 允许 8~24 位、而 `extractVinCandidate` 只认 17 位**

- **单值上下文**（`getprop` 一整行输出、`settings` 单键、文件内容）里，OEM 确实可能给 8 位或带 `-` `_` 的号 ⇒ `isValid` 必须容错。
- **长文本上下文**（`dumpsys` / `cmd` / `logcat`）里，放宽下界会一路抓到噪声。实测 `dumpsys vehicle` 的 `vehicleId: 0x00000001` 就被抓成过 VIN（字段名挡住了 `vehicleId`，值 `0x00000001` 本身没有触发词）。VIN 行业标准就是 17 位 ⇒ **长文本只认 `[A-Za-z0-9]{17}`**。
- 代价：非标准号只能靠前面的整值路径拿到，长文本路径拿不到。这是刻意的取舍——**宁可少一个来源，也不能把噪声当 VIN 上报**。

**`isValid` 的四道闸门（顺序不要改）**

| 闸门 | 拦什么 | 例 |
|---|---|---|
| 空 / 长度 8~24 | 空值、超长文本 | `""`、25 位 |
| `FALSE_POSITIVES` 精确 + 子串 | 占位词、命令帮助文本 | `unknown`、`usage: cmd ...` |
| `FIELD_NAME_BLACKLIST` 精确 | `dumpsys` 字段名 | `vehicleId`、`modelYear`、`make` |
| `00000000` 子串 | 全零占位 | `0000000000000000` |
| `VIN_CHARS` | 空格、`:`、`/` | `LSV AM4187C2184847`、`/sys/class/vehicle/vin` |

⚠️ `FALSE_POSITIVES` 用**子串**匹配（`low.contains(fp)`），所以 `permission` 会顺带挡住 `Permission Denial`。但 `FIELD_NAME_BLACKLIST` **只用精确匹配**，因为子串匹配会误伤真 VIN（例如含 `model` 的合法串）。

---

## 3. 模块 B：`VinShellFallback`（第 8 级兜底）

文件：`car/core-bridge/src/main/java/com/dbtool/carplay/bridge/developer/VinShellFallback.kt`

### 3.1 方法速查

| 方法 | 作用 | 关键参数 | 返回值 |
|---|---|---|---|
| `read(briefBudget: Boolean)` | 跑 5 步 shell 链，一次往返 | `briefBudget`：true 只跑 `getprop` | `String`（空串=没读到） |
| `buildPropCommand()` | 拼"一次读 8 个属性"的命令 | — | `String` |
| `parseGetprop(output)` | 按行回读、逐行判合法 | shell 输出 | `String?` |

### 3.2 常量

```kotlin
internal object VinShellFallback {

    /** 快路径：只跑 getprop 类命令，实测 < 1s。 */
    const val BRIEF_TIMEOUT_MILLIS = 4_000L

    /** 慢路径：允许 logcat -d / dumpsys（logcat 实测可达 12s）。 */
    const val FULL_TIMEOUT_MILLIS = 18_000L

    /** 属性键复用 CarVinReader.VIN_PROP_KEYS，不再抄一份。 */
    private val PROP_KEYS = CarVinReader.VIN_PROP_KEYS
    private val SETTINGS_KEYS = CarVinReader.SETTINGS_KEYS
    private val SDV_FLOW_VIN_FILE = CarVinReader.SDV_FLOW_VIN_FILE
```

**为什么不各写一份清单**：两份一旦漂移，就会出现"进程内读得到、shell 读不到"（或反之）这种只有换车机才暴露的问题。参考实现（DBtool3.0）里就是两处各写一份、顺序还不一致。

### 3.3 主流程

```kotlin
    /**
     * @param briefBudget true = 只跑快命令（getprop），不跑 settings / dumpsys / cmd / logcat；
     *   false = 允许全链路（首屏之外才用）。
     * @return 命中的 VIN；没读到返回空串。
     */
    fun read(briefBudget: Boolean): String {
        // ① getprop：把 8 个键合成一条命令，一次进程读全。
        //    getprop <key> 读不到会输出空行；用 " ; " 串联，回读时按行对位。
        val propOut = CarShell.run(buildPropCommand(), timeoutMillis = BRIEF_TIMEOUT_MILLIS)
        parseGetprop(propOut)?.let { return it }

        if (briefBudget) return ""

        // ② Settings.Global（需要 settings 二进制，绝大多数车机都有）
        val settingsOut = CarShell.run(
            SETTINGS_KEYS.joinToString(" ; ") { "settings get global $it" },
            timeoutMillis = BRIEF_TIMEOUT_MILLIS,
        )
        CarVinReader.extractVinCandidate(settingsOut)?.let { return it }

        // ③ ECarX SDV 文件节点
        val fileOut = CarShell.run("cat $SDV_FLOW_VIN_FILE 2>/dev/null", BRIEF_TIMEOUT_MILLIS)
        CarVinReader.extractVinCandidate(fileOut)?.let { return it }

        // ④ VHAL 三连查：dumpsys → cmd car_service（propertyId 必须是 Hex）→ sysfs
        val vhalOut = CarShell.run(
            "dumpsys vehicle 2>/dev/null | grep -iE 'vin|vehicleId' | head -3 ; " +
                "cmd car_service get-property-value 11100100 0 2>/dev/null ; " +
                "cat /sys/class/vehicle/vin 2>/dev/null || " +
                "cat /data/vendor/vehicle/vin 2>/dev/null",
            timeoutMillis = BRIEF_TIMEOUT_MILLIS,
        )
        CarVinReader.extractVinCandidate(vhalOut)?.let { return it }

        // ⑤ 最后手段：从系统日志里抓 17 位 VIN（Flyme 的系统应用会把它写进 logcat）。
        //    ⚠️ 实测可达 12s，因此放在最末、且只在宽裕预算下跑。
        val logOut = CarShell.run(
            "logcat -d -v brief 2>/dev/null | " +
                "grep -Eio '\\b[A-HJ-NPR-Z0-9]{17}\\b' | head -5",
            timeoutMillis = FULL_TIMEOUT_MILLIS,
        )
        CarVinReader.extractVinCandidate(logOut)?.let { return it }

        return ""
    }

    /**
     * 构造"一次读 8 个属性"的命令。
     * 输出被 \n 分隔成固定行序，parseGetprop 据此对位——
     * 不要改成并行/乱序输出，否则行与键会错位、把模型名当成 VIN。
     */
    private fun buildPropCommand(): String =
        PROP_KEYS.joinToString(" ; ") { "getprop $it" }

    /** 按行回读，逐行做合法性判定。 */
    private fun parseGetprop(output: String): String? {
        val lines = output.split('\n')
        for (i in PROP_KEYS.indices) {
            val line = lines.getOrNull(i)?.trim().orEmpty()
            if (CarVinReader.isValid(line)) return line
        }
        // 行数对不上（例如 getprop 被判权限拒绝）时，退化成全文扫一遍
        return CarVinReader.extractVinCandidate(output)
    }
}
```

### 3.4 与参考实现（DBtool3.0）的两处**故意**差异

| 差异 | DBtool3.0 | DBPlay | 为什么 |
|---|---|---|---|
| 提权通道 | `runAsShell` 降级到 root → su → adb shell | **只用 app 自身 uid 的 `sh`**，不碰 `AdbShellSession` | `ensure()` 会跑"开通车机 ADB → 起 server → 自连 → 提权探测"，等于替用户改一项没同意的系统设置。**一条 VIN 读不到只是少一个字段，不值得动车机设置** |
| 进程数 | 每条命令一次 exec（十几条） | 全部拼进**一条** `sh -c`，一次进程取回再在内存里筛 | 车机上十几个进程是秒级开销，还会堵住上报线程 |

### 3.5 三条命令的坑

1. `getprop <key>` 读不到时**输出空行**，不是报错 ⇒ 必须按行对位；行数对不上时退化成全文扫描。
2. `cmd car_service get-property-value` 的 propertyId **必须是十六进制**（`11100100`，不带 `0x`）。写十进制会静默返回空。
3. `logcat -d` 输出轻松超过 64KB ⇒ 必须先读完再 `waitFor`（见 §4）。并且**必须 `-d`**，否则会一直挂着。

---

## 4. 模块 C：`CarShell`（shell 执行器）

文件：`car/core-bridge/src/main/java/com/dbtool/carplay/bridge/developer/CarShell.kt`

### 4.1 方法速查

| 方法 | 作用 | 关键参数 | 返回值 |
|---|---|---|---|
| `run(command, timeoutMillis = 8000)` | 跑一条命令并取回 stdout | `command`、`timeoutMillis` | `String`（超时/被拒返回已读内容） |
| `getProp(key)` | `getprop <key>` 并 `trim` | `key` | `String` |
| `looksLikePermissionDenial(output)` | 判断输出是不是权限拒绝文本 | 输出 | `Boolean` |

```kotlin
internal object CarShell {

    /**
     * @param timeoutMillis 超时后强杀进程并返回已读到的内容（可能为空）。
     * @return stdout 文本；命令不存在 / 被拒 / 超时都返回已读内容（通常为空串）。
     */
    fun run(command: String, timeoutMillis: Long = DEFAULT_TIMEOUT_MILLIS): String {
        var process: Process? = null
        return try {
            process = ProcessBuilder("sh", "-c", command)
                .redirectErrorStream(true)
                .start()
            val output = StringBuilder()
            // 读完再 waitFor：直接 waitFor 会在输出量大于管道缓冲区时死锁
            // （logcat -d 的输出轻松超过 64KB）。
            BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
                val buffer = CharArray(8192)
                val deadline = System.currentTimeMillis() + timeoutMillis
                while (true) {
                    if (!reader.ready()) {
                        if (System.currentTimeMillis() > deadline) break
                        if (!process.isAlive && !reader.ready()) break
                        Thread.sleep(READ_POLL_MILLIS)
                        continue
                    }
                    val read = reader.read(buffer)
                    if (read < 0) break
                    output.append(buffer, 0, read)
                    if (System.currentTimeMillis() > deadline) break
                }
            }
            if (process.isAlive) process.destroyForcibly()
            process.waitFor(CLOSE_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
            output.toString()
        } catch (error: Throwable) {
            process?.destroyForcibly()
            ""
        }
    }

    /** 读取 getprop <key>；读不到返回空串。 */
    fun getProp(key: String): String =
        run("getprop $key", PROP_TIMEOUT_MILLIS).trim()

    /** 这段输出是不是权限拒绝（而不是真的内容）。 */
    internal fun looksLikePermissionDenial(output: String): Boolean =
        output.contains("Permission Denial") &&
            (output.contains("android.permission.DUMP") || output.contains("permission"))

    private const val DEFAULT_TIMEOUT_MILLIS = 8_000L
    private const val PROP_TIMEOUT_MILLIS = 4_000L
    private const val CLOSE_TIMEOUT_MILLIS = 1_000L
    private const val READ_POLL_MILLIS = 20L
}
```

### 4.2 三个必须保留的实现细节

1. **`redirectErrorStream(true)`**：车机上 SELinux 拒绝、`getprop` 报错都走 stderr，不合并就会丢证据。
2. **先读后 `waitFor`**：`Process.waitFor()` 在输出超过管道缓冲（Linux 通常 64KB）时会死锁。这段用 `reader.ready()` 轮询 + deadline，是刻意的"非阻塞读 + 超时"。
3. **`destroyForcibly()`**：超时后必须强杀，否则 `logcat` 会留一个僵尸进程持续占 CPU。

### 4.3 `looksLikePermissionDenial` 为什么存在

本工程跑 shell 用的是**应用自己的 uid**，没有 `android.permission.DUMP` ⇒ `dumpsys package` **必然被拒**。拒绝文本曾被当成数据写进 `package_status.txt`，manifest 还把它的字节数当"采到了多少"报出去——服务端拿不到任何包版本、**却看不出是失败**。这是典型"错了也不报错"，必须显式认出来（VIN 链路本身不依赖它，但同一个 `CarShell` 共用）。

---

## 5. 模块 D：`ecarx.car.*` 编译期 stub（Java）

**为什么要有 Java stub**：车机 ROM 里才有 `ecarx.car.*`，SDK 里没有，Gradle 编译期找不到符号。但 VIN 读取必须直接调它的接口。做法是：**工程编译期带一份最小 stub，运行时由 ROM 提供真类**。

### 5.1 `IECarXCar.java`

```java
package ecarx.car;

import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;

public interface IECarXCar {

    /** 取一条 ECarX 子系统服务（VIN 走 "car_signal"）。 */
    IBinder getCarService(String name) throws RemoteException;

    /** asInterface 的占位实现：不做跨进程类型校验，直接包一层 Proxy。 */
    final class Stub {
        private Stub() {
        }

        public static IECarXCar asInterface(IBinder binder) {
            return new Proxy(binder);
        }
    }

    final class Proxy implements IECarXCar {
        private final IBinder remote;

        Proxy(IBinder remote) {
            this.remote = remote;
        }

        @Override
        public IBinder getCarService(String name) throws RemoteException {
            Parcel data = Parcel.obtain();
            Parcel reply = Parcel.obtain();
            try {
                data.writeInterfaceToken("ecarx.car.IECarXCar");
                data.writeString(name);
                remote.transact(1, data, reply, 0);
                reply.readException();
                return reply.readStrongBinder();
            } finally {
                data.recycle();
                reply.recycle();
            }
        }
    }
}
```

**三处必须逐字一致，写错就是"一路抛异常、静默降级"，而且看起来像"这台车没 VIN"**

| 项 | 值 |
|---|---|
| 接口描述符 | `"ecarx.car.IECarXCar"` |
| Binder 事务码 | `1` |
| 参数顺序 | `writeString(name)` → `readStrongBinder()` |

### 5.2 `ECarXCarPropertyManagerBase.java`

```java
package ecarx.car.hardware.property;

import android.os.Handler;
import android.os.IBinder;

public class ECarXCarPropertyManagerBase {

    public ECarXCarPropertyManagerBase(IBinder service, Handler handler, boolean register, String tag) {
    }

    /** 断开车辆连接（真实现里会注销回调）；stub 下是空操作。 */
    public void onCarDisconnected() {
    }
}
```

**构造签名必须与真实现一致**：`(IBinder service, Handler handler, boolean register, String tag)`。运行时若 ROM 有真类则用真类；没有则本 stub 被实例化但不做任何事，读到的空值自然降级。

### 5.3 `ECarXCarVinManager.java`

```java
package ecarx.car.hardware.vehicle;

import ecarx.car.hardware.property.ECarXCarPropertyManagerBase;

public final class ECarXCarVinManager {

    public ECarXCarVinManager(ECarXCarPropertyManagerBase manager) {
    }

    /** PA VIN（车厂写进 PA 分区的车架号）。stub 下恒为 null。 */
    public PATypes.PA_VIN_VinNum getPA_VIN_VinNum() {
        return null;
    }
}
```

**stub 的构造方法故意不保存 manager**：stub 里没有属性可读，所以 `getPA_VIN_VinNum()` 返回 `null`，`CarVinReader` 视作未命中并继续降级。**这正是想要的语义：宁可少一个来源，也不能凭空造一个 VIN 出来。**

### 5.4 `PATypes.java`

```java
package ecarx.car.hardware.vehicle;

public final class PATypes {

    private PATypes() {
    }

    /** PA_VIN（车架号）包装。 */
    public static final class PA_VIN_VinNum {
        /** stub 返回空串：真值只在 ROM 的真实现里。 */
        public String getData() {
            return "";
        }
    }
}
```

### 5.5 运行时谁赢（必须理解，否则会怀疑 stub 没生效）

两个同名类同时存在（本 stub 与 ROM 的）时，ClassLoader 取**首个可见**的。`ecarx.car` 不在本应用自身的包名空间内，所以一旦 ROM 里存在真实现，本 stub 就只是"编译期占位"，**不会被实例化**。若 ROM 里没有，`Class.forName` 会抛异常并降级，不会崩。

---

## 6. 模块 E：`CarDeviceInfo`（对外门面）

文件：`car/core-bridge/src/main/java/com/dbtool/carplay/bridge/developer/CarDeviceInfo.kt`

### 6.1 方法速查

| 方法 | 作用 | 关键参数 | 返回值 |
|---|---|---|---|
| `vin(briefBudget = true)` | **唯一"主动读 VIN"的入口** | `briefBudget` | `String`（空串=未读到，大写） |
| `deviceId()` | 12 位十六进制设备短码 | — | `String` |
| `generateDeviceId()` | 由锚点 + 机型算 SHA-256 前 12 位 | — | `String` |
| `anchorValue()` | 稳定锚点：ANDROID_ID → SERIAL → 随机 | — | `String` |
| `systemInfo(forceRefresh = false)` | 系统信息（12h TTL 缓存） | `forceRefresh` | `CarDeveloperPrefs.SystemInfo` |
| `clean(value)` | 过滤无意义值 | 原始串 | `String` |

### 6.2 VIN 门面（核心 20 行）

```kotlin
internal class CarDeviceInfo(
    context: Context,
    private val system: CarSystemAdapter,
    private val prefs: CarDeveloperPrefs,
) {
    private val appContext = context.applicationContext

    /**
     * VIN 读取器。
     * ⚠️ 必须惰性构造：本类在 CarDeveloperMode / CarUpdateManager /
     * CarVehicleProfileReporter 里各持一份，构造点在应用启动路径上。
     */
    private val vinReader: CarVinReader by lazy {
        CarVinReader(appContext, object : CarVinReader.Deps {
            override fun systemProperty(key: String): String? = system.systemProperty(key)
            override fun shellFallback(briefBudget: Boolean): String =
                VinShellFallback.read(briefBudget)
        })
    }

    /**
     * 车架号。读不到返回空串（服务端允许 vin 为空）。
     *
     * @param briefBudget true = 首屏 / 自动上报路径，不跑慢的 logcat 兜底。
     */
    fun vin(briefBudget: Boolean = true): String {
        val value = clean(vinReader.read(briefBudget))
        return if (value.isEmpty()) "" else value.uppercase(Locale.ROOT)
    }
```

**`clean` 与 `isValid` 的关系**：合法性由 `CarVinReader.isValid` 负责（口径与 DBtool3.0 一致）；这里再走一遍 `clean`，是因为 `CarDeviceInfo` 的其它字段（系统版本等）复用同一套"无意义值"过滤口径。

```kotlin
    private fun clean(value: String): String {
        val text = value.trim()
        if (text.isEmpty()) return ""
        if (text.lowercase(Locale.ROOT) in MEANINGLESS_VALUES) return ""
        return text
    }

    private companion object {
        val MEANINGLESS_VALUES = setOf("unknown", "null", "n/a", "none", "-1", "0")
    }
```

### 6.3 deviceId **不含 VIN**（铁律，别改）

```kotlin
    /** 12 位十六进制短码，与后台 device_logs.device_id 的口径一致。 */
    fun deviceId(): String {
        prefs.deviceId?.let { return it }
        val generated = generateDeviceId()
        prefs.deviceId = generated
        return generated
    }

    private fun generateDeviceId(): String {
        val raw = listOf(anchorValue(), Build.MODEL.orEmpty(), Build.MANUFACTURER.orEmpty())
            .joinToString("|")
        return sha256Hex(raw).take(DEVICE_ID_LENGTH)
    }

    /**
     * 稳定锚点。优先级：ANDROID_ID → Build.SERIAL → 随机值。
     *
     * 说明：不把 VIN 当锚点。VIN 在本机往往读不到（需要 VHAL / root），
     * 而"先读不到、后读到了"会让锚点中途升级、设备号跟着变——
     * 参考实现正是这么踩的坑。VIN 只作为元数据随上传一起报，不参与主键。
     */
    private fun anchorValue(): String {
        val androidId = runCatching {
            Settings.Secure.getString(appContext.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull()
        // 9774d56d682e549c 是早期模拟器/山寨机的固定值，不能当唯一标识
        if (!androidId.isNullOrBlank() && androidId != LEGACY_FAKE_ANDROID_ID) {
            return "android:$androidId"
        }
        val serial = runCatching { Build.SERIAL }.getOrNull()
        if (!serial.isNullOrBlank() && !serial.equals("unknown", ignoreCase = true)) {
            return "serial:$serial"
        }
        return "random:${UUID.randomUUID()}"
    }
```

⚠️ **注意口径分裂**：`CarDeviceInfo.deviceId()` 是 **SHA-256 前 12 位**（`car_profile` / 诊断包用），`ThemeAccount.deviceId()` 是 **ANDROID_ID 原值 / 16 位随机串**（主题授权用）。两者**不是同一个值**，这是历史遗留，复刻时不要"顺手统一"，否则会把已发出去的设备记录全打断。

---

## 7. 模块 F：消费方接线（7 处）

> 除 `CarDeviceInfo.vin()` 之外，**所有消费方都只读 `dbplay_vin_cache`，绝不自己发起探测**。这条规则是性能与一致性的分界线：一次探测可能几秒，主题页/授权弹窗不能等它。

### 7.1 消费方①：车辆档案上报（启动自动 + 手动）

文件：`CarVehicleProfileReporter.kt`

| 方法 | 作用 | 关键参数 | 返回值 |
|---|---|---|---|
| `maybeAutoReport()` | 启动时自动上报（1 小时节流，进程内一次） | — | `Unit` |
| `reportNow()` | 开发者页手动触发（宽裕预算） | — | `Unit` |
| `report(briefBudget)` | 丢到单线程池执行 | `briefBudget` | `Unit` |
| `doReport(briefBudget)` | 真正组 JSON + POST | `briefBudget` | `Boolean`（服务端是否确认） |
| `applyBlockVerdict(json)` | 把服务端权威拉黑判定写回本地 | 响应 JSON | `Unit` |

```kotlin
    fun maybeAutoReport() {
        if (!attempted.compareAndSet(false, true)) return
        val elapsed = System.currentTimeMillis() - prefs.lastReportAtMillis
        if (prefs.lastReportAtMillis > 0L && elapsed < REPORT_INTERVAL_MILLIS) return
        report(briefBudget = true)
    }

    fun reportNow() = report(briefBudget = false)

    private fun report(briefBudget: Boolean) {
        worker.execute {
            val result = runCatching { doReport(briefBudget) }
            result.onFailure { Log.w(TAG, "车辆档案上报异常：${it.message}") }
            if (result.getOrDefault(false)) {
                prefs.lastReportAtMillis = System.currentTimeMillis()
            }
        }
    }

    private fun doReport(briefBudget: Boolean): Boolean {
        val deviceId = deviceInfo.deviceId()
        if (deviceId.isEmpty()) {
            Log.w(TAG, "deviceId 为空，跳过车辆档案上报")
            return false
        }
        val info = deviceInfo.systemInfo(forceRefresh = false)
        val payload = JSONObject().apply {
            put("deviceId", deviceId)
            put("fingerprint", deviceId)
            put("appVersion", appVersionName)
            put("appVersionCode", appVersionCode)
            put("product", CarDeveloperEndpoints.PRODUCT)
            deviceInfo.vin(briefBudget).takeIf { it.isNotEmpty() }?.let { put("vin", it) }
            info.androidVersion.takeIf { it.isNotEmpty() }?.let { put("androidVersion", it) }
            info.systemVersion.takeIf { it.isNotEmpty() }?.let { put("systemVersion", it) }
            info.deviceModel.takeIf { it.isNotEmpty() }?.let { put("deviceModel", it) }
            put("blocked", blockStore.isBlocked)
            blockStore.reason.takeIf { it.isNotEmpty() }?.let { put("blockedReason", it) }
        }
        // ... POST CarDeveloperEndpoints.BASE_URL + PROFILE_PATH ...
    }
```

**协议**：`POST https://p.sosun.cc/api/device/profile/report`，`Content-Type: application/json`，超时 10s，`User-Agent: DBPlay-Profile`。

| 字段 | 必填 | 说明 |
|---|---|---|
| `deviceId` / `fingerprint` | 是 | 同值；服务端缺省也这么回落 |
| `appVersion` / `appVersionCode` | 是 | — |
| `product` | 是 | 固定 `"dbplay"`，服务端据此选版本门禁通道 |
| `vin` | **否**（见下方 ⚠️） | 读不到就不带这个 key |
| `androidVersion` / `systemVersion` / `deviceModel` | 否 | 空串不带 |
| `blocked` / `blockedReason` | 否 | 本机**自认为**的状态，仅供诊断，服务端不据此判定 |

⚠️ **客户端现状 vs 授权方案要求**：方案（`REF-auth.md`）要求"不含 VIN 不上报 + 服务端空 VIN 回 400 `VIN_REQUIRED`"，但**当前客户端代码仍是"读不到就不带 vin，照常上报"**。这是刻意的过渡态（阶段 0 先统计 VIN 缺失率，不真拒绝）。复刻时若要做强制门禁，改这一处：

```kotlin
// 强制门禁版本（当前代码没有这样写，别误以为已有）
val vin = deviceInfo.vin(briefBudget)
if (vin.isEmpty()) {
    Log.w(TAG, "未读到 VIN，按门禁策略跳过上报")
    return false
}
payload.put("vin", vin)
```

### 7.2 消费方②：心跳（带 VIN，60 秒一次）

文件：`CarDeviceStatusSync.kt`

| 方法 | 作用 | 关键参数 | 返回值 |
|---|---|---|---|
| `sync()` | 查一次拉黑状态并落盘 | — | `CarBlockStatus` |
| `query(deviceId, vin)` | 发 `POST /api/device/heartbeat` | `deviceId`、`vin`（可空） | `RemoteBlockStatus` |
| `interpretBlockResponse(status, blocked, reason)` | 纯函数：HTTP 码 + 三态 → 远端结论 | 三个裸值 | `RemoteBlockStatus` |
| `resolveBlockStatus(store, remote)` | 纯函数：远端 × 本地缓存 → 最终判定 | store、remote | `CarBlockStatus` |

```kotlin
    fun sync(): CarBlockStatus {
        val deviceId = deviceInfo.deviceId()
        if (deviceId.isEmpty()) {
            log("拉黑状态：本机尚无 deviceId，跳过查询")
            return CarBlockStatus.NoIdentity
        }
        // VIN 走缓存（dbplay_vin_cache）+ 首屏预算：VIN 不会变，读到过一次之后
        // 这里就是毫秒级命中；没读到过也只是几条快命令，不会跑那条 12 秒的 logcat。
        val vin = deviceInfo.vin(briefBudget = true)
        // ... query(deviceId, vin) → resolveBlockStatus → publishBlockChange ...
    }

    private fun query(deviceId: String, vin: String): RemoteBlockStatus {
        val url = URL(
            CarDeveloperEndpoints.BASE_URL.trimEnd('/') + CarDeveloperEndpoints.HEARTBEAT_PATH,
        )
        // VIN 只是加分项：deviceId 已能定位这台车，VIN 用来兜住
        // "清应用数据换了 deviceId"这种情况（VIN 不会变）。
        // 读不到就不带，服务端按 deviceId 查。
        val payload = JSONObject().apply {
            put("deviceId", deviceId)
            if (vin.isNotEmpty()) put("vin", vin)
            put("product", CarDeveloperEndpoints.PRODUCT)
        }.toString()
        // ... POST，超时 5s，User-Agent: DBPlay-Heartbeat ...
    }
```

**心跳是 VIN 缺失语义的唯一例外**：授权侧"VIN 缺失 ⇒ 明确否定 ⇒ fail-closed"，但心跳**允许 VIN 为空**（只是不得据此授予任何权利）。理由：心跳同时承担"报在线"，不能因为读不到 VIN 就整条不发。

### 7.3 消费方③：诊断包手动上传

文件：`CarDeveloperMode.kt` → `buildFields()`

```kotlin
    // briefBudget = false：手动上传本来就走"打包 + 上传几十 MB"的慢路径，
    // 这里多花十几秒把 VIN 读全，比"永远空着"值。
    deviceInfo.vin(briefBudget = false).takeIf { it.isNotEmpty() }?.let { add("vin" to it) }
```

同一 `buildList` 里还有 `add("source" to CarDeveloperEndpoints.SOURCE_MANUAL)` —— **少了这一行，车上装的旧版手动上传会被服务端版本门禁静默丢弃**。

### 7.4 消费方④：诊断包内文件

文件：`CarDiagnosticPackager.kt`

```kotlin
        // briefBudget = false：诊断包本来就跑几十秒（见 COLLECTION_BUDGET_MILLIS），
        // 这一趟把 VIN 读全（含 logcat 兜底）是划算的，而且结果会进缓存。
        val vin = deviceInfo.vin(briefBudget = false)

        // system/device_info.txt
        appendLine("vin: $vin")

        // collection_manifest.txt
        if (vin.isNotEmpty()) appendLine("vin: $vin")
```

两处都**只在非空时写**（manifest 那处）／**总是写一行**（`device_info.txt`，空值写 `vin: `），是为了让读包的人能区分"没采到"与"采到空"。

### 7.5 消费方⑤：主题授权（严格 17 位）

#### 7.5.1 `ThemeAccount`（"这台车是谁"）

| 方法 | 作用 | 关键参数 | 返回值 |
|---|---|---|---|
| `vin(context)` | 只读缓存 VIN，严格校验 | `Context` | `String?` |
| `normalizeVin(raw)` | `trim` + 大写 + 17 位字符集校验 | 原始串 | `String?` |
| `deviceId(context)` | 稳定设备标识 | `Context` | `String` |
| `resolveDeviceId(androidId, serial, store)` | 纯函数决策链 | 三参数 | `String` |

```kotlin
object ThemeAccount {

    internal const val PREFS_VIN = "dbplay_vin_cache"
    internal const val KEY_VIN = "vin"

    /** VIN 字符集：不含 I / O / Q（与 GB 16735 一致）。 */
    private val VIN_RE = Regex("^[A-HJ-NPR-Z0-9]{17}$")

    /**
     * 已缓存的 VIN；没有缓存、或缓存值不是合法 17 位 VIN 时返回 null。
     * 校验前先 trim + 转大写：车机属性偶尔带换行/空格。
     */
    fun vin(context: Context): String? {
        val raw = runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS_VIN, Context.MODE_PRIVATE)
                .getString(KEY_VIN, null)
        }.getOrNull()
        return normalizeVin(raw)
    }

    /** VIN 规范化：trim + 大写 + 17 位字符集校验。不合法返回 null。 */
    internal fun normalizeVin(raw: String?): String? {
        val text = raw?.trim()?.uppercase().orEmpty()
        return text.takeIf { VIN_RE.matches(it) }
    }
}
```

**为什么这里必须严格 17 位**：服务端以 VIN 为授权主体，非标准号送上去只会拿到 `VIN_INVALID`。所以宁可返回 `null`，让界面显示"未识别到车辆 VIN，无法授权"，也不要把脏值发出去。

#### 7.5.2 `ThemeAuthorizationClient`（四个网络方法）

| 方法 | 端点 | VIN 校验 | 返回值 |
|---|---|---|---|
| `createScanSession(vin, themeId)` | `POST /api/license/scan/create` | `normalizeVinForRequest` | `ThemeScanSession?` |
| `pollScanStatus(sessionId)` | `GET /api/license/scan/status/<id>` | — | `ThemeScanStatus` |
| `redeem(vin, code)` | `POST /api/theme/redeem` | `normalizeVinForRequest` | `ThemeRedeemOutcome` |
| `entitlementState(vin, themeId)` | `POST /api/theme/entitlement` | `normalizeVinForRequest` | `String?` |

```kotlin
        internal fun normalizeVinForRequest(raw: String?): String? {
            val text = raw?.trim()?.uppercase().orEmpty()
            return text.takeIf { VIN_RE.matches(it) }
        }

        private val VIN_RE = Regex("^[A-HJ-NPR-Z0-9]{17}$")
```

```kotlin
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
```

**为什么 VIN 在客户端也要校验一遍**：服务端会回 `VIN_REQUIRED`，但一次网络往返 + 一次错误提示不如本地直接拦。**这是"省一次往返"，不是"信任客户端"** —— 服务端仍然必须校验。

### 7.6 消费方⑥：主题目录 URL 与日志脱敏

文件：`ClusterThemeCloud.kt`、`ClusterThemeRepository.kt`

| 方法 | 作用 | 关键参数 | 返回值 |
|---|---|---|---|
| `buildCatalogUrl(vin, appVersion)` | 拼目录 URL（带 vin / app / cap） | `vin` 可空、`appVersion` | `String` |
| `withVin(url, vin)` | 给文件 URL 追加 `vin=` | `url`、`vin` | `String` |
| `withEntitlement(url)` | 追加 `cap=entitlement1` | `url` | `String` |
| `maskVinForLog(vin)` | 日志脱敏：前 3 + `***` + 后 6 | `vin` | `String` |
| `readCachedVin(context)`（私有顶层） | 只读缓存 + `isValid` | `Context` | `String?` |

```kotlin
        internal fun buildCatalogUrl(vin: String?, appVersion: String): String {
            val params = ArrayList<String>(3)
            vin?.trim()?.takeIf { it.isNotEmpty() }?.let {
                params += "vin=" + encode(it)
            }
            params += "app=" + encode(appVersion)
            // entitlement1：让付费主题以 locked=true + 预览的形式出现。
            // 不带这个能力位时服务端会直接过滤掉付费主题（老客户端语义），
            // 主题页就永远看不到「获取授权」入口。
            params += "cap=entitlement1"
            return "$BASE_URL$CATALOG_PATH?" + params.joinToString("&")
        }

        internal fun withVin(url: String, vin: String?): String {
            val value = vin?.trim().orEmpty()
            if (value.isEmpty()) return url
            return withQuery(url, "vin", value)
        }

        private fun withQuery(url: String, key: String, value: String): String {
            val separator = if (url.contains('?')) '&' else '?'
            return "$url$separator$key=" + encode(value)
        }

        private fun encode(value: String): String =
            URLEncoder.encode(value, "UTF-8")
```

```kotlin
/**
 * 日志脱敏：前 3 + `***` + 后 6。
 * 车架号是车辆身份，日志会被上传；任何一行都不许出现完整 VIN。
 */
internal fun maskVinForLog(vin: String?): String {
    val text = vin?.trim().orEmpty()
    if (text.isEmpty()) return "(空)"
    if (text.length <= 9) return text.take(3) + "***"
    return text.substring(0, 3) + "***" + text.substring(text.length - 6)
}
```

```kotlin
/**
 * 读 dbplay_vin_cache（与 CarVinReader 同一份缓存），拿不到返回 null。
 * 只读缓存、不触发探测：VIN 探测首轮可能要数秒，进主题页不该等它。
 * 服务端在没有 VIN 时只给免费主题，这是可接受的结果。
 */
private fun readCachedVin(context: Context): String? = runCatching {
    context.applicationContext
        .getSharedPreferences("dbplay_vin_cache", Context.MODE_PRIVATE)
        .getString("vin", null)
}.getOrNull()?.trim()?.takeIf { it.isNotEmpty() && CarVinReader.isValid(it) }
```

接线点（`ClusterThemeRepository` 主构造器）：
```kotlin
class ClusterThemeRepository internal constructor(
    private val themes: List<ClusterThemeSpec>,
    private val cloud: ClusterThemeCloudSource? = null,
    private val cachedVinProvider: () -> String? = { null },
) {
    constructor(context: Context) : this(
        themes = ClusterThemeLoader.fromAssets(context),
        cloud = ClusterThemeCloudStore(/* dir = filesDir/cluster-themes */),
        cachedVinProvider = { readCachedVin(context) },
    )
    // refreshIfStaleAsync 内：
    //   refreshFromCloud(cachedVinProvider(), appVersion)
}
```

### 7.7 消费方⑦：调试隧道握手（车队化）

文件：`CarAppController.kt` + `LynkDebugTunnel.kt`

| 方法 | 作用 | 关键参数 | 返回值 |
|---|---|---|---|
| `readCachedVinForTunnel()`（私有） | 只读缓存 VIN | — | `String?` |
| `LynkDebugTunnel.buildHandshake(secret, vin, appVersion, token)` | 构造握手帧 | 四参数 | `String`（含 `\n`） |

```kotlin
    /**
     * 调试隧道握手用的 VIN（2026-10-17，车队化）。
     * 复用 CarVinReader 的既有结果：它读到合法 VIN 后会写进 dbplay_vin_cache，
     * 这里只读这份缓存，不新造一套读取链。
     * 缓存未命中（首次启动且档案上报尚未读到 VIN）时返回 null，
     * 隧道按旧协议走 default 槽；下一次重连/重启即可带上 VIN。
     */
    private fun readCachedVinForTunnel(): String? = runCatching {
        app.getSharedPreferences("dbplay_vin_cache", Context.MODE_PRIVATE)
            .getString("vin", null)
    }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }
```

```kotlin
        /**
         * 构造口令握手帧（2026-10-17）。
         * 三种形态必须严格向后兼容：
         * - 有 VIN + token：`DBPLAY-TUNNEL <secret> vin=<VIN> app=<version> tok=<token>\n`
         * - 有 VIN 无 token：`DBPLAY-TUNNEL <secret> vin=<VIN> app=<version>\n`
         * - 无 VIN：与旧版逐字节一致的 `DBPLAY-TUNNEL <secret>\n`
         */
        internal fun buildHandshake(
            secret: String,
            vin: String?,
            appVersion: String,
            token: String = "",
        ): String {
            val trimmedVin = vin?.trim().orEmpty()
            val line = StringBuilder()
                .append(HELLO_MAGIC)
                .append(' ')
                .append(secret)
            if (trimmedVin.isNotEmpty()) {
                line.append(' ').append(VIN_FIELD).append(trimmedVin)
                val trimmedVersion = appVersion.trim()
                if (trimmedVersion.isNotEmpty()) {
                    line.append(' ').append(APP_FIELD).append(trimmedVersion)
                }
                val trimmedToken = token.trim()
                if (trimmedToken.isNotEmpty()) {
                    line.append(' ').append(TOKEN_FIELD).append(trimmedToken)
                }
            }
            return line.append('\n').toString()
        }
```

**字段顺序 `vin → app → tok` 是协议约定**，`LynkDebugTunnelHandshakeTest` 逐字节钉死了；乱序会让跳板解析失败。

**VIN 身份 token 的派生规则（服务端下发，客户端只持有）**：
```
token = hex(HMAC-SHA256(TUNNEL_KEY, "dbplay-tunnel:" + VIN))[:24]
```
车机**永不持有 `TUNNEL_KEY`**。`tok=` 只在"VIN 非空 且 token 非空"时追加；无 VIN 时**即使有 token 也不发**（否则跳板会把 default 槽的车当成车队车）。

### 7.8 消费方⑧：UI 打码与门禁文案

文件：`car/ui/.../ThemeRedeemLogic.kt`

| 函数 | 作用 | 关键参数 | 返回值 |
|---|---|---|---|
| `maskVinForDisplay(vin)` | 展示脱敏：前 3 + `***` + 后 6 | `vin` | `String`（空 ⇒ `"未识别"`） |
| `redeemSheetTitle(themeName, vin)` | 弹窗标题 | 主题名、VIN | `String` |
| `shouldStartThemeQrScan(vin, scan)` | 是否自动建扫码会话 | `vin`、扫码状态 | `Boolean` |
| `themeActivationShowsQrCard(vin)` | 是否渲染二维码卡 | `vin` | `Boolean` |
| `themeActivationBodyText(checking, vinMissing)` | 正文文案 | 两布尔 | `String` |
| `isThemeActivationSubmitEnabled(code, vin, submitting)` | 主按钮是否可点 | 三参数 | `Boolean` |
| `themeQrPlaceholderText(scan, timedOut, vinMissing)` | 二维码占位文案 | 三参数 | `String` |

```kotlin
/**
 * VIN 打码：前 3 + `***` + 后 6（与日志脱敏同一口径）。
 * 例：`L6T7854ZXPZ381425` → `L6T***381425`。
 */
fun maskVinForDisplay(vin: String?): String {
    val text = vin?.trim().orEmpty()
    if (text.isEmpty()) return "未识别"
    if (text.length <= 9) return text.take(3) + "***"
    return text.substring(0, 3) + "***" + text.substring(text.length - 6)
}

/** 标题：`为 VIN L6T***381425 授权主题「鎏金」`。 */
fun redeemSheetTitle(themeName: String, vin: String?): String {
    val name = themeName.ifBlank { "--" }
    return if (vin.isNullOrBlank()) {
        "授权主题「$name」（未识别到 VIN）"
    } else {
        "为 VIN ${maskVinForDisplay(vin)} 授权主题「$name」"
    }
}

fun shouldStartThemeQrScan(vin: String?, scan: ThemeScanViewState): Boolean =
    !vin.isNullOrBlank() &&
        !scan.loading &&
        scan.qrBitmap == null &&
        !scan.expired &&
        !scan.failed

fun themeActivationShowsQrCard(vin: String?): Boolean = !vin.isNullOrBlank()

fun themeActivationBodyText(authorizationChecking: Boolean, vinMissing: Boolean): String = when {
    authorizationChecking -> "正在检查授权…"
    vinMissing -> "未识别到车辆 VIN，无法激活"
    else -> "用手机扫描二维码，按提示完成激活。\n激活后本车可使用全部主题。"
}

fun isThemeActivationSubmitEnabled(
    code: String,
    vin: String?,
    submitting: Boolean,
): Boolean = code.isNotBlank() && !vin.isNullOrBlank() && !submitting
```

**无 VIN 时的完整 UI 行为**（照抄即可还原）：
1. 不建扫码会话（`shouldStartThemeQrScan` 返回 false）；
2. 二维码卡**整块不渲染**，换成一行错误 `"未识别到车辆 VIN，无法激活"`（`themeActivationShowsQrCard` 为 false）；
3. 「输入授权码」入口也一并隐藏；
4. 若用户仍进入输入态，主按钮禁用（`isThemeActivationSubmitEnabled` 要求 `vin` 非空）；
5. 提交时若 `vin == null`，直接显示 `themeRedeemErrorMessage("VIN_REQUIRED")` = `"未识别到车辆 VIN，无法授权"`，**不发请求**。

---

## 8. 三套校验口径对照（复刻最易踩的地方）

工程里**同时存在三套 VIN 校验**，用途不同，**不能合并**：

| # | 位置 | 正则 / 规则 | 长度 | 用途 | 为什么不统一 |
|---|---|---|---|---|---|
| ① | `CarVinReader.isValid` | `^[A-Za-z0-9_-]+$` + 4 道黑名单闸门 | **8~24** | 读取链路：判"这串是不是 VIN" | 部分 OEM 给非标准号，必须容错，否则真车永远空着 |
| ② | `CarVinReader.extractVinCandidate` | `[A-Za-z0-9]{17}` | 恰好 17 | 长文本扫描：从 `dumpsys`/`logcat` 里挖 | 放宽下界会把 `0x00000001`、时间戳当 VIN |
| ③ | `ThemeAccount.normalizeVin` / `ThemeAuthorizationClient.normalizeVinForRequest` | `^[A-HJ-NPR-Z0-9]{17}$` | 恰好 17，且**排除 I/O/Q** | 授权链路：送服务端前 | 服务端以 VIN 为授权主体，非标准号必被拒；I/O/Q 是 GB 16735 禁用字母 |

**脱敏口径也有两套**：

| 位置 | 规则 | 示例 | 用途 |
|---|---|---|---|
| `CarVinReader.mask` | 前 3 + `***` + 后 **3** | `L6T***425` | 读取链路 logcat |
| `maskVinForLog` / `maskVinForDisplay` | 前 3 + `***` + 后 **6**（≤9 位时只留前 3） | `L6T***381425` | 主题链路日志 / 界面展示 |

复刻时**照抄各自的口径**，不要"统一一下更整洁"——`maskVinForDisplay` 的后 6 位是产品定的（用户要能认出自己的车），`CarVinReader.mask` 的后 3 位是安全定的（少露一点）。

---

## 9. 复刻步骤（从零到跑通）

### 9.1 最小可运行集（只读 VIN）

按依赖顺序创建，**6 个文件即可跑通**：

| 步骤 | 文件 | 说明 |
|---|---|---|
| 1 | `ecarx/car/IECarXCar.java` | 先有 stub，否则 `CarVinReader` 编不过 |
| 2 | `ecarx/car/hardware/property/ECarXCarPropertyManagerBase.java` | 同上 |
| 3 | `ecarx/car/hardware/vehicle/ECarXCarVinManager.java` | 同上 |
| 4 | `ecarx/car/hardware/vehicle/PATypes.java` | 同上 |
| 5 | `CarShell.kt` | 被 6/7 依赖 |
| 6 | `VinShellFallback.kt` | 依赖 5 + `CarVinReader` 的伴生对象 |
| 7 | `CarVinReader.kt` | 依赖 1-6 |

⚠️ **循环依赖**：`VinShellFallback` 引用 `CarVinReader.VIN_PROP_KEYS` / `isValid` / `extractVinCandidate`，而 `CarVinReader` 通过 `Deps.shellFallback` 引用 `VinShellFallback`。Kotlin 编译期能过（一个是类型引用、一个是接口回调），但**运行时不能互相在构造期调**。`VinShellFallback` 是 `object`，首次访问才初始化，安全。

### 9.2 接线（3 处）

```kotlin
// ① 门面
val vin = CarDeviceInfo(context, system, CarDeveloperPrefs(context)).vin(briefBudget = true)

// ② 只读缓存（任何不想等探测的地方）
val cached = context.getSharedPreferences("dbplay_vin_cache", Context.MODE_PRIVATE)
    .getString("vin", null)?.trim()?.takeIf { it.isNotEmpty() }

// ③ 严格校验（送服务端前）
val strict = cached?.uppercase()?.takeIf { Regex("^[A-HJ-NPR-Z0-9]{17}$").matches(it) }
```

### 9.3 Gradle / 编译注意事项

1. **`ecarx.car.*` 必须放在 `:car:core-bridge` 的 `src/main/java/` 下**（Java 目录），不要放 `kotlin/`。Kotlin 与 Java 混编时，Java 先编、Kotlin 后编，`Class.forName` 才能找到。
2. **不要给 `ecarx.car` 加 `-keep`**：它不需要混淆保护（本身是占位），但 **R8 可能把"从未被直接引用"的 stub 裁掉** —— `CarVinReader` 里有 `ecarx.car.IECarXCar.Stub` 的**直接引用**（`readViaEcarxPaNative`），所以不会被裁。若你只保留反射版，必须加 `-keep class ecarx.car.** { *; }`。
3. `CarVinReader` / `VinShellFallback` / `CarShell` / `CarDeviceInfo` 都是 `internal` ⇒ 只在 `:car:core-bridge` 模块内可见。跨模块消费必须经 `CarAppServices`（如 `services.profile`）暴露。
4. `targetSdk=37`、`minSdk=28`：`ProcessBuilder`、`Settings.Global`、`ServiceManager` 反射在 28+ 都可用。`Car` 的构造签名随版本变，所以才有 4 策略降级。

### 9.4 首次跑通的验证顺序

| 步 | 验证点 | 期望日志（tag `dbplay-vin`） |
|---|---|---|
| 1 | 缓存为空 + 首屏预算 | `VIN 命中 ecarx_pa_native: L6T***425`（本车机）或 `所有 VIN 读取路径均未命中` |
| 2 | 再调一次 | `VIN 命中缓存: L6T***425` |
| 3 | 宽裕预算（手动上报） | 若前面都没命中，最后出现 `VIN 命中 shell 兜底: ...` |
| 4 | 检查缓存落盘 | `adb shell run-as io.dushu.car cat shared_prefs/dbplay_vin_cache.xml` |
| 5 | 授权链路 | 主题页弹窗标题出现 `为 VIN L6T***381425 授权主题「…」` |

---

## 10. 测试清单（`CarVinReaderTest`）

| # | 用例 | 断言要点 |
|---|---|---|
| 1 | 标准 17 位 VIN 通过 | `isValid("LSVAM4187C2184847") == true` |
| 2 | 8~24 位非标准容错 | `"LSVAM418"`（8）、`"VIN-12345678"`、24 位 全 true |
| 3 | 长度越界拒绝 | 7 位、25 位、空、空格、null 全 false |
| 4 | 占位值不算 VIN | `unknown` / `null` / `n/a` / `UNKNOWN` / 全 0 全 false |
| 5 | 命令帮助文本不算 VIN | `usage: cmd ...` / `commands:` / `help` / `Permission denied` 全 false |
| 6 | 含空格/路径分隔符不算 | `/sys/class/vehicle/vin`、`LSV AM...`、`LSV:AM...` 全 false |
| 7 | 从 getprop 输出取值 | `"LSVAM4187C2184847\n"` → 该值 |
| 8 | 从 dumpsys 噪声里挖 | 多行噪声 + `VIN: ...` → 该值 |
| 9 | **字段名不算 VIN（实测回归）** | `vehicleId` / `modelYear` / `make` / `VehicleId` 全 false；`"vehicleId: 0x00000001\nVIN: LSV..."` → 真 VIN；纯噪声 → null |
| 10 | 全是噪声返回 null | 空、空格、null、`unknown`、`Permission denied`、`No service found` |
| 11 | 跳过假候选继续往后找 | `"00000000123456789 then LSVAM4187C2184847"` → 后者 |
| 12 | 数字串不会被当 VIN | `isValid("1234567890123456") == true`（整值容错）但 `extractVinCandidate(...) == null`（16 位不满足 17 位） |

**第 9 条是真实踩过的坑**，不是假想用例：
- 提取器第一次跑返回 `vehicleId` —— `dumpsys vehicle` 第一行的字段名，9 位、全字母数字、无触发词，旧判据放行；
- 挡住字段名后又返回 `0x00000001`（同行的值），同样长度合法、无触发词；
- 最终定案：**长文本扫描只认标准 17 位**。

后果是后台「DBPlay 车辆」页会出现一台 VIN 是 `vehicleId` 的车，而且可以被当成灰度目标——**错了也不报错**，正是最该避免的一类 bug。

---

## 11. 已知缺陷 / 坑位 / 不要照抄的地方

| # | 位置 | 问题 | 处置 |
|---|---|---|---|
| 1 | `readPropertyViaCarProperty` | 反射造出 `Car` 后**没调 `car.connect()`** 就 `getCarManager("property")`，AOSP 契约要求先连接就绪 | **未修**。补连接必须做成 `allowConnect` 开关且默认 false，否则会把心跳/会话建立拖 1~2 秒 |
| 2 | `VinShellFallback` 第⑤步 | `logcat -d` 实测 12s | 只在 `briefBudget=false`（手动上报/诊断包）跑；首屏永不进入 |
| 3 | `readViaGetpropShell` | 逐键一次 `sh` 进程，最多 8 次 | 保留是因为它排在 `system_prop` 之后、命中率低；若你嫌慢，可直接删掉这一级（`VinShellFallback` 的批量版已覆盖） |
| 4 | `CarVinReader.mask` | 后 3 位，与 `maskVinForLog` 后 6 位不一致 | **故意**，见 §8 |
| 5 | `ThemeAccount.deviceId` vs `CarDeviceInfo.deviceId` | 两套 deviceId（原值 vs SHA-256 前 12） | **故意**，历史遗留，别统一 |
| 6 | `doReport` | VIN 可选，与授权方案"必须带 VIN"不符 | 阶段 0 过渡态，见 §7.1 |
| 7 | `probe` 的 `system_prop` 级 | 只读 8 个"猜出来"的键 | 实测 `sys.vehicle.hardware.vin.code` 在 25 款 ECarX 车上有效；其它键纯属兜底，不要指望 |
| 8 | `firstToken` | 只取第一个空格前的内容 | 若某 OEM 的 `getData()` 返回 `"VIN: LSV..."`，会拿到 `"VIN:"`。反射版因此**必须**配合 `isValid`（`VIN:` 含 `:`，被 `VIN_CHARS` 挡掉） |
| 9 | `instantiateMatching` | 构造器参数里有 `null` 合法值时会试失败 | 只用于 binder 链，实际不会遇到；若扩用需补 `null` 白名单 |
| 10 | 缓存无清理入口 | 换车机（同一 ROM 镜像）理论上会读到旧 VIN | 实际不存在（VIN 来自硬件）；若要做"换车检测"，应在 `deviceId` 变化时清缓存，**不要**按时间清 |

---

## 12. 一页速查：全部方法签名

```kotlin
// ── CarVinReader（internal class）
fun read(briefBudget: Boolean = true): String
fun readWithSource(briefBudget: Boolean = true): Result
private fun probe(briefBudget: Boolean): Result
private fun readViaCarProperty(): String
private fun readPropertyViaCarProperty(propId: Int): String
private fun createCar(carCls: Class<*>, iCarCls: Class<*>, iCar: Any?): Any?
private fun readViaEcarxPaNative(): String
private fun readViaEcarxPa(): String
private fun readViaApvp(): String
private fun readViaSystemProps(): String
private fun readViaGetpropShell(): String
private fun readViaSettingsAndFiles(): String
private fun readCached(): String?
private fun cache(vin: String)
private fun normalize(v: String): String
private fun firstToken(data: Any?): String
private fun instantiateMatching(cls: Class<*>, known: Any?): Any?
private fun findNoArgMethod(cls: Class<*>, name: String): java.lang.reflect.Method?
private fun mask(vin: String?): String
// companion
fun isValid(v: String?): Boolean
fun extractVinCandidate(text: String?): String?
val VIN_PROP_KEYS: List<String>
val SETTINGS_KEYS: List<String>
const val SDV_FLOW_VIN_FILE: String
const val TOTAL_TIMEOUT_MILLIS: Long

// ── VinShellFallback（internal object）
fun read(briefBudget: Boolean): String
private fun buildPropCommand(): String
private fun parseGetprop(output: String): String?

// ── CarShell（internal object）
fun run(command: String, timeoutMillis: Long = 8_000L): String
fun getProp(key: String): String
internal fun looksLikePermissionDenial(output: String): Boolean

// ── CarDeviceInfo（internal class）
fun vin(briefBudget: Boolean = true): String
fun deviceId(): String
fun systemInfo(forceRefresh: Boolean = false): CarDeveloperPrefs.SystemInfo
private fun generateDeviceId(): String
private fun anchorValue(): String
private fun clean(value: String): String

// ── 消费方
CarVehicleProfileReporter.maybeAutoReport() / reportNow() / report(Boolean) / doReport(Boolean)
CarDeviceStatusSync.sync() / query(String, String)
ThemeAccount.vin(Context): String? / normalizeVin(String?): String?
ThemeAuthorizationClient.createScanSession(String, String) / redeem(String, String) / entitlementState(String, String)
ClusterThemeCloudStore.buildCatalogUrl(String?, String) / withVin(String, String?) / maskVinForLog(String?)
CarAppController.readCachedVinForTunnel(): String?
LynkDebugTunnel.buildHandshake(String, String?, String, String): String
maskVinForDisplay(String?) / redeemSheetTitle(String, String?) / shouldStartThemeQrScan(String?, ThemeScanViewState)
```

---

*本文档由源码逐行核对生成；若与代码冲突，以代码为准，并请回写本文件。*
