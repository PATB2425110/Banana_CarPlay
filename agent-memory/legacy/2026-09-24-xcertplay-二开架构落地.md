# xcertplay 二次开发架构落地（Phase 1）

- **日期**：2026-09-24
- **仓库**：`c:/Users/Santali/Desktop/CarPlay/xcertplay`
- **基线**：upstream `3ac55e34c6add69c13c90ef6d55a767391d3fbd5`（v1.2.1 / 1201）
- **相关**：[项目概览](2026-09-24-xcertplay-项目概览.md) · [模拟器实测](2026-09-24-xcertplay-模拟器实测.md)

## 结论

建立了一套**路径不搬家**的上游同步友好架构：上游 4 个模块原地不动，
二开代码全部落在上游没有的 `car/` `configs/` `tools/` 三个新路径下，
对上游的接触面收敛到 **1 个文件 6 行 include**。

## 关键决策

### 1. 不把 upstream 搬进 `upstream/` 目录

Git 合并粒度是文件路径。搬家会让每个文件被上游视为"删除+新增"，
每次同步产生全量重命名冲突。因此**保持上游原路径**，
用平行新增扩展层替代目录隔离。

### 2. 依赖方向由构建脚本强制，不靠约定

```
:shared  →  :car:core-bridge  →  :car:api  →  :car:ui / :car:steering / :car:platform-*
```

| 模块 | 允许依赖 | 关键禁令 |
| --- | --- | --- |
| `:car:api` | 无 | 任何项目依赖 |
| `:car:ui` | `:car:api` | 不得依赖 `:shared` `:common` `:car:core-bridge` |
| `:car:platform-*` | `:car:api`（+ 基线） | 不得依赖 `:shared` `:common` |
| `:car:core-bridge` | `:car:api` + `:shared` | 不得依赖具体车机 |

**只有 `:car:core-bridge` 允许 import `com.shilapi.xcertplay.*`**，
所以上游 API 变化时需跟进的只有两个文件：
`CarPlayStatusMapper.kt`（状态映射）、`CarPlayConfigBuilder.kt`（配置映射）。

### 3. 不改 Core 就能搭起完整会话——因为接缝是上游自己留的

`CarPlayController` 构造函数本身就是依赖注入风格：
`listener` / `media: AirPlayMediaHandler` / `reportStatus` /
`loadPairRecord` / `savePairRecord` / `clearPairRecord` / `locationProvider`。
`:car:core-bridge` 靠这些参数即可完全组装会话，**零 Core 修改**。

三个"槽位"：
- 媒体渲染 → `CarPlayMediaSink`（默认 `AndroidMediaSink`，可换硬件视频层）
- 位置回传 → `CarNavigationAdapter` 经 `UpstreamLocationBridge` 实现 `Iap2LocationProvider`
- 会话状态 → `CarSessionController` / `CarSessionListener`

### 4. 穷尽式 `when` 且不写 `else`

`CarPlayStatusMapper.phaseOf()` 对上游 `CarPlayStatus` 做穷尽映射。
上游新增状态时该文件**编译失败**，强制显式决定归属。
用编译错误代替"忘记处理"，是有意设计，**不要加 `else`**。

### 5. merge 而不是 rebase

merge 保留上游 commit hash、冲突只解一次、无需 force push。
rebase 每次同步重写全部本地提交 hash，多人/多产品风险高。
建议分支模型：`master` = 上游镜像（只 `--ff-only`），`dev` = 二开主线。

## 产出清单

| 类型 | 内容 |
| --- | --- |
| 新增 Gradle 模块 | `:car:api` `:car:core-bridge` `:car:platform-android` `:car:platform-flyme` `:car:steering` `:car:ui` |
| 对上游改动 | **仅** `settings.gradle.kts` 末尾追加 6 行 include（PATCH-0001 APPLIED） |
| 未应用的候选 patch | PATCH-0002 无线热点工厂注入、PATCH-0003 VpnService 类注入（均 PROPOSED，行为等价的最小 hunk） |
| 治理文档 | `ARCHITECTURE.md`（14 章）、`UPSTREAM.md`、`PATCHES.md` |
| 工具 | `tools/sync-upstream.ps1`（一键同步）、`tools/footprint.ps1`（改动脉迹审计） |
| 配置骨架 | `configs/{default,flyme,osn}/`（只定结构，故意未定格式） |

## 验证结果

- `BUILD SUCCESSFUL`：上游 93 个单测全过（27 个测试类，0 失败 0 错误）
- 上游 lint：`:common` 67 warn / `:mobile` 3 warn / `:automotive` 3 warn，**0 error**
- 产物：上游 2 个 APK（39.1 MB / 41.0 MB）+ 扩展 6 个 AAR
- `tools/footprint.ps1` 自检：50 个新增文件全在扩展路径，1 个已登记上游改动

## 环境坑（本机已解决，换机器会重现）

1. `local.properties` 必须用**转义反斜杠** `sdk.dir=C\:\\Users\\...\\Android\\Sdk`。
   用正斜杠会被 Lint 的 `PropertyEscape` 扫到，导致 `:common:lintDebug` **直接失败**。
2. 首次构建需下载 Gradle 9.5.0（wrapper）+ JDK 25（foojay，编译用）+ 完整 Maven 依赖，
   实测约 7 分钟。
3. 需要 `platforms;android-37.0`（注意是 `37.0` 不是 `37`）与 `ndk;28.2.13676358`，
   本机原先都缺，已用 `C:\Android\cmdline-tools\latest\bin\sdkmanager.bat` 装到
   `C:\Users\Santali\AppData\Local\Android\Sdk`。

## 下一步建议（用户决策）

1. **分支整理**：建 `dev` 分支承载二开提交，`master` 保持上游镜像
2. **二开仓库**：创建自己的 GitHub 仓库后 `git remote set-url origin <your-fork>`
3. **包名**：出正式包前把 `applicationId` 改掉，避免与上游 APK 互相覆盖
4. **Phase 2 首选**：Flyme 差异实现（按 `car/platform-flyme/README.md` 的 7 项清单），
   或先做自研 UI（`:car:ui` 依赖方向已锁死，改 UI 不会碰 Core）
