# agent-memory — 本地 AI 记忆库的仓库快照

本目录是 **DBPlay 项目 AI 助手全部本地记忆的只读快照**，用来让记忆随仓库一起
版本化、可回溯、可换机恢复。

> ⚠️ **本目录是复制品，不是来源。** 不要在这里直接编辑 —— 下次同步会被覆盖。
> 要改记忆，改下面「唯一来源」里的原文件，然后跑 `scripts/sync-agent-memory.sh`。

## 唯一来源（canonical）在仓库之外，且有两处

| # | canonical 路径 | 同步到本目录的 | 说明 |
| --- | --- | --- | --- |
| 1 | `../.workbuddy-ai/memory/` | 根目录 `*.md` | **现行**记忆库。WorkBuddy 助手每次会话在这里读写。 |
| 2 | `../.ai/` | `legacy/`、`context/`、`reverse-engineering/` | **早期**记忆库（2026-09-24 起）。 |

⚠️ **来源 2 曾经完全没进 git**：`.ai/` 是靠仓库里的 `agent_docs` **junction**
暴露的，而该路径被上游 `.gitignore` 的 `agent_docs/` 规则忽略
（上游原意是"local agent working notes"）⇒ 内容看得见、但提交不上去。
本目录用**真实目录复制**的方式把它版本化。

## 同步方式

```bash
cd xcertplay
bash scripts/sync-agent-memory.sh
```

脚本会把两处来源一起同步，并在末尾打印 `git status --porcelain -- agent-memory`
供你核对。同步完**不会自动提交**，自己 `git add` / `commit`。

手抄等价命令（只有来源 1）：

```bash
cp .workbuddy-ai/memory/*.md xcertplay/agent-memory/
```

📌 **快照与 canonical 存在天然一步时差**：本目录只在提交时才同步，所以
"记录某次提交"这句话本身总会在下一次同步才进来 —— 这不是漏同步。

## 文件构成

### 一、现行记忆（来源 1）

| 文件 | 作用 |
| --- | --- |
| `MEMORY.md` | **薄索引 / 入口**。上游与二开基本信息、两条铁律、高频硬约束。**读记忆从这里开始。** |
| `REF-rules.md` | 上游/版本/命名/签名、代码硬约定、设置项、UI、热点、USB、显示 |
| `REF-pitfalls.md` | 踩坑台账 **§1–§139 + 文首速查索引**（编号只增不改） |
| `REF-debug.md` | 构建、Git、真机、USB、诊断包、无线、采集 |
| `REF-ui.md` | UI 设计 token 与版式约定（§A–K） |
| `REF-features.md` | MFi、方控、热点、媒体、音量、显示、仪表盘（§J）、麦克风 |
| `REF-dbapi.md` | DBApi 服务端（VIN 灰度、部署、auto_update、公众号、公告↔图文） |
| `REF-auth.md` | 付费与授权（门禁/授权两级、VIN 铁律） |
| `YYYY-MM-DD.md` | 每日工作日志（**append-only**，只增不改） |

### 二、早期记忆（来源 2）

| 路径 | 作用 |
| --- | --- |
| `legacy/INDEX.md` | 早期记忆条目索引（2026-09-24 六篇） |
| `legacy/2026-09-24-*.md` | 项目概览 / 模拟器实测 / 二开架构落地 / UI 二开 / 连接动画优化 / 投递动画线框化 |
| `context/环境与设备.md` | 本机 adb 路径、常用设备、PowerShell 坑、工作区结构、动效实机验证固定流程 |
| `reverse-engineering/` | 第三方 APK 逆向台账（见下） |

> 早期条目是**原始详细笔记**；现行 `YYYY-MM-DD.md` 里的同日记录是**压缩版**，
> 两者不重复。现行日志里出现的 `.ai/memory/...` 引用，指的就是 `legacy/` 下的文件。

#### 反编译台账（第三方 APK 逆向，非本仓库代码）

| 文件 | 范围 |
| --- | --- |
| `reverse-engineering/GEELY-CLUSTER-REVERSE.md` | **GeelyCarPlay 0.3.2「仪表与导航」版块总台账**（类清单 / 模式状态机 / 抢屏三路 / 画面与通道 / 自绘渲染管线 / 坐标与持久化 / 手势与标定 / 宿主接线 / 设置页 / 箭头库 / 勘误台账 / 复核方法） |
| `reverse-engineering/GEELY-ARROWS-EXTRACT.md` | `GeelyFactoryArrows` 43 图标的命名 SVG path-data 全量提取（58 条 path） |
| `reverse-engineering/HUD-BRIDGE-REVERSE.md` | `GeelyHudAdapter` HUD 桥协议（文件头含勘误块） |
| `reverse-engineering/SELFDRAW-REVERSE.md` | 自绘叠层早期版本（结论以 `GEELY-CLUSTER-REVERSE.md` 为准） |

## 为什么不复用 `agent_docs/`

仓库里的 `agent_docs/` 是**junction 指向 `../.ai/`**，且被上游 `.gitignore`
刻意忽略（`.ai/README.md` 写明理由：不污染上游文件树、避免
`git merge upstream/master` 冲突）。

本目录是**新增真实目录**，不动任何上游文件、不碰上游 `.gitignore`，
因此零 merge 风险 —— 但代价是**多了一份复制**，必须靠 `scripts/sync-agent-memory.sh`
保持同步，别手改本目录。

⚠️ 另外：沙箱会拦截 junction 穿越（报 `untrusted mount point`），
所以 AI 助手**无法**通过 `xcertplay/agent_docs/` 读写记忆，一律走绝对路径
`c:/Users/Santali/Desktop/CarPlay/.ai/` 与 `.../.workbuddy-ai/memory/`。

## 🔴 保密要求

本目录含**内部运维信息**，包括但不限于：

- 服务端公网 IP 与 SSH 部署路径（`root@…:/www/wwwroot/DBApi`）
- 生产数据库名与表结构
- 车主车辆 `deviceId` 与设备特征
- 私钥/密钥的**文件名与存放位置**（不含密钥内容本身）

⇒ **`corbin1995/DBPlay` 仓库必须始终保持私有（private）。**
如需转为公开，**必须先清理本目录**。
