// ============================================================================
// 摘录 01 / ClusterThemeCloud —— VIN 在「主题目录与文件下载」中的用法
// ----------------------------------------------------------------------------
// 真源：car/core-bridge/src/main/java/com/dbtool/carplay/bridge/theme/ClusterThemeCloud.kt
// 性质：**节选**（该文件 704 行，其余是与 VIN 无关的下载/校验/落盘逻辑）
// 依赖：ClusterThemeCloudStore / CloudRefreshResult / CloudThemeMetaEntry（同文件）
// ----------------------------------------------------------------------------
// 要点：
//   1. VIN 只作为**查询参数**出现（`vin=`），不参与任何签名；
//   2. 付费主题必须带 `cap=entitlement1`，否则服务端直接过滤掉；
//   3. 日志一律走 maskVinForLog（前 3 + *** + 后 6），任何一行都不许出现完整 VIN。
// ============================================================================

// ── 1) 刷新入口：VIN 的两处使用（目录 URL + 文件 URL）─────────────────────────

    override fun refresh(vin: String?, appVersion: String, force: Boolean): CloudRefreshResult {
        val old = cached()
        val oldMeta = readMeta()
        val nowMillis = now()
        // 缓存"完整"= _meta 里每一条都能从磁盘还原。若文件坏了/缺了，
        // 即使 TTL 没到也要重新拉，否则坏包会卡住 24 小时。
        val cacheComplete = oldMeta != null && old.themes.size >= oldMeta.entries.size
        if (!force && oldMeta != null && cacheComplete &&
            isFresh(oldMeta.fetchedAtMillis, nowMillis)
        ) {
            log("云端主题缓存未过期，跳过网络请求（${maskVinForLog(vin)}）")
            return old.copy(reason = REASON_CACHED, fromCache = true)
        }

        val catalogUrl = buildCatalogUrl(vin, appVersion)          // ← ① 目录带 vin
        log("请求云端主题目录（${maskVinForLog(vin)}，app=$appVersion）")
        val catalogResponse = http.get(catalogUrl)
        if (catalogResponse.status != HttpURLConnection.HTTP_OK) {
            return fail(old, "目录请求失败：HTTP ${catalogResponse.status}")
        }
        val catalog = codec.decodeCatalog(catalogResponse.body.toString(Charsets.UTF_8))
            ?: return fail(old, "目录解析失败")
        if (!catalog.success) {
            return fail(old, "目录返回失败：${catalog.reason.ifBlank { "UNKNOWN" }}")
        }

        // ……（省略：逐条比对 sha256、版本上限、64KB 上限、落盘；与 VIN 无关）……

            downloadAttempts++
            // 带 cap 才拿得到付费主题的预览包：服务端对「付费 + 无 cap」直接 403，
            // 那样 locked 主题连卡片都不会出现在列表里，「获取授权」也就无从点起。
            val fileResponse = http.get(withEntitlement(withVin(absoluteUrl(entry.url), vin)))  // ← ② 文件带 vin
            if (fileResponse.status != HttpURLConnection.HTTP_OK) {
                transportFailures++
                warn("下载云端主题 ${entry.id} 失败：HTTP ${fileResponse.status}")
                continue
            }

        // ……（省略：剩余下载与收尾）……
    }

// ── 2) URL 构造（伴生对象内，全部是纯函数）───────────────────────────────────

        const val BASE_URL: String = "https://p.sosun.cc"
        const val CATALOG_PATH: String = "/api/theme/catalog"

        internal fun buildCatalogUrl(vin: String?, appVersion: String): String {
            val params = ArrayList<String>(3)
            vin?.trim()?.takeIf { it.isNotEmpty() }?.let {
                params += "vin=" + encode(it)
            }
            params += "app=" + encode(appVersion)
            // entitlement1：让付费主题以 `locked=true` + 预览的形式出现。
            // 不带这个能力位时服务端会**直接过滤掉**付费主题（老客户端语义），
            // 主题页就永远看不到「获取授权」入口。
            params += "cap=entitlement1"
            return "$BASE_URL$CATALOG_PATH?" + params.joinToString("&")
        }

        internal fun absoluteUrl(raw: String): String = when {
            raw.startsWith("http://") || raw.startsWith("https://") -> raw
            raw.startsWith("/") -> BASE_URL + raw
            else -> URI("$BASE_URL/").resolve(raw).toString()
        }

        internal fun withVin(url: String, vin: String?): String {
            val value = vin?.trim().orEmpty()
            if (value.isEmpty()) return url
            return withQuery(url, "vin", value)
        }

        /** 文件接口的能力位：`cap=entitlement1`（付费主题只下发 preview 规格）。 */
        internal fun withEntitlement(url: String): String =
            withQuery(url, "cap", "entitlement1")

        private fun withQuery(url: String, key: String, value: String): String {
            val separator = if (url.contains('?')) '&' else '?'
            return "$url$separator$key=" + encode(value)
        }

        private fun encode(value: String): String =
            URLEncoder.encode(value, "UTF-8")

// ── 3) 日志脱敏（顶层函数，同文件末尾）──────────────────────────────────────

/**
 * 日志脱敏：前 3 + `***` + 后 6。
 *
 * 车架号是车辆身份，日志会被上传；任何一行都不许出现完整 VIN。
 */
internal fun maskVinForLog(vin: String?): String {
    val text = vin?.trim().orEmpty()
    if (text.isEmpty()) return "(空)"
    if (text.length <= 9) return text.take(3) + "***"
    return text.substring(0, 3) + "***" + text.substring(text.length - 6)
}
