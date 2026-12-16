# AGENTS.md — DBPlay 车机端（给 Codex / Claude Code 等编码 agent 的项目约定）

> **DBPlay-ImmersiveNav 独立分支覆盖约定（用户2026-11-16明确要求）**：当前产品名Apple CarPlay，保留io.dushu.car及DBPLAY原证书；版本必须与原DBPLAY1.4.2/code375一致，用于人工直接覆盖。因此仅本工程build.gradle.kts已改为读基线、不递增，下文原项目自动递增规则不适用于本分支此次替换包。仍须-PallowRelease=true及--no-configuration-cache。不要修改原DBPlay-dev或Desktop主源码。APK交付目录为C:\Users\17900\Desktop\饺子互联\Apple CarPlay。其它范围见docs/APPLE-CARPLAY-PRODUCT-20261116.md。

> 本文件是**仓库级持久约定**，由 Codex 自动读取（nested 文件在其子树内更具体）。
> 内容与「每日技术学习」体系同步：`/vol1/@appdata/trim.hermes/workspace/agent-hub/learning/LOG.md`。
> **本文件不含任何明文凭据。**

---

## 一、项目速览

| 项 | 值 |
|---|---|
| 产品 | DBPlay —— 车机 CarPlay 二开版（基于 GPL-3.0 上游 shilapi/xcertplay 重写） |
| 包名 | `io.dushu.car` |
| 作者署名 | 徐大兵 |
| 主分支 | `dev`（远程 `origin` = `git@github.com:corbin1995/DBPlay.git`，22 端口 SSH 正常） |
| 目标车机 | VIN `L6T7854ZXPZ381425`，QUALCOMM CS11 / Android 9 / SDK 28 |
| 构建 | `./gradlew :car:app:assembleRelease -PallowRelease=true --no-configuration-cache` |

**文档导航**：`ARCHITECTURE.md`（架构）、`UPSTREAM.md`（上游继承）、`PATCHES.md`（改动全记录，488 KB）、`ADB-HOTSPOT.md`（车机热点/ADB 专题）、`DBPlay-UI-DESIGN.md`（UI 规范）。

---

## 二、必须遵守的硬约束

### 1. 版本号：不要手改，构建时自动递增

`car/app/version.properties` 由 `car/app/build.gradle.kts` 在**构建产物时**自动 +1 并写回：
- `versionName` 与 `versionCode` 末位**同步 +1**；`versionName` **满 60 进位**（`1.0.60` → `1.1.0`），`versionCode` 是纯计数器、只 +1 永不进位。
- **只有** `assemble*` / `bundle*` / `package*` / `install*` 任务消耗版本号；单测、`clean`、`compile*` 不吃号。
- 构建失败**不**消耗（新值只在打包成功后写回）。
- 必须带 `--no-configuration-cache`，否则配置缓存命中会跳过配置阶段 → 版本号不递增。

⚠️ **故：手改 `version.properties` 是错的。** 想出指定号（如「要 1.1.8」），先把文件**重置回上一个号**再构建；否则会多跳一号。

### 2. 出包闸门

想真出包必须显式带 `-PallowRelease=true`；只想试编译带 `false`。这是斌哥定的审批闸门，不要绕过。

### 3. 加固/签名链路（出交付包才走）

`bash dbplay_pipeline.sh all`（或 `harden <apk>`）：
1. `shield protect`（加固，DEX 3→1 + MSHD 加密块）
2. 用原包证书 `car/keystore/dbplay-release.jks` 重签（`--v1 false --v2 true --v3 true`）
3. `shield check-apk` 验签

**加固自查口径（防假绿灯）**：
```bash
unzip -l <signed>.apk | grep -c "classes.*dex"     # 应为 1（裸包 3）
unzip -l <signed>.apk | grep "\.so$"               # 壳 so 每 ABI 都在，名字会随机化
# 壳 so 里应有 MSHD payload + chacha20 符号
```
交付包命名 `DBPlay-<ver>-<code>-<ts>-protected-signed.apk`，落 `/vol02/1000-1-6253137b/DBPlay/`。

### 4. 编译/测试必须真跑并看 exit code

**禁止只信自我汇报。** 报结果时必须贴真实构建输出关键行：
- Kotlin 编译：`./gradlew :car:core-bridge:compileDebugKotlin` 等
- 单测：`./gradlew :car:core-bridge:testDebugUnitTest`，看 `BUILD SUCCESSFUL` 与 pass 数

### 5. 禁止虚构

不虚构类名 / 方法签名 / 资源 ID / 包名 / Activity 名；不虚构测试结果、APK 文件、安装记录。**读源码之后再写代码。**

---

## 三、Token 优化纪律（来自每日学习沉淀）

