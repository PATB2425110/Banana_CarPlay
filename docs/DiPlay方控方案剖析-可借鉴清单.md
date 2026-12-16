# DiPlay(carlito12345) 方控方案剖析 —— DBPlay 可借鉴清单

> 来源：`github.com/carlito12345/DiPlay`（上游 `shihabal3amri/DiPlay` 的 fork，GPL-3.0）
> 上游血缘同我们：`shilapi/xcertplay`
> 分析日期：2026-10-05 ｜ 对照物：上游 main（它落后上游 0 个提交）
> ⚠️ 本文件只记录"做了什么、思路是什么"，**不复制其代码**；我方实现一律自行重写。

---

## 一、它做了 6 个 Kotlin 文件 + 1 个云端服务

| 文件 | 作用 |
|---|---|
| `WheelKeyService.kt` | 无障碍服务，**抢在车机前**截到方向盘按键 |
| `GeelySteeringWheelInputChannel.kt` | 直读 OneOS 方向盘输入服务（吉利专用，免 ADB） |
| `SteeringProfiles.kt` | 按键映射的**数据结构 + 落盘 + 云上传**（AtomicFile） |
| `SteeringKeyLogMonitor.kt` | 通用车机：跑自己的 logcat 进程，从日志里认按键 |
| `SteeringControlsActivity.kt` | 设置页「识别方向盘按键」界面 |
| `SteeringProfileUploadService.kt` | 带重试的云上传 Job |
| `server/steering_profiles/server.py` | 纯标准库接收端，330 行 |

---

## 二、三条按键采集路线（按车机型号分流，这是精华）

| 路线 | 适用 | 手段 | 代价 |
|---|---|---|---|
| **① OneOS 直读** | G636 / FX11 / KX11 | 绑 `com.geely.service.oneosapi` 的 Binder 服务，**被动注册监听** | 无需 ADB、无需日志权限，最干净 |
| **② logcat 学习** | 其他车机 | 自己起 logcat 进程，识别 `rawKeyCode/keyCode/onKeyDown` 等字段 | 需 `READ_LOGS`（要用户授权本地 ADB 一条 grant） |
| **③ 广播接收** | 部分车机 | 从日志里发现的 Intent action → 注册精确 receiver | 首次发现后需"再按一次"才生效 |

**关键设计（值得抄思路）**
- **"被动监听"**：明确说明"从不请求 OneOS 拦截按键"，车机原有按键行为不受影响 → 不破坏原车功能。
- **降级链清晰**：先 OneOS → 再 logcat → 再 broadcast，按机型分流，不硬编一套。
- **学习的 25 秒窗口**：超时自动失效，可取消；**重复计数事件被忽略**、脉冲广播去抖。
- **只处理新日志**，不读历史、不清系统日志缓冲。

### 我方（DBPlay）现状对比
- 我们目前是 **无障碍服务 + `onKeyEvent` 拦截** + 方控映射到 CarPlay 命令，**没有云端配置下发**。
- 我们**没有**走 OneOS Binder 直读这条路 → 这是它比我们"干净"的地方（免 ADB）。

---

## 三、映射模型（Profile 格式，schema v1）

一次可配 **1~4 个操作**，操作枚举只有四个：
`play_pause` / `next` / `previous` / `siri`

每个绑定记录：
```
source      = oneos | logcat | broadcast
keyCode     = 键码（logcat 纯文本规则时用 0 表示"没有数字键"）
event       = down0 / up1 / single2 / long3 / double4
logTag      = 日志标签（logcat 源必填）
broadcastAction / keyExtra / eventExtra = 广播源用
logContains = 最多 4 段稳定文本片段（&& 全部命中才算）
```

**文件名规则**：`车型_车机型号_固件.json`，每段限 64 字节 UTF-8，非法字符替换。

**校验严格度值得学**：
- `keyCode in 1..1_000_000`，或 `keyCode==0 且 logContains 非空`
- 所有字符串字段禁止控制字符；长度逐项设限
- `broadcastAction` 必须匹配 `[A-Za-z0-9_.]+` 且 keyExtra 非空

---

