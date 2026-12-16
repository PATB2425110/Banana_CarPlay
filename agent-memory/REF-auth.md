# DBPlay 付费与授权（长尾细节，配套 MEMORY.md）

**主文档**：`CarPlay/授权/DBPlay-门禁与授权-一体化方案-20261013.md`（14 节，**唯一主文档**）。
同目录 `DBPlay-付费与授权-总体方案-20261013.md`、`DBPlay-VIN门禁-设计方案-20261013.md` 已被主文档合并覆盖。
更早的三份论证稿（付费与授权设计 / 远程鉴权协议 / DBApi 开源方案对比）已由车主删除。

## 核心模型（2026-10-13 定案）

🔴 **门禁与授权是串联的两级闸门，共用身份主体 VIN，但判定维度不同** ——
门禁 = 准入（判"你是谁"），授权 = 判"你能用什么"。
**门禁通过是授权的必要条件、不是充分条件**（`VIN 有效 ⇒ 才可能被授权`；`VIN 缺失 ⇒ 权利集恒为空`）。
必须分两级的三条理由：失败语义不同（整体拦截 vs 降级放行）、自救路径不同、判定时机不同。

- **客户端收敛成一个状态机 `CarAccessPhase`**：`UNKNOWN / NORMAL / LIMITED / GRACE / ADMISSION_DENIED / BLOCKED`（界面只认它）；优先级 `BLOCKED > ADMISSION_DENIED`。
- **权限冲突优先级写死**：`白名单 > 拉黑/冻结 > 付费 > 试用 > 免费基线`（⚠️ 拉黑必须在付费之上）。
- 🔴 **唯一 fail 判据**：**"没问到" ⇒ 放行；"明确否定" ⇒ 拒绝**。**VIN 缺失属"明确否定"**，不能借 fail-open 例外混过去。
- 🔴 **语义归属（易写错）**：VIN 缺失 = **客户端数据不合格**，不是"服务端不可用" ⇒ 归 **fail-closed**，**不受「服务端故障则放行」那条例外保护**。心跳是唯一例外（VIN 可空，但**不得据此授予任何权利**）。
- 路线 = **DBApi 自持授权中枢**；Keygen / LicenseGate **只作设计蓝本、不进运行时**（与 DBApi 能力重叠，叠加会产生两个真源 + 双向同步）。唯一该直接引入的开源件是 **`wechatpay-apiv3`**。

## 车主铁律（2026-10-13）

🔴 **VIN 是车辆唯一标识，未上报 VIN 的车辆一律拒绝授权**。
授权/计费/灰度/拉黑全部以 **VIN** 为主体；`deviceId` 降为设备级诊断用（清数据/恢复出厂/换车机会变，VIN 终身不变）。
**明确推翻 2026-09-29「VIN 只当元数据、不参与主键」那条旧决定**；
但 `deviceId` 的生成锚点**仍不含 VIN**（否则"先读不到、后读到了"会让设备号中途变）。

## 门禁须四处同时成立

① 客户端上报门禁（不含 VIN 不上报）
② 服务端 `profile/report` 空 VIN ⇒ 400 `VIN_REQUIRED`
③ 授权接口（注册/会话/续期）VIN 空或与记录不符 ⇒ 不下发令牌
④ `entitlements` 以 **VIN 为键**，VIN 未知 ⇒ 权利集为空。

## 待办 / 已知缺陷

- 🔴 **身份链改进（待实现）**：把 **VIN 纳入注册签名串**（`"REGISTER" + deviceId + VIN + challenge`）。
  原设计签名只证明"这是那台设备"，**VIN 是自报的、没进签名**，可被事后改包改写。
- **已知缺陷（方案 §2.3 已写修法，尚未动手）**：`CarVinReader.readViaCarProperty()` 用反射造出 `Car` 后
  **没调 `car.connect()`** 就直接 `getCarManager("property")`，而 AOSP 契约要求先连接就绪
  （未连接返回 null / 抛 `IllegalStateException`）。补连接必须做成 `allowConnect` 开关（**默认 false**），
  否则会把心跳、会话建立这些延迟敏感路径拖 1~2 秒。
- ⚠️ **落地时机**：阶段 0 **先统计 VIN 缺失率、不真拒绝**；实测成功率达标（建议 ≥95%）再切强制 ——
  否则会把读不到 VIN 的正常车直接挡在门外（这是本方案最重的产品代价）。

## 数据模型

`vehicle_profiles` **主键仍是 `device_id`（表结构不动）**，但 `vin` 变必填 + 建索引（"双键并存"）；
`licenses` / `device_keys` / `auth_sessions` / `orders` 均加 `vin`。

---

## 主题付费总开关（`paidMode`，2026-10-19）

**真源 = `theme_store/_gate.json` 的 `paidMode`**（后台「仪表主题 → 灰度闸门」页的开关写的就是它）。
`.env` 的 `THEME_PAID_MODE` **只是缺省值**，仅在文件里没有该字段时生效。裁决函数
`themes.theme_paid_mode()`：文件有布尔值 ⇒ 文件赢；否则看 `.env`（默认 `1`）。
⚠️ 非布尔值（含 `"false"` 字符串）一律视为"未固化"—— `bool("false")` 是 True，这是这类开关最典型的静默反转。

**三层正交，别合并**：① `paidMode` 收不收费 ② `_gate.json` 的 `mode`（off/observe/enforce）拦不拦、对谁拦 ③ 模块级激活 `licensed`（进去之后还要不要再收钱）。

**客户端不持有这个开关**（刻意，防反编译）：它只认 `catalog.licensed` / `themes[].locked` / `/file` 是否 403。
关掉开关 ⇒ 服务端直接 `licensed=true` + `locked=false` + `/file` 200 ⇒ 车机"自动"放行，**客户端零改动、不用出包**。
🔴 所以**永远不要**在客户端加 `if (paidMode)` 分支 —— 那等于把开关交给攻击者。

**生效时机**：后台点击即写文件（`os.replace` 原子替换 + `.bak` 备份），服务端每请求现读（无进程内缓存）；
车机端靠 `MainActivity` 的 **60 秒节流强刷**（`refreshIfStaleAsync(force = true)`）绕过 24h 目录缓存
⇒ 最迟"60 秒 + 一次进主题页"生效。

**防护边界**：`/file` 403 是唯一不可绕过的关口（改客户端也下不到包），主题包另有 Ed25519 签名 + sha256。
但**完全控制客户端**（重打包 + 去验签 + 改 `licensed` 判定）挡不住 —— 项目目前也没有 APK 签名自检
（`grep GET_SIGNATURES car/` = 0）。详见 `DBApi/docs/theme-paid-mode-switch.md` §11。

**开关关闭 = 全部付费主题对全部 VIN 免费**，只用于联调。误关的唯一事后线索是 `set_gate` 的
WARNING（带 operator）+ 启动日志 `[Config] THEME_PAID_MODE=0`。
