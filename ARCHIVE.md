# DBPlay 归档说明

> **归档时间**：2026-10-25
> **归档版本**：`1.2.59 (312)`
> **归档点**：`ef68df8` · tag `v1.2.59-archive`
> **状态**：功能已冻结，不再接受新需求；后续由 **DBPlay Pro** 接续。

---

## 一、归档产物位置

| 类型 | 路径 |
|---|---|
| 加固签名 APK | `/vol02/1000-1-6253137b/DBPlay/DBPlay-1.2.59-312-202610252202_protected_signed.apk` |
| 工作副本 | `/vol1/@appdata/trim.hermes/workspace/deliver_out/` |
| 商店直链 | `https://apps.sosun.cc/static/downloads/dbplay_1.2.59_312_202610252202_protected_signed.apk` |
| 源码 | `git@github.com:corbin1995/DBPlay.git` 分支 `dev` |
| SHA256 | `e0d69d8f1917a8523a72a38e7f26fe0afe19cc84e32a325e2a907b300255f68b` |
| 签名指纹 | `30DED7AB47342F2B3A4746F42C37544CDD6ED181D1E257C37D3C3CC93756A97E` |

**上架状态**：未上架（只在文件区，商店列表不可见）。

---

## 二、技术基线

| 项 | 值 |
|---|---|
| 包名 | `io.dushu.car`（**帆书原包名，DBPlay 占用以复用车机入口**） |
| 上游 | `shilapi/xcertplay`（GPL-3.0），本仓库为二开版 |
| 语言/构建 | Kotlin + Gradle，JDK 17 |
| minSdk / targetSdk | 28 / 37 |
| 源码规模 | 727 个 `.kt` 文件 |
| 仓库体积 | 19.95 MiB |

### 模块结构

| 模块 | 职责 |
|---|---|
| `:shared` | 上游基础层（CarPlay 控制器、网络、AirPlay、transport） |
| `:car:api` | **零依赖契约层**（`build.gradle.kts` 明写 "Deliberately dependency-free"） |
| `:car:core-bridge` | 二开桥接（热点解析、会话桥、配置构建） |
| `:car:platform-geely` | 吉利平台适配（仪表、CH341 I2C、Lynk） |
| `:car:platform-ecarx` | Ecarx 平台适配（蓝牙、方控、媒体） |
| `:car:ui` | Compose UI |
| `:car:app` | 应用壳 |

**依赖方向**：`:shared` ← `:car:api` ← `:car:core-bridge` / `:car:ui` ← `:car:app`。
**`:shared` 不能反向依赖 `:car:*`** —— 这一条决定了下文 §五 的"判据两份"问题。

---

## 三、已完成的核心能力（截至归档）

| 领域 | 状态 |
|---|---|
| 无线 CarPlay 连接 | 可用（含复用热点、自建热点、局域网、车机热点四档） |
| 有线 CarPlay | 可用 |
| 仪表投屏（双圆盘 + 地图） | 可用，`displayId=2` 1920×1080 |
| 仪表主题系统 | 可用（云端下发、签名、加密、授权、灰度、后台管理） |
| 方控按键映射 | 可用（含语音键 200231 → Siri） |
| 媒体/封面/NowPlaying | 可用 |
| 蓝牙音频守卫 | 可用（A2DP 代理会话内复用） |
| 诊断包上传 | 可用（`42.193.230.104`） |
| 授权中心 | 可用（`license` 服务，一码全主题 `'*'`） |

---

## 四、⚠️ 已知问题与未完成项（**交接重点**）

### 4.1 无线断联：`peer EOF` 直接诱因**未知**

- 现象：行驶中 iPhone 主动关 TCP（`reason=peer EOF`），车机侧零错误日志、Wi-Fi 链路正常。
- 已做的：A2DP 代理从 209 次/10.5 分钟降到 1 次/会话（1.2.57 起）。
- **未证实的**：A2DP 抖动与断联**只有相关性，没有因果证据**。
- **结论**：**断联问题未解决**，只是消除了一个客观缺陷。

### 4.2 车机热点 `GEELY_ROUTED`：能连但**大部分时间连不上**

1.2.59 实车日志（VIN `L6T7854Z7NZ361078`）：

