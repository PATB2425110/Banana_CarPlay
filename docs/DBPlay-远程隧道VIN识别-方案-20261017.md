# DBPlay 远程调试隧道 · 以 VIN 识别车辆（完整方案）

> 2026-10-17 · 口径来源：斌哥「改用 VIN 识别车辆」+「我每次面对的车不固定」
> 交付形态：方案（本文）+ Codex 实施 P1 + 我负责 P2/P3 的生产侧改动与上线

## 一、问题

现在的隧道只能做到「车机自报 VIN」，服务端无法证明这台车真是那个 VIN：

- 握手帧 `DBPLAY-TUNNEL <口令> vin=<VIN> app=<ver>` 里的 VIN 是客户端自称；
- 口令是**全体共用**的一串（弱校验空白名单时，任何 ≥12 位可打印串都过）；
- VIN 本身是公开信息（挡风玻璃可见），分槽又是 last-wins。

⇒ 知道「某个 VIN + 那个共用口令」就能冒充任意一台车占槽，甚至把真车踢下线。

## 二、目标与不变量

1. **身份就是 VIN**（沿用授权中心 `uq_licenses_product_vin` 一码一车的事实），不引入新设备码。
2. **VIN 必须被证明**：占槽要带 `tok`，跳板用同一密钥重算校验，不符即断。
3. **老车不返工**：无 `tok` 的老版本走 legacy 通道（default 槽 15555，仍需老口令），
   可由 `--strict` 一刀关掉。
4. **失败不占槽**：鉴权失败的连接不登记、不参与 last-wins、记 IP 冷却（防撞库）。
5. **密钥只在两处**：跳板与授权中心。车机、NAS 工具、日志、`status.json` 一律不出现密钥与完整 VIN。

## 三、身份凭据（token）

```
token = hex( HMAC-SHA256( TUNNEL_KEY, "dbplay-tunnel:" + VIN ) )[:24]
```

| 项 | 规定 |
| --- | --- |
| `TUNNEL_KEY` | 32 字节随机；跳板 `/etc/dbplay-tunnel/tunnel_key`（0600）；授权中心同值（0600） |
| 车机拿到什么 | 只有 `token`（24 位十六进制），落 prefs；**永不持有 TUNNEL_KEY** |
| token 换发 | 授权中心在 `/api/license/activate|check` 命中该 VIN 时返回 `tunnel_token` |
| 失效 | 全部车机可用「换 TUNNEL_KEY」一次性吊销（VIN 不变、token 变） |

握手帧（V2）：

```
DBPLAY-TUNNEL <secret> vin=<VIN> app=<ver> tok=<token>\n   # 有 token
DBPLAY-TUNNEL <secret> vin=<VIN> app=<ver>\n                # 无 token → legacy 通道
DBPLAY-TUNNEL <secret>\n                                    # 老版本车机 → default 槽
```

## 四、服务端行为（跳板）

| 帧形态 | 处理 |
| --- | --- |
| 合法 `tok` | 校验通过 → 按 VIN 分槽（`15600 + VIN后6位数字 % 200`，冲突线性探测）→ `auth=token` |
| `tok` 不符 | 立即断开，**不占槽**、不 last-wins；该 IP 记住失败 |
| 同 VIN 且 tok 合法 | last-wins（踢旧接新） |
| 无 `tok` | legacy：落 default 槽 15555（若 `--strict` 则拒）→ `auth=legacy` |
| 同一 IP 连续失败 | 冷却（沿用现有 `AUTH_FAIL_MAX/AUTH_COOLDOWN`） |

`status.json` 每个设备追加 `auth`（`token` / `legacy`）、`first_seen`、`last_err`；
VIN 一律打码成 `L6T***296` 形式，**不进日志、不进状态文件的完整 VIN**。

## 五、开发者侧（你按 VIN 调试）

```bash
python3 scripts/jumphost/car_adb.py --vin 398296            # 查该 VIN 的槽位并 adb 连接
python3 scripts/jumphost/car_adb.py --vin 398296 --dry-run  # 只打印，不连
```

- 只读 `status.json`，按打码 VIN 后 6 位匹配；每次结束**必 `adb kill-server`**（防自旋踢车机）。
- 输出里显示 `auth=token/legacy`，一眼看出这台车是不是真车。

## 六、分期与责任人

| 期 | 内容 | 谁做 | 风险 |
| --- | --- | --- | --- |
| **P1** | 跳板 `relay_v8.py`（token 校验 + strict + legacy 兜底 + selftest）、车机握手加 `tok`、`CarSessionSettings.debugTunnelToken` 落盘、`car_adb.py` 显示 auth | **Codex（本次）** | 低：不碰生产、不出包 |
| **P2** | 授权中心 `/api/license/*` 返回 `tunnel_token`（HMAC 派生）+ 车机授权成功后落盘 | 我（生产改动：先备份、灰度、可回滚） | 中 |
| **P3** | 跳板部署 `relay_v8` 到 7001 并行，真车验证后切 7000；老 unit 保留一键回滚 | 我 | 中 |

## 七、验收（P1）

1. `relay_v8.py --selftest`：正确 token 占槽、错 token 被拒且不占槽、同 VIN 合法 last-wins、
   无 token 落 legacy、`--strict` 下无 token 被拒 —— 全绿并打印 `PASS: ...`。
2. 车机侧 Kotlin 单测：有 token 的帧含 `tok=`；无 token 帧与旧帧逐字节一致。
3. 编译 + 既有单测全绿（不许改既有期望值）。
4. 日志/状态文件里搜不到完整 VIN、搜不到 token 原文。

## 八、明确不做（本方案边界）

- 不做 mTLS / 双向证书（车机装证书成本过高，P1~P3 已够）。
- 不在 APK 里内置任何密钥或派生密钥（可被反编译，等于公开）。
- 不用 VIN 当地址/端口之外的业务键（授权仍走 licenses 表）。
