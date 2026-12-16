// ============================================================================
// 摘录 02 / ClusterThemeRepository —— 「只读缓存 VIN」的接线
// ----------------------------------------------------------------------------
// 真源：car/core-bridge/src/main/java/com/dbtool/carplay/bridge/theme/ClusterThemeRepository.kt
// 性质：**节选**（该文件 502 行，其余是主题装载/合并/内置回退）
// 依赖：CarVinReader.isValid（同模块 developer 包）
// ----------------------------------------------------------------------------
// 要点：进主题页时**不触发探测**。VIN 探测首轮可能数秒，主题页不能等它；
//       读不到就按"没有 VIN"处理 —— 服务端只给免费主题，这是可接受的结果。
// ============================================================================

// ── 1) 构造器：注入"只读缓存 VIN"的能力 ──────────────────────────────────────

class ClusterThemeRepository internal constructor(
    private val themes: List<ClusterThemeSpec>,
    private val cloud: ClusterThemeCloudSource? = null,
    private val cachedVinProvider: () -> String? = { null },
) {

    private val refreshing = AtomicBoolean(false)

    constructor(context: Context) : this(
        themes = ClusterThemeLoader.fromAssets(context),
        cloud = ClusterThemeCloudStore(
            dir = File(
                context.applicationContext.filesDir,
                ClusterThemeCloudStore.CLOUD_DIR_NAME,
            ),
        ),
        cachedVinProvider = { readCachedVin(context) },
    )

// ── 2) 异步刷新：VIN 从这里进入云端请求 ──────────────────────────────────────

    /**
     * 进入「仪表主题」页时触发一次：TTL 内直接返回缓存，不请求网络。
     *
     * @param scope 后台执行器。`:car:core-bridge` 没有 coroutines 依赖，
     *   所以这里用 [ClusterThemeAsyncScope] 这个最小接口，应用层用
     *   `ClusterThemeAsyncScope { executor.execute(it) }` 适配。
     * @param onResult 同步结束后的回调，**在后台线程**执行；更新 Compose
     *   状态前请自行 post 回主线程。
     * @return true = 本次真的排入了后台任务（已有任务在跑时返回 false）。
     */
    fun refreshIfStaleAsync(
        scope: ClusterThemeAsyncScope,
        appVersion: String,
        onResult: ((CloudRefreshResult) -> Unit)? = null,
    ): Boolean {
        if (cloud == null) return false
        if (!refreshing.compareAndSet(false, true)) {
            Log.i(TAG, "云端主题同步已在进行，忽略重复触发")
            return false
        }
        return try {
            scope.launch {
                val result = try {
                    refreshFromCloud(cachedVinProvider(), appVersion)   // ← VIN 注入点
                } finally {
                    refreshing.set(false)
                }
                onResult?.invoke(result)
            }
            true
        } catch (error: Throwable) {
            refreshing.set(false)
            Log.w(TAG, "云端主题同步任务无法入队：${error.javaClass.simpleName}")
            false
        }
    }

// ── 3) 只读缓存（同文件末尾的私有顶层函数）───────────────────────────────────

/**
 * 读 `dbplay_vin_cache`（与 `CarVinReader` 同一份缓存），拿不到返回 null。
 *
 * 只读缓存、不触发探测：VIN 探测首轮可能要数秒，进主题页不该等它。
 * 服务端在没有 VIN 时只给免费主题，这是可接受的结果。
 */
private fun readCachedVin(context: Context): String? = runCatching {
    context.applicationContext
        .getSharedPreferences("dbplay_vin_cache", Context.MODE_PRIVATE)
        .getString("vin", null)
}.getOrNull()?.trim()?.takeIf { it.isNotEmpty() && CarVinReader.isValid(it) }