## 四、云端回流设计（它最特别的一点）

| 项 | 做法 |
|---|---|
| 上传接口 | `POST https://carlito.i234.me:5214/diplay-profiles/v1/profiles` |
| 幂等 | 回执确认"上传的**原始字节**"，重试幂等 |
| 落盘路径 | `.../data/profiles/<车型>/<车机>/<回执>/<车型>_<车机>_<固件>.json` |
| 上传策略 | OS 级 JobScheduler + **指数退避**；成功只删 outbox，**本地活动配置保留** |
| 被拒格式 | 保留 `.rejected` 副本，允许后续改正重传 |
| 服务端限制 | 单份 ≤32 KiB；**每 IP 每小时 ≤60 次**；总存储上限 100 MiB |
| **安全底线** | **"从不回传给客户端、从不执行"** —— 纯收集箱 |
| 部署 | 独立 `diplay-profiles.service` + nginx location → 127.0.0.1:18794 |

**同一接收端还附赠诊断上报**：`POST .../v1/reports`，要求必填问题描述 + 脱敏报告，≤1 MiB，按日期+回执私有存放。

### 👉 这跟我们已有的东西高度可复用
我们已经有：
- **授权中心** `42.193.230.104`（宝塔 + gunicorn + MySQL）
- **MFI 签名服务** `p.sosun.cc/mfi`（Bearer Token 强制）

**它这套"方控配置云端收集箱"几乎可以直接挂到我们现有服务器上**，不需要新建服务栈。

---

## 五、安全与隐私做法（值得照抄的细节）

1. **不上传完整日志流**：只存车型信息 + 映射规则，明确"不含账号凭据/序列号"。
2. **诊断页双重门禁**：七击版本号解锁 **+ 显式开发者启动**，Activity 不导出（`exported=false`）。
3. **普通设置页只显示"映射和云状态"**，原始键码/日志标签/日志片段**只在诊断页可见**。
4. **上传是可选的**：作者原话"报告仅在你选择分享时才发送"。
5. **不泄漏设备标识**：`manufacturer/firmware/androidVersion` 取自 `Build.*`，**排除序列号**。

---

## 六、对我们 DBPlay 的启发（优先级排序）

| 优先级 | 可借鉴点 | 我方的落地方式（重写，不抄码） |
|---|---|---|
| **P0** | OneOS Binder 被动读按键 | 我们已有无障碍拦截；可**追加**一条 OneOS 通道，免 ADB 采集（对吉利车机） |
| **P0** | 云端方控配置收集 | 挂到现有授权中心，加一个 `/dbplay-profiles` 收件箱；Bearer Token 保护 |
| **P1** | 25 秒学习窗口 + 去抖 + 只处理新日志 | 我们的学习流程可加同样的超时与去抖 |
| **P1** | 1~4 操作、四枚举的极简模型 | 控制面简单化，避免配置爆炸 |
| **P2** | 诊断页双重门禁 | 我们的「设备日志」上传可改成同样的显式解锁 |
| **P2** | 上传可选 + 幂等 + 指数退避 | 用我们自己的客户端实现 |

---

## 七、⚠️ 风险与边界

1. **GPL-3.0**：它和我们一样是 fork。**只借思路，绝不复制代码/资源**，否则我方许可受污染。
2. 它自己也承认：**"log 映射无法取消其它系统应用对物理按键的处理"** → 抢键不是万能的。
3. 它的云端是**私人服务器** `carlito.i234.me:5214`（DSM 群晖），**可靠性和长期性无保证**；我们要用就自己搭。
4. 它**没有发布任何真实车型 profile**（"没有实际观测到的键就不内置"）→ 我们同理，别预置猜测值。
5. 它**未做单测/Lint/实车性能验证**（文档自述"本地未运行单元测试"）→ 我们交付前照样要跑 299 项单测。

---

## 八、一句话结论

它把"方控"从**单机硬编映射**升级成 **"三路线采集 + 极简配置模型 + 云端收集箱"** 的闭环；
其中 **OneOS 免 ADB 采集**和**云端配置回流**这两点，是我们 DBPlay 目前没有、但值得补的能力。
