// ============================================================================
// 摘录 05 / CarAppController —— 调试隧道握手用的 VIN
// ----------------------------------------------------------------------------
// 真源：car/app/src/main/java/com/dbtool/carplay/app/CarAppController.kt
// 性质：**节选**（该文件 2600+ 行；此处只保留 VIN 的读取与注入点）
// 依赖：dbplay_vin_cache（由 CarVinReader 写入）
// ----------------------------------------------------------------------------
// 要点：只读缓存、不新造读取链。缓存未命中（首次启动且档案上报尚未读到 VIN）
//       时返回 null，隧道按旧协议走 default 槽；下一次重连/重启即可带上 VIN。
// ============================================================================

// ── 注入点：构造 LynkDebugTunnel 时传 vin ────────────────────────────────────

        val tunnel = com.dbtool.carplay.geely.lynk.LynkDebugTunnel(
            serverHost = s.debugTunnelHost,
            serverPort = s.debugTunnelPort,
            localAdbPort = s.debugTunnelLocalAdbPort,
            secret = s.debugTunnelSecret,
            vin = readCachedVinForTunnel(),      // ← 只读缓存
            appVersion = appVersionName,
            token = s.debugTunnelToken,
        )

// ── 读取实现 ────────────────────────────────────────────────────────────────

    /**
     * 调试隧道握手用的 VIN（2026-10-17，车队化）。
     *
     * 复用 `CarVinReader` 的既有结果：它读到合法 VIN 后会写进
     * `dbplay_vin_cache`，这里只读这份缓存，不新造一套读取链。
     * 缓存未命中（首次启动且档案上报尚未读到 VIN）时返回 null，
     * 隧道按旧协议走 default 槽；下一次重连/重启即可带上 VIN。
     */
    private fun readCachedVinForTunnel(): String? = runCatching {
        app.getSharedPreferences("dbplay_vin_cache", Context.MODE_PRIVATE)
            .getString("vin", null)
    }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }
