# DBPlay VIN · 可复刻源码包

> 基线：`xcertplay` @ `4d1f2ae`（2026-10-19，出包 1.1.26/219）
> 配套文档：`../DBPlay-VIN实现-完整还原手册-20261019.md`（讲"为什么"，本目录给"是什么"）

---

## 1. 这是什么 / 不是什么

**是**：VIN 链路全部真实源文件的**只读快照**，按原包路径存放，可直接拷回同结构工程编译。

**不是**：不是第二份真源。**唯一真源是 `xcertplay/car/`**。改代码请改真源，然后重跑 `export.py` 刷新快照（见 §7）。

**边界**：只覆盖 VIN。主题皮肤、CarPlay 会话、热点、方控等均不在内。

---

## 2. 目录结构

```
docs/VIN-source/
├── 00-README.md                 ← 本文件
├── export.py                    ← 从真源重新导出（幂等）
├── MANIFEST.sha256              ← 16 个文件的 SHA-256（核对快照是否漂移）
├── core/                        ← ★ 读取层：完整文件，可直接编译
│   └── car/core-bridge/src/main/java/
│       ├── com/dbtool/carplay/bridge/developer/
│       │   ├── CarVinReader.kt              (664 行) 8 级降级链核心
│       │   ├── VinShellFallback.kt          (127 行) 第 8 级 shell 兜底
│       │   ├── CarShell.kt                  ( 87 行) 带超时 shell 执行器
│       │   ├── CarDeviceInfo.kt             (199 行) 对外门面 vin()
│       │   └── CarDeveloperPrefs.kt         (138 行) deviceId / 系统信息落盘
│       └── ecarx/car/                       ← 编译期 stub（Java，4 个）
│           ├── IECarXCar.java               ( 69 行) Binder TX=1
│           └── hardware/
│               ├── property/ECarXCarPropertyManagerBase.java (24 行)
│               └── vehicle/ECarXCarVinManager.java (24 行) / PATypes.java (23 行)
│   └── car/core-bridge/src/test/java/.../CarVinReaderTest.kt (150 行) 12 条验收用例
├── consumers/                   ← ★ 消费方：完整文件，可直接编译
│   └── car/
│       ├── core-bridge/src/main/java/com/dbtool/carplay/bridge/
│       │   ├── developer/CarVehicleProfileReporter.kt (231 行) 档案上报
│       │   ├── developer/CarDeviceStatusSync.kt       (308 行) 心跳 + 拉黑
│       │   ├── developer/CarMfiBlockStore.kt          ( 98 行) 拉黑落盘（含 CarMfiBlockPrefs）
│       │   └── theme/ThemeAccount.kt                  (161 行) 严格 17 位 + deviceId
│       │       theme/ThemeAuthorizationClient.kt      (445 行) 扫码/兑换/授权查询
│       └── api/src/main/java/com/dbtool/carplay/api/developer/CarDeveloperContract.kt (285 行) 端点契约
└── snippets/                    ← ☆ 节选：**不能单独编译**，供对照
    ├── 01-ClusterThemeCloud-vin.kt        主题目录/文件 URL 带 vin + maskVinForLog
    ├── 02-ClusterThemeRepository-vin.kt   只读缓存 VIN 的接线
    ├── 03-CarDeveloperMode-vin.kt         诊断包手动上传 buildFields
    ├── 04-CarDiagnosticPackager-vin.kt    诊断包内 3 个落点
    ├── 05-CarAppController-vin.kt         隧道握手的 VIN 读取
    ├── 06-LynkDebugTunnel-handshake.kt    握手帧（vin/app/tok）
    └── 07-ThemeRedeemLogic-vin.kt         UI 打码与无 VIN 门禁
```

`★` = 完整文件 ｜ `☆` = 节选（原文件过大，只摘 VIN 相关，文件头标了真源路径）

---

## 3. 快速开始（三种用法）

### 用法 A：只想知道"VIN 怎么读"