| 场景 | 做法 |
|---|---|
| 大文件 | 先 `search_files` 定位，**只读命中段**，不整文件灌 |
| 重复信息 | 已知的不再重读；`PATCHES.md` 有历史全记录 |
| 上下文 | 用单轮 `-p` 跑，不拖长会话 |
| 审查 | 只看 diff，不看全仓 |
| @ 提及 | 设 `CLAUDE_CODE_DISABLE_FILE_MENTIONS=1`：只传路径不灌文件内容（v2.1.299+） |
| 常驻会话 | 保留 idle compaction（>200K token 空闲 ~54 分钟先压缩，抢在 1h prompt cache 过期前）；阈值 `CLAUDE_CODE_IDLE_COMPACT_MIN_TOKENS`（v2.1.290+） |
| 缓存记账 | OTel `api_request` 的 `cache_creation_5m_tokens` / `cache_creation_1h_tokens` 可分辨缓存写入档位（v2.1.300+） |

### 压窗阈值（本机实测定稿，2026-10-15）

**真源只有一个**：`$HOME/.claude_deepseek_env.sh`（由 `~/.bashrc` + `~/.profile` 加载）。
- `CLAUDE_CODE_AUTO_COMPACT_WINDOW=160000`
- 实测：喂 400000 次重复 → 服务端报 `input_tokens=152223` 仍成功，既未触顶也远离上限。
- ⚠️ **不要设太大**（786432 / 600000 都试过）：超真实上限 → 永不触发压缩 → 压完 3 轮内又满 → `Autocompact is thrashing`（爆窗真因）。
- ⚠️ workspace 侧那份 `claude_deepseek_env.sh` 只是**存档副本**，改了不生效。

---

## 四、子代理与成本控制（Claude Code v2.1.29x）

| 能力 | 怎么用 |
|---|---|
| 子代理早压缩 | 子代理定义里写 `autoCompactWindow`，长跑子代理早于主对话压缩 |
| workflow 统一模型 | `CLAUDE_CODE_WORKFLOW_SUBAGENT_MODEL=<廉价模型>` |
| 按需 effort | Agent 工具 `effort` 参数；简单子任务别用高档 |
| 大文件一次读 | Read 工具 `allow_large`（上下文有余量时） |
| 无人值守重试上限 | `CLAUDE_CODE_OVERLOADED_RETRY_MAX_DELAY_MS`、`CLAUDE_CODE_RETRY_WATCHDOG_MAX_WAIT_MS` |

---

## 五、安全：fail-closed 危险命令拦截（Hooks）

自定义 hook 一律加 `onFailure: "block"` —— 钩子起不来 / 超时 / 异常退出时**阻断**动作，绝不静默放行（v2.1.295+）。写进项目 `.claude/settings.json`：

```json
{"hooks":{"PreToolUse":[{"matcher":"Bash","hooks":[
  {"type":"command","if":"Bash(rm *)","command":"${CLAUDE_PROJECT_DIR}/.claude/hooks/block-rm.sh","args":[],
   "onFailure":"block","timeout":10}]}]}}
```

脚本 `block-rm.sh`（需 `jq`）：
```bash
COMMAND=$(jq -r '.tool_input.command')
echo "$COMMAND" | grep -q 'rm -rf' && jq -n '{hookSpecificOutput:{hookEventName:"PreToolUse",
  permissionDecision:"deny",permissionDecisionReason:"Destructive command blocked by hook"}}'
```

要点：`matcher` 过滤**工具名**，`if` 再按子命令过滤（仅对 PreToolUse / PostToolUse / PermissionRequest / PermissionDenied 生效）；`timeout` 默认 command/http 600s、prompt 30s、agent 60s；`async:true` 不受 timeout 约束（**别用它做拦截**）。

---

## 六、已知坑（踩过的，别再踩）

| 坑 | 说明 |
|---|---|
| 旧交付目录与 `build/` btrfs 硬链接 | dex 会报「kotlin_module 位于根目录之外」→ `rm -rf car/platform-android/build` |
| 车机日志版本 ≠ 源码版本 | 核验 APK 中文串用 `grep -a`（`strings` 只认 ASCII → 假警报） |
| `dumpsys` 被拒 | 应用 uid 无 `DUMP` 权限；走 adb 通道（`shell` uid）才行 |
| 线程类崩溃 | 抛出行 ≠ 要改的行；查下游哪个调用要求特定线程（如 `Presentation.show()`），**切线程只切发网络那几行** |
| Codex 未装 bubblewrap | 用自带沙箱，**正常**，不是故障 |
| `claude -p` 打 `unrecognized_model` | 第三方模型名，**正常，忽略** |

---

## 七、提交与交付约定

- commit 格式：`<type>(<scope>): <中文描述>`，type ∈ feat/fix/docs/style/refactor/perf/test/build/ci/revert/chore
- **代码改动与出包记录分开提交**（`chore(release): 出包 X.Y.Z (NNN)` 单独一条）
- 交付前必须：编译真跑 + 单测真跑 + 贴关键输出
- 交付物目录：`/vol1/1000/Brooke/Deliverables/`；签名 APK 落 `/vol02/1000-1-6253137b/DBPlay/`
