# DBApi 设备日志服务端契约（长尾细节，配套 MEMORY.md）

DBPlay 的"开发者模式 / 设备日志上报"要对接的远程服务。**服务端工程不在本仓库**，
位于 `C:\Users\Santali\Desktop\DBapi\DBApi`（Flask + Jinja2 + Alpine.js，二开归属另一个仓库）。

## A. 环境

| 项 | 值 |
|---|---|
| 站点 | `https://p.sosun.cc`（nginx → `127.0.0.1:5000`） |
| 服务器 | `42.193.230.104`，宝塔 Python 项目 |
| 数据库 | MySQL `42.193.230.104:3306` / 库 `wechat`（`device_logs`、`diagnostic_tasks`、`licenses`…） |
| 后台页面 | `/admin/device-logs`（**「设备诊断日志」**，标题是中文，路由是英文） |
| 热加载 | `kill -HUP $(cat /www/server/python_project/vhost/pids/DBApi.pid)` |
| 服务日志 | `/www/wwwlogs/python/DBApi/error.log` |

## B. 客户端（车机）用的三个接口 —— **全部免登录**

### 1. `POST /api/device/log/upload`（multipart/form-data）

| 字段 | 必填 | 说明 |
|---|---|---|
| `deviceId` | ✅ | 设备短码；缺失返 400 `DEVICE_REQUIRED` |
| `file` | ✅ | `.zip` / `.log` / `.txt`，**≤ 200MB**（超限 413 `FILE_TOO_LARGE`） |
| `vin` / `fingerprint` | | `fingerprint` 缺省回落成 `deviceId` |
| `appVersion` | | **门禁就靠它**，见 §D |
| `token` | | 授权离线 token，可空 |
| `taskId` | | 带它 = 远程诊断包，**豁免版本门禁**，并在上传成功时把任务置 `completed` |
| `androidVersion` / `systemVersion` / `deviceModel` | | 后台列表直接显示；缺了服务端会去解包兜底 |
| `product` | | **2026-09-29 新增（已部署）**。上传方产品，决定走哪条更新通道；缺省 `dbtool` |
| `source` | | **2026-09-29 新增（已部署）**。`manual` = 开发者手动上传，**跳过版本门禁** |

返回 `{success, code, message, data:{id, fileName, fileSize, uploadedAt}}`。

### 2. `GET /api/device/diagnostic/task?deviceId=xxx`

返回 `{success, enable, taskId, collectScope, expire, message}`。
`enable=false` 表示没任务。`collectScope` ∈ `full` / `logcat_only` / `system_only` / `adb_diag`。
⚠️ **「拿到任务 ≠ 消费掉」**：只有带 `taskId` 上传成功才置 `completed`，所以采集/上传失败可重试。

### 3. `POST /api/device/diagnostic/task/<taskId>/status`

body `{deviceId, status, message}`，`status` ∈ `sent` / `running` / `failed`。
**免 CSRF**。状态不合法（任务不存在 / 设备不匹配 / 已终结）返 **409**，客户端直接忽略即可。

## C. 诊断包内约定（服务端会解析这些路径）

zip 根目录约定为 `DBTool_Diagnostic/`（服务端兼容多一层目录，用"路径后缀"匹配）：

- `system/collection_manifest.txt` —— 客户端上报的系统信息兜底。可识别行：
  `android:` / `androidVersion:` / `flyme:` / `systemVersion:` / `brand/model:` / `deviceModel:`。
  **`vin:` 也写在这里**（参考实现这么做的）。