读 `core/` 五个 Kotlin + 四个 Java，共 9 个文件、约 1500 行。顺序：
`CarShell.kt` → `VinShellFallback.kt` → `CarVinReader.kt` → `CarDeviceInfo.kt`，`ecarx/` 四个 Java 随时查。

### 用法 B：拷进自己的工程

```bash
# 假设目标工程根 = $DST
cp -r docs/VIN-source/core/car/core-bridge/src/main/java/com/dbtool/carplay/bridge/developer/* \
      $DST/car/core-bridge/src/main/java/com/dbtool/carplay/bridge/developer/
cp -r docs/VIN-source/core/car/core-bridge/src/main/java/ecarx \
      $DST/car/core-bridge/src/main/java/
```

⚠️ 拷之前先看 §5「外围依赖」——`CarDeviceInfo` 依赖 `CarSystemAdapter`，`CarDeveloperPrefs` 是完整文件但可能与你工程里的版本冲突。

### 用法 C：跑验收用例

`core/car/core-bridge/src/test/.../CarVinReaderTest.kt` 是**纯 JVM** 测试（无 Robolectric），只依赖 JUnit4。把它放进任意有 JUnit 的模块即可跑：

```bash
./gradlew :car:core-bridge:test --tests '*CarVinReaderTest*'
```

12 条用例覆盖：标准 17 位、8~24 位容错、长度越界、占位词、命令帮助文本、含空格/路径、getprop 提取、dumpsys 噪声提取、**字段名黑名单回归**、全噪声返回 null、跳过假候选、数字串在长文本中不被采信。

---

## 4. 编译顺序与循环依赖

```
ecarx/car/IECarXCar.java
ecarx/car/hardware/property/ECarXCarPropertyManagerBase.java
ecarx/car/hardware/vehicle/ECarXCarVinManager.java
ecarx/car/hardware/vehicle/PATypes.java          ← Java 先编（Kotlin 要 import 它们）
        ↓
CarShell.kt                                      ← 无内部依赖
        ↓
VinShellFallback.kt  ←──────┐                    ← 引用 CarVinReader 的伴生对象
        ↓                   │
CarVinReader.kt  ───────────┘                    ← 通过 Deps.shellFallback 回调
        ↓
CarDeviceInfo.kt  →  CarVehicleProfileReporter.kt / CarDeviceStatusSync.kt
        ↓
ThemeAccount.kt  →  ThemeAuthorizationClient.kt
```

**循环依赖是安全的**：`VinShellFallback` 是 `object`（首次访问才初始化），`CarVinReader` 对它的引用只发生在 `Deps` 实现里、且是方法调用而非构造期调用。

**Java 必须放 `src/main/java/`**，不能放 `src/main/kotlin/`：Kotlin/Java 混编时 Java 先编，`Class.forName("ecarx.car.*")` 才能找到。

---

## 5. 外围依赖（不在本包内，需自备）

| 依赖 | 被谁用 | 最小要求 |
|---|---|---|
| `com.dbtool.carplay.api.system.CarSystemAdapter` | `CarDeviceInfo` 构造参数 | 只需一个 `fun systemProperty(key: String): String?` |
| `CarDeveloperPrefs.SystemInfo` | `CarDeviceInfo.systemInfo()` 返回类型 | `data class(androidVersion, systemVersion, deviceModel)` |
| `CarDeveloperEndpoints` | 消费方 | **已包含**（`consumers/.../CarDeveloperContract.kt`） |
| `CarMfiBlockStore` / `CarMfiBlockPrefs` | `CarVehicleProfileReporter` | **已包含**（同一文件内） |
| `org.json.JSONObject` | 上报 / 心跳 | Android 平台自带 |
| `android.util.Log` / `Context` / `Settings` | 全部 | Android SDK（`minSdk 28`） |
| JUnit 4 | 测试 | `testImplementation("junit:junit:4.13.2")` |

