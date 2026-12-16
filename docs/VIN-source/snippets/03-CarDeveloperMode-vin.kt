// ============================================================================
// 摘录 03 / CarDeveloperMode —— 诊断包手动上传时带上 VIN
// ----------------------------------------------------------------------------
// 真源：car/core-bridge/src/main/java/com/dbtool/carplay/bridge/developer/CarDeveloperMode.kt
// 性质：**节选**（仅 buildFields 一个方法；该类其余是诊断包流程与状态机）
// 依赖：CarDeviceInfo.vin / CarDeveloperEndpoints
// ----------------------------------------------------------------------------
// 要点：
//   1. 手动上传用 briefBudget=false —— 用户已经在等，多花十几秒读全 VIN 值得；
//   2. `source=manual` 必须带 —— 少了它，旧版包会被服务端版本门禁静默丢弃；
//   3. 读不到 VIN 就不加这个 key（不是加空串）。
// ============================================================================

    private fun buildFields(
        info: CarDeveloperPrefs.SystemInfo,
        fileName: String,
    ): List<Pair<String, String>> {
        val deviceId = deviceInfo.deviceId()
        return buildList {
            add("deviceId" to deviceId)
            // fingerprint 与 deviceId 同值：服务端缺省也是这么回落的，
            // 显式带上可以避免后台出现两条看起来无关的标识。
            add("fingerprint" to deviceId)
            add("appVersion" to appVersionName)
            add("product" to CarDeveloperEndpoints.PRODUCT)
            // source=manual：服务端据此**跳过版本门禁**。
            // 少了这一行，车上装的旧版手动上传也会被静默丢弃。
            add("source" to CarDeveloperEndpoints.SOURCE_MANUAL)
            // briefBudget = false：手动上传本来就走"打包 + 上传几十 MB"的慢路径，
            // 这里多花十几秒把 VIN 读全，比"永远空着"值。
            deviceInfo.vin(briefBudget = false).takeIf { it.isNotEmpty() }?.let { add("vin" to it) }
            info.androidVersion.takeIf { it.isNotEmpty() }?.let { add("androidVersion" to it) }
            info.systemVersion.takeIf { it.isNotEmpty() }?.let { add("systemVersion" to it) }
            info.deviceModel.takeIf { it.isNotEmpty() }?.let { add("deviceModel" to it) }
            add("fileNameHint" to fileName)
        }
    }