- `system/system_property.txt` —— `getprop` 全量（服务端解析安卓版本 / 系统版本 / 车型）。
- `system/diagnostic_result.json` —— `{resultStatus, items[], issues[], summary}`，
  `resultStatus` ∈ `normal|warning|error`；`issues[]` 会被拼成任务的 `errorMessage`。
  ⚠️ **DBPlay 不产出这个文件 —— 但这不是"漏做"**（2026-09-29 核正过一次误判）：
  `CarDeveloperContract.kt` 的类文档写明本契约**只覆盖"上传日志包"**，
  "任务轮询 + 状态回报"是**刻意排除在范围外**的。
  ⇒ **不要单独补这个文件**：它只有配合任务轮询才有意义（没有任务下发就没有结果要回报）。
  要做就作为完整功能一起做：轮询 `GET /api/device/diagnostic/task` → 按 `collectScope`
  采集 → 上传带 `taskId`（豁免门禁）→ 回报 `sent`/`running`/`failed` → 生成结构化结果。
  参考实现（`DBtool3.0` 的 `DiagnosticResultBuilder`）的**设计纪律要照抄**：
  每项四态（正常/警告/异常/**未检测**），**取不到证据一律标"未检测"，不猜测**；
  "本车没有这个功能"要标未检测而**不是**警告（它自己踩过"把事实信息误标成警告"的坑）。
  ⚠️ 但它的**证据文件 DBPlay 一个都没有**（`cpu_info.txt`/`memory_info.txt`/`storage_info.txt`/
  `network_info.txt`/`adb_state.txt`/`media_center_status.txt`/`modules/control/control_log.txt`/
  `crashes/`/`modules/runtime/`…）⇒ **无法忠实移植**，照抄会全是"未检测"。要做先得补采集。
  ⚠️ 另：`CarLogScope` 只映射了 `full`/`logcat_only`/`system_only`，**服务端还有 `adb_diag`**；
  今天无害（手动上传发不出它），接任务轮询时必须先补这个枚举值。
- `system/effective_settings.txt` —— **DBPlay 对契约的增量**（2026-09-29 加，提交 `90cc75c`）：
  生效设置逐字段转储（身份 / 连接 / 热点 / 显示 / 窗口 / 音频 / 功能开关）。
  服务端**忽略不认识的路径** ⇒ 纯增量、不需服务端配合；`collection_manifest.txt` 用
  `root.walkTopDown()` 枚举条目，会自动列上它。
  ⚠️ **脱敏**：`remoteMfiToken` 与 `manualHotspotPassphrase` 只写"是否已设置 + 长度"，
  密码额外报"是否出厂默认 / 是否短于 8 位"（WPA2 要求 8~63 位）。
  刻意不用 `CarSessionSettings.toString()`（data class 会把两个敏感字段原样写出来）。
  采集条件与 `system_property.txt` 一致（`LOGCAT_ONLY` 档不采）。
  **以后排查"当时是什么配置"先看这个文件，不要再靠问。**

## D. ⚠️ 老版本日志门禁（对 DBPlay 是硬阻塞）

`_should_drop_app_upload()`（`dbapi/interfaces/rest/device_logs.py`）：

- 门槛取自 `data/app_update/<product>.json` 的 `latest_version_name`
  （**2026-09-29 前文件名写死 `dbtool`**），也可在后台手动设 `log_upload_min_version` 覆盖；
  `targeted_only=true` 时整体跳过。
- **只拦"自动上报"**；带 `taskId` 的诊断包、以及 `source=manual` 的手动上传始终接收。
- 命中时**不落盘、不写库**，返回 `success=true + code=DROPPED_OLD_VERSION`（防老客户端重试风暴）。
  ⚠️ **客户端必须把这个 code 当失败报给用户**，否则用户以为传成功、后台却查不到。
- 拦截统计写在 `data/log_upload_gate_stats.json`。

**现状后果**：`dbtool.json` 的 `latest_version_name = 1.1.18`（2026-09-29 线上实测），
而 DBPlay 版本是 `0.0.x` ⇒ **DBPlay 的一切自动上报都会被静默丢弃**；
手动上传同样不带 `taskId` ⇒ **一样被丢**。

**已在本地改好（未部署）**：新增 `data/app_update/dbplay.json` + 门禁按 `product` 选通道 +
`source=manual` 豁免。见 §G。

## E. 其它已知事实

- `device_logs` 表：`id/device_id/vin/fingerprint/app_version/token/task_id/filename/file_path/
  file_size/client_ip/status/uploaded_at/collection_summary/android_version/system_version/
  device_model`；**`product` 列是 2026-09-29 新增的（已部署）**。
  ⇒ 同一台车上 DBPlay 与 DBTool 若共用一个 `deviceId`，日志会在后台混在一起、分不清来源。
- ⚠️ **生产侧的 `data/app_update/*.json` 比本地仓库副本新**：本地 `dbtool.json` 写的是 `1.0.6`，
  线上实际是 `1.1.18`。**部署时绝不能上传这些文件**，否则门槛会回退
  （`tools/remote_deploy.py` 的 `DEPLOY_DENYLIST` 已硬拦）。
- 后台「可诊断设备」下拉来自 `list_diagnostic_devices()` = `device_logs` + `licenses`，
  **不新增心跳** ⇒ DBPlay 只要成功上传过一次就会出现在下拉里。
- 已知限制（服务端文档 §8）：广播任务 `deviceId='*'` 会让多台车结果互相覆盖，建议单设备下发；
  `list_diagnostic_devices` 是 N+1 查询，设备上百会变慢。

## G. 2026-09-29 的改动与部署（**已部署到线上并验证通过**）

改动文件（`tools/remote_deploy.py` 的 `DEPLOY_FILES` 已收录）：

| 文件 | 改了什么 |
|---|---|
| `dbapi/interfaces/rest/device_logs.py` | `_app_update_file(product)` 按产品选通道；`_should_drop_app_upload` 加 `source=manual` 提前返回；上传/列表/门禁接口加 `product`；新增 `GET /api/device/logs/products`（需登录） |
| `dbapi/infrastructure/models.py` | `DeviceLog.product` 列 + `to_dict()` 兜底 `dbtool` |
| `database.py` | `add_device_log` 透传 product；`device_logs` 迁移元组加 `product` 列；`list_device_logs(product=)`；新增 `list_device_log_products()` |
| `templates/admin/device_logs.html` | 产品下拉筛选、表格「产品」列、门禁卡片按产品切换 |
| `data/app_update/dbplay.json` | **新建**（当前 `0.0.10` / code 10） |
| `tools/remote_deploy.py` | 部署清单 + `DEPLOY_DENYLIST` + 密钥认证 + 新文件属主对齐 |

离线校验：`tests/test_log_gate_product.py`（**17 项全 PASS**）。断言**从通道文件读门槛**而不是写死版本号。

### 部署方式（本机已验证可用）

⚠️ **不需要密码**：本机 `~/.ssh/id_ed25519` 已被服务器接受，`_client()` 在无
`DBAPI_SSH_PASS` 时自动走密钥认证；`HOST`/`USER` 缺省 `42.193.230.104` / `root`。
`paramiko` 只在系统 Python 3.12（`C:\Python312\python.exe`）里有，托管 3.13 没有。

```bash
cd C:/Users/Santali/Desktop/DBapi/DBApi
C:/Python312/python.exe tools/remote_deploy.py probe
C:/Python312/python.exe tools/remote_deploy.py upload --remote-root /www/wwwroot/DBApi
C:/Python312/python.exe tools/remote_deploy.py reload --remote-root /www/wwwroot/DBApi
```

⚠️ **上传前必须逐文件 diff 远端**（`scp` 下来后 `diff --strip-trailing-cr`）：线上与本地快照
会漂移，本次核对过 `app_factory.py` / `security.py` / `permissions.py` / `license.py` /
`layout.html` 与线上**逐字节相同**才敢一并覆盖。

⚠️ **SFTP 以 root 写入的新文件属主是 `root:root`**，而应用以 `www` 跑 ⇒ 需要**写**该文件时
（后台保存 dbplay 通道门槛）会失败。已修 `dbplay.json` 为 `www:www 644`，并把
"新文件属主对齐到所在目录"写进 `cmd_upload`（覆盖已有文件不受影响，truncate 保留原 inode 属主）。

### 部署后的验证结果（2026-09-29 10:12）

- 热加载：`kill -HUP 3799972` → reloaded；站点 `/` → HTTP 302（正常跳登录）。
- `GET /api/device/logs/products` → **401 UNAUTH**（部署前是 405，证明新路由已生效，需登录）。
- 上传 `product=dbplay` + `source=manual` → **`code=OK`**，`data.product="dbplay"`，
  `data.id="LOG-1790647940195-1bd6a806"`（部署前是 `DROPPED_OLD_VERSION` / 1.1.18）。
- **DBTool 回归**：`appVersion=1.0.5` 不带 product → 仍 `DROPPED_OLD_VERSION`
  （消息已带产品前缀「DBTool 当前已发布 1.1.18…」）；`1.1.18` → `code=OK`。
- DB：`device_logs.product` = `varchar(32) NULL` 已自动迁移；老记录 `product` 为 `NULL`，
  读取时按 `dbtool` 兜底。
- **真机端到端**：DBPlay 0.0.10 采集上传成功，后台记录
  `LOG-1790648143671-7cbabe5a` / device_id `ca0fa2762e27` / product `dbplay` /
  `DBPlay_Diagnostic_0.0.10_20260929101544.zip`（13401 B）。
- 探测数据（`probe-*`）已从 `device_logs` 与 `uploads/device_logs/` 清除，`diagnostic_tasks` 无残留。

## F. 参考实现（可移植，但语言不同）

`C:\Users\Santali\Desktop\DBXM\DBBBBB\DBtool3.0`（Java，包名 `com.dbtool.car`，
`module-car-common/src/main/java/com/dbtool/car/core/diagnostic/`）：

| 类 | 职责 |
|---|---|
| `DiagnosticConfig` | 路径/超时/轮询间隔常量（上传超时 60s、重试 2 次、轮询 1 分钟、采集预算 90s） |
| `DiagnosticManager` | 轮询 → 采集 → 打包 → 上传 → 回报状态 的主流程 |
| `LogCollector` / `SystemInfoCollector` / `DeviceInfoCollector` | 采集 |
| `LogUploader` | OkHttp multipart 上传（DBPlay **没有 OkHttp**，需要换 `HttpURLConnection`） |
| `DeviceSystemInfo` | 系统版本 / 车型 / VIN 读取（**缓存必须带"逻辑标记 + TTL"**，见下） |
| `DiagnosticTaskReporter` / `DiagnosticResultBuilder` | 状态回报 / 结构化结果 |
| `DeviceIdProvider` | 设备短码：锚点 → SHA-256 截断 12 位十六进制 |

⚠️ **从参考实现学到的两个坑**（服务端文档 §9 也写了）：
1. **设备指纹必须一次生成、终身不变**：早期实现按"锚点优先级"重算，VIN 后到就把 deviceId
   从 androidId 版本换成 vin 版本，已绑授权立刻对不上（现场表现"重启后指纹又变了"）。
   ⇒ 缓存合法就永远沿用，VIN 只当元数据上报，不参与主键。
2. **"改了不生效"多半是缓存**：系统版本曾因 SharedPreferences 残留旧值长期报 `Flyme 1.9`。
   ⇒ 缓存一律带"逻辑标记 + 有效期"，升级后自动失效。

## H. 客户端（DBPlay）侧的契约合规核验（2026-09-29，逐字段核对）

结论：**上传这半边完全合规，不需要改**。以后不用重新核。

| 契约要求（§B / §D） | DBPlay 的实现 | 位置 |
|---|---|---|
| `deviceId` 必填 | ✅ 带上；`fingerprint` 显式同值（避免后台两条无关标识） | `CarDeveloperMode.buildFields` |
| `file` 必填、multipart | ✅ 文件部分的字段名就是 `"file"` | `CarDeviceLogUploader` |
| `product`（决定通道） | ✅ `CarDeveloperEndpoints.PRODUCT = "dbplay"` | `CarDeveloperContract` |
| `source=manual`（**豁免门禁**） | ✅ `SOURCE_MANUAL = "manual"`。⚠️ 少了它会退回 `dbtool` 通道被丢 | 同上 |
| `appVersion` / `vin` / `androidVersion` / `systemVersion` / `deviceModel` | ✅ 空值不发送（不塞空串） | `buildFields` |
| 上传超时 60s（参考实现同值） | ✅ `UPLOAD_TIMEOUT_SECONDS = 60` | 同上 |
| ⚠️ **`DROPPED_OLD_VERSION` 必须当失败报给用户** | ✅ `success=false` + 专门文案 + 兜底文案 | `CarDeviceLogUploader.parse` |

另外两条顺带确认：
- `setFixedLengthStreamingMode` 用的是**精确算出的** multipart 长度（`contentLength` 与写入
  逻辑同源）—— 服务端对 chunked 支持差，这步不能省。
- 多带了一个契约没列的 `fileNameHint`：Flask 忽略未知表单字段，无害（§G 的真机上传已验证通过）。

## I. 车辆档案 + 按 VIN 灰度（2026-10-07 新增，纯新增、不改既有接口）

### 新增接口一览

| 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|
| POST | `/api/device/profile/report` | **公开**（在 `PUBLIC_WRITE_PATHS`） | 客户端启动上报车辆档案，**幂等 upsert**。字段 camelCase：`deviceId`(必填)/`vin`/`fingerprint`/`androidVersion`/`systemVersion`/`deviceModel`/`appVersion`/`appVersionCode`/`product`/`extra` |
| GET | `/api/dbplay/vehicles?q=&limit=` | 登录 | 返回 **`{ok, total, vehicles:[...]}`**（注意键是 `vehicles`，不是 `items`） |
| DELETE | `/api/dbplay/vehicles/<device_id>` | 登录 | 删档案 |
| GET | `/api/dbplay/vehicles/<device_id>/status` | 登录 | `{profile, updateStatus, recentLogs}` |
| GET | `/api/dbplay/summary` | 登录 | `{total, product}` |
| GET | `/api/dbplay/gray` | 登录 | `{targets:[...]}`，每条附 `latestStatus`/`latestStatusAt` |
| POST | `/api/dbplay/gray` | 登录 | **camelCase**：`vins`(str 或 list，逗号/换行分隔)/`versionCode`/`versionName`/`downloadUrl`/`releaseNotes`/`forceUpdate`/`expiresAt` |
| DELETE | `/api/dbplay/gray/<target_id>` | 登录 | 撤销 |
| POST | `/api/dbplay/gray/<target_id>/toggle` | 登录 | `{enabled}` |
| POST | `/api/device/heartbeat` | **公开**（在 `PUBLIC_WRITE_PATHS`） | **2026-10-08 新增**：车机心跳。body `{deviceId, vin, product}`；**写 `last_seen_at` + 回拉黑判定** `{success, blocked, reason, blockedAt}`。deviceId 与 vin **都为空 ⇒ 400** |
| POST | `/api/dbplay/vehicles/<device_id>/block` | 登录（`dbplay.manage`） | **2026-10-08 新增**：拉黑。body `{reason, vin}`；**vin 为空时服务端自动从档案补**（指望调用方别忘太脆） |
| DELETE | `/api/dbplay/vehicles/<device_id>/block` | 登录（`dbplay.manage`） | **2026-10-08 新增**：解除拉黑 |

⚠️ `GET /api/device/status` **已删除**（2026-10-08 当天先做后合并），见下节。

### 数据表 `vehicle_profiles`

主键 **`device_id`**（一台车一行，反复覆盖），`product` 默认 `dbplay`，`to_dict()` 出 **camelCase**。
**为什么单独立表**：`device_logs` 是"一次上传一条"的**流水**，本表是"一台车一行"的**快照**；
后台要按 VIN 出列表 + 直接对该 VIN 灰度，按流水 GROUP BY 又慢又难分页。

### 🔴 `device_aliases()` 的桥接（灰度命中的命门）

`device_aliases(device_id)` 现在**同时查 `VehicleProfile` + `DeviceLog`**，
返回 `{device_id} ∪ {相关联的 VIN}`。`get_active_update_target` 用它把
**客户端上报的 deviceId** 与 **后台按 VIN 填的定向**打通。
⚠️ 只查 `device_logs`（2026-10-07 前的实现）会让**"只上报过档案、没传过日志"的车灰度打不中** ——
这正是本次必须一起查的原因。

### 后台页面（2026-10-08 改版）

- 路由 `/admin/dbplay` → `templates/admin/dbplay.html`（Alpine.js，非构建步骤）。
- 权限模块 `dbplay`（`admin_users.PERMISSION_MODULES`），动作 `view` / `manage`；
  `permissions.py` 里 `path.startswith('/admin/dbplay') or path.startswith('/api/dbplay')` → `'dbplay'`。
- 导航在 `templates/admin/layout.html`，**用 `'dbplay.view' in session.permissions` 守卫**。
- 频道预览用 `GET /api/app/check_update?app_id=dbplay&current_version_code=0`
  + 请求头 **`X-Admin-Preview: 1`**（服务端认这个头，能绕过 `targeted_only`）。

#### 页面结构（2026-10-08 二次改版：拉黑 + 实时在线）

页头（标题 + 副标题 + **实时指示**：呼吸小圆点 + "每 30 秒 · 最近刷新 hh:mm:ss"）
→ 统计卡 **车辆总数 / 当前在线（大数）+ 24h 活跃（小字） / 版本落后 / 已获取 VIN**
→ 筛选 chips（全部 / **在线** / 24h 活跃 / 版本落后 / 未获取 VIN / **已拉黑**）→ 主表
（车辆 = VIN + 车型·设备号 + 拉黑徽标 / 系统 = systemVersion + 安卓版本 /
App 版本带「落后·最新」徽标 / **状态 = 三态圆点 + 相对时间** / 操作 = 拉黑·解除·详情·删除）
→ **「历史车辆」折叠区** → **「已拉黑」折叠区** → 详情弹窗（**拉黑横幅** + 档案 +
升级轨迹 + **最近上传的日志包**）。

- **VIN 为空明写「未获取 VIN」**，不再显示 `—`（分不清"没上报"还是"读不到"）。
- **搜索时不返回 legacy**（避免老车污染搜索结果）。
- 已拉黑的行/卡片给**淡红底**（一屏几十行里光靠小徽标找太费眼）。

##### 🔴 在线是**三态**，不是两态

`在线`（绿点 + `animate-pulse`，**3 分钟**内有心跳）/ `活跃`（天蓝点，24h 内）/ `离线`（灰点）。

为什么保留中间态：**老版本车没有心跳能力**（2026-10-08 这一版才加），它们的 `lastSeenAt`
只在档案上报时刷新（**1 小时节流**）⇒ 永远进不了"在线"窗口。两态会把这些车全标成"离线"，
而它们其实今天还在跑。

##### 自动刷新（30 秒）

静默（不置 `loading`、失败不弹 toast）、**标签页隐藏时不刷**（`visibilitychange` 切回来补一次）、
**不重入**（上一拍没回来就跳过）。心跳是 60 秒一次，页面 30 秒拉一次即可。

##### ⚠️ 前端逻辑必须单独验证

**「页面返回 200」不等于「能渲染」** —— Alpine 表达式里 JS 一抛错整页空白，服务端一行都跑不到。
⇒ **`tools/_verify_dbplay_js.js`**（可重复跑）：抽模板 `<script>` → `vm.Script` 语法检查 →
vm 里跑 `dbplayAdmin()` → **57 条断言**。
关键手法：**注入把 `Date.now()` 固定的假 Date**，否则"3 分钟前"这类边界断言会随运行时刻漂移；
造数据必须按服务端口径（**朴素本地时间，无 `Z`**），用 `toISOString()` 会差一个时区。

#### 🔴 `GET /api/dbplay/vehicles` 返回契约（2026-10-08 扩）

`{ok, total, legacyTotal, fleetLatestVersionCode, vehicles:[...], legacy:[...]}`

- `vehicles` = `vehicle_profiles` 主列表（字段齐全）。
- `legacy` = **只在 `device_logs` 里出现、从没上报过档案**的老车（`list_legacy_dbplay_devices`），
  每项 `{deviceId, vin, appVersion, deviceModel, logCount, lastUploadAt}`，按最近上传倒序。
  **`appVersion` 取最近一条日志的版本**（不是字典序最大），实现是「按时间倒序取、首次见到的为准」。
- 🔴 `fleetLatestVersionCode` = **车队内最高 `app_version_code`**，是「版本落后」的基准。
  **刻意不用更新通道的 `latest_version_code`** —— 线上 `dbplay.json` 长期钉在
  `120 / 1.0.0`（内测包不走公开通道），车队已到 `131 / 1.0.10`，拿通道号比会把每台车都标落后。

#### ⚠️ 「档案表 vs 日志表」的台数落差（2026-10-08 实测）

`vehicle_profiles` **7 台** vs `device_logs` 里 `product='dbplay'` 的**16 台**。
根因：档案上报器 **2026-10-07** 才随包发布（commit `68c9fb5`）⇒ 老版本车只写日志。
`product` 为 `NULL` 的更老记录（29 台、版本 `1.1.18` 等）属 **DBTool** 系，**不能混入**。

### 🔴 拉黑设备 + 车机心跳（2026-10-08 新增，**已部署上线并验证通过**）

#### 表 `device_blocks`

主键 `device_id`，另有 `vin`(索引) / `reason` / `blocked_at` / `blocked_by` / `product`。

**为什么单独立表，不在 `vehicle_profiles` 加 `blocked` 列**：① 拉黑是**关于设备的独立事实**，
档案会被客户端 upsert 反复覆盖，混在里面容易被一次上报顺手改掉；② **老车（只有 `device_logs` 行）
也要能拉黑**，靠档案表承载就得凭空造一行假档案、那行会立刻跳进主列表；③ 解封要留痕。

⭐ `db.create_all()` 在应用启动时建表 ⇒ **新增表不需要写迁移**。

#### `is_device_blocked(device_id, vin, product)` 的匹配口径

**deviceId 或 VIN 任一命中即算命中**（`device_id IN keys OR vin IN keys`）。
按 VIN 匹配是为了兜住"**清应用数据换了 deviceId**"的绕过 —— **VIN 不会变**。
⚠️ **两个标识都为空时返回 `None`**（不是"全部命中"）：客户端偶尔会报空 deviceId，
绝不能因此把整个车队判成已拉黑。

#### 🔴 `GET /api/device/status` → **`POST /api/device/heartbeat`**（合并掉）

用户提出「在线状态需要实时的」之后，把"查拉黑"与"报在线"**合并成一个接口**：

- 两者都是**周期性事实**，且必须同时成功才有意义；拆开 = 两倍请求、两处超时、
  两处失败处理，还要处理"在线报上去了、拉黑没查到"的中间态。
- **必须 POST**：它有副作用（刷新 `last_seen_at`）。GET 带副作用会被中间代理缓存
  ⇒ 后台看到的在线时间永远停在第一次、拉黑判定也被缓存成旧的。
- 一个接口同时写 `last_seen_at` + 读 `device_blocks` ⇒ 后台的「在线」与「拉黑」
  天然同一时刻、同一份数据。
- **原 `GET /api/device/status` 已删除**（`_verify_dbplay_page.py` 里有"残留路由应为 0"的断言）。

#### 🔴 `touch_vehicle_profile()`：心跳**只写一列**

档案上报（`upsert_vehicle_profile`）每次覆盖**整行画像**且 **1 小时节流**；
拿它当心跳 = 把画像写入放大 60 倍，还会冲掉"画像何时真的变过"的语义。
⇒ 心跳走 `touch_vehicle_profile(device_id, vin, product)`，**只刷 `last_seen_at`**；
档案行不存在时**补建一行**（否则"档案上报失败、心跳却通了"的车会掉进「历史车辆」）；
已有 VIN 的行**不覆盖**（客户端读不到时传空串，不能抹掉好数据）。

#### 🔴 安全铁律：**任何异常都回 `blocked=false`**

服务端故障绝不能把整个车队锁死。心跳里"记在线失败"与"判拉黑失败"**分开 catch** ——
前者坏了不该把后者拖下水（否则一次写库失败就变成"拦不住"）。
档案上报响应里的 `blocked` 同理：**查询失败时不下发这个字段**，而不是下发 `false`
（客户端只在"明确收到布尔 false"时才清除本地标记）。

#### ⚠️ 客户端是**软拦截**，不是密码学吊销

MFi 私钥随 APK 下发（`car/app/src/main/assets/offline-mfi/identity.pk8`），
**改包 / 清应用数据都能绕过**。真正的吊销要把签名搬到服务端。这句话**已写进页面与代码注释**。

### ⚠️ 本地复验/测试隔离（踩过的坑，复用价值高）

1. **入口是 `dbapi.app_factory.create_full_app(config=None)`**，**不是 `create_app()`**。
   用 `create_app()` 会拿到一个**零业务路由**的 app（连 `check_update` 都没有），
   极易误判成"改动没生效"。`wsgi.py` 里是 `app = create_full_app()`。
2. **`dbapi/config.py` 顶部 `load_dotenv(override=True)`** ⇒ **环境变量盖不过 `.env`**。
   隔离测试必须**子类化 `Config`** 覆写 `SQLALCHEMY_DATABASE_URI` / `DATABASE_URL`，
   再 `create_full_app(TestConfig())`；直接改 `cfg.Config.X` 没用（实例化时重新读 env）。
   另需在子类里覆盖 `ADMIN_USERNAME`/`ADMIN_PASSWORD`（`.env` 的密码不是 `admin123`）。
3. **CSRF session 键是 `csrf_token`**（不是 `_csrf_token`）；`before_request` 在**首个请求**
   就生成 ⇒ 先 GET `/admin`，再 `session_transaction().get('csrf_token')`，请求头带 `X-CSRF-Token`。
4. **`/api/app/check_update` 是 GET**（query：`app_id`/`device_id`/`current_version_code`），
   **不在** `PUBLIC_WRITE_PATHS` 也无所谓（GET 不走 CSRF）。
5. SQLite 上跑迁移会报 `near "l": syntax error`（`UPDATE licenses l JOIN ...` 是 MySQL 语法）
   —— **无害**，只影响 license 迁移，与车辆档案无关。


## J. 部署到线上（2026-10-07 实操确认，免密）

```bash
cd C:/Users/Santali/Desktop/DBapi/DBApi
# ⚠️ 必须加 MSYS_NO_PATHCONV=1（否则 Git Bash 把 /www/... 转成本地路径，远端命令会 cd 到不存在的目录）
MSYS_NO_PATHCONV=1 C:/Python312/python.exe tools/remote_deploy.py probe
MSYS_NO_PATHCONV=1 C:/Python312/python.exe tools/remote_deploy.py upload  --remote-root /www/wwwroot/DBApi
MSYS_NO_PATHCONV=1 C:/Python312/python.exe tools/remote_deploy.py reload  --remote-root /www/wwwroot/DBApi
MSYS_NO_PATHCONV=1 C:/Python312/python.exe tools/remote_deploy.py run --remote-root /www/wwwroot/DBApi --cmd "..."
MSYS_NO_PATHCONV=1 C:/Python312/python.exe tools/remote_deploy.py fetch --remote <远端绝对路径> --local <Windows路径>
```

- 主机 `root@42.193.230.104`（密钥 `~/.ssh/id_ed25519`，免密）；项目根 **`/www/wwwroot/DBApi`**。
- **`paramiko` 只装在系统 Python 3.12**（`C:/Python312/python.exe`），托管 3.13 **没有** ⇒ 必须用 3.12。
- `fetch --local` **不能用 `/tmp/xxx`**（Git Bash 虚拟路径，Python `open()` 认不了）
  ⇒ 用 `C:/Users/<你>/AppData/Local/Temp/xxx`。
- `upload` 会自动备份（`.bak.<时间戳>`）+ **新文件属主对齐到所在目录**（避免 root:root 写不进）。

### 部署三条铁律（含 2026-10-07 新增）

1. **上传前逐文件 diff 远端**（`fetch` 下来 `diff --strip-trailing-cr`）。线上会漂移。
   2026-10-07 实测：`app_factory.py` 上有 10-03 加的 `_no_cache_for_admin`（本地没有），
   **不 diff 就会抹掉**。查漂移用：
   `find /www/wwwroot/DBApi -name '*.py' -newermt '2026-09-25' -not -path '*/__pycache__/*'`
2. 🔴 **新增权限模块后，必须给老账号/角色补权限**（2026-10-07 新增）。
   `admin_users.permissions` 与 `admin_roles.permissions` 都是**存进 DB 的权限字符串列表**，
   新模块（如 `dbplay`）**不会自动加进老账号** ⇒ 登录成功但页面 401/403。
   补法：给 `admin_users`（对应用户名）+ `admin_roles`（超级管理员/管理员）的 `permissions`
   JSON 数组里追加 `'<module>.view'` / `'<module>.manage'`。
3. **验登录态必须用 `https://p.sosun.cc`**，别用 `http://127.0.0.1:5000`。
   线上 session cookie 是 **`Secure; HttpOnly`** ⇒ 只在 HTTPS 下回传；用 http 测会**永远像未登录**
   （`/api/check-session` 恒 `authenticated:false`），极易误判成登录/权限坏了。
   脚本用 `requests`（`urllib` 对 127.0.0.1 的 cookie 处理有坑），`verify=False` 跳过证书。
4. 🔴 **`reload` 里的「本机自检」那行 `curl http://127.0.0.1/admin/login` 必然 404 —— 是脚本自检端口写错，不是部署失败**（2026-10-14 实测）。
   真应用由 gunicorn 绑 **`0.0.0.0:5000`**（见 `gunicorn.conf.py` 的 `bind`）；80 端口是 nginx 默认站。
   ⇒ **判"部署是否成功"别看这行**，改打 `http://127.0.0.1:5000/<任意真实路由>`（如 `/api/device/logs` → 401 就说明路由在）。
   （`/admin/login` 在 5000 上**也是** 404 ⇒ 登录页不在此路径，与本改动无关。）
   ⚠️ `cmd_reload()` 里那行**尚未修正**，待车主确认后再动。
5. 🔴 **上传后必须核对远端 md5 == 本地 md5**，`[ok]` 不算数（§115 实战）。三信号自查：
   ① 远端出现新 `.bak.<时间戳>`；② 远端 `md5sum` 与本地一致；③ **不存在 `/root/C:/` 假目录树**。

### 离线/线上验证脚本的坑（2026-10-14 连踩四个，全是脚本自身的错）

用 `create_full_app()` + Flask `test_client` 跑"不开浏览器"的端到端验证时：

1. 🔴 **入口工厂必须是 `create_full_app()`**。`wsgi.py` 用的就是它；
   而 `create_app()` 是**残缺工厂**（**不注册 `device_logs` 等路由**）⇒ 一律 404，极易误判成"路由没部署"。
   **教训：验证脚本的入口要和 `wsgi.py` 对齐，别凭名字猜。**
2. 🔴 **`require_login` 要的是 `session['user']` + `session['is_authenticated']`**（`dbapi/interfaces/rest/auth_guard.py`）：
   `if not session.get('is_authenticated') or not session.get('user')`。**两个都要**，只塞前者仍 401。
   完整 session 形状（实测可用）：
   ```python
   with client.session_transaction() as s:
       s['admin_id'] = 1
       s['is_authenticated'] = True
       s['user'] = {'id': 1, 'username': 'x', 'is_admin': True, 'role': 'admin'}
       s['permissions'] = ['device_logs.view', 'device_logs.manage']
       s['product_scope'] = None
       s['csrf_token'] = 'tok'
   ```
3. **权限串是「点号」不是冒号**：`device_logs.view` / `device_logs.manage`（写成 `:` 就是"登录了但 403"）。
4. **401 与 403 来自两个不同的守卫**：`require_login`（装饰器，401 `UNAUTH`）与
   `register_permission_guard`（`before_request`，403 `FORBIDDEN`）。
   注意后者在**未登录时 `return None` 直接放行**（把拦截交给前者）⇒ 排查时别只看一个文件。

### 后台验证脚本模板（服务器本机跑）

```python
import requests, json, urllib3
urllib3.disable_warnings()
cfg = dict(l.split('=', 1) for l in open('.env') if '=' in l and not l.startswith('#'))
cfg = {k.strip(): v.strip() for k, v in cfg.items()}
s = requests.Session(); B = 'https://p.sosun.cc'
s.get(B + '/', verify=False)                       # 触发 csrf cookie
s.post(B + '/api/login', json={'username': cfg['ADMIN_USERNAME'], 'password': cfg['ADMIN_PASSWORD']}, verify=False)
print(s.get(B + '/api/check-session', verify=False).json())
print(s.get(B + '/admin/dbplay', verify=False).status_code)
```
⚠️ `/api/login` 是**公开路径、不需要 CSRF**，直接 POST 即可。
⚠️ `csrf_token` cookie 是 HttpOnly，`cookie.get('csrf_token')` 读不到值属正常。
⭐ **要 POST 时**：CSRF token 在 `<meta name="csrf-token" content="{{ g.get('csrf_token','') }}">`
（`templates/base.html:7`）⇒ GET 一个页面把它正则抠出来当 `X-CSRF-Token` 头即可。
⚠️ **未登录的 POST/DELETE 先吃 `CSRF_FAILED` 400，而不是 `UNAUTH` 401** ——
CSRF 闸门在登录校验之前。别把它误判成"路由没生效"（GET 才直接回 401）。

### 2026-10-08 的部署（心跳 + 拉黑，**已验证通过**）

改动文件 5 个：`dbapi/security.py`（`PUBLIC_WRITE_PATHS` 加 heartbeat）、
`dbapi/infrastructure/models.py`（`DeviceBlock`）、`database.py`（6 个方法 + `create_all` 容错）、
`dbapi/interfaces/rest/vehicle_profile.py`（heartbeat 路由 + block 两个路由 + 列表带拉黑）、
`templates/admin/dbplay.html`。**其余 9 个文件 md5 与线上完全一致**（无漂移，可直接覆盖）。

⭐ **上传前的"逐文件 diff"最快做法：比 md5**。本地 `md5sum` 那 14 个文件，远端用
`run --cmd "md5sum ..."` 算一遍，**只有 md5 不同的才需要 `fetch` 下来细看** ——
比逐个 fetch+diff 省 5 倍时间，而且能顺带证明"没改的文件线上确实没漂移"。

⭐ **上传后核对 `.bak.<时间戳>`**（§55）：`upload` 报的后缀就是备份名，对每个文件比
`.bak.<ts>` 与新版 md5 —— **期望恰好只有自己改的那几个不同**。本次两轮都符合。

⚠️ 本次第一轮 `reload` 之后**整站 502 了约 25 秒**，根因是 `create_all()` 多 worker
并发撞 1050（**见 §REF-pitfalls §60**）。已修 `database.py` 并重新部署，第二轮启动干净。

### 部署后复跑：`tools/_verify_live_dbplay.py`

打**生产**的端到端验证（26 项断言），覆盖：登录、`csrf-token` 抠取、心跳真的刷新
`last_seen_at`、拉黑/解封往返、**只报 VIN 也能命中**（双键防线）、无关设备不被误伤、
`blockedTotal` 增减、解封后心跳回 `false`、`/admin/dbplay` 页面标记。
⚠️ 会临时造两台假车（`__verify_hb_test__` / `__verify_other__`）**并自己删干净**；
注意**删档案必须放在最后一次心跳之后** —— `touch_vehicle_profile` 会补建行。
⚠️ **每次部署后都复跑一遍**（"页面返回 200"不等于接口真的通）。
另：本地隔离的建表撞车验证是 `tools/_verify_create_all_race.py`。

## K. 后台自动更新开关 `auto_update`（2026-10-11 上线）

**三级串联，全为真才静默安装**：

| 层 | 位置 | 谁控制 | 语义 |
| --- | --- | --- | --- |
| ① 产品级总闸 | `data/app_update/<app_id>.json#auto_update` | 后台「应用更新」页绿色勾选框 | 关 ⇒ **一切都不静默** |
| ② 单台车 | `app_update_targets.auto_update` | 「指定设备推送」表单绿色勾选框 | **只能收紧，不能放宽** |
| ③ 车主态度 | 客户端 `CarUpdatePrefs.silentUpdateEnabled` | 车机「关于」页开关（默认关） | 车主自己关掉 |

①②在服务端 `check_update` 里就合并好（**取「与」**），客户端只看到一个布尔 `auto_update`。

### 为什么①②取「与」而不是「或」

**总闸必须能一票否决。** 若定向行能把它打开，"这个产品整体不许自动更新"就不再是
一句能兑现的承诺 —— 管理员关掉总闸后，仍会被某条**历史定向记录**偷偷升级。
定向行只能收紧 ⇒ 语义可预测、出问题好回滚。

### 接口形状

- `GET /api/app/check_update` 返回体多一个 `auto_update`（**公开接口**，车机免登录读）；
  命中定向目标（`is_targeted=true`）时取「与」，否则只取通道级。
- `POST /admin/app-update/<app_id>/targets` 的 JSON body 多一个可选 `auto_update`（**缺字段按 false**）。
- `GET /admin/app-update/<app_id>/targets` 每行 `to_dict()` 带 `auto_update`。
- 批次流水（`push_batches_<app_id>.json`）与 `_derive_last_batch_from_targets()` 都带 `auto_update`，
  供「复用上次批量」回填。

### DB 迁移（**已执行**，线上 `tinyint(1)` 默认 0 可空）

`database.py::init_database()` 里：`app_update_targets` 缺 `auto_update` 就
`ALTER TABLE ... ADD COLUMN auto_update BOOLEAN NULL DEFAULT 0`。
⚠️ **必须配 1060 兜底**（`_is_column_already_exists`）—— 多 worker 并发会撞
`Duplicate column name`，见 `REF-pitfalls.md` §101。老行是 NULL，`to_dict()` 用 `bool()` 兜成 False。

### 验证脚本

- `tests/test_app_update_auto_update.py` —— **32 项**离线纯逻辑（含两级取与的四种组合）
  + 模型/迁移/模板的静态接线断言。
- 线上端到端：临时 `app_id=_autotest_au` 走 Flask test client（**记得塞 CSRF**，§102），
  验完删掉定向行 + 通道 json + 批次 json。判别性用例是
  **「通道开 + 定向关 ⇒ False」** —— 只测「通道开+定向开⇒True」证明不了定向列真被读。

### ⚠️ 部署顺序（别搞反）

开静默前必须先在**定向推送**里灰度：`release` 是面向**所有车机**发布的，一旦
通道级 `auto_update` 打开，所有装了 P0 客户端且车主开关也开着的车会**立刻自动装上**，
没有"用户确认"这道缓冲（§50）。

### 🔴 实战踩坑（2026-10-11 排查 1.0.51 诊断包）：`dbplay.json` 从未写过 `auto_update` ⇒ 定向勾选是**死开关**

现场：admin 于 17:02:10 推 1.0.51(184) 给 VIN `L6T7824Z7PZ416811`，
`app_update_targets.auto_update=1` 也确实落了库，但客户端**走的是弹窗手动路径**
（`app_update_status` 显示 17:02:33 pushed → 17:02:37 downloaded → 17:03:13 installed，
`auto_update` 字段实测复现为 `false`）。

根因：`data/app_update/dbplay.json`（10-10 写的）**根本没有 `auto_update` 键**，
`_read_app_update()` 用 `APP_UPDATE_DEFAULT` 兜底成 `False` ⇒ 通道级×定向级 = False。
**两处开关不在一页**（通道级在 `/admin/app-update`，定向级在推送弹层），
模板只在推送页写了一行小字"仍受通道级总闸约束" ⇒ 运营极易以为勾了就生效。

⇒ **开静默的正确顺序**：① 先在 `/admin/app-update` 把通道级 `auto_update` 打开（这一步是
全局的，见上面的部署顺序警告）② 再对目标车勾定向级 ③ 车主在「关于」页打开开关。

### 只读排查手法（不写一行代码，可复用）

```bash
# 1) 这台车最近有没有升级流水（pushed/downloaded/installed 三连 = 一次完整更新）
mysql -uwechat -pxb123321 -h42.193.230.104 wechat -N -B -e "
  SELECT reported_at,status,target_id,detail FROM app_update_status
  WHERE app_id='dbplay' AND device_id='<deviceId>' ORDER BY reported_at DESC LIMIT 30;"

# 2) 通道级配置到底写了什么
cat /www/wwwroot/DBApi/data/app_update/dbplay.json

# 3) 复现车机看到的那份响应（含 auto_update）
curl -s "https://p.sosun.cc/api/app/check_update?app_id=dbplay&device_id=<deviceId>\
&current_version_code=<当前版本>&platform=android&channel=stable"
```

⚠️ 第 3 步**必须把 `current_version_code` 传成当前版本**，否则 `latest > current` 成立，
`check_update` 会**再写一条 `pushed` 流水**污染数据。
⚠️ 客户端侧自证不了这件事：`CarUpdateManager` / `CarUpdatePrefs` **全文件零 `Log`**，
车主那颗「后台自动更新」开关的状态也**不进** `effective_settings.txt`
（那份文件由 `CarDiagnosticSettingsDump` 只渲染 `CarSessionSettings`）。
见 `REF-pitfalls.md` §105。

## L. 公众号回复链路（含图片回复）—— 2026-10-12 修复

### 被动回复入口
- `POST /wechat`（`dbapi/interfaces/rest/wechat.py`）：签名校验 = `sha1(''.join(sorted([token, timestamp, nonce])))`；
  目前只处理 `MsgType=text` 与 `MsgType=image`，其余返回空串（微信侧不显示任何回复）。
- 🔴 参数顺序坑：`create_wechat_response(to_user, from_user, content)` 里
  `to_user` 实际是**用户 openid**（XML `<ToUserName>`）、`from_user` 是**公众号原始 ID**（`<FromUserName>`）。
  路由里传的是 `(from_user, to_user)` —— 看着别扭但是对的，别"顺手修正"。
  新增的 `create_wechat_image_response` / `create_wechat_news_response` 统一用
  `(openid, account, ...)` 命名，语义才清楚。

### 结构化回复（曾经丢类型的地方）
- `WechatMessageService.handle_reply(openid, content) -> WechatReply(msg_type, content)`；
  `handle_text()` 保留为只取 `.content` 的兼容壳。
- 分发：`create_wechat_reply_response(openid, account, reply)` →
  `text` 走 `create_wechat_response`；`image` 走 `create_wechat_image_response`；
  `news` 走 `create_wechat_news_response`；未知类型 / 内容非法一律退化为文本。

### 🔴 图片被动回复的格式（微信开发者指南）
```xml
<MsgType><![CDATA[image]]></MsgType>
<Image><MediaId><![CDATA[微信素材ID]]></MediaId></Image>
```
- **不能带 `<Content>`**；`MediaId` 必须是素材管理接口返回的素材 ID，**填图片 URL 会直接失败**。
- 图文：`<MsgType>news</MsgType>` + `<ArticleCount>`（**必须等于实际 item 数**）+ `<Articles><item><Title>...`。

### 自定义回复规则（`custom_replies.reply_type`）
- 类型：`text` / `image` / `news`（模型注释里还写了 voice/video，未实现 → 当文本发）。
- 图片规则的 `reply_content` 存 JSON：`{"media_id","url","kind"}`；老数据直接存裸 `media_id` 也能读；
  **填 URL 视为无效** ⇒ 退化为 `wechat.reply.image_missing` 话术（绝不把 media_id/JSON 当文字发给用户）。
- 后端保存接口 `POST /api/replies` 有类型白名单 + 内容校验（图片填 URL 直接 400）。

### 素材上传客户端 `dbapi/application/services/wechat_api.py`
- `WechatApiClient.get_access_token()`：token 落 `license_configs`
  （key `wechat_api_access_token` / `wechat_api_access_token_exp`）⇒ **多 worker 共享**，
  避免各自刷新互相顶掉 token；提前 300s 刷新。
- `upload_image()`：优先永久素材 `material/add_material`；
  errcode `48001/48002/40007/45009`（无权限）→ 回退临时素材 `media/upload`
  （**3 天后过期**，返回值带 `expiresAt`，前端会提示）；`40001/40014/42001` → 强制刷新 token 重试一次。
- 依赖 `.env` 的 `WECHAT_APPID` / `WECHAT_APPSECRET`（`Config` 已读，之前**从未被使用过**）。
- 上传接口：`POST /api/replies/upload-media`（`@require_login`，multipart 字段 `file`，
  ≤2MB、png/jpg/jpeg/gif/bmp）。CSRF 由 `base.html` 的 `fetch` 包装自动带 `X-CSRF-Token`，
  **前端不要手动设 `Content-Type`**（要让浏览器生成 multipart 边界）。
- 页面：`templates/admin/wechat/replies.html` —— 回复类型选择（文本/图片/图文）+ 图片上传/预览 + 列表类型徽标。
- 用户发来图片消息 → 回 `wechat.image_received` 提示话术（新增 key）。
- 测试：`tests/test_wechat_image_reply.py`（离线，桩 `requests`，含 XML 格式/类型分发/素材回退/静态接线）。

### 🔴 部署
- 6 个文件必须留在 `tools/remote_deploy.py` 的 `DEPLOY_FILES` **白名单**里（§85）：
  `dbapi/application/services/wechat_api.py`、`dbapi/application/services/wechat_message.py`、
  `dbapi/interfaces/rest/wechat.py`、`dbapi/interfaces/rest/wechat_reply.py`、
  `templates/admin/wechat/replies.html`、`license_center/wechat_replies.py`。
  漏了 = 部署时静默跳过，线上永远拿不到修复。测试 D12 会钉住这件事。
- 遗留：`/admin/custom-reply`（`templates/admin/custom_reply.html`）是**无导航入口的旧页**，
  图片分支没有上传控件；现在填 URL 会被后端 400 拦下（有意为之）。

### 🔴 规则匹配只按 `priority` 排序 —— 同关键词/包含重叠会**静默压掉**（2026-10-12 排查「DBPlay 不回图片」）

- `database.py::get_reply_by_keyword()`：`CustomReply.query.filter_by(enabled=True).order_by(CustomReply.priority.desc())`
  → **取第一条命中的就 return**。判据**只有 `priority`**，**不看 match_type 的特异性**。
- 两类后果：
  1. **同关键词两条都启用** ⇒ 高优先级那条永远赢，低优先级那条**静默失效**（后台页面无任何提示）。
  2. **短 `contains` 吃掉长 `exact`** ⇒ 例：`key`(contains, 60) 排在 `ukey`(exact, 50) 前面，
     发 `ukey` 回的是 `03` 的 APK 通知（**实测**），不是 ukey 规则。
- ⚠️ 自定义回复的判定在 `handle_reply()` 里**早于发码 `keyword_map`**（约第 222 行 vs 第 286 行）
  ⇒ 一条过宽的 `contains` 规则会**劫持发码**。
- 实例（线上 `custom_replies`）：`DBPlay` 上同时挂了 text(prio **80**, 1.0.22 公告) 与 image(prio **70**, 即
  media_id `q8uqpc2S…`)。发 `DBPlay` ⇒ 命中 80 的文本，**图片规则永远轮不到**。
  把图片规则关键词改成 `DB`(**contains**) 后：`DBPlay` 仍被 80 的 exact 压住（**依然不回图片**），
  而 `dbtool` / `dbtool试用`（发码关键词）等**一切含 `db` 的消息被图片劫持**。
- 📌 排查手法（可复用）：
  - 打**合成回调**看返回的 `<MsgType>`：token `adc123`，`signature = sha1(''.join(sorted([token, ts, nonce])))`，
    `POST /wechat`。⚠️ 测试串**必须自带 `db` 之类的命中特征**，否则可能真走到发码分支产生副作用。
  - 没有回包时，用 nginx `p.sosun.cc.log` 里 `/wechat` 的**响应字节数**反推命中了哪条
    （实测：1.0.22 文本公告 ≈ **2188 B**、image XML ≈ **309 B**）。
- 校验 media_id 是否有效：`tools/_check_media_id.py`（**只能在服务器上跑**，见坑 §113②）——
  `cgi-bin/material/get_material` 返回二进制 JPEG = 有效；另 `get_materialcount` 可确认账号有永久素材权限。
- ⚠️ 2026-10-12 车主决定：**暂不改匹配语义**（不改"exact 优先于 contains"），线上数据也**维持 `DB` contains 现状**
  —— 已知代价：`DBPlay` 不回图片、含 `db` 的消息被图片劫持（含发码关键词 `dbtool试用`）。

### 图文回复 = 微信里「文字 + 图片」的唯一形态（2026-10-12）

- 🔴 **被动回复一次只能回一条消息**。"一条文字 + 一条图片"必须靠客服消息接口补发，
  而本号 `wx560ffcf6b5f3139e` **实测两个接口都没权限**：
  - `cgi-bin/message/custom/send`（客服消息）→ `48001 api unauthorized`
  - `cgi-bin/message/template/send`（模板消息）→ `48001 api unauthorized`
  📌 探测脚本 `tools/_probe_wechat_custom_msg.py`：用**故意写错的 openid**、或**真实 openid + 非法 msgtype**，
  两种都不会给真人发消息；返回 `40003/45015/40008` = 有权限，返回 `48001` = 没权限。
- ⇒ 唯一可行形态 = **图文消息（news）**：一条卡片 = `<PicUrl>` 封面图 + `<Title>` + `<Description>`，
  点卡片打开 `<Url>`。素材接口返回的 `url`（`mmbiz.qpic.cn`）可以直接当 `PicUrl`。
- 🔴 **`<Url>` 不能缺**：缺了微信里整张卡片**点不动** ⇒ `create_wechat_news_response` 现在
  **始终下发 `<Url>`，留空时用封面图兜底**（点开就是大图）。测试 E1–E3 钉住。
- 页面 `replies.html`：类型选「图文（文字+图片）」→ 填标题/描述 + **上传封面图**
  （走 `/api/replies/upload-media`，自动 `http→https`，并把 `media_id` 一并写进 JSON，方便以后切回图片类型）。
  **以前只能手填 URL，这就是配不出图文的卡点。**
- 规则 JSON：`{"title","description","picUrl","url","media_id"?,"kind"?}`。
- 线上回归：`tools/_verify_live_wechat_news_reply.py`（临时插 news 规则 → 打合成回调验 XML → 删规则，9 项）。

## M. 独立公告页 + 自动同步微信图文（2026-10-12 上线并线上验证通过）

### 需求与设计（单一数据源 + 派生）

车主原话：**「创建一个独立的公告页面，支持与微信图文内容相结合，实现公告提交更新后自动同步到微信图文的功能，
并确保更新内容在公告页面与微信图文之间保持一致。」**

设计定稿 = **`announcements` 表是唯一真相**，两条出口都从**同一行**派生：
- 公开公告页 `/notice/<slug>`（`templates/notice.html`）直接渲染公告行；
- 微信图文卡片 = `custom_replies` 里 `reply_type='news'` 的规则，由**同一行**派生。

⇒ "两边不一致"在结构上不可能发生。另配两件兜底：`rule_drift()` 漂移检测 + `/api/announcements/<id>/sync` 手动重同步。

### 文件清单

| 层 | 文件 |
|---|---|
| 模型 | `dbapi/infrastructure/models.py` → `class Announcement`（表 `announcements`，slug 唯一） |
| DB | `database.py` → `_ANNOUNCEMENT_FIELDS` + `get_announcements/get_announcement/get_announcement_by_slug/add/update/delete_announcement` |
| 纯函数服务 | `dbapi/application/services/announcements.py`（**刻意不 import flask/database**，可离线单测） |
| 接口 | `dbapi/interfaces/rest/announcements.py`（公开页 + 6 个后台接口 + 漂移/抢位判定） |
| 公开页 | `templates/notice.html`（**不继承后台 layout**，自带 OG 标签，移动端优先） |
| 后台页 | `templates/admin/wechat/notices.html`（tab `notices`；`wechat/layout.html` 加按钮；`wechat_reply_center.py` 白名单加 `notices`） |
| 接线 | `dbapi/app_factory.py` → `register_announcement_routes(app, db_manager)`；`permissions.py` → `/api/announcements` 纳入 `wechat` 模块 |
| 测试 | `tests/test_announcements.py`（**109 项离线**）；`tools/_verify_live_announcements.py`（37 项线上）；`tools/_verify_live_announcements_admin.py`（51 项带登录态） |

### 接口一览

| 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|
| GET | `/notice/<slug>` | **公开** | 未发布时**仅管理员可预览**，否则 404 |
| GET | `/api/announcements` | `require_login` + `wechat.view` | 列表，每条带 `noticeUrl` + `status`（drift/shadowedBy） |
| POST | `/api/announcements` | `wechat.manage` | 保存**并同步**微信图文 |
| DELETE | `/api/announcements/<id>` | 同上 | **连带删掉同步出的规则**（避免留一张点开 404 的卡片） |
| POST | `/api/announcements/<id>/sync` | 同上 | 手动重同步（漂移修复） |
| GET | `/api/announcements/<id>/status` | 同上 | 只看同步状态 |
| POST | `/api/announcements/sync-all` | 同上 | 一键修复全部漂移 |

### 🔴 同步动作 `_sync_rule()` 的四种结果（`created/updated/adopted/disabled/skipped`）

1. **关键词留空** ⇒ 公告页照常发布，**把以前同步出的规则停用**（不留陈旧卡片）；从未同步过则 `skipped`。
2. **已绑定 `replyRuleId`** ⇒ 原地 `updated`。
3. 🔴 **没绑定、但同关键词在库里恰好只有一条规则** ⇒ **就地接管（`adopted`）**，
   复用原规则 id 并改写成 news —— 这是刻意的：否则会**多出一条同关键词规则互相抢**
   （正是 §L 那个"只按 priority 取第一条"的坑的温床）。
4. 同关键词**已有多条** ⇒ 新建 + 返回提示"请到回复规则页确认谁该赢"。

### 🔴 两个"不报错的错"要主动预警

- **漂移（drift）**：公告改了但规则没跟上（或有人手改过规则）⇒ 列表页标黄、保存时给 warning。
- **抢位（shadowedBy）**：`find_shadowing_rules()` **复刻 `get_reply_by_keyword()` 的语义**
  （按 `priority desc` 取第一条命中、**不看 match_type 特异性**，**同优先级也算潜在冲突**，
  因为 DB 的 `ORDER BY priority DESC` 没有次级键、顺序不确定）⇒ 命中就提示
  "用户发消息时会先命中另一条规则，本图文不会生效"。**实测有效**（线上 51 项验证里的 4c/7d）。

### 行为约定（有意为之）

- **同步失败不回滚公告**：公告页是主产物、微信图文只是一个出口 ⇒ 仍返回 `success=True`，
  失败原因进 `warnings`（可稍后点「重新同步」重试）。**别对外报"保存失败"**（公告其实已落库，用户会以为白填了）。
- **`slug` 被占用就拒绝**（不把别人的链接顶掉）；中文标题洗不出 ascii ⇒ 自动兜底 `notice-<时间戳>`。
- 卡片标题截 **64 字**（微信官方上限），描述留空则自动取**正文首段**。

### 部署与验证（2026-10-12）

```bash
# ⚠️ MSYS_NO_PATHCONV=1 必加（§115）
MSYS_NO_PATHCONV=1 C:/Python312/python.exe tools/remote_deploy.py upload --remote-root /www/wwwroot/DBApi
MSYS_NO_PATHCONV=1 C:/Python312/python.exe tools/remote_deploy.py reload --remote-root /www/wwwroot/DBApi
```

- 表 `announcements` 由 `init_database()` 的 `db.create_all()` **自动建出**（14 列 + 2 索引 + slug 唯一），
  多 worker 撞车的 1050 已被吞掉（§60）。
- **部署后核对**：10 个文件远端 md5 与本地**逐字节一致**；worker ×5 重启；`/notice/nope` 404、
  `/api/announcements` 未登录 401。
- **线上验证（真库 + 真 HTTP + 真登录）**：37 + 51 = **88 项全 PASS**，含
  "改公告 → 微信真实回调下发的图文跟着变"、"关键词留空 → 规则停用但公告页仍在"、
  "删除公告 → 规则级联删掉 + 公告页 404"、抢位预警、CSRF/权限/校验三类负例。跑完 **0 残留**。

### M.2 正文图文混排（2026-10-12 追加，车主：「我需要公告包含图文内容」）

**形态定案 = 正文里插图片**（像公众号文章：段落 + 图片**保序**混排），**不引入 HTML / 富文本编辑器**
⇒ 无注入面、无净化依赖、无 XSS 面。微信卡片仍是**一条**（封面 + 标题 + 描述）。

**正文 DSL（纯文本）** —— 逐行判定，`# ` = 小标题、`## ` = 次级标题、空行分段；**独占一行**的
`![说明](图片地址)` = 图片；**独占一行的图片直链**（`http(s)://` 或 `/` 开头且后缀是图片）也当图片。
> ⚠️ 解析顺序**先判 `## ` 再判 `# `**，否则 `##` 会被切成 `#` + `# `（坑 §19 同类：枚举/前缀判定要看全）。

**服务层新增纯函数（`dbapi/application/services/announcements.py`）**：
| 函数 | 作用 |
|---|---|
| `content_blocks(content)` | **保序**切出 `heading`/`paragraph`/`image` 三类块 → 公开页按块渲染 |
| `content_images(content)` | 只取图片 url（按序）→ 用于封面兜底 |
| `content_text_lines(content)` | 只取文本行（**跳过图片**）→ 用于摘要 |
| `absolutize(url, base_url)` | `//x`→`https://x`；`/x`→`base+/x`；已绝对/无 base → 原样 |

**两个"不报错的错"的修法**（都是本轮踩出来的）：
- **摘要曾会变成 `![说明](/uploads/...)`** ⇒ `derive_summary()` 改基于 `content_text_lines`（跳过图片行）。
  否则微信卡片描述栏会直接显示一串 markdown。
- **正文有图但没设封面 ⇒ 微信卡片是个灰方块** ⇒ `build_news_payload()` **封面兜底**：
  `cover = 显式封面 or content_images(正文)[0] or ''`，再经 `absolutize()` 变绝对地址。
  ⚠️ 微信 `<PicUrl>` 必须是**绝对地址**才能取到。

**插图上传（与头像同套路，存本站）**：
- `POST /api/announcements/upload-image`（`require_login` + multipart）→ 存 `项目根/uploads/notices/`，
  返回 `{success, url, markdown}`（`markdown` = 可直接粘进正文的 `![stem](/uploads/notices/xxx.png)`）。
  文件名**自己生成**（`notice-<毫秒>-<8hex><ext>`），**只取 `secure_filename()` 洗出的后缀** ⇒ 无路径穿越；
  后缀白名单 `.png/.jpg/.jpeg/.gif/.bmp/.webp`；上限 **5MB**（不是微信素材，**不受微信 2MB 限制**）；
  `NOTICE_UPLOAD_DIR.mkdir(parents=True, exist_ok=True)` 自动建目录。
- `GET /uploads/notices/<path:filename>`（**公开**，`send_from_directory`）—— 微信/浏览器都要能直取。
- 🔴 **刻意不复用 `/api/replies/upload-media`**：那条会把图**推进微信素材库**（2MB 限制、
  直链 `mmbiz.qpic.cn` 在微信 webview 里对 referer 时好时坏）。正文插图**存本站**可绕开这两件事。

**前端（`templates/admin/wechat/notices.html`）**：
- 正文框加「插入图片」按钮（`x-ref="bodyImageInput"` + `@change="uploadBodyImage($event)"`），
  上传成功后 `insertImageAtCursor(snippet)`：**保光标、保证插图独占一行**、`$nextTick` 后 `setSelectionRange`。
- 封面处提示「留空则自动用**正文第一张插图**当封面」；卡片预览/列表缩略图改用 `effectiveCover()`/`itemCover(item)`；
  `cardSummary()` 改走 `contentTextLines`（与后端同语义，预览=实际）。

**测试（本轮）**：`tests/test_announcements.py` **148 项 PASS**（A7a–A7k 块解析、A8–A9c 摘要跳图、
A10a–A10e absolutize、B12a–B12e 封面兜底、F28–F30 块渲染/绝对 PicUrl、G30h–G30m 上传接口、
G31f2–G31f6 前端接线）；`tools/_verify_live_announcements_admin.py` 扩到 **73 项 PASS**（第 10 段
10a–10v：未登录上传被 CSRF 拦成 400、上传成功、公开可取 `image/png`、非图片 400、保存图文公告、
公告页 `<img>`+`<figcaption>`+保序、摘要取文字、微信卡片 `<PicUrl>`=绝对正文插图、**去图后 `<PicUrl>` 整个标签不下发**）。
`_verify_live_announcements.py` 37 项仍全 PASS。

### M.3 🔴 封面图必须存**本站**，不能依赖微信（2026-10-12 追加，车主反馈截图「此图片来自微信公众平台」）

**问题**：车主在后台看到封面显示成一张灰底「此图片来自微信公众平台 未经允许不得引用」的占位图。

**根因**：公告后台的「上传封面图」按钮当时走的是 `/api/replies/upload-media` —— 那是**微信素材库**接口，
返回 `mmbiz.qpic.cn` 直链。而 `mmbiz.qpic.cn` 有 **referer 防盗链**：
- 带 referer（如 `https://p.sosun.cc/notice/xxx`）⇒ 返回 **2090 B 的占位图**（就是那张"此图片来自微信公众平台"）
- **不带 referer** ⇒ 返回 **27424 B 的真图**

⇒ 在**浏览器**里（公告页 / 后台预览）就是占位图；只有微信服务端取图时才正常。
（正文插图当时已经存本站、没这个问题，所以只有封面出问题 —— 典型的"两条路不一致"。）

**✅ 定案（三层）**：
1. **封面与正文插图统一存本站**：`uploadCover()` 改走 `/api/announcements/upload-image` →
   `/uploads/notices/`，上限 5MB，**零微信依赖**；不再写 `coverMediaId`（保留该列，仅作历史遗留）。
2. **兜底防御**：封面 `<img>` 一律加 `referrerpolicy="no-referrer"`（公告页封面、后台封面预览、列表缩略图）
   ⇒ 即便封面是外链（旧数据/手工粘贴），浏览器也会显示真图。
3. **后台预警**：`coverIsWechatCdn()` 命中 `mmbiz.qpic.cn` / `mmbiz.qlogo.cn` / `wx.qlogo.cn` 时，
   封面区出琥珀色提示，引导「重新上传」换成站内图。

**封面的来源与取用逻辑（唯一口径）**：
| 出口 | 取值 |
|---|---|
| 优先级 | ① 显式 `coverUrl` ② 正文第一张插图（`content_images()[0]`）③ 都没有 ⇒ 空 |
| 公告页 | 直接渲染 `coverUrl`（站内相对路径原样用；OG 分享图补成**绝对**地址） |
| 微信卡片 | `build_news_payload()` → `absolutize(cover, base_url)` → `<PicUrl>`（**必须绝对**） |
| 空封面 | 微信图文 `<PicUrl>` **整个标签不下发**（不挂灰方块） |

⚠️ **微信卡片用本站地址完全没问题** —— 微信服务端取图**不受 referer 限制**，线上已实测（§11o）。
⚠️ **别顺手把 `/api/replies/upload-media` 删掉**：它仍服务「回复规则」页的**图片回复**（那里**确实需要** `media_id`）。

**本轮改动**：`templates/admin/wechat/notices.html`（`uploadCover` 换接口 + 去掉临时素材警告 + 外链预警 +
`referrerpolicy`）、`templates/notice.html`（og:image 绝对化 + 封面 `referrerpolicy`）、
`dbapi/interfaces/rest/announcements.py`（仅更新 docstring）。**未改服务层**（`absolutize` 早就支持站内相对路径）。

**测试**：离线 **154 项 PASS**（新增 F29d/F29e 封面 referrerpolicy 与 og 绝对化、F30d/F30e 站内封面→绝对 PicUrl、
G31d2/G31d3 封面走站内上传 + 外链预警）；线上带登录态 **90 项 PASS**（第 11 段 11a–11q：
页面已无 `upload-media`、封面走站内接口、上传/公开可取、公告页封面=站内相对地址、`referrerpolicy` 在、
og:image 绝对、微信卡片 `<PicUrl>`=本站绝对地址且**不含任何微信 CDN 域名**、两边同一张图）。

> 📌 **车主现有那条公告（`dbplay-1-0-22`）的封面仍是旧的 mmbiz 直链** —— 加了 `referrerpolicy` 后浏览器已能正常显示，
> 但要**彻底**不依赖微信，需在后台点一次「重新上传」把封面换成站内图（车主当时编辑器开着，未替他改数据）。
> ✅ **后续**：车主 11:50 自己点了「重新上传」，`cover_url` 已变成 `/uploads/notices/notice-1777021668-*.jpg`（站内图）。

### M.4 封面拆成两张 + 公告页下载区（2026-10-12 追加）

**车主原话**：「微信卡片和公告页独立」→ 追问后定案 = **只拆封面**，且**内容一致性保留**：
> 「公告页顶部图 和 微信卡片缩略图独立开，我要单独用不同的图」+「保留一致性」

**两张封面（互不影响）**：

| 出口 | 取值链 | 字段 |
|---|---|---|
| 公告页顶部大图 | 只认显式值（空 ⇒ 页面不显示顶部图） | `cover_url` → `coverUrl` |
| 微信卡片缩略图 | 卡片专属 → 公告页顶部图 → 正文第一张插图 | `card_cover_url` → `cardCoverUrl` |
| 后台列表缩略图 | 公告页顶部图 → 卡片封面 → 正文第一张插图 | — |

服务层定稿：`notice_cover(ann)`（公告页）与 `wechat_cover(ann)`（微信卡片）**两个独立纯函数**，
`build_news_payload()` 只调 `wechat_cover()`。⚠️ `notice.html` **完全不碰** `cardCoverUrl`（有静态断言钉死）。

**公告页改版（层次结构）**：
```
① 公告内容卡：封面 → 标题 → 元信息(更新时间/本文附下载) → 摘要 → 正文(图文混排)
② 软件下载卡（独立区块，靛蓝强调色）：标题栏 → [立即下载] [复制链接] → 直链明文 → 兜底提示
```
两块**刻意分开成两张卡片**，让「公告内容」与「软件下载」层次一眼可辨。没填直链 ⇒ **整块不渲染**。

**下载直链**：`download_url` + `download_label`（按钮文案，留空 = 「立即下载」）。
🔴 `normalize_download_url()`：`http://` **自动升 https**（坑 §92），但 **内网/本机地址放过**
（`localhost` / `127.` / `10.` / `192.168.` / `172.16–31.`）—— 内网服务器一般没证书，硬升 https 会直接下不动。

**按钮（`.dl-btn`）**：`min-height: 3rem`（48px 触控友好）、三态齐全
（`:hover` 加深 / `:active` 下沉 1px / `:focus-visible` 描边）、`≤639px` 时 `width:100%` 拉满整行。
一键复制走 `navigator.clipboard.writeText`（需 `isSecureContext`），**退回 `execCommand('copy')`** 兜底；
成功后按钮变绿显示「已复制」，2 秒复原。直链另有**明文展示区**（`select-all`，可长按/右键手动复制）。

**本轮改动**：`models.py`（+3 列）、`database.py`（字段映射 + 3 列轻量迁移）、
`services/announcements.py`（`notice_cover`/`wechat_cover`/`normalize_download_url`/`download_label`）、
`interfaces/rest/announcements.py`（payload + 公开页传 `download_label`）、
`templates/notice.html`（**整页重写**）、`templates/admin/wechat/notices.html`（两张封面 + 下载设置块）。

**测试**：离线 **200 项 PASS**（B13a–B13g 两张封面独立、B14a–B14l 下载链接规范化含内网放过、
B15a–B15c 按钮文案、F31a–F31j 下载区按钮/复制/三态/响应式、G31d4–G31d8、G31j4/G31j5、G31k4/G31k5）；
线上带登录态 **119 项 PASS**（第 12 段 12a–12k 两张封面独立、第 13 段 13a–13q 下载区）。
`_verify_live_announcements.py` **38 项 PASS**。

**📌 静态预览工具**：`tools/_preview_notice.py` —— 用 Jinja2 直接把 `notice.html` 渲染成
`preview/notice-preview.html`（静态资源指向线上公开路径），**不碰线上数据**就能给车主看效果。
改版类需求先出预览、确认后再部署。

**📌 现有 APK 直链**（从线上 `data/app_update/dbplay.json` 读，只读不改）：
`https://apps.sosun.cc/static/downloads/dbplay_1.0.22_155_202610101041_protected_signed.apk`（1.0.22 / code 155）。


### M.5 赞赏码（站点级设置，2026-10-12 追加）

**车主原话**：「在页面最下方加入一个固定的赞赏码展示区域，要求该赞赏码图片尺寸较小、视觉上不突兀，
并在页面滚动时保持固定显示，保证在桌面端和移动端均能正常呈现。」

**关键判断：赞赏码是「整站」设置，不是公告的字段。** 它不属于某一条公告 ⇒ **不进 `announcements` 表**，
改存通用配置表 `license_configs`（`db_manager.get_config/set_config`）：

| 键 | 含义 |
|---|---|
| `notice_donation_qr` | 站内图片地址（`/uploads/notices/…`）；空 ⇒ 整块不渲染 |
| `notice_donation_text` | 图下小字，留空 = 「赞赏支持」 |

服务层纯函数：`normalize_image_url()`（只放行 `/…`、`//host/…`、`http(s)://`；**`http://` 自动升 https**；
`data:`/`javascript:` 等一律洗成空串）+ `donation_settings(qr, text)` → `{qr, text, enabled}`，
**`enabled` 只看有没有图**。路由：`GET/POST /api/announcements/donation`（都要 `@require_login`）；
填了东西但洗不出来 ⇒ **400 明确报错**，不静默丢弃。

**页面实现（`notice.html`）**：`position: fixed` 右下角，桌面二维码 **92px**、`≤639px` 时 **76px**；
`bottom: calc(1rem + env(safe-area-inset-bottom))` 避开 iPhone 底部横条；半透明白卡 + `backdrop-filter` 毛玻璃；
**可收起**（`data-dn="min"` / `"expand"`，收起态在 `sessionStorage` 记住，刷新仍默认展开）；
`@media print` 隐藏；`referrerpolicy="no-referrer"`（沿用 §M.3）；配了图才给 footer 加 `padding-bottom: 7rem`，
免得悬浮卡压住页脚。脚本用**手写父节点遍历**找 `data-dn`（不用 `closest`，兼容更老的 webview），
且 `if (!dn) return;` 自守 —— 没配赞赏码时页面上没有该节点。

**后台**：公告管理 tab 底部独立一张「赞赏码」卡（**不在公告编辑器里**，因为它是整站设置）：
上传（复用 `/api/announcements/upload-image`，5MB、存本站）/ 清除 / 文案 / 保存。
JS 状态独立于 `form`（`donation` / `donationUploading` / `donationSaving`）。

**测试**：离线 `tests/test_announcements.py` **246 项 PASS**（G32a–G32u 静态接线、H1a–H1i 地址规范化、
H2a–H2i 展示配置、H3a–H3g **Jinja2 真渲染**：配了才出现 DOM、没配整块消失、无公告时不渲染）；
线上 `tools/_verify_live_notice_donation.py` **42 项 PASS**（含未登录 401/CSRF 400、非法协议 400、
保存→公开页出现固定区域→清空→DOM 消失，跑完删掉自己建的 2 行配置，**0 残留**）。
⚠️ 跑离线测试/预览要用 **`C:\Python312\python.exe`**（managed py3.13 没装 jinja2）。

**⚠️ 本轮挖出的坑 §123**：`db_manager.get_config(key, default)` 的 **`default` 是死参数**（函数体末尾没有
`return default`）⇒ 未配置时返回 **`None`** 而不是默认值。调用方必须自己 `or ''`。


---

### M.6 公告页「微信内打开」适配（2026-10-12，车主在微信打开被拦「该网页可能存在文件下载内容」）

**成因分级**（坑 §129）：① 域名级（备案映射 / 信任度）——代码无解；② **页面级**：静态 HTML 里的安装包直链 + `download` 属性 + 「下载」文案。车主提供备案号 **粤ICP备2022068881号-2**（-2 = 一号多域名，映射未核）。

**实现（服务端按 UA 分流，`is_wechat_client()` 纯函数在服务层）**：

| UA | 页面 |
|---|---|
| `MicroMessenger`（含分享卡片抓取器） | **干净版**：下载区整块不渲染、静态 HTML 零 `.apk` 字面量（连模板注释都不留）、og 标签保留、页脚带备案号；顶层盖**引导遮罩**「请在浏览器中打开」+ 复制**本页地址**按钮（clipboard + execCommand 兜底）+ 锁滚动 |
| 桌面 / iOS Safari / Android Chrome | 完整版：下载区照旧；按钮 `href` 仍由 JS 点击时才从 `data-url` 赋值（静态 HTML 不留安装包 href），`download` 属性已去掉 |

- 响应头固定 `Cache-Control: no-store, private`（按 UA 分流，任何中间层都不能缓存）。
- 遮罩/锁滚动 CSS 在 `<style>` 里，`z-index: 9999` 盖过赞赏码（z-40）；`@media print` 隐藏。
- ⚠️ 车主公告**正文**里的安装包链接（`Settings.apk` 段落）绕不过分流——内容两侧必须一致，要更干净只能改正文措辞。
- 验证：`tools/_verify_live_notice_wechat.py`（**52 项**，只读 GET 三种 UA × 三种路径）；离线 `test_announcements.py` H4 段（269 PASS）。
- 预览：`preview/notice-preview-wechat.html`（由 `tools/_preview_notice.py` 的 `wechat=True` 变体生成）。


---

### M.7 微信引导遮罩：「无下载直链不弹」+ 整站开关（2026-10-13 上午，车主原话「在没有下载连接的时候不跳拦截提示，可以让用户选择开关」）

**两条行为**：
1. **公告没填下载直链 ⇒ 微信里就是一篇普通文章，什么提示都不弹**（遮罩门控 `announcement.downloadUrl and not wechat`，与下载区同一个门）。没直链时微信 UA 与桌面版**逐字节等价**。
2. **整站开关**：`license_configs` 键 `notice_wechat_mask`，**未配置 = 默认开**（只有显式 `'0'/'false'/'off'/'no'` 算关）。关掉 = 整个微信适配停用（微信 UA 拿到桌面完整版：不遮罩、也不屏蔽下载区）；开着 = 干净版 + 有直链才弹遮罩。后台入口在「微信公众号 → 公告管理」底部「微信内打开提示」卡（勾选 + 保存），接口 `GET/POST /api/announcements/wechat-mask`（跟着 `/api/announcements` 权限模块走，未登录读 401、写被 CSRF 先拦 400）。

**纯函数**：服务层 `wechat_mask_enabled(raw)`；路由层 `mask_on and is_wechat_client(ua)` 相乘后传模板。

**当日线上现状**：车主把公告 slug 改成 `dbplay`、下载直链清空、赞赏码已自己配好（`感谢赞赏`）⇒ 微信打开 = 普通文章、**0 遮罩**（诉求已实测生效）。

**验证**：离线 `test_announcements.py` H5 段（286 PASS，含四种 wechat×直链组合的真渲染）；线上 `_verify_live_notice_wechat.py`（slug/直链/开关值**全部从库里现读**，按 HAS_DL 分叉断言，跑完按原值还原配置）。


---

### M.8 微信 URL 拦截的机制拆解与「换路径绕过」的真相（2026-10-13，车主实测 dbplay01 被拦 / dbplay02 没被拦）

**日志实证（2026-10-13 上午）**：`/notice/dbplay02` **全日志零访问**（从没被真正打开过）；`/notice/dbplay01` 10:18:09 被微信 PC 版成功渲染 200。⇒ 02 的「没被拦」大概率是**新 URL 无任何历史记录**的疑罪从无，不是「检测被绕过」。

**机制（按可信度排序）**：
1. 拦截判定在**微信云侧**、按 **URL 字符串（或其 hash）建记录**：爬虫分类结果、用户投诉、安全扫描都挂在这条 exact URL 上；「软拦截（可继续访问）」通常是 URL/内容级，「硬拦截（停止访问）」才是域名级。
2. 判定结果**按 URL 缓存**（小时–天级 TTL），**新 URL 默认通行、后台补判** —— 这就是改个编号能「绕过」的原因。
3. 内容分类仍在工作：微信会抓页面判「下载内容」，与 URL 记录**相乘**出最终判定。本次 01/02 内容完全相同却判定不同 ⇒ 差异只能来自 URL 键控状态，反证内容分类不是本次差异来源。
4. **轮换是跑步机**：新 URL 被抓/被投诉后照样弹；且旧 URL 全部失效（公告是分发型内容，老链接 = 死链）。域名信任不会因为换 URL 变好。
5. **无效/低效手段**：只改 `#fragment`（不发服务器、归一化丢弃）≈ 无效；`%XX` 编码变形（同类新 URL 效果但链接丑）；无意义 query 参数（同类效果，且微信可能对 utm_* 等常见参数归一化）。
6. **持久解只有三条**：域名备案核对 + 微信侧报白/申诉；页面在微信 UA 下持续保持无下载特征（M.6/M.7 已做）；走微信原生出口（阅读原文/菜单/小程序/应用宝）绕开开放网页拦截体系。
7. 中间页/短链（`/s/<code>` 302 到公告）能固定分享面、服务端轮换目标，但**微信分类会跟随重定向**，只是延后不是免疫。
8. ✅ 后台改 slug **不用手动改规则**：保存公告时自动重派生（DBPlay 规则内嵌 URL 已自动同步到 `dbplay01`），SSOT 兜底。

---

### M.9 随机 slug 轮换 + 自动同步微信图文 + 定时轮换（2026-10-13 上线并线上验证通过）

车主诉求：「可以随机生成slug，并自动同步到微信，或者定时更新链接并同步微信」。

**实现（SSOT 派生，零新表）**：
- 服务层纯函数（`announcements.py`）：`random_slug(prefix, rng=None)` = `normalize_slug(prefix)` 或 `notice` 兜底 + `-` + 8 位小写 base32（`23456789abcdefghjkmnpqrstuvwxyz`，**去 0/1/i/l/o 易混字符**），总长 ≤120；`slug_prefix_of(slug)` 用正则 `^(.*?)-[0-9a-z]{6,20}$` 剥掉上一轮随机后缀 ⇒ **反复轮换前缀保持稳定**（`dbplay01-a2b3c4d5` → 前缀 `dbplay01`）。生产走 `secrets.SystemRandom()`，测试可注入 `rng` 复现。
- 路由层（`interfaces/rest/announcements.py`）：`_rotate_one()` = 5 次重试避开已占用 slug（查 `get_announcement_by_slug`）→ `update_announcement({'slug': new})` → `_sync_rule()` **自动重派生微信图文规则**（内嵌 notice URL 跟着换）→ `_remember_rotation()` 记进 `license_configs`。🔴 **旧 slug 即刻 404，刻意不做 302 跳转**：微信分类会跟随重定向，跳转会污染新 URL，正好毁掉"换条没历史的新 URL"的目的（注释里钉死）。
- 三个接口：
  - `POST /api/announcements/<ann_id>/rotate-link`（**登录**）—— 后台编辑器「分享链接（防微信拦截）」卡的「随机换链接」按钮；🔴 换完必须**回填 `this.form.slug = data.slug`**，否则用户接着点保存会把 slug 改回旧值。
  - `GET/POST /api/announcements/rotate-token`（**登录**）—— 令牌 = `secrets.token_hex(12)`（24 位十六进制），存 `license_configs` 键 `notice_rotate_token`；读接口没配过返回空串（前端显示「未生成」）。
  - `POST /api/announcements/rotate-all`（**`X-Rotate-Token` 头或登录会话二选一**，`secrets.compare_digest`）—— 定时轮换。body 可带 `{"ids": [...]}` 只轮换指定公告（线上验证/精细操作用，**只动临时公告不碰车主数据**）；不带 ids 只轮换**已发布**公告。
- 后台「公告管理」页两张站点卡：「微信内打开提示」（M.7）+「定时轮换公告链接」（令牌显示/重新生成/`cronCommand()` 给 cron 示例 curl/「立即轮换全部已发布公告」）。
- **定时轮换用外置 cron + token 端点，不用进程内调度器**：多 worker gunicorn 下进程内定时器必竞态（坑 §60 同源）。

**🔴 线上真事故 + 修复（本轮核心）**：首跑线上验证脚本 `1e/1f/4a–4e` FAIL——匿名 POST `/rotate-all` 返回 **400 CSRF_FAILED 而非 401**。根因**不是**实现写错鉴权：`dbapi/security.py` 的全局 `csrf_protect()` 是 `before_request`，所有 `/api/*` 写请求（非公开白名单）**先**校验会话 CSRF token，外置 cron 只有 `X-Rotate-Token`、没有会话 ⇒ 在路由执行前就被拦，「定时轮换」在生产上等于瘫的。
修复：`csrf_protect()` 里**带头即豁免**——`if request.headers.get('X-Rotate-Token'): return None`（令牌对错仍由路由内部 `compare_digest` 验）。安全性论证：`X-Rotate-Token` 是自定义头，浏览器跨站 POST 带不了（非简单头触发 CORS 预检，本站不放开）⇒ 不是 CSRF 面；登录态下该头为空，照旧强制 CSRF。空串令牌头**不算**豁免（防 `-H "X-Rotate-Token: "` 手滑）。只此一个文件上线（定点 sftp + md5 复核 + HUP 热加载）。

**测试/验证**：
- 离线 `test_announcements.py` **321 PASS**：H6（随机 slug 纯函数 14 例 + 路由/后台静态接线 12 项）+ H7（CSRF 豁免 10 例——假 app 跑真守卫：带头放行/裸请求 400/空串不放/登录态照旧 400/白名单不受影响/`_csrf_token` 表单也认）。
- 线上 `tools/_verify_live_notice_rotate.py` **33 项全 PASS**（首跑后修预期：裸请求 = 400 CSRF_FAILED、错令牌头 = 401；令牌放行、随机 slug 结构、旧 slug 404、规则重派生、ids 精确过滤、轮换状态落库、清理 0 残留、**车主公告 slug 首尾守恒 `dbplay01` 未被碰**）。
- 回归：`_verify_live_notice_wechat.py`（52 项）、`_verify_live_notice_donation.py`、`_verify_live_announcements.py`、`_verify_live_announcements_admin.py`（121 项，顺手把 13f 从旧的 `href=` 预期改成 `data-url` + "静态 HTML 无安装包 href" 新设计断言）、`_verify_live_wechat_news_reply.py`、`_verify_live_dbplay.py` 全部 PASS。

**当日线上现状**：车主公告 slug = `dbplay01`（无下载直链）；本轮验证连临时公告（`_ann_rot_*`）一起删净，令牌/轮换状态配置按原值还原。

---

## N. 仪表台付费模式总开关 `THEME_PAID_MODE`（2026-10-19）

**完整说明见仓库内 `docs/theme-paid-mode-switch.md`**（默认值 / 配置方式 / 两态逐端点逻辑 / 影响范围 / 联调流程 / 回归命令）。这里只记要点。

- **默认 `1`（开启）**。默认关＝一次普通部署悄悄把付费门拆掉，且日志只有一行 WARNING。
- 唯一真源 = **环境变量 / `.env`**；**不要**在 `theme_store/_gate.json` 里再开一个 `paidMode`（两份真源必然漂移）。管理面 `GET /api/dbplay/theme/gate` 只读回显 `gate.paidMode`，**不提供写入**。
- 生效要 `kill -HUP <gunicorn master>`（1 master + 4 worker，`preload_app=False` ⇒ worker 重新 import 才重读 `.env`）。
- 三个端点口径**故意不统一**：`catalog` 的 `locked` 还要 `mode=='enforce'`；`/file?mode=apply` 同样看 `gate_mode`；`/bundle` **连免费主题也要求授权**（历史行为，别顺手放宽）。
- 关闭时：`locked` 恒 false、**`licensed` 强制 true**（否则客户端入口还弹授权窗）、`file`/`bundle` 不再 403；但灰度 visible / `THEME_UNSIGNED` / 设备公钥登记 / 签名校验**全部保留**（关闭≠不校验身份）。
- 代码落点：`dbapi/config.py`（`env_flag()`，空串按未设置处理）、`dbapi/interfaces/rest/themes.py`（`theme_paid_mode()` / `should_block_entitlement()` 纯函数）、`dbapi/interfaces/rest/dbplay_theme.py`（只读回显）。测试 `tests/test_theme_paid_mode.py` 26 条。