若只想要"读 VIN"这一件事，`core/` 里除了 `CarDeviceInfo` 对 `CarSystemAdapter` 的依赖外，**没有其它外部依赖**——你可以把 `Deps.systemProperty` 直接换成 `SystemProperties.get(key, "")` 反射，或干脆传 `{ null }`（只走 ECarX / shell 路径）。

---

## 6. 三套校验口径（本包内同时存在，别合并）

| 位置 | 规则 | 长度 | 用途 |
|---|---|---|---|
| `CarVinReader.isValid` | `^[A-Za-z0-9_-]+$` + 4 道黑名单 | 8~24 | 读取链路判"是不是 VIN" |
| `CarVinReader.extractVinCandidate` | `[A-Za-z0-9]{17}` | 恰好 17 | 长文本扫描（dumpsys/logcat） |
| `ThemeAccount.normalizeVin` / `ThemeAuthorizationClient.normalizeVinForRequest` | `^[A-HJ-NPR-Z0-9]{17}$` | 恰好 17，排除 I/O/Q | 送服务端前 |

脱敏也两套：`CarVinReader.mask` 后 3 位（日志）／`maskVinForLog`·`maskVinForDisplay` 后 6 位（主题日志与界面）。

---

## 7. 刷新快照（改完真源后执行）

```bash
cd xcertplay
python docs/VIN-source/export.py          # Windows: 用你的 python 绝对路径
```

脚本会：① 按 `CORE` / `CONSUMERS` 清单复制；② 重写 `MANIFEST.sha256`。

**核对快照是否漂移**（不改文件，只比对）：

```bash
cd xcertplay/docs/VIN-source
sha256sum -c MANIFEST.sha256        # 期望 16 行全 OK，没有 FAILED
```

有 `FAILED` 就是真源已改、快照过期 —— 重跑 `export.py` 即可。

**注意**：`snippets/` 是手写摘录，`export.py` **不会**更新它。真源改动涉及这几个方法时，需要人工同步并更新文件头的真源行号。

---

## 8. 与手册的对应关系

| 手册章节 | 本包文件 |
|---|---|
| §2 `CarVinReader` | `core/.../CarVinReader.kt` |
| §3 `VinShellFallback` | `core/.../VinShellFallback.kt` |
| §4 `CarShell` | `core/.../CarShell.kt` |
| §5 `ecarx.car.*` | `core/.../ecarx/car/**`（4 个 Java） |
| §6 `CarDeviceInfo` | `core/.../CarDeviceInfo.kt` |
| §7.1 档案上报 | `consumers/.../CarVehicleProfileReporter.kt` |
| §7.2 心跳 | `consumers/.../CarDeviceStatusSync.kt` |
| §7.3 开发者页 | `snippets/03-CarDeveloperMode-vin.kt` |
| §7.4 诊断包 | `snippets/04-CarDiagnosticPackager-vin.kt` |
| §7.5 主题授权 | `consumers/.../ThemeAccount.kt`、`ThemeAuthorizationClient.kt` |
| §7.6 主题目录/日志 | `snippets/01`、`snippets/02` |
| §7.7 调试隧道 | `snippets/05`、`snippets/06` |
| §7.8 UI 打码/门禁 | `snippets/07` |
| §10 测试清单 | `core/.../CarVinReaderTest.kt` |

---

## 9. 三条红线（摘自手册 §11，复刻前必看）

1. **`readPropertyViaCarProperty` 没调 `car.connect()`** —— 已知缺陷，这一级在很多 ROM 上返回 null。补的时候必须做成 `allowConnect` 开关且**默认 false**，否则会把心跳/会话建立拖 1~2 秒。
2. **`CarVehicleProfileReporter.doReport` 目前 VIN 可选**（读不到就不带 vin 照常上报），与授权方案"不含 VIN 不上报"不一致 —— 这是阶段 0 过渡态，不是 bug。
3. **`deviceId` 有两套**：`CarDeviceInfo` 是 SHA-256 前 12 位、`ThemeAccount` 是 ANDROID_ID 原值/16 位随机串。**别统一**，否则已发出的设备记录全断。
