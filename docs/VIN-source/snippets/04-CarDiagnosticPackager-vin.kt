// ============================================================================
// 摘录 04 / CarDiagnosticPackager —— 诊断包里的 VIN（3 个落点）
// ----------------------------------------------------------------------------
// 真源：car/core-bridge/src/main/java/com/dbtool/carplay/bridge/developer/CarDiagnosticPackager.kt
// 性质：**节选**（该文件 1000+ 行；此处只保留 VIN 的采集与写入）
// 依赖：CarDeviceInfo.vin
// ----------------------------------------------------------------------------
// 要点：
//   1. 采集一次（briefBudget=false，允许 logcat 兜底），结果进缓存；
//   2. 写两处：`system/device_info.txt`（总是写一行，空值也写）+ 清单（非空才写）；
//   3. 两处口径不同是刻意的：读包的人要能区分"没采到"与"采到空"。
// ============================================================================

// ── 落点 1：采集（在 pack() 开头，与 deviceId / systemInfo 一起取）──────────

        val info = deviceInfo.systemInfo(forceRefresh = false)
        val deviceId = deviceInfo.deviceId()
        // briefBudget = false：诊断包本来就跑几十秒（见 COLLECTION_BUDGET_MILLIS），
        // 这一趟把 VIN 读全（含 logcat 兜底）是划算的，而且结果会进缓存。
        val vin = deviceInfo.vin(briefBudget = false)
        val collectedAt = TIMESTAMP_FORMAT.format(Date())

// ── 落点 2：system/device_info.txt（总是写，空值也占一行）──────────────────

        val deviceInfoText = buildString {
            appendLine("product: DBPlay")
            appendLine("deviceId: $deviceId")
            appendLine("appVersion: $appVersionName")
            appendLine("android: ${info.androidVersion}")
            appendLine("systemVersion: ${info.systemVersion}")
            appendLine("brand/model: ${info.deviceModel}")
            appendLine("vin: $vin")
            appendLine("scope: ${scope.wireValue}")
            appendLine("collectedAt: $collectedAt")
            appendLine("buildManufacturer: ${Build.MANUFACTURER}")
            appendLine("buildModel: ${Build.MODEL}")
            appendLine("buildDisplay: ${Build.DISPLAY}")
            appendLine("sdkInt: ${Build.VERSION.SDK_INT}")
        }
        writeText(File(systemDir, "device_info.txt"), deviceInfoText)

// ── 落点 3：collection_manifest.txt（非空才写）─────────────────────────────

        // ---------------- 清单（服务端优先读它） ----------------
        val manifest = buildManifest(
            scope = scope,
            deviceId = deviceId,
            appVersionName = appVersionName,
            androidVersion = info.androidVersion,
            systemVersion = info.systemVersion,
            deviceModel = info.deviceModel,
            vin = vin,
            collectedAt = collectedAt,
            systemProperty = systemProperty,
            packageStatus = packageStatus,
            logcatText = logcatText,
            systemLogcat = systemLogcat,
            dumpsysSections = dumpsysSections,
            instrumentClusterInfo = instrumentClusterInfo,
            wirelessInfo = wirelessInfoWithTcpCapture,
            hotspotBriefingInfo = hotspotBriefingInfo,
            updateStateDump = updateStateDump,
            root = root,
        )
        writeText(File(systemDir, "collection_manifest.txt"), manifest)

// ── 落点 3 的实现：buildManifest 内的 VIN 段 ────────────────────────────────

    private fun buildManifest(
        scope: CarLogScope,
        deviceId: String,
        appVersionName: String,
        androidVersion: String,
        systemVersion: String,
        deviceModel: String,
        vin: String,
        collectedAt: String,
        systemProperty: String,
        packageStatus: String,
        logcatText: String,
        /** null = 本次没有可用的 adb 通道，`logcat_system.txt` 不存在。 */
        systemLogcat: String?,
        dumpsysSections: List<Pair<String, String>>,
        instrumentClusterInfo: List<String>,
        wirelessInfo: List<String>,
        hotspotBriefingInfo: List<String>,
        updateStateDump: String,
        root: File,
    ): String = buildString {
        appendLine("DBPlay 诊断包采集清单")
        appendLine("product: DBPlay")
        appendLine("deviceId: $deviceId")
        appendLine("appVersion: $appVersionName")
        appendLine("scope: ${scope.wireValue}（${scope.title}）")
        appendLine("collectedAt: $collectedAt")
        appendLine()
        appendLine("# 车辆信息（服务端解析这些行填后台列表）")
        appendLine("android: $androidVersion")
        appendLine("systemVersion: $systemVersion")
        appendLine("brand/model: $deviceModel")
        if (vin.isNotEmpty()) appendLine("vin: $vin")     // ← 非空才写
        appendLine()
        appendLine("# 采集内容")
        // ……（省略：各文件字节数与行数统计）……
    }