- ✅ 门禁过（`model=CS11 device=cs11_high sdk=28`）
- ✅ 地址一次命中（`eth0 198.18.34.15`，`candidates=7`，4~49ms）
- ✅ 监听绑定成功（`bind=198.18.34.15 advertised=198.18.34.15 port=7000`）
- ❌ **36 次 `attach timed out: iPhone did not open the AirPlay connection within 20000ms`**
- ✅ 但整段里有 **2 次真连上**（`peer=192.168.15.3`）

**头号怀疑（未验证）**：`198.18.34.15` 同时挂在 **3 个接口**上（`eth0` / `eth0.3` / `eth0.11`），
而**内核路由实际走 `eth0.11`**，参考包判据与 DBPlay 都按"`eth0` 优先"选了 `eth0`。

**待确认**：参考包实车成功那次日志里 `interface=` 到底是 `eth0` 还是 `eth0.11`。
在拿到这个证据前，**不要凭猜测改选口规则**。

**次要差异**：iPhone 在 `192.168.15.3`，车机通告 `198.18.34.15`，跨网段靠 NAT 互通，容错差。

### 4.3 relay 隧道端口池泄漏（**运维问题，非 App 问题**）

跳板 `39.108.105.65` 的 `relay.py` 为每辆车**永久占用一个端口槽**，从不释放。
15 小时攒了 201 个，端口池耗尽后所有新车机被拒：

```
[22:26:02] ⚠️ 无法为 L6T7854Z7NZ361078 分配 adb 端口，拒绝
```

**临时解法**：`systemctl restart dbplay-tunnel`（会断开所有在线车机，重启前先确认 `ss` 里无 ESTABLISHED）。
**根治**：让车机下线时释放槽位。**DBPlay Pro 若要继续用这套远程调试，必须先修这个**。

### 4.4 其他未完成

| 项 | 说明 |
|---|---|
| 四角透视 | 已随"删四分类"移除，未实车验证是否有副作用 |
| HUD 投错屏 | 原厂 HUD 实际挂 `displayId=2` 底部 `[0,720]-[710,907]`，DBPlay 未适配 |
| 配置安全底层 | 已实现 134 项测试，**未接线生产**（零调用方） |
| `NEEDS_RECONNECT` | 仍是死分类 |
| 诊断客户端 IP | `Client side network subnet: (unavailable)`，因 `per-package opt-in is off` |
| 仪表主题页 | 已删图层管理/遮罩编辑/四角透视/外观设置四分类（含底层，−2302 行）；**车上旧遮罩配置会失效** |

---

## 五、关键设计决策（新项目可继承或推翻，但要知道为什么）

1. **热点档位用平铺枚举，不用嵌套**
   曾考虑 `TCAM_HOTSPOT` 内加子选项，否决 —— 72 处 `hotspot_mode == TCAM_HOTSPOT` 会静默误吃新档。

2. **`GEELY_ROUTED` 用独立上游枚举值，而非在 MANUAL 分支内切 manager**
   参考包的做法是后者。DBPlay 选了前者（设置页要两个独立选项），**代价**：
   `CarPlayRuntimeConfig` 的 MANUAL 校验组必须显式把 `GEELY_ROUTED` 并进去，否则整层绕过。

3. **判据存在两份（`:shared` 和 `:car:api`）**
   因为 `:shared` 不能依赖 `:car:api`，而 `:car:api` 要求零依赖。
   **防线**：`car/core-bridge/src/test/.../RoutedHostParityTest.kt` 用同一输入矩阵跑两边断言相等。
   **任何人只改一边，这个测试立刻红。**

4. **A2DP 代理抽成纯 JVM 泛型类 `A2dpProxyRegistry`**
   因为 `EcarxBluetoothAudioGuard` 依赖 Android 类型，无法单测。抽出后可测 14 项。

5. **不静默回落**
   五类失败各自抛中文异常（设备门禁/网卡枚举/找不到地址/等待超时/attach 失败），
   **绝不自动切到 TCAM 或其它模式**。

6. **仪表背景多停点渐变只叠在 `bgPaint` 上，不替换**
   参考包是"单色 + alpha 曲线"，DBPlay 是"两色渐变 + 角度"，语义不同。

---

## 六、踩过的坑（省新项目的时间）

| 坑 | 教训 |
|---|---|
| KDoc 里写 `**/16**` | `*/` 提前闭合注释 → 语法错误。文档里写通配符要小心 |
| Compose 文件大段删除 | 我连续 5 次花括号配对失败；**交给 Codex 分批改（改一层→编译→再改）一次成功** |
| 测试用 `substringAfter/substringBefore` 截方法体 | 新方法插进区间会被误算。**改测试边界，不改断言迁就实现** |
| `android.util.Log` 在 JVM 单测里 | 未 mock，调就抛。**用注入的 `onDiagnostic` 代替** |
| `android.os.Looper` 在 JVM 单测里 | 同样是 stub。包 `runCatching` 后视为"非主线程" |
| `InetAddress.getByName("::ffff:198.18.34.15")` | 被规范化成 `Inet4Address`（不是 `Inet6Address`）。测 IPv6 要用真实 16 字节 |
| 属性默认值引用成员 | 构造参数默认值里不能调成员函数（实例未初始化）。改成"注入可空 + 成员兜底" |
| `private` 扩展跨文件 | `ManualHotspotSecurity.toIap2Security()` 是 `ManualHotspotManager.kt` 内的 private，跨文件用不了，只能内联等价 `when` |
| 构建脚本自动递增版本号 | 提交 1.2.58 后被拼成 1.2.59，得补一个 commit 回写，否则下次构建再跳一号 |
| DBApi 诊断包下载 | cookie 带 `Secure`，**必须走 HTTPS**（用 http 会 401） |
| relay 重启 | 用 `systemctl restart dbplay-tunnel`（有 systemd 托管），不是 `pkill` |

---

## 七、出包流程

```bash
cd /vol1/@appdata/trim.hermes/workspace
bash dbplay_pipeline.sh all
```

脚本**不在 repo 根目录**，在 `workspace/` 下。

- 加固：40.2 MB → 17.6 MB（43.7%）
- 用原包证书重签，**可覆盖安装不丢设置**
- 产物在 `deliver_out/`
- ⚠️ **不要反复 `assembleDebug`**，每次都会吃掉一个版本号

**商店上传**：

```bash
set -a; . ./agent-hub/credentials/servers.env; set +a
python3 dbstore_upload3.py <apk路径>
```

⚠️ 服务器会把文件名转小写并替换分隔符；验证要下载回来算 SHA256，不要靠文件名匹配。

---

## 八、DBPlay Pro 交接清单

### 可直接复用

- `:car:api` 的零依赖契约层设计
- `A2dpProxyRegistry`（纯 JVM，可直接搬）
- `RoutedHostParityTest` 的"两份判据交叉验证"思路
- 诊断包上传链路（`42.193.230.104`）
- 加固签名流水线（`dbplay_pipeline.sh`）
- 商店上传脚本（`dbstore_upload3.py`）

### 必须重新想清楚的

1. **无线断联**：`peer EOF` 至今无解。若 Pro 仍基于同一套 AirPlay 实现，问题会带过去。
2. **车机热点选口规则**：`eth0` vs `eth0.11` 未定论。**Pro 若要继续这条线，先拿参考包实车日志确认选哪个口。**
3. **判据两份**：Pro 若重构模块边界，考虑抽一个无依赖的 contract 模块，从根上消除漂移。
4. **relay 端口泄漏**：Pro 若仍要远程调试，必须先修。

### 归档后不再改动的内容

- 本仓库 `dev` 分支冻结在 `ef68df8`
- 不再接受 DBPlay 的功能需求
- 如需热修，从 tag `v1.2.59-archive` 拉分支

---

## 九、回滚与热修

```bash
# 回到归档点
git checkout v1.2.59-archive

# 从归档点开热修分支
git checkout -b hotfix/xxx v1.2.59-archive
```

**回退实车包**：上一稳定版 1.2.53 (306)，SHA256 `d29a996e38ac383a9c5d4df56d051c6c40de40c7114e7e3989224ebcc310f759`，
在 `workspace/rollback/DBPlay-1.2.53-306_回退版.apk`，与正式版同证书可覆盖安装。
