# REF-pitfalls.md —— DBPlay「最容易踩的坑」1–139 全文（编号只增不改；100 只在速查索引里出现、无独立条目，不补号）

> 2026-10-07 因 MEMORY.md 超长（20.6 KB）被截断注入，把「最容易踩的坑」整段迁出，**内容未删改**。
> MEMORY.md 现只保留每条的**一行速查**；本条文件的条目**编号只增不改**，引用时用 `§N`。
> 新增条目：先加到这里，再在 MEMORY.md 速查区补一行。
> 🔴 **§88/§89/§90 是同一场线上事故的三个层次**（Alpine `template x-show` / 标签不闭合 / grid `sticky` 裁切），
> 都表现为「**点了没反应**」。排查顺序建议：先 HTML 解析验闭合（§89）→ 查 `x-show` 宿主（§88）→ 查 CSS 裁切（§90）。

## 速查索引（每条一行摘要；全文见下）

> 2026-10-12 由 MEMORY.md 迁入（MEMORY.md 再次超长被截断注入）。**新增条目：先写下文全文，再在此补一行。**

**17** PATCH 编号查台账｜**18** KDoc 禁 `*/`｜**19** 枚举加值⇒`when` 非穷尽（含展示型）｜**33/45** 别被 UP-TO-DATE 与"假 BUILD FAILED"骗（无 `e:`/`error:` 行=环境错）｜**37** 同步第 0 步 `grep -v '^car/'`｜**39** 别用 `assemble*` 验证｜**41** 能用实测别解析文本｜**42** 看日志前先 `grep` 场景标志位｜**43** SAME_LAN 的 `0x5703` SSID 必须是真实所连网｜**44** 产物名别改名｜**46** UI 契约一律静态读源码｜**47** 车主"顶栏"多指车机状态栏｜**48** 线上 cookie 带 `Secure`⇒验登录必须 https｜**49** 新增权限模块要给老账号补 DB 权限｜**50** `release`=面向所有车机发布，内测包别用它（放 `private/downloads/`，别放 `static/`）｜**51** VIN「长度合法≠是 VIN」（`dumpsys` 字段名/`0x` id 会被误判）｜**52** VIN 兜底别碰 `AdbShellSession.ensure()`｜**53** `Iap2ProtocolException` 是 `IOException`（非 RuntimeException，兜底用 `catch(Exception)`）｜**54** `optionalGroup()` 宽度不足**会抛**（要 `runCatching` 隔离成字段级降级）｜**55** `origin` 的 fetch refspec 也是 `refs/origin/*`（查远端用 `refs/origin/dev`）；DBApi 上传后必须核对 `.bak` 差异｜**56** JVM 方法名不许含 `<>`（反引号测试名里的 `->` 会编译失败）｜**57** `org.json` 在纯 JVM 单测里是 stub ⇒ 把"取值/解释"拆成纯函数｜**58** `internal` 类型不能出现在 public 签名上（**`private val` 构造参数也算**）｜**59** Alpine 页面「返回 200」≠「能渲染」⇒ 必须跑 `tools/_verify_dbplay_js.js`｜**60** `db.create_all()` 多 worker 并发撞车（MySQL 1050）⇒ gunicorn `Worker failed to boot` **整站 502**；**每次新增表的部署都必踩**，已修（只吞 1050）｜**61** 同一块屏**两套实现各建一窗**⇒抢 111 轨、先建的窗永久残留（定案：平台层独占）｜**62** 候选清单混进**主屏** + 尺寸硬条件挡真副屏 + 冷启动丢选屏｜**63** Kotlin 换行拼接 **`+` 必须在行尾**（行首会变成一元加号）｜**64** `fillMaxWidth().widthIn` **同轴必失效**（要外层铺满 + 里层收窄两个 Box；跨轴 `heightIn` 安全）——"调了数值没反应"先怀疑修饰符没生效｜**65** `Ghost` 变体 = `TextButton` = **一行纯文字**（看不出能点）⇒ 要"像个按钮"用 `Secondary`，别顺手升 `Primary`｜**66** 反编译 id 表**只能回 smali 逐寄存器读**，凭顺序推断必抄错且**不报错**（`0x5202` 描述/路名错位⇒字段恒 null）｜**67** 判字段"有没有被消费"要**三种写法都搜**：小写名 / `getXxx` / `p0/p8` 寄存器（否则把活字段当死字段）｜**68** `unsigned()`（吃全部字节）≠ `u32()`（只吃前 4 字节），照抄原版用哪个｜**69** **断言本身可能是错值** ⇒ 失败先问"这条断言有 smali 依据吗"，没依据就删掉重写｜**70** `CarLaneGuidance` 跨模块**同名不同义**（`:shared` 单条 / `:car:api` 整组）⇒ 私有中间类型 + `import as`｜**71** 车道**不是收到就画**：`Iap2LaneStore.current() = if(showing) events[selected] else null`（`0x5201` id `0x10` 点名、`0xffff`=无；id `0x12` 显隐）｜**72** Kotlin 字符串模板 `$var` 后**紧跟汉字**⇒编译不过（要 `${...}`）｜**73** 共用上游类的重构**不能整段搬**（先查映射层）；跨工程移植**不许按名字找代码**｜**74** 加"放宽门"后旧测试挂了先判**夹具失真**，别回退实现｜**75** 断言要钉**差异点**而非共同点｜**76** `CarSettingRow.description` 是 `maxLines=3` **静默截断**（不补省略号）｜**77** 改错误文案前先查两处**字面匹配**（`CarErrorTextTest` / `NEED_ADB_MARKERS`）｜**78** 「全屏」在本车 = **画面被状态栏压住**（ROM 拒绝 hide），不是"更大的画面"｜**83** DBApi 后台写操作要 `xxx.manage`（非 `.view`）且 POST 必带 `X-CSRF-Token`；本地 curl 走代理会 502 ⇒ 用 Flask test client｜**84** 「上次批量」类功能别用秒级 `created_at` 排序、别信文件物理顺序（要归一化微秒 + 显式 seq + 数组原顺序兜底）｜**85** DBApi 部署 `DEPLOY_FILES` 是**白名单**：不在里面就**静默传不上去**（先 grep 再加）；`data/app_update/*.json` 永不部署｜**88** `x-show` **永远别挂 `<template>`**（Alpine 3 无可见宿主⇒"点了没反应"），列表拆多段独立 `x-for`｜**89** 标签闭合错误**不报错**、只让浏览器"挪走后面 DOM"（正则数 div 会被骗，**必须 HTMLParser 带栈验**）｜**90** grid 兄弟 `sticky` ⇒ 该 item 成吸附包含块 ⇒ **裁切兄弟列**（修法 `contain: layout paint`）｜**91** `instanceFollowRedirects=true` **不跟 http→https 跨协议跳转**（要自己读 `Location` 手动跳）｜**92** 下载地址**绝不能存 `http://`**（三层防：客户端跟跳 + 服务端/前端规范化；**内网地址要放过**）｜**93** `apps.sosun.cc`(39.108.105.65)=APK 存放 ≠ `p.sosun.cc`(42.193.230.104)=后台/API｜**94** 移植"同屏⇒什么都不做"**绝不能实现成"复用并 resurfaces"**（跨会话交旧 Surface⇒仪表白屏，PATCH-0052）｜**95** 窗口/Presentation 是**跨会话存活的长壳子** ⇒ 别拿它的状态当会话状态（"窗口在+surface.valid"≠"能出画"）｜**96** 长壳子的生命周期要挂在**会话事件**上（别挂在主屏 View 回调上——它自己也跨会话存活）；"下次 start() 重建"的前提是**真有人按时调 start()**｜**97** 旧会话**迟到回调**要用身份 CAS / 世代号丢弃，**不能靠到达顺序**（否则旧 `SessionEnded` 拆掉新窗口）｜**98** PATCH 编号**必须 grep 台账当场确认**（并行会话会抢号；撞号后由后写的那个改号，源码注释里的引用一起改）｜**99** 工作区有并行写入者时 `git add -- <file>` **仍按整文件暂存** ⇒ 别用 `git add -A`，否则会把别人**编译不过**的半成品一起提交｜**100** 并行会话的**接线会长进你的文件**（Dock 栏接进了 `CarPlayApp`/`SettingsScreen`/`CarAppController`）⇒ 提交范围被迫扩大；且"停手"是**间歇性**的（静默 3 分钟后可能又写）⇒ 每次动手前重取快照；验证"提交子集能否编译"用 `git stash push -- <不提交文件>` → 编译 → `pop`，复核用 `diff --strip-trailing-cr`（逐字节 diff 会被 CRLF 骗）｜**101** 轻量迁移**加列**也有多 worker 竞态：MySQL **1060** 必须当良性吞掉（是 §60 的 1050 的另一侧；`inspector` 快照是进程内的、跨进程无效，光判 `col not in` 挡不住；危害是噪音淹没真失败）｜**102** DBApi 后台写接口有**全局 CSRF** ⇒ test client 必须自己塞 `session['csrf_token']` + `X-CSRF-Token` 头（否则 400 `CSRF_FAILED`）；远程跑脚本用 `/www/server/pyporject_evn/versions/3.13.5/bin/python3.13`（系统 py3 无 pymysql）｜**103** `./gradlew test` **全量**会在 `:common` 先红（缺 `WIFI_P2P_LEGACY` 分支）**把后面模块全挡住**，而 `:common` 只有 `:automotive`/`:mobile` 依赖、**不在 `:car:app` 依赖图里 ⇒ 不挡出包**；验证单测要**按模块点名**｜**104** 「主屏+副屏**共用一个设置项**」时默认值**只能加在单侧回退上**，改共用项的出厂默认会**连带改另一屏**（PATCH-0093 核心安全区：共用矩形被主屏/副屏两处同读）；接线点落在 `:car:app`（无 test source set）⇒ 必须配**静态读源码断言**兜"策略写好了却没接上"（先剥注释，§29）｜**105** 服务端 `auto_update` = **通道级 `<app>.json` × 定向级 `app_update_targets`** 取与 ⇒ 后台「指定设备推送」里勾的"允许后台自动更新"在**通道级总闸没开时是死开关**（两处开关不在一页，极易漏）；且**静默更新链路客户端零日志、开关状态也不进 `effective_settings.txt`** ⇒ 排查必须查服务端 `app_update_status` + `curl` 复现 `check_update`（复现时 `current_version_code` 传当前版本，否则会多写一条 `pushed` 流水）｜**106** 「会话建好之后又断了」是上游两个 watchdog 的**盲区**（`armWirelessAttachWatchdog` 管"iPhone 没来连"、`armWirelessHandoffWatchdog` 管"隧道没 ready"，都在会话建立时解除），`SessionEnded` 只 stopCluster+停蓝牙 guard ⇒ **本工程没有自动重连**；`wireless bring-up generation=1` **≠ 进程重启**（每个会话新建一个 `CarPlayController`）；判"网络断还是 App 卡"要把**副屏帧号 / `/feedback` cseq / `video stats`** 三条时间线并排看——同一瞬间一起归零 = 对端停发｜**107** `logcat -d` **只 dump 环形缓冲尾部、不落盘**（车机刷屏几秒就冲光）⇒ 诊断日志必须**起 `logcat` 子进程边读边落盘**；**应用日志（`--pid=`）随进程常驻**（否则空闲期静默更新采不到）、**全系统日志仅会话期**——两份生命周期刻意分开｜**108** 日志**写满要滚动**（`name`→`.1`→`.2`…）**不是从头覆盖**（上游 `SessionLogFile` 写满即截断 ⇒ 抹掉"出事前后"那一段）｜**109** `SimpleDateFormat` **非线程安全** ⇒ 诊断采集线程与主线程**各自 new 实例**，别复用静态｜**110** 静态读源码断言查**扩展函数**必须带**接收者**（`private fun X.y(`），只写 `fun 名字(` 找不到（§104-③ 剥注释同理）｜**111** **"我们关的" ≠ "用户关的"**：`DISABLE_ADAPTER` 恢复有**两条路径**（会话结束 + 下次进程启动），用**独立 prefs** 落盘"成功才记"，启动**只补恢复我们自己关过的**｜**112** 自动重连的**归零要挂在"稳定性"上**（会话连续存活 30s），别挂 `SessionStarted`（否则"连上就掉"⇒退避变无限循环）；区分"用户停止/远端断开"只能由**发起方**置标记｜**113** DBApi 微信素材三条硬约束：新模块**导入期 `import requests`**（服务端 venv 必须有，否则 worker 起不来⇒整站 502，同 §60）｜**本机 IP 不在公众号白名单⇒本地永远拿不到 token（41001）**，上传/删除素材**只能走服务端**，本地验证走自家后端接口｜`FormData` 上传**绝不手写 `Content-Type`**（会破 multipart）；新文件必进 `DEPLOY_FILES` 白名单（§85）｜**114** **只按 `priority` 排序的匹配引擎**会让重叠规则**静默失效**（同关键词低优先级那条永远轮不到；短 `contains` 吃掉长 `exact`）；**"换个关键词绕开"是假解**（改成 `DB` contains 后仍被 exact 压住，还把"一切含 db 的消息"含发码关键词全劫持）⇒ 改关键词前先按 `priority desc` 跑一遍匹配顺序｜**115** 🔴 **`MSYS_NO_PATHCONV=1` 漏了 ⇒ 部署"每个文件都 [ok]"但线上一个都没变**（Git Bash 把 `/www/…` 改写成 `/root/C:/…/PortableGit/www/…` 的假目录树）；自查三信号：远端 mtime 没变 / 没有新 `.bak.<时间戳>` / 服务器上多出 `/root/C:/…`；**部署后一律核对远端 md5，别信 `[ok]`**｜**116** DBApi 登录接口会 `session.clear()` ⇒ **登录前拿到的 CSRF token 立刻失效**，带登录态的验证脚本**必须在登录后重新从页面 meta 取一次**（否则所有写请求静默 400 `CSRF_FAILED`；GET 仍正常，极易误判成"接口写错了"）｜**117** **验证脚本自己的 bug 会让验证结论失效**：断言辅助函数只留一种语义（`check(实得, 期望)` 就永远是它），混用会产出**假 PASS**（`check(l, action, 'created')` 把非空字符串当条件⇒恒真）与**假 FAIL**（`check(l, [], [])` 把空列表当条件⇒恒假）；**"FAIL 了先怀疑断言"**（§69 同源）｜**118** DBApi **CSRF 守卫在 `require_login` 之前**（`before_request`）⇒ **未登录的写请求返回 400 `CSRF_FAILED` 而非 401**；且 **multipart 上传也必须带 `X-CSRF-Token`**（要放**请求头**，表单字段传不进去）——写"未登录应被拒"的验证期望时要写成 400+CSRF_FAILED｜**119** 微信 `mmbiz.qpic.cn` 有 **referer 防盗链**：带 referer 返回 **2090 B 占位图**（「此图片来自微信公众平台」）、**不带 referer 返回真图**（27424 B）⇒ 把微信素材直链当**网页图片**用必挂；修法 = 图存**本站** + `<img referrerpolicy="no-referrer">`；**微信卡片 `<PicUrl>` 用本站地址没问题**（微信服务端取图不受 referer 限制）｜**122** **批量文本替换 / 静态断言都会被子串静默命中**：① `str.replace` 的 12 空格缩进串**同时命中 20 空格缩进行**（缩进不同但子串相同）⇒ 静默多出一行（JS 对象重复键不报错）；② `html.index("notice-body")` 先命中 `<style>` 里的 **CSS 选择器** ⇒ 顺序断言恒真/恒假。**纪律：替换带缩进的行要连"行首锚点"一起匹配；静态断言的针要选只出现在目标位置的串。**｜**123** `db_manager.get_config(key, default)` 的 **`default` 是死参数**｜**129** 微信拦「文件下载内容」= 域名级（备案/报白，代码无解）+ 页面级（静态 HTML 里的 `.apk` 直链 / `download` 属性 ⇒ 按 UA 给干净版 + 引导遮罩 + no-store）｜**130** 🔴 `render_template()` 返回 **str**，要改响应头必须 `make_response`（真事故：线上 500 三分钟）**，且离线桩要跟着路由层新 import 补**｜**133** 🔴 线上验证脚本**别写死线上会变的数据**（slug / id / 配置值）⇒ 现读 + 按现状分叉断言（"回归 FAIL"先核对样本还是不是原来那个）（函数体末尾没有 `return default`）⇒ 未配置时返回 **`None`**，调用方必须自己 `or `；**签名给了默认值 ≠ 真的会用到**，用别人的 helper 前先看函数体末尾那条 `return`｜**124** 诊断包 `rollingLog` 多文件**输出名冲突**：`xcertplay.log.3/.2/.1/当前` 全写成同一个 `logs/xcertplay.log` **互相覆盖** ⇒ 只留最后一个，**丢中间整段日志**（本次丢 21:25–21:33 共 8 分钟，含第一次挂载过程）；`collection_manifest` 里 4 条 `rollingLog` 全指向同名、`entries` 只出现一次即可复现｜**125** 「复用车机热点」的 precheck 是**「你填的地址必须出现在某块网卡上」硬闸门**，而 App 提示文案**写死了错的地址**（提示「本车是 192.168.15.1」，实测车机热点网卡是 `eth0 198.18.34.15`）⇒ **用户照提示填也永远连不上**，`buildSession` 阶段就被拦、根本走不到建会话；排查时先 `ip -o addr` 看真实地址｜**126** 「本模块编译绿、**下游模块**报**顶层常量** `unresolved`」先怀疑 `car/api/build` **产物陈旧**（`./gradlew :car:api:clean` 即好，**别改代码**；报错位置 ≠ 出问题的地方，§33/§45 同族）｜**127** 纯函数判据要落到**已配 JUnit 的模块**：`car:ui` 已预置 `testImplementation(libs.junit)` 且注释点名 `CarThreeFingerGesture`；`car:api` **目录在但没配依赖**（测试跑不起来）、`car/app` **无 test source set**（只能静态断言）——**目录存在 ≠ 能跑**｜**128** 🔴 **「日志文案在当前源码里搜不到」⇒ 车上装的不是这份代码**：拿日志里**只可能由源码产生的独有串**（异常文案/`diagnostics.log` 标签行）去 `grep -rn "<文案>" --include=*.kt .`，搜不到就**先别分析逻辑**；⚠️ `appVersion` 读的是 `PackageManager.versionName` ⇒ **版本号相同 ≠ 代码相同**（2026-10-12：车上 1.0.56 的文案逐字对应 `c82b87a`，当前分支早已删掉，且完全没有 PATCH-0099 的 `Ecarx hotspot endpoint:` 行）｜**131** 静态读源码取函数体**必须配平花括号**（lambda 的 `}` 会切断 ⇒ 恒假假红）；`Condition is always false` 警告当红线；跨模块引用 api 类**要显式 import**（同包名前缀不自动解析）｜**132** 静态读源码的契约测试**读别的模块的源码时 Gradle 不认输入依赖** ⇒ 改那边文件**不会**让测试失效，验证必须 `--rerun-tasks`（否则看到假绿）｜**134** 🔴 bearer 头鉴权（`X-Rotate-Token` 等）会被全局 CSRF `before_request` 先拦成 400 `CSRF_FAILED`（计划任务端点等于瘫）⇒ 守卫里**带头即豁免**（非空才豁免）；设计给 cron/车机的写端点先想怎么过 CSRF；验证预期分层：裸请求 400 CSRF / 错令牌 401｜**135** 🔴 `grep -i p2p` 会命中 iAP2 的 **`Iap2Parameter`（子串 `ap2P`）**⇒ "移除 P2P" 前必须分三层：① 假阳性（iAP2 协议层，**不能碰**）② 上游无线 CarPlay 链路（`WifiP2pGroupManager`/`LegacyWifiP2pGroupManager`，删了**无线 CarPlay 报废**）③ 真正的 `P2P_DIRECT` 热点模式；且 ③ 是**出厂默认**、车主说过"P2P 明确可以用" ⇒ **先报爆炸半径与冲突点，别按字面删**
**138** 🔴 `send_file` 内部固定 `direct_passthrough=True` ⇒ **`Response.call_on_close` 永远不会触发**（不是偶然漏，是这条路不走）⇒ **临时文件必泄漏**；任何 `direct_passthrough=True` 的 `Response` 同病；修法 = **自己分块转发 + `finally` 里 `_safe_unlink`**（正常发完/断连/生成器提前 close 都会走到）｜**139** 🔴 `.env` 的 `FLASK_ENV=production` ⇒ `SESSION_COOKIE_SECURE=True` ⇒ **非浏览器的 HTTP 客户端收不到 session** ⇒ `csrf_token` 每次重生 ⇒ **本地预览/验证脚本的 POST 全部 400 `CSRF_FAILED`**（而 GET 正常⇒极易误判成“接口写错了”）；一眼确诊 = **连续 GET 两次，meta `csrf-token` 不同**；修法 = 预览 `PreviewConfig` 里 `FLASK_ENV='development'` + `SESSION_COOKIE_SECURE=False`

## 最容易踩的坑（编号只增不改）

1. **参考实现不逐条判、只认最终结果**；判据**比参考更严 = 把无害判成致命** ⇒ 整链放弃 ⇒ 回落 LOH。**加判据前先问：参考会不会因此放弃？**
2. **jadx 会撒谎**（累计 6 处，全在"分支可达性"）⇒ **涉及"哪条分支可达"必须回 smali**。
3. **"零冲突 ≠ 补丁还在"**：合并上游后必须 `git diff --numstat <上游SHA> HEAD` 对照 `PATCHES.md`。
4. **前置条件不满足时设置项要常驻 + 置灰**，不隐藏；**纯配置 ⇒ 永远可改**。（与 §22 互补）
5. **新增设置项同步 5 处 + `CarDiagnosticSettingsDump`**（`effective_settings.txt` 是**白名单不是反射**）。
6. **出包三件套**：① `-PallowRelease=true`（不加直接 FAILED）② `--no-configuration-cache` ③ **别口算版本号**；
   成功标志是日志 **`DBPlay 打包完成：x.y.z (code)`**。**连 `version.properties` 都别手写**（脚本从上次已构建值自增并覆写回结果），**只信日志那行**。
   **验签用 `apksigner verify --print-certs -v`**（别 grep `META-INF/*.RSA`）。
7. **同步上游后先改 `CarPlayCoreInfo` 常量再出包**（反一次 ⇒ APK 嵌旧 SHA 作废）。
8. **热点：`iw dev` 才是唯一真相**；**凭据只有一个来源**；**自建只支持 OPEN/WPA2**；**绝不能写 `/data/softap.conf`**。
9. **有线两个失败现象一模一样、根因相反** ⇒ 唯一判据是**当时生效的配置号**；`claimInterface(force=true)` **救不了**。
10. **诊断包只有本应用 pid** ⇒ "某段时间没日志"**不能证明**它发生在应用内 ⇒ 卡住时问**"我读得到吗？"**。
    **"没采到"必须分六态报**（`ok`/`无通道`/`超时`/`失败`/`被拒`/`为空`，§L）；**`logcat -t N` 上限是缓冲区大小不是 N**（900 行/秒 ⇒ 8000 行 = 9 秒）。
11. **车机会反控我们的 `MediaSession`**（`DimMenu`/`MediaCenter`/`##NotificationMonitor` 抓走 media3 通知后调 `play()/pause()`）
    ⇒ 经 `handleSetPlayWhenReady` → `sendMediaRemoteCommand` → **`0x6802` 发 iPhone**，与方控直连 HID **重复转发**
    ⇒ 播放/暂停抖成"总是暂停"。另 `XCExt…driving CarPlay HID` **每会话只打一次**，**不能**用它判断"这次有没有转发"（§L.9）。
12. **BootReceiver 里独立功能不要共用一个 `return`**：`autoStartOnBoot`(默认 `false`) 与 `keepHotspotAlive`(默认 `true`) 是两个独立开关。
13. ⚠️ **OneOS 车机出厂 ADB 默认关闭** ⇒ 冷启动「立即建立热点 + ADB」直接失败。**但"DBPlay 开不了 ADB"是错的**——`DeviceAdbEnabler` 已是真实现（§28）。
14. **热点只有一条路**：`resolve()` **完全不探测**，直接 `ADB_HOSTAPD` 自建（探测链只在自检/开发者页）。**别改回探测**（多等 5~13 秒）。
    复用判据第一道是**零 ADB 的 `reuseRunningHotspotByNic()`**，**不是** `pidof hostapd`/`ifconfig`（要过 ADB shell，单条 `adb connect` 卡 9983ms）。
15. 🔴 **`android.fxbridge.FxBridge` 不是车机专有框架，它在水果互联 APK 自己的 dex 里**（smali 实证）：纯转发
    `setProperties→SystemProperties.set`；该 APK **只有 1 个权限、无 `sharedUserId`、普通个人签名** ⇒ 普通三方应用，却能 `ctl.start adbd`
    ⇒ **普通应用写系统属性在本车机是通的**。**不必再用 `Class.forName`**（那才是卡 20 秒的根因）。骨架见 `ADB-HOTSPOT.md` §2.3。
    教训：`invoke-static` 到不认识的车机包名，**先去反编译产物找 smali**。🔺 此知识 2026-09-29 查清过、写文档时**又退化** ⇒ 撤回过的推断要写进正式文档显眼处。
16. 🔴 **`DEFAULT_WIDTH_PHYSICAL_MM` 有两份拷贝**：`CarSessionSettings`(`:car:api`) 与 `AndroidCarDisplayAdapter`(`:car:platform-android`)，
    改一处必须同时改另一处，否则 iPhone 侧**物理尺寸跳变**。（2026-10-06 改 200→350 已同步）
17. **PATCH 编号不许凭记忆写**：动上游文件前 `grep -n '^| PATCH-' PATCHES.md | tail -3` 取**当前最大号**（现 0010）。
18. **KDoc 里绝不能出现 `*/`**（`ap*/wlan*` 会提前闭合块注释）⇒ 写"ap / wlan / p2p 开头的网卡"。
19. **给枚举加值 ⇒ 全仓 `when` 变非穷尽**。**加显式分支，不要用 `else`**（`else` 会吞下次新增值）。
20. 🔴 **`ConnectivityManager.activeNetwork` 可能是蜂窝网**：取 LAN 地址必须先用 `TRANSPORT_WIFI` 过滤；IPv4 要排除**回环/link-local/any-local**。
21. ✅ **上游 `armWirelessHandoffWatchdog` 的同步风险已解除**（2026-10-07 同步完成）：上游 `17c9243` 把它超时后的
    `closeWirelessStack() + fail(...)` 删掉改成"继续走蓝牙 iAP2"。**已逐段核对**：我们的 `armWirelessAttachWatchdog`
    （PATCH-0009）在它正上方，超时/重试语义**完好未被污染**。**同步前仍要重读 `PATCHES.md` 顶部告警。**
22. **互斥工作模式要"换一整块内容"，不是把无意义项置灰**（§4 管前置条件型，本条管模式互斥型）。判据：**页面上没有一行"读得懂但做不了"**。
23. 🔴 **对比同源参考前必须先读自己的实现**：初判"DBPlay 没有解码器能力筛选"——实际 `CarVideoSizeLimiter.kt` 比 DiPlay **更强**
    （进程内缓存：不缓存时实车一次 `clamp` 堵 **10.7 秒**；假能力表识别）。差别是我方放在 `:car:core-bridge`、参考在 `:shared`
    ⇒ **在 `shared/` grep 不到就误判"没有"**。**纪律：下"我们没有 X"前 `grep` 必须覆盖 `car/` 全部模块。**
24. **HEVC 选码器要点**（见 `docs/DiPlay-HEVC硬解实现剖析.md`）：`isHardware` API 29+ 用 `isHardwareAccelerated`，**≤28 靠命名前缀**排除软解；
    排序双键**协商与播放必须同一份**；能力探测一律 `runCatching`；回退链 硬解→**系统默认兜底**→软解（MediaTek `c2.mtk.avc.decoder` 用 BAD_VALUE 拒调优参数）。
25. 🔴 **同一物理量的上下限必须同源引用**：`fit()` 下限写死 `24` 而 `sanitizeFps` 下限 `MIN_FPS=30` ⇒ 被**顶回 30**。**改成引用 `AirPlayDisplaySettings.MIN_FPS`**。
26. ✅ **自愈函数会先 `disconnect` —— 别在循环里调它再用旧句柄**（已修）。`requestAdbRoot()` 每轮先 `reconnect()`（原实现 `connect` **不带端口**），再用旧 `serial`
    ⇒ 永远 `device not found` ⇒ **误报**「既不是 root 也没有 su」（属性快照 `service.adb.root=1` 证明其实成功了）。
    修复：`reconnect()` 改 `connect connectTarget` + 新增 `pickResolvedSerial()`。教训：调自愈函数前先问**副作用**；提权类问题**先翻 `system_property.txt`**。
27. ⚠️ **"提前算好的参数"≠"实际生效的参数" —— 执行完必须写回**（已修）。实车 `plan` 说 `.176` 而 `ifconfig` 说 `.175`；原 `ensureAdbHotspot()` **只写回 channel**。
    现 host/subnet/channel 三件一起写回 + 顶层纯函数 `rewriteHotspotSummaryText()` 同步 `summary`（`HotspotSummaryRewriteTest`）。
    陷阱：`hotspotAlreadyRunningLocally()` 靠 `plan.adbNetwork.hostAddress` 找地址，写回缺失时快路径静默失效（开机白等 ~10 秒）。**一个字段修了要问"还有没有同类字段"**。
28. **`DeviceAdbEnabler` 真的会开通 ADB**（不再是 no-op）：`SystemProperties` **反射直写**，**不能退回 `adb shell`**（鸡生蛋）。**端口 5556**、
    **瞬态 + `persist.adb.tcp.port` 都写**；`ctl.stop adbd` **只能在"换口"分支**。`set` 被 SELinux 拦抛 `RuntimeException`。
29. 🔴 **源码级断言的读源码函数必须默认剥注释**（已踩 3 次）：KDoc 必然引用被测字面量 ⇒ `contains("\"ctl.stop\"")` 匹配到注释 ⇒ 假失败。
    **先剥块注释+行注释再断言**（复用 `codeOf()` 模式）。判据：**"断言源码有没有某字面量"前先问"注释里会不会也有"**。
30. **降级算了却丢掉 = 比"完全没做"更隐蔽**：`fit()` 存了 `FitResult.fps`，`clamp()` 却 `return CarVideoCanvas(w,h)` **丢了 fps**（日志 `@30`、声明给 iPhone 是 60）。
    **改函数返回值/签名时逐个字段确认下游用没用**；**依赖 Android 类型无法单测的用源码级断言钉契约**。
31. ⚠️ **UI 取舍会翻转 —— 翻转时必须"反转"钉住它的测试，不能删**（同一功能一天内翻两次）。**删测试 = 丢决策依据**。
    做法：`CarPlayScreenExitContractTest` **整体重写为反向契约**。删组件要**连根拔**（调用点 + 函数定义 + 失效 import）。
32. ⚠️ **类注释会撒谎 —— 用户报"某入口点不了"时先去代码确认那个入口存不存在**；**先把"当前停在哪个页面"问清楚再查**，别用自己的措辞替代用户的现场。
33. 🔴 **源码级断言测试会被 Gradle 静默跳过（UP-TO-DATE）**：`testDebugUnitTest` **不把被读源码当输入**（断言是运行时读文件）。
    改了 `car/ui` 的源码后再跑测试，任务报 BUILD SUCCESSFUL 但**根本没重跑** ⇒ 你会以为"测试通过"。
    **凡是要验证"测试能不能捕获回归"，一律加 `--rerun-tasks`。**（2026-10-06 实测：不加 = 假通过；加 = `1 failed`，证明断言真实）
34. **画面页避让状态栏后露出的那 72px，颜色 = 根 `Surface` 的 `color`**（不是屏幕底色）。
    2026-10-06 定案填 **`CarTheme.colors.surface`**（深色 `#1D1F23`）——原来是 `videoBackground`（近黑），
    与视频黑边同色 ⇒ 用户看到的是一整条黑边、读不出"这是顶栏"。`FullscreenInsetContractTest` 已钉死（不许回到 `videoBackground`）。
35. 🔴 **跳转必须落到用户要做的那个动作上，不是"那个动作用到的东西所在的系统页"**（2026-10-06）。
    失败页「去开 ADB 调试」原调 `CarDeveloperSettingsLauncher` 去开**车机系统**的开发者选项；
    车主否掉：**"应该跳转到设置-连接-无线-立即建立热点+adb"**。
    判据：车机 ADB 本来就由**本应用自己**开通（`DeviceAdbEnabler` 直写系统属性，见 §28）
    ⇒ 送用户去系统设置里翻开关 = **放着现成能力不用**，还多绕 OneOS 的三四级设置金字塔。
    **凡"某能力我们已具备"，入口就该指向我们的按钮，而不是指向那个能力的上游开关。**
    ⚠️ 但也**只导航、不代按**：建立热点+ADB 阻塞十几秒且落盘永久副作用，必须用户明确点。
36. 🔴 **`:car:app` 不能直接导航，需要一条"控制器 → 界面"的一次性请求通道**（2026-10-06 新增）。
    依赖方向决定了控制器调不到 `CarPlayApp.push(...)`。通道 = `:car:api` 的
    `CarNavigationRequest(key, target)` + `CarUiModel.navigationRequest` + `CarUiActions.consumeNavigationRequest()`。
    两条**必须**遵守，否则是"用户被锁死在某页"级别的 bug：
    - **一次性语义**：UI 消费后立刻回调清空。请求常驻 ⇒ 用户手动返回会被立刻弹回去。
    - **key 由调用方自增**（控制器持 `navigationRequestSeq`）。放类型内部自增 ⇒ 每次都同一初值
      ⇒ `LaunchedEffect(key)` 不重跑 ⇒ **连点两次只跳一次**。
    目标类型**只描述意图**（`SETTINGS_HOTSPOT`），**不装 `CarDestination`** —— 否则界面结构泄漏进控制器层。
    钉住：`AdbEntryNavigationContractTest`（4 例）。
37. 🔴 **同步清单第 0 步：`git diff --name-only <旧>..<新> | grep -v '^car/'`**（2026-10-07 新增）。
    非 `car/` 的改动**一律要问"登记进 `PATCHES.md` 了吗"** —— 本仓规则是"任何对
    `shared/` `common/` `mobile/` `automotive/` `gradle/` 的修改必须先登记"。
    实测：`0ca304c` 改了 `common/…/CarPlayHostActivity.kt` 却**没登记**，靠这一步抓出来（`cac600c` 补上）。
    补登记**沿用原编号**（不新开号）：若它与某条 PATCH 是"同一次改动的漏跟部分"，拆开会让同一合并关注点散落。
    ⚠️ 同源教训：给上游枚举**加值**时要连**展示型 `when`**（label / 文案 / 诊断输出）一起 grep ——
    它们同样因非穷尽而**编译失败**（本次就是 `hotspotModeLabel()` 漏了 `SAME_LAN`，`:common` 编译不过 ⇒ 整包出不来）。见 §19。
38. **上游 `upstream` 是 https，走代理常连不上**（`Failed to connect to github.com:443 over proxy 127.0.0.1`）；
    `origin` 是 ssh，照常可用。**"同步仓库"默认指 `origin/dev` 快进**，不等于"同步上游"——两者要分开问、分开报。
    ⚠️ `remote.upstream.fetch` 的 refspec 是 **`+refs/heads/*:refs/upstream/*`**（不是 `refs/remotes/`）
    ⇒ 查上游用 `git for-each-ref refs/upstream`，`git branch -r | grep upstream` **是空的**。
    上游基线 **`17c9243`**（2026-10-07 同步，1.3.3）。上游**经常不打 tag 就推 master** ⇒ 只认 SHA。
39. 🔴 **验证改动别用 `assemble*`** —— 会撞 `car/app/build.gradle.kts` 的 `allowRelease` 闸门，
    报 `BUILD FAILED ... line: 119`，**那是设计如此、不是代码错**（害我白查一轮）。
    一律用 `compileDebugKotlin` / `testDebugUnitTest`。出包必须显式 `-PallowRelease=true`。
40. 🔴 **同步上游的推荐流程**（2026-10-07 跑通，含省时间的技巧）：
    ① `git fetch upstream` → `git for-each-ref refs/upstream`；
    ② **先预演**：`git merge-tree --write-tree --name-only dev refs/upstream/master`（**零风险**，
       直接给出真冲突文件列表；别一上来就真 merge）；
    ③ `git branch -f backup/pre-upstream-sync dev`（回滚点）；
    ④ `master --ff-only--> upstream/master`，再 `dev --merge--> master`；
    ⑤ **冲突面 = 我们改过的上游文件 ∩ 上游本次改的文件**（`comm -12` 两个 `--name-only` 列表）——
       这个交集比"上游动了哪些文件"精确得多；
    ⑥ 解决后**逐个 grep 锚点**复核每条 PATCH（"零冲突 ≠ 补丁还在"）；
    ⑦ 编译 + 单测；⑧ 更新 `PATCHES.md` 基线/复核表 + `UPSTREAM.md`；⑨ 推 `dev` 与 `master`。
    **省时间的技巧**：把"上游可能会动哪一段"提前写进台账的「后续同步注意」
    —— 本次 PATCH-0009 那条风险 2026-10-06 就写下了，同步时照着核对即可，不用重新推演。
    🔴 **但整个流程的第 0 步是：先得到用户明确许可**（见 MEMORY.md 第 0 条之二）。
41. 🔴 **`mount | grep " /system .* rw,"` 这类"隔一段"的正则判据会永久失配**（2026-10-07 新增）。
    症状：开机自启热点（init 服务落 `/system`）**从来没能装上**，每次都报
    「/system 无法挂成 rw（可能有 dm-verity 保护）」—— 而**根本不是 dm-verity**。
    真相：正则要求 `/system` 与 `rw,` 之间只有空白，但真实 `mount` 输出里隔着 ` type ext4 (`：
    `/dev/block/dm-3 on /system type ext4 (rw,seclabel,relatime)` ⇒ 永远不命中。
    只有老式 `/proc/mounts` 格式（`… /system ext4 rw,…`）才碰巧命中 ⇒ **开发机上完全不显形**。
    修法：**能用实测就不要解析文本** —— 改成 `touch /system/.dbplay-rwtest` 成功才算可写。
    钉住：`CarAdbHotspotBootInstallerTest`「可写性判据是实测写入而非解析mount」（含反向断言）。
    ⚠️ 同源教训：**失败分支里写的"可能原因"会被当成结论**（"可能有 dm-verity 保护"误导了整个排查方向）。
    失败文案要么给**实测证据**（本次加 `MOUNT_LINE:` 打出真实挂载行），要么明说"未确认"。
    ⚠️ 佐证手段：真 dm-verity 设备通常在 `system_property.txt` 里有 `ro.boot.veritymode` 之类属性；
    车友车**一个 verity/avb/vbmeta/slot 属性都没有** ⇒ 当时就该怀疑那句文案。
42. 🔴 **"看看日志"之前，先确认日志里到底有没有那个场景**（2026-10-07 新增）。
    事故：车友报「①左滑进蓝牙设备页设置按钮被顶栏遮挡 ②局域网模式卡在无线通道就绪」，
    并说"你可以看看日志"。我手头三份诊断包**全是 `hotspotMode: ADB_HOSTAPD`**、
    `grep -c RunningWireless` **全是 0**、`fullscreen/hideTopBar` **全是 false**
    ⇒ **两条新问题一条都没复现**。差一点就对着无关日志编因果链。
    正确姿势（三步，先做再分析）：
    ① `grep` **场景标志位**——热点模式（`hotspot plan:` / `effective_settings.hotspotMode`）、
       目标状态（`grep -c RunningWireless`、`CarPlayStatus.X`）、关键开关
       （`fullscreen` / `hideTopBar` / `hideBottomBar`）；
    ② 标志位**对不上就直接要包**，别硬解释；明确告诉用户"这次要抓的是哪一次会话"；
    ③ 只有在标志位吻合时，才谈根因。
    ⚠️ 同理：`effective_settings.txt` 是**会话正在用的值**，判"用户当时开了什么功能"
    以它为准，别信界面截图或记忆。
43. 🔴 **SAME_LAN 下发给 iPhone 的 `0x5703`/`0x4301` 的 SSID 必须是"真实所连网"，不是热点名**（2026-10-07 新增）。
    症状：局域网模式永远卡在「无线通道就绪」，40s 后 `wireless attach timed out`，
    `handoffRequested=false tunnelReady=false` ⇒ iPhone 从未切 Wi-Fi，且**全链路无报错**。
    真相：`sameLanHotspotInfo()` 填的是 `config.manualHotspotSsid`（出厂 `DBPlay`），
    而 SAME_LAN **不建 `DBPlay` 这张热点**（车机连的是另一张网）
    ⇒ iPhone 被指示去关联一个**不存在的网络名** ⇒ 找不到 ⇒ 不切 ⇒ 卡住。
    ⚠️ 代码注释里那句「iPhone 已经在网上，会忽略它们」是**错的假设**——
    **iPhone 是照着 `0x5703` 的 SSID/密码去关联网络的**。
    修法：SAME_LAN 的 `ssid`/`passphrase` 必须来自**车机当前所连 Wi-Fi**
    （优先级：设置手填 > `CarSameLanReader` 读到的真实 SSID）；读不到就留空、**不回落热点名**
    （错的网络名是**必然**失败，空 SSID 只是**可能**被拒）。
    钉住：`CarSameLanResolverTest`「通告给 iPhone 的 SSID 必须是设置里填的真实 Wi-Fi，
    绝不能用热点名顶替」+ `SameLanRuntimeConfigTest`。
    ⚠️ 附：Android **读不到已保存网络的明文密码**（`preSharedKey` 自 A10 起对三方不可读）
    ⇒ 密码自动路径恒空，只能手填；`WifiInfo.getSSID()` 有**三坑**：带引号 / `<unknown ssid>` / `0x`。
44. 🟡 **出包产物"复制出去"时不要改名——原文件名就是规范名**（2026-10-07 新增）。
    事故：1.0.1 出包后我把 APK 复制到工作区根时自作主张改成
    `DBPlay-1.0.1-122-signed.apk`（把 versionCode 塞进去、丢了时间戳），
    被用户当场纠正：「构建版本不是以名称+版本号+时间戳吗？」
    ⚠️ **2026-10-08 规范名已变更**（`3853643`，PATCH-0036）：现为
    **`DBPlay-<versionName>-<versionCode>-<yyyyMMddHHmm>.apk`**，
    例 `DBPlay-1.0.4-137-202610081244.apk`。车主原话：「构建版本以后 DBPlay+版本号+versionCode+时间戳」。
    理由：versionName 末位"只 +1、不进位"⇒ 单看版本号分不出两个包谁新；versionCode 才是硬依据。
    - 三段缺一不可：**versionName + versionCode + 时间戳**；**不带 `-signed`** 之类后缀；
      分隔符统一 `-`（URL 里 `+` 会被解析成空格）。
    - **历史**（2026-10-07 及之前）是 `DBPlay-<versionName>-<yyyyMMddHHmm>.apk`（无 versionCode）——
      看到那种名字的包是旧构建。
    - 时间戳来自 **配置阶段** ⇒ 出包必须加 `--no-configuration-cache`（否则沿用缓存里的旧时间戳）。
    - 要拷到别处就**原样拷**（`cp` 不带新名字）；要区分"签名版"看是否 `-unsigned` 后缀即可。
    ⚠️ 同源纪律：**别给规范产物"化妆"**——命名是约定的一部分，改名等于让用户手里那份
    和别人的对不上号（对照 §6「版本号别口算」：都是为了"日志/文件名/产物三者对得上"）。
45. 🟡 **Windows 上 `--rerun-tasks` 会撞文件锁 ⇒ 假 `BUILD FAILED`**（2026-10-07 新增）。
    症状：`>/gradlew ... --rerun-tasks` 报
    `Unable to delete directory ...\built_in_kotlinc\debug\compileDebugKotlin\classes`
    或 `error while writing ...\CarHotspotBriefing.class (Permission denied)`，
    末尾 `BUILD FAILED`。**这是文件锁，不是代码错**（通篇没有一行 `error:` 或 `e: ...` 编译错误）。
    成因：Gradle daemon / 杀软 / 文件索引仍占着 `build/` 里的 `.class`。
    处理：① `./gradlew --stop`；② `sleep 2`；③ `rm -rf` 掉那个 `built_in_kotlinc` 目录
    （能删掉就说明锁已释放）；④ 用**普通** `compileDebugKotlin` 复验，别用 `--rerun-tasks`。
    教训同 §33：**别被假失败骗** —— 看到 `BUILD FAILED` 先分辨"是编译错误还是环境错误"
    （有没有 `e:` / `error:` 行），再决定要不要改代码。
46. 🔴 **`:car:core-bridge` 不适合写 Compose UI 测试**（2026-10-07 新增）。
    症状链（三次尝试，全部失败）：
    1. 测试源码里写 `Box { … }` ⇒ `Internal compiler error: Couldn't inline method call:
       CALL 'Box$default'`。**这不是可读的编译错误**，Kotlin 后端直接崩，极难排查。
       成因：Compose 的布局函数是 `@Composable` **inline**，而 `:car:core-bridge`
       的 `plugins` 只有 `com.android.library`，**没有 Compose 编译器插件**
       （对比 `:car:ui` 有 `alias(libs.plugins.kotlin.compose)`）。
    2. 补上 `alias(libs.plugins.kotlin.compose)` ⇒ 插件会**连带主源码**一起走
       Compose 编译器，而本模块主源码没有 Compose Runtime ⇒
       `IncompatibleComposeRuntimeVersionException: requires the Compose Runtime to be
       on the class path`（即使只是测试用的，也要给主源码 `compileOnly` 补 runtime）。
    3. 即使前两步都过了，**Robolectric 在有代理的环境里跑不起来**：它要用
       `MavenArtifactFetcher` 现抓 `android-all-instrumented`（约 30MB），
       本机 `curl` 稳定 `CONNECT tunnel failed, response 502`；手动下载置入 `~/.m2`
       也没成功（`MavenDependencyResolver.getLocalArtifactUrl` 找不到就仍去联网）。
    ⇒ **结论：本项目的 UI 契约测试一律用既定的"静态读源码断言字面量"形态**
    （见 `FullscreenInsetContractTest` / `AdbEntryNavigationContractTest`），
    新写 UI 契约照这个模式来，**不要引入 Robolectric / compose-ui-test**。
    真要测布局坐标：**先把 `android-all-instrumented` 预置进 `~/.m2`** 再说；
    并且要知道这会让"动作的分量远超改动的分量"——小改动别铺大基建。
    ⚠️ 附带：`libs.versions.toml` 里 `androidx-compose-ui-test-junit4` /
    `ui-test-manifest` **不带版本号**（由 compose BOM 统一管）；模块若不写
    `implementation(platform(libs.androidx.compose.bom))` 就会解析成
    `ui-test-junit4:.`（无版本）直接失败。
47. 🟢 **车主的"顶栏/状态栏"措辞要分清是"车机 SystemUI"还是"我们的 `CarTopBar`"**（2026-10-07 新增）。
    车主说「设置按钮被顶栏遮挡」「顶栏是 72px，往下移」，这里的"顶栏"指的是
    **车机 SystemUI 的状态栏**（独立窗口 `0,0-1920,72`，抢不掉），不是我们的组件。
    本应用走**避让**路线（定案 A）：`CarPlayApp` 根节点 `windowInsetsPadding`
    已经把内容推到那条栏之下 ⇒ 单看 `CarTopBar` 里 `top = spaceM` 会**误判**成
    "它顶到屏幕边上了"，其实它落在 inset 之内。
    ⇒ 排查这类反馈先分清层次：① 车机自己的窗口（我们管不了）；
    ② 我们根节点的 inset 避让；③ 组件自己的内边距。
    **不要把③当成②去修**——在顶栏里加"避开状态栏"会变成双重偏移，
    `FullscreenInsetContractTest` 会拦。真正的修法是调整**组件自己的垂直留白**。
48. 🟡 **线上 session cookie 带 `Secure` ⇒ 别用 http 验登录态**（2026-10-07 新增）。
    症状：脚本用 `http://127.0.0.1:5000` 登录返回 `200 success=true`，
    但紧接着 `/api/check-session` 恒 `{"authenticated":false}`、
    `/admin/dbplay` 恒 401 ⇒ 极易误判成"登录坏了 / 权限没配对 / 部署没生效"。
    真相：`Set-Cookie: session=...; Secure; HttpOnly; SameSite=Lax` ——
    **`Secure` 标志让 cookie 只在 HTTPS 下回传**，http 请求永远收不到它。
    ⇒ 验后台登录态一律用 **`https://p.sosun.cc`**（`requests` + `verify=False`）。
    ⚠️ 同源教训：**"我改了 A 之后 B 坏了"要先排除测试手段本身的问题**——
    这次差点去动 auth/权限代码，实际只是测试脚本走了 http。
    另：`csrf_token` cookie 也是 HttpOnly（`cookie.get()` 读不到值属正常），
    但 `/api/login` 是公开路径不需要 CSRF，直接 POST 即可。

49. 🔴 **新增权限模块后，线上的老账号/角色不会自动获得该权限**（2026-10-07 新增）。
    症状：代码里已加 `<module>.view`/`.manage`，页面路由也注册了（未登录 401 而非 404），
    但**用管理员登录后访问该页仍 401/403**。
    真相：`admin_users.permissions` 和 `admin_roles.permissions` 是**存在 DB 里的权限字符串 JSON 数组**
    （登录时快照进 session），**新模块不会自动补进去**。
    ⇒ 每加一个权限模块，部署后必须**手动给对应账号 + 角色补权限**：
    `admin_users`（按 username）与 `admin_roles`（超级管理员 / 管理员 / 运营…）的
    `permissions` 数组里追加 `'<module>.view'` / `'<module>.manage'`。
    ⚠️ 这条与 DBApi 的 `PERMISSION_MODULES`（代码侧声明）是**两回事**：代码声明只决定
    "权限管理页能勾选哪些项"，**已存在账号的 DB 值不会自动变**。

50. 🔴 **`remote_deploy.py release` 是「面向所有车机发布」，不是「给自己内测」**（2026-10-07 新增）。
    `release` 会把 `data/app_update/<app_id>.json` 写成
    `latest_version_code=<新号>` + `targeted_only=false` + `download_url=<static/downloads/...>`
    ⇒ **任何装该产品、点检查更新的车机都会收到这个包并提示升级**。
    ⚠️ 用户说「自己内测 / 不对外更新」时，**`release` 这个动作本身就是错的**，
    别因为"包已经构建好了顺手发一下"就跑了它。
    **内测包的两种正确做法**：
    ① **只给自己那台车**：`release` 后（或改用灰度的 `POST /api/dbplay/gray`）
       把那台车的 `deviceId`/VIN 加进 `app_update_targets`，并把通道设 `targeted_only=true`；
    ② **完全不进通道**：只把 APK 放服务器供自己下载
       —— ⚠️ **不要放 `static/downloads/`**（Flask static 直接对公网服务，
       URL 猜得到就能下）⇒ 放 **`private/downloads/`**（项目根下、不在 `static/` 里，
       见 nginx `location ^~ /` 全部反代到 Flask ⇒ 非 static 路径取不到）。
    🔺 **`dbplay.json` 会被多个会话/人 concurrency 写入**：
    2026-10-07 我方 14:35 写入 1.0.2，**14:37 被另一进程（属主变 `root:root`）覆盖回 1.0.0 + 飞吉盘链接**。
    ⇒ **改通道后要回读确认**，并看属主（`www:www`=我方工具写的；`root:root`=别的会话 direct SSH 写的）。
    ⇒ 共享生产通道上的发布动作，**先问清"这条通道现在归谁管"再动**。

51. 🔴 **VIN 读取：「长度合法」不等于「是 VIN」——`dumpsys` 的字段名与 `0x` id 都会被误判**（2026-10-07 新增）。
    背景：`CarDeviceInfo.vin()` 原来只读 5 个**猜出来**的属性（`ro.product.vin` / `ro.car.vin` /
    `persist.sys.vin` / `ro.vin` / `gsm.serial`），**真车机上一个都不存在** ⇒ 后台车辆档案 VIN 恒空。
    重写为 `CarVinReader` 九级降级链（移植 DBtool3.0 `VinReader.java`）后，
    **单测第一次跑就抓出两个真实误判**：
    ① 提取器返回 `vehicleId` —— `dumpsys vehicle` 第一行的**字段名**（9 位、全字母数字、无触发词）；
    ② 挡住字段名后，又返回 `0x00000001` —— 同一行的 **vehicleId 值**（同样长度合法、无触发词）。
    ⇒ **判据定案**：
    - `isValid(v)`（**整值**上下文：`getprop` 整行 / `settings` 值 / 文件内容）容错 8~24 位，
      但必须额外挡 **黑名单字段名**（`vehicleId` / `modelYear` / `make` / `model` …，**全量小写 `in` 比较**）。
    - `extractVinCandidate(text)`（**长文本**上下文：`dumpsys` / `cmd` / `logcat`）**只认标准 17 位**
      —— 放宽到下界必然抓到噪声。**宁可少一个来源，也不能把噪声当 VIN 上报**。
    ⇒ 教训：**"错了也不报错"的字段最该写单测** —— 一个假 VIN 会出现在后台车辆页、
    还会被当成灰度目标，而没有任何日志会说它是假的。
    ⇒ 另：`CarVinReader` 里 `Pattern` 是 `java.util.regex.Pattern`，**没有 Kotlin `Regex` 的 `findAll`**，
    必须 `matcher(t)` + `while(matcher.find())`。写错不是运行时问题，是**编不过**（已踩）。
    ⇒ 再另：`ecarx.car.*` stub 是 **Java 类**，`getPA_VIN_VinNum()` **不合成 Kotlin 属性**
    ⇒ 必须写成方法调用，写 `paVinVinNum` **编不过**（`Unresolved reference`，已踩）。
    stub 与反射两条 ECarX 路径**都保留**（用户 2026-10-07 定夺）：stub 在前（ROM 缺类时
    静默返回 null，不抛异常）、反射在后（stub 签名对不上时的后手）。

52. 🟡 **VIN 读取绝不能碰 `AdbShellSession.ensure()`**（2026-10-07 新增）。
    DBtool3.0 的 `ShellExecutor.runAsShell` 会降级到 "root → su → adb shell → app"，
    DBPlay 对应的是 `AdbShellSession` —— 但它的 `ensure()` 会跑整套
    "开通车机 ADB → 起 server（5038）→ 自连 → 提权探测（含 `adb root` + 切 5556）"，
    **等于替用户改了一项没同意的系统设置**（与 `CarSystemShell` 契约、§10 的诊断包口径一致）。
    ⇒ VIN 兜底只用 **app 自身 uid 的 `sh`**（`CarShell`）：`getprop` / `settings get global` 都够，
    读不到就返回空 —— **一条 VIN 不值得动车机设置**。
    ⇒ 顺带：`VinShellFallback` 把命令**拼进一条 `sh -c` 一次取回**（DBtool3.0 是每级一次 exec，
    一次 VIN 读取要起十几个进程）。首屏路径（自动上报）**不许跑 `logcat -d`**（实测 12s）。

53. 🔴 **`Iap2ProtocolException` 是 `IOException` 的子类，不是 `RuntimeException`**（2026-10-07 新增）。
    写 iAP2 解码的容错时，`catch (_: RuntimeException)` **兜不住**字段宽度不符的帧 ——
    异常会一路逃进 `CarPlayController.onIap2Incoming`，**把整个 iAP2 控制循环打断**。
    ⇒ 解码器的兜底一律 `catch (_: Exception)`。判据：**凡是"绝不允许冒泡"的地方，别用
    `RuntimeException` 当护栏**，先确认对方异常的继承链。
    ⇒ 这条是写 PATCH-0016 的导航解码器时**单测抓出来的**，不是看代码看出来的。

54. 🟡 **`Iap2BodyReader.optionalGroup(id)` 遇到 payload 宽度不够会「抛」，不是返回 null**（2026-10-07 新增）。
    `optionalGroup` 内部是 `optionalRaw(id)?.let { Iap2ParameterList.parse(it) }`，
    而 `parse` 对短 payload 会抛 `Iap2ProtocolException`（"Truncated CSM parameter header"）。
    于是"这个 id 是嵌套组还是标量"的判断一旦猜错，**整帧合并会被放弃**，
    而我们要的是**字段级降级**。
    ⇒ 探测嵌套必须 `runCatching { optionalGroup(id) }.getOrNull() ?: body`。
    ⇒ 一般规律：**"optional" 前缀只保证"缺失时不抛"，不保证"存在但格式不对时不抛"**。

55. 🔴 **`remote.origin.fetch` 也是 `+refs/heads/*:refs/origin/*`（不只 `upstream`）**（2026-10-08 新增）。
    §38 只记了 upstream 这个反直觉的 refspec，实测 **origin 一模一样** ⇒ 查远端必须用
    **`refs/origin/dev`**；`git branch -r | grep origin`、`git log origin/dev` 都可能取不到。
    快进用 `git merge --ff-only refs/origin/dev`（可用）。
    顺带两条同源教训：
    - **「同步仓库」= `origin/dev` 快进，不碰上游**（§38）——2026-10-08 用户说「先更新同步下仓库」，
      照此执行即可，**不要顺手 `git fetch upstream`**。
    - **DBApi 是非 git 仓库**，改动没有版本控制兜底 ⇒ `upload`（固定 14 文件清单）跑完
      **必须核对 `.bak.<时间戳>` 与新文件的差异**，确认"只有自己改的文件变了"。
      否则清单里那 11 个没改的文件一旦覆盖掉线上漂移，是**静默**的（§J 铁律 1 的复查动作）。

56. 🔴 **JVM 方法名不允许 `<` `>`**（2026-10-08 新增）。
    反引号测试名里写箭头会被拒：`` fun `2xx 且 blocked=false -> 未拉黑`() ``
    ⇒ `Name contains illegal characters: >`（**编译期就报，不会漏到运行期**，所以只在跑
    `compileDebugUnitTestKotlin` 时才暴露 —— 只跑主源码 `compileDebugKotlin` 是绿的）。
    ⇒ 中文测试名里用「则」「即」代替 `->`；**KDoc / 注释里写 `->` 完全没问题**。
    ⇒ 一般规律：**改测试文件后必须真的跑 `testDebugUnitTest`**，主源码编译通过不代表测试能编译。

57. 🔴 **`org.json` 在 `:car:core-bridge` 的单测里是 stub（调用即抛）**（2026-10-08 新增）。
    本模块单测是**纯 JVM**（只有 `testImplementation(libs.junit)`，**没有 Robolectric**），
    而 `org.json` 来自 android.jar 的 mockable stub；`gradle/libs.versions.toml` 是**上游文件**
    （加 JSON 库要登记 PATCHES.md 且要联网拉依赖，不值得）。
    ⇒ **把「从 JSON 取值」与「怎么解释这些值」拆开**：取值留在 Android 侧（两行，不解释），
    解释进**纯函数**（参数是裸值 `status/blocked/reason`）⇒ 直接喂值单测。
    ⇒ 副产品：**`opt(...) as? T` 顺带消灭了 `optString` 把 JSON null 变成字面量 `"null"` 的坑**
    （那会让用户看到「本机已被停用：null」）。判据：**"服务端没表态"必须与"服务端说 false"
    区分开**，所以取值一律用 `opt(...) as? T` 而**不是** `optBoolean(k, false)`。

58. 🔴 **`internal` 类型不能出现在 public 签名上 —— 包括 `private val` 构造参数**（2026-10-08 新增）。
    `class Foo(private val bar: InternalType)` 里那个 `private` **不救你**：
    参数类型是构造函数签名的一部分，而构造函数是 public ⇒
    `'public' function exposes its 'internal' parameter type`。
    同理 `val x: InternalType get() = ...` 也会报。
    ⇒ 本仓既有先例：`CarVehicleProfileReporter` 的 KDoc 就写了"类本身是 public（不是 internal）：
    它经由 `CarAppServices.profile` 对外暴露" —— 新类照抄这条即可。
    ⇒ 反向判据：**只在模块内用、且不出现在任何 public 签名上的**才留 `internal`
    （如 `resolveBlockStatus` / `CarMfiBlockGuardedSigner`）。

59. 🔴 **「页面返回 200」≠「页面能渲染」**（2026-10-08 新增）。
    `/admin/dbplay` 这类 Alpine 页面，JS 一旦抛错**整页空白**，而服务端渲染那一步
    **一行 JS 都不会执行** ⇒ HTTP 200 + 字节数正常 + 标记全命中，仍可能是坏的。
    上次改版真踩过：`relTime` 把 `toISOString()` 造的 UTC 串当本地时间解析，差一个时区。
    ⇒ **`tools/_verify_dbplay_js.js`**：抽模板 `<script>` → `vm.Script` 语法检查 →
    vm 里跑 `dbplayAdmin()` → 直接断言各方法/getter。
    ⚠️ 两个关键手法：① **注入把 `Date.now()` 固定的假 Date**，否则"3 分钟前"这类
    边界断言会**随运行时刻漂移**（今天过、明天挂）；② 造数据必须按服务端口径
    （**朴素本地时间，无 `Z`**）。

60. 🔴 **`db.create_all()` 多 worker 并发撞车 ⇒ gunicorn `Worker failed to boot` ⇒ 整站 502**（2026-10-08 新增，**已修**）。
    症状：部署后 `https://p.sosun.cc` 全部 **502**，日志里
    `pymysql.err.OperationalError: (1050, "Table 'device_blocks' already exists")`
    → `[ERROR] Worker failed to boot.` → `Shutting down: Master`。
    根因：gunicorn 4 个 worker **各自**在启动时跑 `init_database()`，而
    `create_all(checkfirst=True)` 的「先查后建」**不是原子的** —— 两个 worker
    同时查到"表不存在"就都会发 `CREATE TABLE`，后到的吃 1050 ⇒ 异常冒到 gunicorn。
    🔴 **不是偶发，是"每次新增表的部署都必踩"**（复现两次：2026-10-07 `vehicle_profiles`、
    2026-10-08 `device_blocks`）。加列不会触发（列迁移本来就包了 try/except）。
    恢复靠**宝塔守护**自己拉起（`kill -HUP` 之后约 **25 秒**才回来，其间整站不可用）。
    ⇒ 已修（`database.py`）：`create_all()` 包 try/except，用 `_is_table_already_exists()`
    **只吞 1050**（"表已存在"本来就是我们要的结果），其余照旧抛。
    验证脚本 `tools/_verify_create_all_race.py`（1050 吞掉 / 1146 照旧抛 / 正常路径不变）。
    ⚠️ 一般规律：**"先查后建"在任何多进程启动路径上都是竞态**；同理 `mkdir -p`、
    `if not exists` 建索引。要么吞"已存在"，要么用 DB 级锁串行化。
    ⚠️ 附带教训：`remote_deploy.py reload` 的自检打 `/admin/login`，而**那个路由不存在**
    （恒 404）⇒ 那行 `[本机自检] HTTP 404` **是假警报**，别当成部署失败。

61. 🔴 **同一块屏有两套实现各建一个窗口 ⇒ 抢同一条 ALT(111) 轨，先建的窗永远留着**（2026-10-08 定案并修，PATCH-0037）。
    症状：用户报「无法选择屏幕和正常投屏」。诊断包实证同一次会话里两块屏都开了窗：
    `14:09:17.408 ClusterProjection: 窗口已建于 displayId=3`（`:car:core-bridge` 的
    `ClusterProjectionController`）与 `14:10:25.456 carplay-cluster: 仪表副屏已挂载 displayId=3`
    （`:car:platform-geely` 的 `GeelyClusterPresenter`），随后
    `connecting to surface 0x75142c9010` + `disconnecting from surface 0x7513ac9010` **换绑**。
    ⇒ 先建的窗收不到帧，**又因 `firstFrame` 已置位不会触发 5 s 超时，会一直留在屏上**。
    触发点 `CarAppController.onVideoSurfaceAvailable()` → `startClusterIfPossible()`，
    **与「仪表投屏」开关无关**（`setProjectionEnabled(false)` 关不掉平台层那个窗）。
    ⇒ **定案（对齐反编译原版单窗口结构）**：`platform.cluster != null` ⇒ 窗口归
    `CarClusterPresenter` 实现独占；`ClusterProjectionController` 新增 `platformOwnsWindow`
    闸门，为 true 时 `start()` 直接拒绝建窗（**结构性封堵，不靠调用方自觉**）。
    无平台实现的车机（通用 Android）仍由控制器建窗，行为不变。
    ⚠️ 一般规律：**"同一份状态有两个写入者"必须由结构保证互斥，不能靠调用时序**；
    本仓典型受害者 = 副屏窗口、ALT(111) Surface、`MediaSession`（§11）。

62. 🔴 **候选清单里混进主屏 ⇒ 用户选中主屏 = 在 CarPlay 主界面上开白窗**（2026-10-08 修，PATCH-0037）。
    `CarAppController` 曾用 `ClusterDisplayFinder.all()`（**含主屏**）当设置页候选源。
    反编译原版 `GeelyDisplaySelector.select` 里 **`!isDefault` 是硬条件**。
    ⇒ 候选一律走 `selectable()`（非主屏）；`all()` 只留给诊断页。
    同批还修了两条同源错法：① 判据里"恰好 1920×1080"的**尺寸硬条件**把实车那块
    1024×274 的真副屏**挡在候选之外**（用户想选也选不到）——尺寸不该是硬条件；
    ② 未选屏时"挑面积最大的"⇒ 改为原版 `singleOrNull` 语义（**恰好一块才用，多块返回 -1 不替用户猜**）。
    ⚠️ 附带：`settings.clusterDisplayId` 只在 `applySettings()` 灌给 presenter，
    **`startSession()`（冷启动）没灌** ⇒ 重启后丢选屏。**两处都要灌**。

63. ⚠️ **Kotlin 换行拼接：`+` 必须在行尾，不能放行首**（2026-10-08 踩，编译错
    `Unresolved reference 'unaryPlus' for operator '+'`）。
    `"上半句，"` 换行后以 `+ "下半句"` 开头 ⇒ Kotlin 在上一行末插了语句结束符，
    `+ "下半句"` 被当成**一元加号作用在 String 上**。
    ⇒ 要么 `"上半句，" +`（`+` 留在行尾），要么用 `buildString`/三引号。
    ⚠️ 本仓大量注释与文案是长字符串拼接，**改文案时最容易撞上**。

64. 🔴 **`Modifier.fillMaxWidth().widthIn(max = X)` 写在同一个节点上 ⇒ `widthIn` 完全失效**（2026-10-08 坐实，PATCH-0038）。
    症状：失败页底部那颗「立即建立热点 + ADB（永久）」**通栏铺满**。像素实测（Pillow 扫主蓝像素聚类）：
    按钮 `x=26..1100`（宽 **1075px**），而内容列 `contentMaxWidth` ≈ 1840px、旁边「重试」按钮仅 69px。
    车主原话「**按钮尺寸过大，通栏铺满屏幕，页面比例不协调**」；`0.42f` → `0.30f` 连调两次**都看不出变化**。
    ⇒ 根因与取值无关。`javap -p -c` 反汇编 `foundation-layout` 的 `SizeNode.measure-3p2s80s`：
    ```
    targetConstraints = getTargetConstraints(density)   // widthIn → (min=0, max=X)
    wrapped = incomingConstraints.constrain(target)     // ← 把 target 反向 coerce 进 incoming
    ```
    `Constraints.constrain(other)` 形如 `other.minWidth.coerceIn(this.minWidth, this.maxWidth)`；
    而 `fillMaxWidth()` 已把传下来的约束**锁成 `min = max = 父宽`** ⇒ 内层 `max = X` 被
    `coerceIn(父宽, 父宽)` **拉回父宽**。**同轴上 `fillMaxWidth()` 之后写 `widthIn` 等于没写。**
    ⇒ 正确写法 = **外层铺满、里层收窄**（`Box` 给子项下发的约束会把 `minWidth` 放松回 0）：
    ```kotlin
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(Modifier.widthIn(max = X)) { content() }
    }
    ```
    ✅ **跨轴安全**：`fillMaxWidth().heightIn(…)` 不受影响（宽度锁死不改高度区间）——
    本仓 `CarScaffold.kt`、`UpdateDialog.kt` 就是跨轴写法，**无需改**。
    ⚠️ 一般规律：**同一轴上的"铺满 + 限制"是两个互斥约束，必须分层**；凡是"调了数值没反应"
    的布局问题，先怀疑**修饰符根本没生效**，再去调数值。

65. ⚠️ **`CarButtonVariant.Ghost` = Material3 `TextButton` ⇒ 渲染出来是"一行纯文字"，看不出能点**（2026-10-08 修，PATCH-0038）。
    车主截图反馈：「设置-连接-热点服务 →「立即自愈 ADB」**这个也改成按钮形式**」。
    查 `ActionButton.kt`：`Ghost -> TextButton`（无底色、无描边，只有 `primaryText` 颜色 + 圆角点击区），
    它被摆在旁边那颗 `Primary` 实底按钮的左边 ⇒ 视觉上是一句说明文字，不是控件。
    ⇒ 改用 `Secondary`（`OutlinedButton` + `colors.surface` **实底** + 极淡描边）= 看得出是按钮的次操作；
    **不要顺手改成 `Primary`**（同屏只允许一个主操作，否则用户分不清点哪个）。
    ⚠️ 同批把尺寸 `Regular`(56dp) → `Large`(68dp)：`Row` 默认 `verticalAlignment = Top`，
    两颗**实心**按钮差 12dp 就是两条参差的色块（Ghost 时代"文字 vs 色块"不明显，改实底后才暴露）。
    ⚠️ 选变体前先问：**"用户在车里一眼能看出这是按钮吗？"** 纯文字变体只适合"次要到可以不点"的动作。

66. 🔴 **反编译里的「id 表」只能回 smali 逐寄存器读；凭"字段顺序推断"必然抄错，而且"抄错不报错"**（2026-10-08，PATCH-0039）。
    仪表自绘导航的 `0x5202`（RouteGuidanceManeuverUpdate）id 表，DBPlay 早先版本是**推断**的：
    以为 `2` 是"机动后道路"、`12` 是"描述"。回 smali（`Iap2RouteState.smali:560-700` 的
    `forEachTlv` 段 + `1028-1210` 的 `Maneuver` 构造段）逐条核实后，真实表是
    **`1` index / `2` description / `3` type / `4` afterRoad / `8` drivingSide / `9` junctionType /
    `0xa` angles / `0xb` exitAngle / `0xd` exitInfo**。
    ⚠️ 后果**不报错、不崩溃**：`maneuverDescription` 恒为 `null`，于是原版 `classify()` 的
    **主判据（中文描述文本分支）永远走不到**，只剩数字码那一支 —— 表面"能用"，实际降级。
    ✅ 规矩：**任何 id / 字段号 / 枚举值，只要没在 smali 里指到那一行 `const`，就不许写进代码**；
    KDoc 里要写清"哪一行、哪个寄存器"。
    ⚠️ 与之配套：`0x5204` 的 id `1` 被读成"选中车道下标"（实为 **event id**），导致整组车道
    只留一条 —— 同样是"不报错的功能降级"。

67. ⚠️ **在 smali 里 grep 字段名会漏 —— 实例字段常以 `p0/p8/p9` 或 `getXxx()` 出现**（2026-10-08，PATCH-0039）。
    想判断 `leftHandTraffic` / `roundaboutExit` 是不是"死字段"时，用**小写字段名** grep
    `GeelyFactoryArrows.smali` 只命中 4 处（元数据字符串 + 构造参数），差点得出"原版从不读它们"的
    **错误结论**。实际 `GeelySelfDrawPainter.smali:156/170` 读的是 **`getRoundaboutExit()` /
    `getLeftHandTraffic()`**，`GeelyFactoryArrows.draw` 里用的是 **`p8`/`p9`**。
    ✅ 规矩：判"某字段有没有被消费"要**三种写法都搜**：小写名、`getXxx`、寄存器名（`p[0-9]+`）；
    或直接 `grep -rin` 不区分大小写。**否则会把活字段当死字段，得出反向结论。**

68. ⚠️ **`unsigned()` 与 `u32()` 不是一回事**（2026-10-08，PATCH-0039）。
    `unsigned()` = 吃掉**全部**字节再截 32 位；`u32()` = 只吃**前 4 字节**。
    两者只在"字段真的是 4 字节宽"时相等。原版 `RouteTlv` 两个读法都有：
    距离类字段用 `u32`（固定 4 字节），而 source/`guidanceState`/lane 相关用 `unsigned`。
    ⇒ 直译时**照抄原版用的是哪个**，别统一。
    ⚠️ 附带一个编译期坑：smali 的 `unsigned()==0L` 直译成 Kotlin 会 `Int == Long` 编译失败，
    要写 `tlv.unsigned() == 0`。

69. 🔴 **测试断言本身可能就是错值 —— "测试通过"不等于"实现正确"**（2026-10-08，PATCH-0039）。
    重写分类器后 `classifyByText("到达途经点")` 断言 `WAYPOINT` 失败。第一反应是"实现错了"，
    回 smali（`GeelySelfDrawContent$Companion.smali:456-514`）才发现：**途经点是第 3 段的
    *前置*判据**（还要求 `type ∈ {0,5,10,12,24,25,27}`），**第 5 段的文本兜底里根本没有它**
    （兜底只有 右前/左前/靠右/靠左/沿路字面量/隧道字面量）。**是测试写错了**。
    ✅ 规矩：断言失败先问"**这条断言本身有 smali 依据吗**"；没有依据的断言要**删掉重写**，
    不能为了让它变绿而改实现。同理：`type=13` 的期望值曾错写成 `STRAIGHT`（实为 `KEEP_LEFT`）。
    ⚠️ 更早一次同类教训：为了"断言 0x1b 不是出环岛"写出一串 `t(0x1B + 1 - 1 - 1 + 1).let{…}`
    的笔误表达式 —— **测试代码也要能被读**，写不清就说明自己没想清。

70. ⚠️ **同名不同义的类型跨模块撞车**（2026-10-08，PATCH-0039）。
    `CarLaneGuidance` 这个名字在**两个模块各有一个**：
    `:shared`（`com.shilapi.xcertplay.iap2.message`）是**单条车道**（`index/angles/highlightAngle/status`），
    `:car:api`（`com.dbtool.carplay.api.selfdraw`）是**一整组**（`laneCount/lanes/instruction/eventId`）。
    ⇒ 在 `:shared` 里写"车道组"时用契约层的名字会**编译不过**（参数名对不上）。
    ✅ 解法：`:shared` 侧用**私有承载类型**（`private data class LaneSample`），
    转换放在 `:car:core-bridge`（那里两个名字都能看到，用 `import ... as CoreLane` 消歧）。
    ⚠️ 一般规律：跨模块**重名**类型是隐雷，`import as` 别名 + 私有中间类型是标准解法。

71. 🔴 **`Iap2LaneStore.current()` —— 车道不是"收到就画"，必须手机点名**（2026-10-08，PATCH-0039）。
    原版车道显示有一道**闸门**（`Iap2LaneStore` 全文已读）：
    ```kotlin
    fun current() = if (showing) events[selected] else null
    ```
    - `events: LinkedHashMap<Int, GeelyLaneGuidance>`（**按 event id** 存，上限 8，
      淘汰"最旧且**不是** selected"的那个）；
    - `0x5201` id **`0x10`** = 选中哪个 event（值 **`0xffff`** = 无选中）；
    - `0x5201` id **`0x12`** = 是否显示（`!= 0`）；
    - `select(index, visible)` **只覆盖给了值的那个字段**；`clear()` 把三个都清掉。
    ⚠️ 含义：**只收 `0x5204` 不画**；手机必须先"送组 + 点名 + 要求显示"。
    DBPlay 原先没有这道闸门 ⇒ 会画出手机没要求显示的车道组。
    ⚠️ 注意 `0x5204` 的 id `1` 是 **event id**，与 `0x10` 的"选中值"配对比较 ——
    别再把 id 1 当成"选中下标"。

72. 🔴 **Kotlin 字符串模板里 `$var` 后面紧跟汉字 ⇒ 编译不过**（2026-10-08，PATCH-0040）。
    汉字是 Kotlin 的**合法标识符字符**，所以 `"车机自带热点$named现在是关闭状态…"`
    会被解析成变量 `named现在是关闭状态`：
    ```
    e: CarManualHotspotPrecheck.kt:97:24 Unresolved reference 'named现在是关闭状态'
    ```
    ✅ 模板插值后面紧跟汉字/日文/任何标识符字符时，**必须写 `${var}`**。
    ⚠️ 这条在**中文文案**工程里极易踩（本项目一律中文 UI）。改完可以这样扫一遍：
    `grep -rnP '\$[A-Za-z_][A-Za-z0-9_]*[\x{4e00}-\x{9fff}]' --include=*.kt .`
    （注意 `grep -P` 的 `\x{4e00}` 需要 PCRE；Git Bash 自带 grep 支持 `-P`）

73. 🔴 **共用上游类的重构不能整段搬 —— 先查映射，再决定改哪一层**（2026-10-08，PATCH-0040）。
    从 DiPlay 移植热点相关代码时，`CarPlayConfigBuilder.toUpstream()` 里
    **`MANUAL` / `ADB_HOSTAPD` / `AUTO` 三者全部映射到上游 `WirelessHotspotMode.MANUAL`**
    ⇒ 「自建热点」与「复用车机热点」**共用同一个上游 `ManualHotspotManager`**。
    所以 DiPlay 对那个类的整段重构（三拆成 `ManualHotspotInterfaces` /
    `ManualHotspotReadiness` / `HotspotAddressPolicy`）**照搬就会伤到自建热点**。
    ✅ 正确做法：先 `grep` 上游枚举的**映射表**，确认"要改的那个类还有谁在用"，
    再决定"改上游"还是"只在二开层加一层"。
    ⚠️ 附带一条**研究方法**：DiPlay 里**没有** DBPlay 的「复用车机热点」这个名字。
    跨工程移植时**不许按名字找代码**，要按**机制**对应（是否 `startSoftAp`、
    凭据从哪来、谁通告给 iPhone）。DBPlay 的对应关系：
    `MANUAL`↔DiPlay `MANUAL`(*Built-in car hotspot*)、`SAME_LAN`↔DiPlay `EXISTING_WIFI`、
    `ADB_HOSTAPD`↔DiPlay 无直接对应。**Wi-Fi Direct 不是「复用车机热点」**。

74. ⚠️ **加"放宽门"后旧测试挂了 —— 先判夹具是否失真，别急着回退实现**（2026-10-08，PATCH-0040）。
    给 `CarPlayRuntimeConfig` 的 `SAME_LAN` 校验加 `transport == WIRELESS` 门后，
    `SameLanRuntimeConfigTest` 6 条全挂。**真因是夹具**：它用默认 `transport = WIRED`
    去断言"无线侧校验"，而真机上 SAME_LAN 只可能出现在无线会话
    （`hotspotPlan = if (current.isWireless) … else null`）。
    ✅ 判定顺序：① 改动是否**只放宽不收紧**（是）→ ② 挂掉的用例里那个组合**在真机上可能吗**
    （不可能）→ ③ 改夹具，并把"放宽后应成立"的那条不变量**另立用例**钉住
    （本次落到 `ManualHotspotConfigTest.wiredSessionIgnoresAnUnfinishedSameLanSelection`）。
    🔴 **不许**为了让旧断言过而把门去掉 —— 那等于放弃修复。

75. ⚠️ **断言要钉住"区别点"，不是"共同点"**（2026-10-08，PATCH-0040）。
    想验证"没填 SSID 时文案里不插名字"，写成 `!message.contains("「")` 是**恒真**的
    —— 文案本身就有「个人热点」「自建热点」两处引号。必须钉住差异位置：
    `message.startsWith("车机自带热点现在是关闭状态")`，再补一条
    `assertEquals(unnamed, blank)` 把"空白 SSID 与不填等价"也钉死。
    ⚠️ 一般规律：写 `assertFalse(x.contains(A))` 之前，先确认 `A` 在**对照样本**里不存在。

76. 🔴 **`CarSettingRow` 的 `description` 是 `maxLines = 3`，超了静默截断**（2026-10-08，PATCH-0041）。
    `SettingItem.kt:115` 那个 `maxLines = 3` 是**唯一的**限制点，而
    `CarSettingSwitch` / `CarSettingAction` / `CarSettingInfo` **全都转发到 `CarSettingRow`**
    ⇒ 所有开关/按钮/只读行的副标题都被 3 行卡住，**且截断处不补省略号**
    （观感是"话没说完"，不是"被截了"）。
    `CarSettingChoice` / `CarSettingSlider` / `CarSettingText` / `CarSettingNumberGroup`
    **没有** `maxLines`（不限行）。
    ✅ 写副标题的纪律：**只说"这个开关做什么"**（开/关分别会发生什么），
    删掉"这个功能是什么"的定义句与实现细节。必留的是：必填/可选、取值范围、
    出厂默认值、会导致失败的常见填错、去哪里改。

77. 🔴 **改错误文案前先查两个字面匹配依赖**（2026-10-08，PATCH-0041）。
    错误页/失败页的文案不是"随便改"的，有两处**靠字符串匹配**吃饭：
    ① **`CarErrorTextTest`** 钉住子串（`系统热点` / `不会回调` / `ADB 独立热点` /
    `残留` / `本进程` / `无法接管车机自带热点`），删词即挂；
    ② 🔴 **`CarPlayScreenState.NEED_ADB_MARKERS`**（`提权探测` / `adb root` /
    `连不上本机 adb` / `ADB 没开` / `ADB 调试` / `既不是 root 也没有 su`）——
    首页失败页那颗「立即建立热点 + ADB」按钮的**显隐**完全靠它，
    匹配不到就**静默少一个按钮**，不报错、不崩溃。
    实际命中的是**外层** `CarHotspotUnavailableException` 文案
    `自建热点未建立（第 N 步「提权探测（adb root → shell → root）」失败）`，
    而步骤标题在 `AdbShellSession.kt:225` ⇒ **改外层文案时只要不碰 `$fallbackStepHint` 就安全**。
    ✅ 纪律：动失败文案前先 `grep` 这几个标记位在不在新文案里。

78. 🔴 **「默认开启全屏」不能照做 —— 本车 ROM 拒绝隐藏状态栏**（2026-10-08）。
    车主提"设置→窗口→全屏默认开启"时**先别改**：本车（CS11 / Flyme Auto / Android 9）
    拒绝 `insets.hide`，实证 `StatusBarWindowView{... 0,0-1920,72}` 一直在、
    `vsysui=` 带 `LAYOUT_FULLSCREEN` 却没有 `HIDE_NAVIGATION` 生效。
    而「全屏」= 请求隐藏两条栏 **且** 画面不再避让（`CarPlayApp.kt:187` 的 `barsToIgnore`
    变成 `statusBars ∪ navigationBars`）⇒ 净效果 = **画面顶格 + 状态栏遮住顶部 72px**，
    正是 2026-10-06 车主实车看过并**否决**的组合（"状态栏压住画面顶部不可接受"），
    那次才定案 A（避让：画面砍 72px → 协商 1920x1008 + 黑边）。
    ✅ 纪律：**在本项目里，"全屏"不等于"更大的画面"，等于"画面被状态栏压住"**。
    遇到这类需求先问清"你要的是消除黑边，还是真全屏"；换车机或 ROM 更新后此结论需重测。

79. 🔴 **`switchNaviMode` 的参数不是"猜"出来的 —— 1=关、3=全屏地图，照抄不许改**（2026-10-09，仪表白屏）。
    吉利仪表"抢屏"靠反射 `DimMenuInteraction.switchNaviMode(int)`。**原版** smali 实证
    （`GeelyDimModeController.smali`）：`enterFullNavi()` → **`const/4 v0, 0x3`**、
    `exitFullNavi()` → **`const/4 v0, 0x1`**。
    我们 PATCH-0046 移植时写成了 `enter=1` / `exit=0` —— **反的**，且 `0` 根本不在车机值域里。
    实车铁证（`日志/1791510147443_*/logcat_app.txt`）：
    ```
    09:40:51.276  DimMenuInteraction: switchNaviMode naviMode:1
    09:40:51.276  DimMenuInteraction: switchNaviMode    mode:NAVI_MODE_OFF   ← 车机亲口说这是"关"
    09:40:51.277  DIMProtocolManager: sendMessageToDIM  opcode:14 vec_data:[2]
    ```
    ⇒ 我们想"抢屏"实际是"把全屏导航关掉"= 主动让屏 ⇒ 仪表立刻被原厂收回 ⇒ 白屏。
    ⚠️ **`Cluster: 仪表抢屏 entered=true` 是假成功**：反射返回 true 只说明"调用没抛异常"，
    **参数错照样 true**。判"抢到没"要看车机侧 `switchNaviMode naviMode:N` / `onChangeNaviMode:N`。
    ✅ 纪律：**跨工程移植带魔法数的反射调用，必须逐寄存器读原版 smali 的 `const` 值**，
    不许按字段名/常识推断语义（本条与 §66「反编译 id 表只能回 smali 逐寄存器读」同源）。

80. 🔴 **改「被收回」监听串 = 改去抖对象的语义，必须连参数一起改**（2026-10-09，仪表白屏）。
    原版 `GeelyDimModeObserver` 盯的 logcat 串是 **`"switchNaviMode naviMode:1"`**
    （`GeelyDimModeObserver.smali` 第 264 行），**不是** `"onModeOff"`
    （`onModeOff` 是它的 Kotlin **字段名**）。我们 PATCH-0046 移植时把字段名当成了日志串 ⇒ 永不命中。
    ⚠️ **但别只改串**：我方 `enter` 若按 §79 改成拨 **3**，打的是 `naviMode:3`，**不命中**该串；
    只有我方主动 `exit`（拨 **1**）才命中 ⇒ `markOwnModeOff()` 去抖**只服务 exit**。
    若参数不改、只把串改成 `naviMode:1`，我方每次"抢屏"(其实是拨1)都会被自己判成"被收回"
    ⇒ **重开风暴**。原版去抖窗口 = `0x5dc` = **1500ms**；logcat 行参数 `-T 1 -v raw DimMenuInteraction:D *:S`
    （`*:S` 在**最后**）。✅ 纪律：**改匹配串前先问"这条串谁会产生"**——自己产生的串不能当外部事件。

81. 🔴 **原版有 `modePoll` 1500ms 反射轮询，我们完全没有 —— 别只靠 logcat 观察器**（2026-10-09）。
    原版 `GeelyClusterSurfaceOwner$modePoll$1.smali`：每 1500ms 反射读 `dim.currentNaviMode()`，
    若 `isFullMapActive() && currentNaviMode()==1` ⇒ `onExternalModeOff()`（判定"被外部拨回"）。
    配套还有 `GeelyClusterModeState` 状态机（`enterIfReady` 需
    `enabled && (routeActive||manualCruise) && displayAvailable && firstFrameReady && !modeActive && !suppressedForRoute`；
    `onEnterFailed()` 置 `suppressedForRoute=true` 防重试风暴）。
    DBPlay 侧 `readNaviMode()` **已实现但从未被调用**，状态机**完全没有**（无状态直接调）。
    ✅ 纪律：**logcat 观察器依赖车机"肯打日志"（可能被限流/改版），反射轮询是双保险**；
    移植"被收回检测"这类能力时，**两条都要**，别只抄看起来简单的那条。

82. 🔴 **「复用车机热点」时上游是"猜网卡"，不是"读车机热点"——名字对不上就会通告一个到不了的地址**（2026-10-09）。
    `ManualHotspotManager.kt:106` 的复用判据是
    `readApConfiguration()?.takeIf { it.ssid == expectedSsid }` ——
    **只有系统配置 SSID 与我们打算用的 SSID 完全相等**才取它的信道/频段/安全。
    名字不等 ⇒ 返回 `null` ⇒ `validateApConfiguration(null)` **立刻 return，整段校验跳过**
    ⇒ 信道/频段读不到（日志 `band=Auto channel=0 frequency=unknownMHz` 就是这个 null 的后果）
    ⇒ 上游退化成 `findLocalHotspotInterface()` 在网卡列表里 `maxByOrNull` **自己猜一张**。
    ⚠️ 本车（CS11）候选只剩 `wlan0` 与 `p2p0`（`eth/usb/rmnet` 都被排除表挡掉），
    而 `wlan0` 上躺的是**我们自己上一次自建留下的地址**（`192.168.176.1`，
    网段会漂移：自建时是 `192.168.175.1`）⇒ 把**与 iPhone 要连的网无关的地址**通告出去
    ⇒ iPhone 拿到 SSID 却到不了 7000 端口 ⇒ 40s `attach timed out` ×2 ⇒ `bring-up failed`。
    ⚠️ **同一台车有三个"热点名"是常态**：网卡实际广播（`iw dev` → `ssid`）、
    车机 tcam 真配置（`/data/misc/wifi/Tcamsoftap.conf`）、旧模板（`/data/softap.conf` 的 `ssid=car`）
    —— **三者可以全不相等，且都不是设置页里填的那个**。判"车机热点叫什么"**只认 `iw dev`**，
    别信任何 `.conf`（磁盘上的多半是过期模板；探测层自己也标了 warning）。
    ✅ 纪律：**"复用"的定义必须是"找到正在承载目标 SSID 的那张网卡，用它的地址"**，
    不是"让上游去猜一张网卡"。复用时通告的地址若 ≠ 探测到的真实地址，**必须报错、不许静默发**。
    📌 另注：`PATCH-0047`（band→AUTO）只解决了"上游抛频段异常"，
    **反而让 `validateApConfiguration` 更容易整段跳过**（AUTO ⇒ 频段永不报错），
    使这个"猜网卡"问题**更安静**。修一处不等于修完整条链。

83. 🔴 **DBApi 后台：写操作要 `xxx.manage` 而不是 `xxx.view`，且所有 POST 必须带 CSRF 头**（2026-10-09，DBApi 工程非本仓库）。
    `dbapi/interfaces/rest/permissions.py` 第 99 行的推导是 **`GET → <module>.view`，其余方法 → `<module>.manage`**
    ⇒ session 里只塞 `app_update.view` 会让**所有 POST 返回 403**
    （页面路径返纯文本 `无权限访问`，`/api/*` 返 JSON `FORBIDDEN` —— **两种响应形状不同，别只看一种就下结论**）。
    同时 `dbapi/security.py` 第 58 行要求所有写请求带 `X-CSRF-Token` 头或 `_csrf_token` 表单字段
    ⇒ **Flask test client 也不会自动带**，必须先在 `session_transaction()` 里种 `csrf_token`，再 `post(..., headers={'X-CSRF-Token': ...})`。
    ⚠️ 顺序也重要：**403 在 CSRF 之前**（权限守卫先注册），所以先修权限才看得到 CSRF 报错 —— 一次只能排除一层。
    📌 附：**本地 curl 访问 `127.0.0.1` 会走系统代理 ⇒ 502**，urllib 同理（要 `ProxyHandler({})`）。
    **能用 Flask test client 就别用 curl**（无代理、无端口清理问题、后台进程不会在工具调用间被回收）。

84. 🔴 **"上次批量"类功能别用秒级时间戳排序，也别依赖文件的物理顺序**（2026-10-09，DBApi）。
    批次记录写的是 `'%Y-%m-%d %H:%M:%S'`（**秒级**）⇒ 管理员在同一秒内连点两次，
    `created_at` **完全相同**，只按它排序时"上次批量"会指向**错误的那一批**（⇒ 推错版本，是看得见的错）。
    同理 `datetime.isoformat()` **带不带小数位取决于该字段有没有微秒**
    （`'...:05'` vs `'...:05.123456'`）⇒ **直接比字符串时短的那个反而更小**，排序结果错。
    ✅ 两条纪律：① 排序键用 `(created_at 归一化, 显式单调序号 seq, 数组原顺序)`；
    ② 归一化时**给缺小数位的补 `.000000`** 再比。
    ⚠️ 别因为"手工只在测试里写过"就以为顺序可靠 —— 只要文件可被编辑/跨机器产生，物理顺序就不等于时间顺序。

85. 🔴 **DBApi 部署：`DEPLOY_FILES` 是白名单，不在名单里 = 改了也传不上去（静默！）**（2026-10-09）。
    `tools/remote_deploy.py` 的 `DEPLOY_FILES` 是**逐条显式列举**的，不是遍历目录。
    改了一个不在名单里的文件再跑 `upload`，脚本会**兴高采烈地打印 16 行 `[ok] 上传 xxx`**
    —— 全是你没改的文件 —— 而你的改动**一个字节都没上去**，且**不报任何错**。
    ✅ 纪律：**`upload` 之前先 `grep 你要改的文件名 tools/remote_deploy.py`**，没有就先加进名单。
    📌 顺带两条：
    - `DEPLOY_DENYLIST` 里的 `data/app_update/*.json` 是**生产侧发布状态**，本地那份只是历史快照，
      误传会让版本门禁**回退**（放行一批本该拦下的老客户端）。发版走 `release` 子命令，别手填后台再 upload。
    - `upload` 是"名单全量覆盖"而非"只传 diff" ⇒ 每次都会把 14 个历史文件重传一遍并产生 `.bak.`。
      想少传就自己用 SFTP 按需传（但**已在名单里的文件**每次都会被覆盖，注意本地版本别落后）。

86. 🔴 **`internal` 类型不能出现在 public 签名上 —— 连"返回一个含 internal 的 data class"也会拦**（2026-10-09）。
    `CarAppServices.onHotspotModeChanged(…): CarHotspotModeInit.Result` 报
    `e: 'public' function exposes its 'internal' return type containing declaration 'CarHotspotModeInit'`。
    ⚠️ 与 §58（**`private val` 构造参数也算**）是**同一条规则的两个面**：只要 `internal` 类型
    **出现在 public 函数的签名里**（参数、返回、泛型实参、嵌套 data class 的宿主），就编译不过。
    ✅ 修法三选一：① 把那个类型升为 public（本轮用的，最省事，因为本类只在 core-bridge 内部 + 经 `CarAppServices` 用）；
    ② 把 public 函数降为 internal（若它本来就只被同模块用）；③ 加一层 public 的"投影类型"。
    📌 **为什么以前没踩**：本工程 `:car:api` 的契约类基本都是 public，而 `:car:core-bridge` 里的
    工具类多是 internal **且不外露** —— 一旦某个 internal 工具类的结果要经 `CarAppServices` 递给 `:car:app`，就会撞上。

87. 🔴 **Kotlin 字符串里的 ASCII `"` 会被当字符串结束符 —— 中文里的强调引号一律用「」**（2026-10-09）。
    写 `assertTrue("…这是"自建残留"的唯一清理点。"， …)` ⇒ 字符串在第二个 `"` 处**提前结束**，
    后面的汉字变成**裸标识符** ⇒ 报错形如
    `e: Unresolved reference '×Ô½¨²ÐÁô'`（**GBK 乱码形**）+ `e: Literals must be surrounded by whitespace`。
    ⚠️ 症状**很有欺骗性**：报错里是一串乱码标识符，第一眼像文件编码坏了，其实是**引号没转义/串了**。
    ✅ 纪律：**中文文本里的引号只写 `「」`（或 `『』`）**，永远不要在**给 Kotlin/Java/JSON 当字面量的**
    中文串里写 ASCII `"`；如果要嵌 ASCII 引号，用 `\"` 或 `"""…"""`。
    📌 批量排查法（Git Bash 可用）：
    `python -c "import io,re; t=io.open('FILE',encoding='utf-8').read(); [print(FILE, t[:m.start()].count(chr(10))+1, m.group()) for m in re.finditer(r'[\u4e00-\u9fff]\"[\u4e00-\u9fff]', t)]"`
    —— 命中 `X"Y`（两侧是汉字）的就是可疑点；**注释里的不算**（但要逐行确认那行不是代码）。

88. 🔴 **`<template x-show="...">` 在 Alpine 3 里无效 —— 别以为省一次数组重算是优化**（2026-10-09，DBApi 线上事故）。
    现象：**点了没反应**。`<template>` **不渲染实体元素**，`x-show` 挂上去**没有可见宿主**，
    它包住的 `x-for` 就卡在"未隐藏也不可见"的中间态 ⇒ 列表**永远不显示**。
    ⚠️ 具体那次：为了省一次 `visibleCandidates()` 数组重算，我把主列表 + 历史车写在
    同一个 `<template x-show="!candidatesLoading">` 里，用 `visibleCandidates()` 混合输出
    ⇒ `legacyOpen = true` 也不刷新。**纯 JS 断言全过**（因为逻辑本身没错），错在 DOM 层。
    ✅ 两条纪律：
    - **`x-show` 只挂在真实渲染元素上**（`div/li/tr/label/section/…`），**永远别挂 `<template>`**。
      Alpine 的官方写法是 `<template x-if>`（**不是 `x-show`**）—— 要条件渲染整段结构用 `x-if`，
      要显隐用 `x-show` + 真元素。
    - **列表拆成多段独立 `x-for`**（主列表一段、附加列表一段各自 `x-show` 门控），
      比"混合成一个数组再过滤"更抗故障：一段坏不影响另一段，而且 `x-show` 换来的
      是**每次按键都重算数组**的反面 —— 本来就是白省。

89. 🔴 **标签闭合错误**不报任何错**，只会让浏览器"把后面的 DOM 整段挪走"**（2026-10-09，DBApi 线上事故）。
    现象和 §88 一模一样：**点了没反应**。真因是模板里**多了一个 `</div>`** ⇒ `<section>` 提前收口，
    多出的 `</div>` 落到 `x-data` 作用域外 ⇒ Alpine 找不到 owner，所有 `@click` 静默失效。
    ⚠️ **用正则数 `<div`/`</div>` 平衡是不可靠的**：多行标签、注释里的 `<div>`、属性值里的
    `<div`（模板字符串）都会骗你 —— 我第一版就是这么被骗过去的（数出来"平衡"）。
    ✅ 唯一可靠做法：**用带栈的 HTML 解析器**（Python `html.parser.HTMLParser`）解析
    **去掉注释/jinja 后的 HTML**，断言"EOF 时栈为空 + 无 mismatch"。片段：
    ```python
    from html.parser import HTMLParser
    VOID={'br','hr','img','input','meta','link','source','area','base','col','embed','param','track','wbr'}
    class P(HTMLParser):
        def __init__(self): super().__init__(convert_charrefs=True); self.stack=[]; self.err=[]
        def handle_starttag(s,t,a): (t not in VOID) and s.stack.append((t,s.getpos()))
        def handle_endtag(s,t):
            if t in VOID: return
            if s.stack and s.stack[-1][0]==t: s.stack.pop(); return
            s.err.append(('mismatch',t,s.getpos(),s.stack[-4:]))
            for i in range(len(s.stack)-1,-1,-1):
                if s.stack[i][0]==t: del s.stack[i:]; return
    ```
    📌 编辑大段 HTML 时，**改完立刻跑一次**；这比盯着 diff 看可靠一万倍。

90. 🔴 **grid 兄弟元素的 `sticky` 会把该 item 变成"吸附包含块"，从而裁切兄弟列**（2026-10-09，DBApi）。
    DBApi 后台是 `grid lg:grid-cols-12`，左栏产品列表是 `sticky top-4`。浏览器对
    grid item 上的 `position: sticky` 有实测副作用：**它成为吸附包含块（sticky containing block）**，
    导致右栏（当时含设备选择器/候选列表/历史车折叠条）**被裁切到左栏高度**。
    ⚠️ 症状与 §88/§89 同源（"下方空、只剩折叠条"），**但成因是 CSS 布局而非 Alpine** ——
    三条坑叠在一起时极易误判（我先修了 §88，才挖到这条）。
    ✅ 修法：给受影响的子树加 **`contain: layout paint`**（CSS 规范：`contain` 使元素成为吸附包含块，
    后代改为按"视口所在盒"吸附，裁切随之消失）。写成工具类 `.picker-scope { contain: layout paint; }` 即可。
    📌 排查口诀：**"某一列内容被截断/另一半空白" + 兄弟列有 `sticky` ⇒ 先怀疑吸附包含块**，
    别上来就查 JS。

91. 🔴 **`HttpURLConnection` 的 `instanceFollowRedirects=true` **不跟跨协议跳转**（http→https）**（2026-10-09，线上事故）。
    现象：车机报「下载失败：服务端返回 HTTP 301」，而代码里**明明写了** `instanceFollowRedirects = true`。
    🔴 真相：该自动跟随**只在同协议内生效** —— `http→http` / `https→https` 会跟，
    **`http→https`（跨协议）默认不跟**，`getInstanceFollowRedirects()` 返回 true 也一样，把 301 原样抛回。
    ✅ 修法：**自己读 `Location` 手动跳**（`CarApkDownloader.openWithRedirects()`），覆盖 301/302/303/307/308，
    限跳转次数防环；相对 `Location` 用 `java.net.URI.resolve()` 解析。
    ⚠️ **不要把 `instanceFollowRedirects` 设成 `false`** —— 那会把同协议跳转也一起关掉。
    📌 一句话记住：**"我设了 followRedirects" ≠ "跳转会跟"**，跨协议是例外。

92. 🔴 **下载/回调地址存明文 `http://` + 服务端强制 https ⇒ 301 打死客户端**（2026-10-09）。
    既然 §91 说客户端不跟跨协议跳转，那么**存进配置里的 URL 就绝不能是 `http://`**。
    ✅ 三层防（本次全上）：① 客户端**自建重定向跟随**（§91，根治）；
    ② 服务端**入库前规范化** `normalize_download_url()`；③ 前端**提交前规范化** `normalizeUrl()`。
    ⚠️ **规范化必须放过内网/本机地址**（`10./127./192.168./172.16-31./169.254./localhost/.local/.lan`）——
    它们**没有 https 证书**，强行升级会让地址直接失效。判私网要用"逐段数值比较"（`172.16-31` 有上界），
    别用 `startswith('172.')` 那种会把 `172.32.x` 也误判的写法。
    📌 **排查口诀**：下载类故障先问三句 —— "地址是 http 还是 https？""服务端会 301 吗？""客户端跟不跟？"
    📌 别假设"脚本发的版一定对"：`remote_deploy.py release` 默认 `https://p.sosun.cc`，
    但**后台手工填的表单不设防** —— 数据是"脚本 + 手工"两条路进来的，**两道都要堵**。

93. 🔴 **`apps.sosun.cc` 与 `p.sosun.cc` 是两台不同的机器，别混用**（2026-10-09）。
    `apps.sosun.cc` → **39.108.105.65**（**APK 商店**服务器，APK 真正存放处，走 CDN/独立站点）；
    `p.sosun.cc` → **42.193.230.104**（DBApi 后台 + API）。
    后果：把 APK 的 `download_url` 写成 `https://p.sosun.cc/static/downloads/xxx.apk` 会 **404**
    （那个目录下只有老的 `DBPlay-0.0.x` 几个包）。
    ✅ 发版认准：**APK 直链走 `apps.sosun.cc`，接口/后台走 `p.sosun.cc`**。

94. 🔴 **移植"同屏 ⇒ 什么都不做"这行时，绝不能实现成"同屏 ⇒ 复用并 resurfaces"**（2026-10-09，仪表白屏，PATCH-0052）。
    反编译原版 `GeelyClusterSurfaceOwner.onDisplayChanged` 的语义是：**同屏 ⇒ 直接 `return-void`（什么都不做）**；
    要动就 `removePresentation()`（dismiss + `presentation`/`surface`/`displayId` **统统置空**）→ 新建 → **每次 `show()`**。
    我们曾把这行"实现得更周到"——同屏时**复用旧窗口、把旧 Surface 再喂一次** —— 结果：
    **对端断开重连**时（App 没退、窗口没销毁、`stopCluster()` 不触发）把上一会话作废的 Surface 又交给 ALT(111) ⇒ **白屏**。
    ⚠️ **"什么都不做"与"复用旧对象再喂一次"在跨会话场景下是两个世界**；看着"多做了一步更稳妥"，实际是引入 bug。
    ⚠️ **判据永远追不上"通道还在但内容已死"的各种姿势**（PATCH-0049 只挡住"纹理被系统回收"，
    挡不住"对端断流、纹理还在但没帧了"）。**要从生命周期对齐上根治：窗口生命周期必须 ≤ 会话/通道生命周期。**
    📌 移植口诀：**先逐句核对原版的"不做"到底是"真不做事"还是"重建"，别自行加戏。**

95. 🔴 **窗口/Presentation 之类的"长生命周期壳子"会跨会话存活，别拿它的状态当会话状态**（2026-10-09）。
    真车日志铁证：三会话里 `MainActivity`/`DecorView`/`ViewRootImpl` **全程同一个** ⇒ App 未退出；
    副屏 `Presentation` 窗口只建了一次，后两次会话都"复用"。而**对端断开**（`AirPlay session ended`）**不会**触发 App 退出类清理
    （`stopCluster()` 唯一触发点是 MainActivity 退出）。
    ✅ 排查三步：① 数"建窗"日志条数（≠会话数 = 有复用）；② 看 `SurfaceTexture-0-15001-N` 索引，
    **副屏是 `-1`**（`-0`/`-2`/`-3` 都是主屏），纹理销毁才会消失；③ 比对宿主 `ViewRootImpl` 对象是否跨会话同一。
    📌 **"窗口对象还在 + `surface.isValid == true`" 完全不等于 "画面能出来"。**

96. 🔴 **长壳子的生命周期必须挂在"会话事件"上，不能挂在"另一个也可能跨会话存活的对象的回调"上**（2026-10-09，PATCH-0058）。
    副屏 `Presentation` 原来的启动时机是**主屏 `onVideoSurfaceAvailable()`** —— 看着合理
    （"主屏 Surface 好了，副屏也一起挂上"），但主屏 View/Surface **同样跨断连重连存活**，
    于是新会话不一定再触发一次该回调 ⇒ 旧窗口原地续命。
    ✅ 修法：**用语义最强、最直接的那个事件**（这里 = `CarSessionEvent.SessionStarted`）
    驱动建窗，用 `SessionEnded` 驱动拆窗；远端断开走的正是 `onSessionEnded`，
    **不经过** App 的 `stop()`/`stopCluster()`（那是 MainActivity 退出的路径）。
    ⚠️ **PATCH-0052 那种"下次 `start()` 时重建"的修法有前提**：得先有人按会话生命周期
    真的调 `start()`/`stop()`。**修内部实现前先问一句"这个方法谁在什么时机调"。**
    📌 判据：**数建窗日志条数 vs 会话数**，不相等就说明时机挂错了对象。

97. 🔴 **旧会话的迟到回调必须用「身份 CAS」或「世代号」丢弃，不能靠到达顺序**（2026-10-09，PATCH-0058）。
    两处一起上：
    - `CarPlaySessionBridge.onSessionEnded()`：`AtomicReference.compareAndSet(session, null)`
      的**返回值**才是"这条结束回调属于当前会话"的判据；过期回调只记日志、**不 emit 事件**
      （否则旧会话的 `SessionEnded` 会把新会话刚建好的副屏拆掉）。
    - `GeelyClusterPresenter`：每次 attach/stop/invalidation 递增 `presentationGeneration`，
      Surface / 首帧 / invalidation 回调都先过闸门 `!stopped && callbackGeneration == currentGeneration`
      —— 旧 Presentation 迟到的 `publish(null)` 不会清掉新窗口刚绑定的 Surface。
    ⚠️ **同一个坑的通用形态**："同一份状态有两个写入者时，必须由**结构**保证互斥，
    不能靠调用时序"（同 §61）。**"通常顺序是对的"不是保证，重连时就是反的。**
    📌 口诀：**凡是"我发起的动作"引发的回调，都要能认出来是不是自己这一次的。**

98. 🔴 **PATCH 编号必须 `grep` 台账当场确认，不能凭"上一个号 +1"**（2026-10-09 实撞）。
    同一天里**两个会话并行改同一个仓库**时，双方都从台账尾部取号 ⇒ 撞号。
    本次实际发生：我按 `PATCH-0058` 的下一个号写了 `PATCH-0059`，而并行会话
    已经把 `PATCH-0059` 给了 P2P 热点（汇总表第 55 行 + 正文各一处）⇒
    台账里出现**两节同名 PATCH-0059**，只有 grep 才能发现。
    ✅ 取号前固定三步：① `grep -n "PATCH-00" PATCHES.md | tail`；
    ② `grep -c "PATCH-<候选号>" PATCHES.md`（应为 0）；③ 写完再 grep 一次全文。
    ⚠️ **撞号后由"后写的那个"改号**（别去改对方正在写的条目），并同步改掉
    源码注释里的编号引用 —— 编号散落在注释里，只改台账等于没改。

99. 🔴 **工作区有并行写入者时，`git add -- <file>` 仍按整文件暂存**（2026-10-09）。
    本次实际发生两次：`CarPlaySessionBridge.kt` 被并行会话同时编辑，
    提交时连带带进了对方的 4 行片段（`sessionStartedAdbHotspot` 字段 + 两处守卫）。
    ✅ 判据：`git status --short` **两次之间文件集合变了** ⇒ 有第三方在写。
    此时要么只提"自己确定没被别人碰过"的文件，要么 `git add -p` 逐块选。
    ⚠️ **不要用 `git add -A` / `git commit -a`** —— 那等于把别人的半成品一起提交，
    而半成品常常**编译不过**（本次并行会话的 core-bridge 改动就让 `:car:app` 全线
    `Unresolved reference`，看着像自己改坏了）。
    📌 排查"我是不是改坏了"前，先 `git stash list` / 看 `git status` 是否混入他人文件。

101. 🔴 **轻量迁移「加列」也有多 worker 竞态：MySQL 1060 必须当良性吞掉**（2026-10-11 实撞）。
    是 §60（`create_all` 撞 1050）的**同一类问题的另一侧**，但当时只有 1050 有兜底。
    现场：部署 `app_update_targets.auto_update` 后日志刷
    `[数据库迁移失败] ... (1060, "Duplicate column name 'auto_update'")` —— **列其实已经加好了**。
    机理：gunicorn 多 worker 同时启动，**每个 worker 各有一份 `inspector` 快照**；
    A 先 `ADD COLUMN` 成功，B 的快照里仍然没有这一列 ⇒ B 的 `ALTER` 吃 1060。
    ✅ 危害**不在功能**（列是对的）**在这条日志本身**：它把"真失败"淹没在噪音里。
    ✅ 修法：`_is_column_already_exists(exc)` 判 1060 / `duplicate column`，良性就降级成
    一行"其他 worker 已加，忽略"（对齐 `_is_table_already_exists`）。
    ⚠️ 光靠 `if col not in inspector.get_columns(tbl)` **挡不住** —— 快照是进程内的、
    跨进程无效。**任何 `ADD COLUMN` 迁移都要配 1060 兜底**。
    📌 `admin_users` 那处老迁移（nickname/avatar/role_id）有同样缺陷，只是那几列早存在、不触发。

102. 🔴 **DBApi 后台写接口有全局 CSRF，用 test client 必须自己塞 token**（2026-10-11）。
    `dbapi/security.py::register_csrf_protection` 对写请求校验
    `X-CSRF-Token` 头（或 `_csrf_token` 表单字段）**等于 `session['csrf_token']`**，
    不等就 400 `CSRF_FAILED` —— 表现是"接口 400 但看不出为什么"。
    ✅ 正确姿势：`with client.session_transaction() as s: s['csrf_token']='...'`，
    然后每次 POST 带 `headers={'X-CSRF-Token': '...'}`。
    ⚠️ 别用本地 curl 打线上（走代理 502；线上 cookie 带 `Secure` ⇒ 必须 https）。
    ✅ 远程跑脚本：本地 `base64 -w0` → 远端 `echo <b64> | base64 -d > /tmp/x.py` →
    用 **`/www/server/pyporject_evn/versions/3.13.5/bin/python3.13`**
    （系统 `python3` **没有 pymysql**，`import pymysql` 直接 ModuleNotFoundError）。

103. 🔴 **`./gradlew test` 全量跑会在 `:common` 先红，把后面模块全挡住 —— 且它不挡出包**（2026-10-11）。
    现象：出包前跑 `./gradlew testDebugUnitTest` 直接 `:common:compileDebugKotlin FAILED`
    （`CarPlayHostActivity.kt:2954` 的 `when` 缺 `WIFI_P2P_LEGACY`），**看着像自己改坏了**，
    其实 ① 是 PATCH-0078~0087 的漏跟（§19 的展示型 `when`，教训写过一次还是又踩）
    ② **后面的 `:shared` / `:car:*` 根本没跑到** ⇒ 拿不到任何有效信号。
    ✅ **关键事实**：`:common` 只有 `:automotive` / `:mobile`（上游演示 App）依赖，
    **不在 `:car:app` 依赖图里** ⇒ **不挡 `assembleRelease`**。
    查法：`grep -rn 'project(":common")' --include=build.gradle.kts .`
    ✅ **验证单测按模块点名**，别跑全量：
    `:shared` / `:car:core-bridge` / `:car:api` / `:car:platform-geely` / `:car:platform-ecarx` / `:car:steering`
    的 `testDebugUnitTest`（`car/api` 无 test source set，点了也不报错）。
    📌 顺带：**改上游枚举加值时，展示型 `when` 照样会编译失败**，且**不一定在同一次构建里暴露**
    （`:common` 不在出包路径上 ⇒ 能出包 ≠ 全仓能编译）。

104. 🔴 **"主屏与副屏共用一个设置项"时，默认值只能加在**单侧回退**上，别改共用项本身**（2026-10-11，PATCH-0093）。
    场景：车主「仪表核心安全区改成 1920×720」。直觉做法是把 `CarSettingsSafeArea` 的
    **出厂默认**改成 1920×720 —— **错的**：那个矩形被 `CarPlayConfigBuilder` 的**主屏分支**
    和副屏分支**同时读** ⇒ 主屏可用区会被一起收到上方 720px、底部空出 360px
    （"改一处坏另一屏"，而且真车上主屏那个症状看着像"画面变小了"，很难归因到副屏的改动）。
    ✅ 正确做法：共用项**不动**，在**需要默认值的那一侧**（这里是副屏）单独加一条回退
    —— `CarClusterSafeAreaPolicy`（`:car:api`，纯函数、可单测），由
    `CarAppController.resolveClusterSpec()` 接上；主屏仍走既有回退（沉浸避让顶部 72px）。
    📌 三条通用纪律：
    ① **纯策略抽成对象**（`object` + 只吃参数）——`car:api` 无 test source set，单测放 `car/core-bridge/src/test/`；
    ② **接线点如果落在 `:car:app`**（无 test source set）⇒ 加一条**静态读源码断言**兜"策略写好了却没接上"
    （本项目反复出现过的失败形态：副屏 `safeArea` 曾整整一项没往 spec 里带）；
    ③ 静态断言**必须先剥注释**（§29）——解释性注释里必然写着被断言的字面量。
    ⚠️ 顺带两条边界（不写就是负高度 ⇒ iPhone 拆会话，见 §79）：**面板比默认区小 ⇒ 返回 `null` 不声明**；
    **画布未知（`CarVideoCanvas` 为 null）⇒ 走默认且不抛**（该函数每次建栈都被调，必须不抛）。

105. 🔴 **服务端 `auto_update` 是"通道级 × 定向级"两级取与 ⇒ 后台「指定设备推送」里勾的"允许后台自动更新"在总闸没开时是死开关**（2026-10-11 排查 1.0.51 诊断包）。
    现象：车主勾了推送页那颗「允许后台自动更新」，`app_update_targets.auto_update=1` 也落了库，
    但客户端**始终走弹窗手动路径**。根因在 `dbapi/interfaces/rest/app_update.py::api_app_check_update`：
    ```
    if is_targeted: auto_update = info['auto_update'] and targeted['auto_update']
    ```
    而 `info` 来自**通道级** `data/app_update/<app>.json`，`APP_UPDATE_DEFAULT['auto_update']=False`；
    `dbplay.json` 是 10-10 写的、**没有这个键** ⇒ 兜底 False ⇒ AND 恒 False ⇒
    客户端 `CarUpdateManager.shouldSilent()` 里的 `info.autoUpdate` 恒 false。
    ⚠️ 两处开关**不在同一页**（通道级在 `/admin/app-update`，定向级在推送弹层），模板只在推送页
    写了一行小字"仍受通道级总闸约束" ⇒ 运营极易以为勾了就生效。
    📌 排查手段（可复用）：**别只看客户端日志**——静默更新链路（`CarUpdateManager` /
    `CarUpdatePrefs`）**全文件零 `Log`**、开关状态也不进 `effective_settings.txt`。
    直接查服务端 `app_update_status`（pushed/downloaded/installed 三连就是一次完整更新），
    再 `curl` 复现 `GET /api/app/check_update` 看 `auto_update` 字段。
    ⚠️ 复现时 `current_version_code` 必须传**当前版本**，否则会再写一条 `pushed` 流水污染数据。

106. ⚠️ **"会话建好之后又断了"是上游 watchdog 的盲区，本工程也没有自动重连**（2026-10-11 排查投屏断联）。
    上游两个 watchdog 只管两段：`armWirelessAttachWatchdog` = 「iPhone 还没来连 AirPlay TCP」、
    `armWirelessHandoffWatchdog` = 「隧道 iAP2 还没 ready」。**两者都在会话建立时就解除**，
    `CarSessionEvent.SessionEnded` 只做 `stopCluster()` + `bluetoothAudioGuard.stop()` ⇒
    会话一断就**停在那儿**，要等用户手动重连（实测空档 23 秒）。
    📌 判读要点：`wireless bring-up generation=1` **不等于进程重启** ——
    `CarPlaySessionBridge` 每个会话**新建一个 `CarPlayController`**，
    `wirelessGeneration` 从 0 起且只增不减 ⇒ generation=1 只说明"这是一个新控制器"。
    📌 判读"是网络断还是 App 卡"：把**副屏帧号**、**`/feedback` 心跳 cseq**、**`video stats`**
    三条时间线并排看。**同一瞬间一起归零 = 对端一个包都不发了**（链路/iPhone 侧），
    车机 15s 读超时收尾是正确动作；只有画面停而心跳照常，才是本端解码/渲染的问题。

107. 🔴 **`logcat -d` 只 dump 环形缓冲区尾部、不落盘 —— 车机刷屏几秒就把证据冲光**（2026-10-11，PATCH-0095）。
    现象：诊断包 `logcat_system.txt` 只覆盖**最后 5 秒**（8010 行），事发时刻的 wlan/hostapd/内核
    侧证据**一条都没有**。`logcat -d` 的语义就是"dump 当前缓冲"，`VehicleHal` 高频刷屏时
    几秒就把它顶掉。✅ **唯一可靠做法 = 在问题发生时同步写文件**：
    起 `logcat` 子进程（不带 `-d`）按行读、**边读边落盘**。
    📌 **两份日志的运行时长期限必须分开**（照抄一份会两头不讨好）：
    - **应用日志**（`--pid=<自己>`，稀疏，几 KB/s）⇒ **随进程常驻**。
      只在会话期跑 ⇒ 空闲期的**后台静默更新**永远采不到（正是 E 要查的东西）。
    - **全系统日志**（不过滤，约 100KB/s，写 eMMC）⇒ **仅会话期间**，会话结束就停。
    ⚠️ 配套：`CarAppServices` 的属性**按文本顺序初始化** ⇒ recorder 声明在 `developerMode` 之后时，
    `recorderStatusProvider` **必须是 lambda**（同 `systemShell` 的既有坑）。

108. 🔴 **"日志写满"的正确行为是滚动，不是从头覆盖**（2026-10-11，PATCH-0095）。
    上游 `com.shilapi.xcertplay.SessionLogFile` 写满时 `output = file.outputStream()`（**从头覆盖**）
    ⇒ 最先写进去的那一段（**也就是"出事前后"**）被直接抹掉。✅ 改成滚动：
    `name` → `name.1` → `name.2`…，**每份文件是一个完整时间片**，最老的才丢。
    抽成 `RollingLogFileWriter`（纯 `java.io`、可 JVM 单测；`CarLogcatRecorder` 要起子进程、单测跑不起来）。
    📌 `start()` 先调一次 `roll()` —— 把上一进程/上一次会话留下的尾巴**归档成 `.1`**而不是被盖掉。

109. ⚠️ **`SimpleDateFormat` 不是线程安全的**（2026-10-11，PATCH-0095）。
    新增的 `stamp()` / `formatStamp()` 会被**诊断采集线程**调用，而 `now()` / `describe()` 在主线程
    ⇒ **各自 new 实例、不复用静态实例**（把格式串抽成 `const val TIME_PATTERN`，用时 `SimpleDateFormat(TIME_PATTERN, Locale.US)`）。

110. ⚠️ **静态读源码断言里查"扩展函数"必须带上接收者**（2026-10-11，PATCH-0095）。
    `ClusterPhysicalSizeContractTest` 首跑挂 1 条：`source.indexOf("fun toAirPlayDisplay(")` 找不到 ——
    因为它是 `private fun CarClusterSpec.toAirPlayDisplay(...)`。工具签名要收**完整签名串**
    （`"private fun CarClusterSpec.toAirPlayDisplay("`），别只写 `fun 名字(`。
    📌 与 §104-③ 配套：**读之前先剥注释**（解释性注释里必然写着被断言的字面量）。

111. 🔴 **"我们关的"和"用户关的"必须分开记 —— 恢复逻辑绝不能去开用户自己关的开关**（2026-10-11，PATCH-0095 蓝牙释放）。
    `DISABLE_ADAPTER` 会真的关掉车机蓝牙适配器；恢复有**两条路径，缺一不可**：
    ① **会话结束**（`onSessionEnded`）；② **下次进程启动**（`restoreIfLeftDisabled`）——
    覆盖静默装自己 / OOM / 强停 / 重启。用**独立 prefs** 落盘 `adapterDisabledByUs`
    （**成功才记**；**不进** `CarSessionSettings`，恢复出厂不该清它），
    启动时**只补恢复我们自己关过的**，不会去打开用户自己关的蓝牙。

112. 🔴 **自动重连的归零要挂在"稳定性"上，不是 `SessionStarted`**（2026-10-11，PATCH-0095）。
    否则"连上就掉"会让有界退避变成**无限循环**。✅ 本工程：退避 `2s→4s→8s`（封顶 16s）、
    最多 **3 次**（整轮 14s）；**会话连续存活 30s** 才把计数归零。
    📌 区分"用户停止"与"远端断开"：`CarPlaySessionBridge.stop()` 与 `onSessionEnded()`
    **都** `emit(SessionEnded)`，只能由**发起方**（`CarAppController.stop()`）置 `stopRequestedByUser`。

113. 🔴 **DBApi 加"微信素材"能力的三条硬约束**（2026-10-12，公众号被动回复图片修复）。
    ① **新模块在导入期 `import requests`** ⇒ 部署前先确认服务端 venv 装了它（实测 `requests 2.31.0`）。
    漏了就是 **worker 起不来 ⇒ 整站 502**，与 §60 同属"部署即全站挂"这一类。
    ② 🔴 **本机 IP 不在公众号 IP 白名单 ⇒ 本地脚本永远拿不到 access_token**（`41001 access_token missing`）。
    ⇒ 上传/删除素材**只能在服务端做**：`base64 -d` 把脚本传上远端、用远端 python 跑；
    本地要"端到端验证"就走**自家后端接口**（`/api/replies/upload-media`、`/api/replies/delete-media`），
    **不要直连 `api.weixin.qq.com`**——否则会误判成"代码写错了"，实际是白名单。
    ③ **页面手动设 `Content-Type` 会破坏 multipart**（boundary 必须由浏览器自己生成）
    ⇒ `FormData` 上传时**绝不手写 `headers['Content-Type']`**。
    📌 与 §85/§55 配套：新文件必须登记进 `tools/remote_deploy.py` 的 `DEPLOY_FILES`（**白名单，漏了静默不传**），
    部署后照 §55 核对 `.bak` 差异。

114. ⚠️ **"优先级"是唯一判据的匹配引擎，会让重叠规则静默失效**（2026-10-12，DBApi 公众号关键词回复）。
    `get_reply_by_keyword()` 只 `ORDER BY priority DESC` 取**第一条命中**，**不看 `match_type` 特异性** ⇒
    ① **同关键词两条都启用**时，低优先级那条**永远轮不到**（后台页面**没有任何提示**）；
    ② **短 `contains` 会吃掉长 `exact`**：`key`(contains,60) 排在 `ukey`(exact,50) 前面
    ⇒ 发 `ukey` 回的是 `03` 的 APK 通知（实测）。
    🔴 **"换个关键词绕开"是假解**：把 `DBPlay`(exact,70) 改成 `DB`(**contains**,70) 看似避开同关键词冲突，实则
    ① 仍被更高优先级的 `DBPlay` exact(80) 压住（**依然不生效**）；
    ② 规则变成"**一切含 `db` 的消息**"全被劫持——连发码关键词 `dbtool试用` 也被吃掉，
    因为自定义回复的判定**早于**发码 `keyword_map`。
    **纪律：改关键词前先按 `priority desc` 把候选规则**在脑子里跑一遍**，确认"我这条真的排得到"。
    📌 诊断手法（零改动、可复用）：打**合成回调**看返回的 `<MsgType>`；没有回包时用 nginx 里
    `/wechat` 的**响应字节数**反推命中了哪条（实测：长文本公告 ≈2188 B、image XML ≈309 B）。

115. 🔴 **`MSYS_NO_PATHCONV=1` 漏了 = 部署"全部成功"、线上文件却一个都没变**（2026-10-12，DBApi 部署）。
    Git Bash 会把传给**原生 exe** 的 POSIX 路径**改写**成 Windows 形式：
    `--remote-root /www/wwwroot/DBApi` 实际变成 `/root/C:/Users/…/PortableGit/www/wwwroot/DBApi`。
    `tools/remote_deploy.py` 照样对**每个文件**打印 `[ok] 上传 …`，一声不响地**全传进假目录树**。
    ✅ 正确写法：`MSYS_NO_PATHCONV=1 C:/Python312/python.exe tools/remote_deploy.py upload --remote-root /www/wwwroot/DBApi`。
    📌 **三个自查信号**（任一出现就是没传成功）：
    ① 远端文件 **mtime 没变**；② 本该生成的 `.bak.<时间戳>` **不存在**；
    ③ 服务器上多出一棵 **`/root/C:/…/www/wwwroot/DBApi`**（`find / -name "*.bak.<stamp>"` 一抓就现形）。
    **纪律：部署后一律按 §55 核对远端 md5，永远别信 `[ok]` 行。**（这条是 §55 的强化版：那次是"内容不一致"，这次是"根本没写进去"。）

116. 🔴 **登录接口 `session.clear()` ⇒ 登录前拿到的 CSRF token 当场失效**（2026-10-12，DBApi 带登录态的线上验证）。
    `api_login()` 成功时先 `session.clear()` 再写会话 ⇒ **`csrf_token` 被一起清掉**。
    验证脚本若沿用「GET `/login` 时从 meta 抓的 token」去做后续写请求，
    **每个 POST/DELETE 都 400 `CSRF_FAILED`**，而 **GET 一切正常** ⇒
    现象很像"新接口写错了"（列表能读、一写就挂），实际跟业务代码无关。
    ✅ 正确顺序：`GET /login` → `POST /api/login` → **再 `GET` 一个后台页重新抓 meta 里的 token** → 之后才写。
    📌 与 §83/§102 配套：DBApi 后台**所有**写请求都要 `xxx.manage` 权限 **且**带 `X-CSRF-Token`；
    本地用 Flask test client 时要自己塞 `session['csrf_token']`。

117. 🔴 **验证脚本自己的 bug 会让"验证结论"整体失效**（2026-10-12，DBApi 公告链路线上验证）。
    断言辅助函数**只能有一种语义**。这次把 `check(label, actual, expected)` 和
    `check(label, cond)` 两种写法混在一份脚本里，结果同时产出两类错：
    ① **假 PASS**：`check('首次同步 = created', action, 'created')` —— `action` 是非空字符串 ⇒
       被当布尔条件 ⇒ **恒真**，哪怕返回值是 `'failed'` 也照样 PASS（当次就漏掉了真问题）；
    ② **假 FAIL**：`check('无漂移字段', [], [])` / `check('已清理', 0, 0)` —— 空列表/0 是假值 ⇒ **恒假**，
       5 条正确行为被报成失败，差点去改没坏的产品代码。
    ✅ 定稿写法：`check(label, actual, expected)` 内部 `ok = (actual == expected)`，另配 `check_true()`。
    **纪律：FAIL 了先怀疑断言（§69 同源）**；断言里出现的**期望值必须是硬编码字面量**，
    别写成"从被测对象里再取一遍"（那是共同点，钉不住差异点，§75）。
    📌 附带坑：这类脚本常被 `base64 -d` 丢到远端 `/tmp` 下跑 ⇒ **不能用 `__file__` 推项目根**
    （会算成 `/`，`.env` 读不到），要用**当前工作目录**（或 `DBAPI_ROOT` 覆盖）。

118. 🔴 **CSRF 守卫在 `require_login` 之前 ⇒ 未登录写请求是 400 而不是 401**（2026-10-12，DBApi 公告插图上传验证）。
    DBApi 的 `register_csrf_protection` 用 **`before_request`** 注册，**先于** `@require_login` 跑 ⇒
    「未登录 + 没带 token」的 POST/DELETE 会被 CSRF 层**先拦成 `400 CSRF_FAILED`**，
    **根本走不到鉴权层**。写验证/负例时若按直觉断言 `401`，会得到"看似失败"的 400。
    ✅ 期望值写成 **`400` + `code == 'CSRF_FAILED'`**；要单独测"未登录"，得**先带合法 token 再不带会话**。
    📌 **multipart 上传同样要带 `X-CSRF-Token`，且必须放请求头**（`files=` + `data=` 里塞字段**传不进去**，
    因为守卫读的是 header）。本轮 `upload-image` 的 10a–10v 就是这么先全 400 又修好的。
    📌 与 §116 配套：**登录后重取 token**（§116）解决"登录态"，**请求头带 token**（本条）解决"multipart"；
    两者都漏就表现为"列表能读、一写就 400"。

119. 🔴 **微信 `mmbiz.qpic.cn` 的 referer 防盗链：带 referer 回占位图、不带 referer 回真图**（2026-10-12，DBApi 公告封面）。
    把**微信素材库直链**（`/api/replies/upload-media` 返回的 `mmbiz.qpic.cn/...`）当**网页图片**用，
    在浏览器里就会渲染成那张灰底「**此图片来自微信公众平台 未经允许不得引用**」的占位图。
    实测（同一 URL，只差 Referer 头）：
    - 带 `Referer: https://p.sosun.cc/notice/xxx` ⇒ **200 / image/jpeg / 2090 B**（占位图）
    - **不带 Referer** ⇒ **200 / image/jpeg / 27424 B**（真图）
    ✅ 修法（三层，缺一层都不稳）：
    ① **图存本站**（`/uploads/notices/`）——治本，网页与微信卡片都能取；
    ② `<img referrerpolicy="no-referrer">` ——治标但有效，**旧数据/外链**也能显示（浏览器不发 Referer ⇒ 命中上面第二行）；
    ③ 后台对 `mmbiz.qpic.cn` 封面给**预警**，引导重新上传。
    ⚠️ **别误以为"微信卡片也需要微信域名"**：微信图文 `<PicUrl>` 用**我们自己的**服务器地址完全没问题
    —— 微信服务端取图**不受 referer 限制**（线上实测 `<PicUrl><![CDATA[https://p.sosun.cc/uploads/notices/…]]></PicUrl>` 正常下发）。
    📌 排查手法：`curl -o /dev/null -w '%{size_download}' -H "Referer: …" <url>` 与不带 `-H` 各打一次，
    **两个字节数不一样**就是防盗链（不是图片坏了、不是路径错了）。
    📌 同类风险：任何"平台 CDN 直链"（微信/微博/知乎…）都不该直接当站内图用。

120. 🔴 **「静态读源码」契约测试（§46/§110）的三个连带坑**（2026-10-12，PATCH-0099 验证时一次踩全）。
    **① 改设计会推翻字面量断言 —— 那是代价，不是回归。** 本工程大量 `sourceOf(...).contains("…")` 契约测试。
    PATCH-0099 把 `plan.*` 改成 `effectivePlan.*`、把日志文案 `manual hotspot precheck blocked: manual host address …`
    改成 `host=… iface=… ecarxReason=…` ⇒ `CarHotspotModeIsolationContractTest` 立刻红。**正确动作是同步更新契约断言
    （并把新语义一并钉进去，如"严格支不得出现 `addressPresentAnywhere` 兜底"），绝不为"让老测试过"而回退设计。**
    **② 断言本身别带格式敏感的字面量。** `contains("CarHotspotEnabledReader.readStandardWifiApState(appContext)")`
    会因为源码里 receiver 换行（`…CarHotspotEnabledReader` ↵ `.readStandardWifiApState(…)`）而匹配不到 ——
    失败原因与被测行为无关，纯是**断言写法**的锅。**只钉方法名或调用片段，别钉全限定名/缩进/换行位置。**
    **③ 切 `if/else` 两支要切准。** 想断言"严格支不许有兜底"，要用
    `substringAfter("val x = if (cond) {")` + `substringBefore("} else {")`；只切到后面那个 `if (…)` 会把
    **else 支**（那里**正确**含兜底）一起圈进来 ⇒ 假 FAIL。切完先断言两支都非空，否则断言自己立不住。

121. 🔴 **出包后 `git add -- car` 会把 `car/app/version.properties` 一起卷进功能提交**（2026-10-12，PATCH-0099 出包）。
    出包（`assembleRelease -PallowRelease=true`）成功后版本号由构建**自动写回** `car/app/version.properties`，
    于是工作区里同时躺着"代码改动"与"版本号改动"。按目录 `git add -- car shared` 提交代码时，
    版本号会**静默混进 `feat(...)` 提交**（`git status` 上不显眼，只在 `--stat` 的 25 vs 24 文件数上露出来）。
    ✅ **按文件点名暂存**；已经混进去就 `git reset --soft HEAD~1` → `git restore --staged car/app/version.properties`
    → 分别重提（`git reset --soft` 不动工作区，安全）。
    📌 版本号必须独立成 **`chore(release): 出包 x.y.z (code)`** 提交 —— 这是本仓库的既有约定，便于回溯"哪个提交对应哪次出包"。

122. 🔴 **批量文本替换与静态断言都会"子串静默命中"**（2026-10-12，DBApi 公告页改版时一次踩两个）。
    **① `str.replace` 的缩进不敏感。** 想给 `form:` 默认值加一行，写了
    `replace("            coverUrl: '', cardCoverUrl: '', coverMediaId: '',\n", …)`（12 空格）——
    它**同时命中了 openEditor else 分支里 20 空格缩进的那一行**（12 空格串是它的子串）⇒
    多插了一行且缩进错乱。**JS 对象重复键不报错**，`node --check` 也过，只有肉眼/结构对比才看得出来。
    ✅ **替换带缩进的行，必须把"行首锚点"一起匹配**（`"\n            coverUrl…"`），
    或改用「先定位行号再按行改」；改完 **grep 计数**（期望命中数 == 预期处数）再往下走。
    **② 静态断言 `index()` 会先命中 CSS。** `html.index('notice-body') < html.index('软件下载')`
    看起来在比 DOM 顺序，其实 `notice-body` 第一次出现在 `<style>` 的 `.notice-body p {…}` 里
    ⇒ 断言**恒真**（钉在了共同点，§75 同源）。✅ 针要选**只出现在目标位置**的串
    （`'<div class="notice-body'`），或先剥掉 `<style>`/注释（§29/§104-③ 同套路）。
    📌 与 §120 是一家人：**静态断言失败/通过都要先问"我钉的是差异点还是共同点"。**

123. 🔴 **`db_manager.get_config(key, default)` 的 `default` 是死参数**（2026-10-12，做公告页赞赏码时发现）。
    `database.py` 里 `get_config` 的函数体只有「查到就 `return c.config_value`」+ `except` 记日志，
    **末尾没有 `return default`** ⇒ 配置不存在时返回 **`None`**，你传的默认值**永远不会生效**。
    ✅ 调用方一律自己兜：`(db_manager.get_config(KEY) or '')`。写 `get_config(KEY, 'fallback')` 是**假保险**。
    📌 同类信号：**签名给了默认值 ≠ 真的会用到**。用别人的 helper 前先读一眼函数体末尾有没有那条 `return`。
    📌 本坑与 §117「验证脚本自己的 bug」同源：**工具函数的承诺要自己核实，别按名字信。**

124. 🔴 **诊断包的 `rollingLog` 多文件「输出名冲突」⇒ 中间整段日志被覆盖丢失**（2026-10-12，排查 `日志/1` 仪表投屏时发现）。
    车机上滚动日志是 `xcertplay.log.3 / .2 / .1 / xcertplay.log` 四个文件，但采集清单里
    `instrumentCluster.rollingLog` 四条记录**全部把输出名写成 `logs/xcertplay.log`**
    ⇒ 后一条覆盖前一条，包里**只剩最后一个（当前文件）**。
    本次后果：`日志/1` 的 run B 只留下 21:33:34–21:35:47 与 21:36:03–21:40:05 两段，
    **21:25:23–21:33:34 永久丢失**（含仪表第一次挂载的完整过程），无法回看。
    ✅ **复现判据**：`collection_manifest.txt` 里 4 条 `rollingLog` 指向同一输出名 + `entries` 里该名只出现一次。
    ✅ 修法：输出名带上源文件序号（`logs/xcertplay.log.3` 等），或按时间戳落不同目录。
    ✅ **2026-10-12 已修（PATCH-0102）**：`CarDiagnosticPackager` 的 `entryName` 从**族名** `name`
    改成**源文件自己的名字** `source.name` ⇒ `logs/xcertplay.log.3 / .2 / .1 / xcertplay.log` 各占一条。
    回归由 `CarDiagnosticRollingLogContractTest` 钉住：行为断言（整族四份各占一个输出文件）
    + 源码断言（`entryName` 必须取 `source.name`，不许回退成族名）。⚠️ 断言锚点要**切进
    `for (name in ROLLING_LOG_NAMES)` 那一段**再找 —— 同一文件别处（归档那段）也有同名局部变量。
    📌 与 §10/§107/§108 同族：**「没采到」永远先怀疑采集器本身**，别急着下"当时没发生"的结论。

125. 🔴 **「复用车机热点」的 precheck 是硬闸门，而提示文案写死了错的地址**（2026-10-12，同一次排查）。
    校验逻辑：`ensureManualHotspotReady()` 要求**用户手填的车机热点地址必须出现在某块网卡上**
    （`manual hotspot precheck blocked: manual host address X not on any interface`），
    不满足就在 `buildSession` 阶段抛 `CarHotspotUnavailableException` ⇒ **根本走不到建会话**，
    表现为「会话一断就再也连不上」，而日志栈顶看起来像"网络问题"。
    本车（Lynk/Geely，`deviceId=67b3c24af6b5`）实况：
    - App 提示文案与异常消息里**写死**「本车是 **192.168.15.1**」
    - 但 `ip -o addr` / 候选清单实测**没有任何网卡持有 192.168.15.x**；车机热点网卡是 **`eth0 198.18.34.15/24`**
    ⇒ 用户**照提示填也永远连不上**（本次 5 次重连全被这条闸门拦下，直到采集结束都无投屏）。
    ✅ 排查动作：先 `ip -o addr`（或看 `wifi_direct.txt` 的「车机热点网口」行）拿真实地址，别信提示文案。
    ✅ 产品动作：把硬编码提示改成「探测车机热点真实网卡地址并作默认值」，precheck 失败时把候选地址列出来让用户点选。
    📌 同族信号：**"填一个值"类配置，只要校验用的是"这个值在不在系统里"，就必须让用户能拿到真实值**（否则是死配置）。
    🔁 **2026-10-12 第二次复现（新设备 `e3de67df72a0` / VIN `L6T7854Z0NZ359642`，日志 `日志/3`）**，而且拿到了**闭环自相矛盾证据**：
    - 16:58:41 地址**留空**时，App 说「请在「热点身份」里填上车机热点网卡的地址 —— **本车是 192.168.15.1**（车机设置里能看到，随车自启）」；
    - 16:59:48 用户**照填 192.168.15.1** 后，App 说「你填的车机热点地址 192.168.15.1 **现在不在任何网卡上**」。
    - **10 次尝试（3 次空地址 + 7 次填 192.168.15.1）全部在 `buildSession` 阶段被拦**，从未走到 iPhone 关联。
    - 补两条实证：① 车机热点**是开着的**（`/data/misc/wifi/Tcamsoftap.conf` mtime 16:58 含 `Lynk & Co`；反射读数 `enabled=true ssid=Lynk & Co iface=null addr=null`）⇒ 这不是"热点没开"，是"**这个地址本来就不是本机地址**"；② 全网卡快照里只有 `eth0 = 198.18.34.15/16`，`wlan0` 是 `NO-CARRIER … DOWN` 且无地址。
    - 对照：同一时段**自建热点（ADB_HOSTAPD）是通的**（17:06 的包里 CarPlay 已连、仪表帧 #1328→#1395 在出画）。
    - ⚠️ 但**当前分支（PATCH-0099）已修**（文案改成「外置 T-Box 网关不是本机地址，不能当 endpoint」+ `EcarxClientRoute` 对 CS11 豁免）⇒ **车上那份没装上**，见 §128。
    - ✅ **2026-10-12 产品动作落地（PATCH-0102）**：设置页「本机 CarPlay 地址」下方**列出本机真实地址供点选**
      （新增 `:car:api` 纯判据 `CarHotspotEndpointCandidates.of()`；本车实测 ⇒ 唯一一条 `198.18.34.15（eth0）`）。
      候选与连接前 precheck **同源**（同一份 `CarHotspotBriefing`、同一次网卡枚举）⇒ 点进去的地址
      一定过得了"在不在网卡上"那道校验，结构上不会再出现"页面让我填、连接说没有"。
      ⚠️ 判据里**刻意不排除"上行网卡"**：本车默认路由那张卡（`eth0.11`）挂的 `198.18.34.15`
      正是唯一可用的 endpoint，按"排除上行"写会把正确答案筛掉（有专门一条测试守它）。
      回归：`CarHotspotEndpointCandidatesTest`（10 例）+ `HotspotEndpointCandidatesWiringContractTest`（4 例，跨四模块接线）。

126. 🔴 **「本模块编译绿、下游模块报顶层常量 `unresolved`」先怀疑 `car/api/build` 产物陈旧**（2026-10-12，PATCH-0100 接手势时踩）。
    现象：`:car:api:compileDebugKotlin` 与 `:car:ui:compileDebugKotlin` **都是绿的**（后者还 import 了同一个常量），
    但 `:car:app:compileDebugKotlin` 报 **`Unresolved reference 'DEVELOPER_UNLOCK_TAP_COUNT'`**（2 处）。
    **根因不是代码**：本机 `car/api/build` 里的 class/jar 产物**早于**新增该常量的那次提交
    （`CarDeveloperContract.kt` 是后来加的），而 Gradle 对"只加了顶层常量的上游文件"判了 UP-TO-DATE，
    没重编 ⇒ 下游拿的是**旧 class**。
    ✅ **修法（一步）**：`./gradlew :car:api:clean :car:app:compileDebugKotlin` ⇒ **EXIT=0 通过**，不要动代码。
    📌 判别信号：**报错的符号是"最近才加的新东西"，且只有下游模块报**。这时先 `clean` 上游模块，
    别顺着错误去改源码（改不动，因为源码是对的）。与 §33/§45「假 BUILD FAILED」同族：
    **编译器的报错位置 ≠ 出问题的地方**。

127. 🔴 **纯函数判据要落到「已配 JUnit 的模块」，别只看目录存在**（2026-10-12，同一次改动，初版落位错了）。
    本工程 test source set 现状：
    - `car/ui/build.gradle.kts` **已预置** `testImplementation(libs.junit)`，且注释里**点名**了约定：
      「三指手势判定是纯函数（见 `CarThreeFingerGesture`），必须能单测」⇒ 手势识别器就落这里
      （`car/ui/src/test/java/com/dbtool/carplay/ui/CarThreeFingerGestureTest.kt`）。
    - `car/api/` 下**目录存在**（`src/test/…`），但 **build.gradle.kts 没配 JUnit 依赖、也没有 tracked 文件**
      ⇒ 往那儿写测试会**跑不起来**（不是"能跑但失败"，是压根没这个 task 的依赖）。
    - `car/app/` **没有 test source set** ⇒ 接线点只能用**静态读源码断言**兜（§104-③）。
    ✅ 动作顺序：**先看 `build.gradle.kts` 有没有 `testImplementation(libs.junit)`，再决定测试写哪**；
    目录存在**不等于**能跑。落位前顺手 `ls <module>/src/test` 看有没有既有测试可参照。
    📌 与 §104 同源：**"策略写好了却没接上"和"测试写在了跑不起来的模块"都是静默失败** ——
    靠"编译绿"永远发现不了，必须让断言真的被执行一次。

128. 🔴 **「日志里的文案在当前源码里搜不到」⇒ 车上装的不是这份代码**（2026-10-12，排查 `日志/3` 复用热点时踩到）。
    **判据**：拿日志里**只可能由源码产生的独有字符串**（异常文案 / `diagnostics.log` 标签行）去当前工作区
    `grep -rn "<文案>" --include=*.kt .`。**搜不到 ⇒ 车上那份 APK 不是从当前分支构建的**。
    本次实证：车上 `appVersion 1.0.56 (189)`，日志里的
    `manual hotspot precheck blocked: manual host address … not on any interface` 与
    `复用车机热点：你填的车机热点地址 … 现在不在任何网卡上 —— …（本车是 192.168.15.1…）`
    **逐字对应 `c82b87a`（PATCH-0078~0087）**，而当前分支（PATCH-0099 之后）**已删掉这两串**
    （全仓 `grep` 只命中 `apk/DBPlay-1.0.54-187-*.apk` 这个旧二进制）。
    旁证更强的一条：当前分支在复用模式下**必然**输出 `Ecarx hotspot endpoint: reason=…`，
    而车上日志里**一行都没有** ⇒ 确认其代码里没有 `EcarxClientRoute` 那套机制。
    ⚠️ **`appVersion` 读的是 `PackageManager.versionName`（`CarAppServices.readAppVersionName()`）
    ⇒ 版本号相同不代表代码相同**。本机磁盘上唯一的 1.0.56 是当天 16:39 从当前代码构建的，
    文案与日志不符 ⇒ 车上的 1.0.56 另有来源。
    ✅ 纪律：**任何"修了却没生效 / 又复现了"的排查，第一步先做这个 grep**，再谈逻辑。
    否则会把"旧版本的行为"当成"当前代码的 bug"去分析，白忙一场（本次差点）。
    📌 与 §41「能用实测别解析文本」不矛盾：这里正是**用实测（日志原文）去验版本**，比看版本号可靠。


133. 🔴 **线上验证脚本别写死「线上会变的数据」（slug / 公告 id / 配置值）—— 必须现读**（2026-10-13 上午实测踩到）。
    `_verify_live_notice_wechat.py` 里 `SLUG = 'dbplay-1-0-22'` 是昨天那条公告的 slug；车主第二天上午把 slug 改成了 `dbplay`、并把下载直链清空了 ⇒ 脚本所有「200 / 有下载按钮 / 有遮罩」断言全 FAIL，**看着像部署回滚/代码回归**，白跑一轮 debug 才定位到"样本本身变了"。
    ✅ 正确姿势：脚本启动时**从库里现读**要验证的对象（slug、download_url、开关当前值），断言按现状分叉（本例：`HAS_DL` 为真/假走两套断言），并把「原始值是什么」打印出来，收尾按原值还原。
    📌 同族教训：给只定义了 `check_true/check_false` 的脚本新增等值断言时，记得把 `check(label, actual, expected)` 辅助函数一起补上（本次 `NameError: check` 直接炸在 5d）。
    📌 这是一次**假警报**：如果不是先怀疑自己的改动而是先查库，根本不会浪费那几分钟。**线上回归 FAIL 的第一步：核对「我在验的东西还是原来那个吗」。**


129. 🔴 **微信里打开公告页被拦「该网页可能存在文件下载内容」—— 成因分级与解法**（2026-10-12，线上 `p.sosun.cc/notice/dbplay-1-0-22`，粤ICP备2022068881号-2）。
    **分级**：① 域名级（未备案/备案号没覆盖这个域名/新域名信任度低）——代码绕不过，只能备案 + 腾讯侧报白申诉；② **页面内容级**：微信会抓页面做下载特征分类，`.apk` 直链 + `<a download>` 属性 + 「立即下载」文案 + 明文安装包地址是典型命中信号（本次主因：下载区中午才上线，晚间即被拦）。
    **解法（已落地，服务端按 UA 分流）**：`is_wechat_client(ua)` 认 `MicroMessenger` ⇒ 微信 UA 下发**干净版**（下载区整块不渲染，静态 HTML 零 `.apk` 字面量）+ **引导遮罩**（「请在浏览器中打开」+ 复制本页地址）；桌面/手机浏览器行为不变。下载按钮的 href 改成 `data-url` → JS 点击时才赋值，`download` 属性也去掉（连桌面变体都不留静态安装包 href）。响应必须 `Cache-Control: no-store, private`（按 UA 分流，防 CDN 串味）。
    ⚠️ 真机微信之外无法验证"还拦不拦"；备案号映射（-2 后缀意味着一号多域名）没核过——本机网络够不着备案查询 API，需人工核对。
    📌 车主自己写在公告**正文**里的安装包链接（`Settings.apk` 那段）绕不过这层分流（内容两侧必须一致），要更干净就改正文措辞。

130. 🔴 **`render_template()` 返回的是 `str` 不是 `Response` —— 想改头就得 `make_response`**（2026-10-12，真实事故）。
    给公告页加 `Cache-Control` 时写了 `resp = render_template(...); resp.headers['...'] = ...` ⇒ 属性不存在直接 `AttributeError` ⇒ 全站 500，**持续 3 分钟、10 次请求被打穿**（含车主真机 3 次，日志里 `117.136.85.23` 华为浏览器 19:03–19:05）。
    ✅ 正确写法：`resp = make_response(render_template(...), (200 if ann else 404))`，再 `resp.headers[...] = ...`。
    📌 教训有两条：**(1)** Flask 里 `jsonify()`/`Response()` 之外的一切"渲染结果"默认是 str，凡是要动响应头的场景先想 make_response；**(2)** 离线测试给 Flask 打桩只 stub 了用到的名字（`render_template`/`jsonify`/...），新 import `make_response` 会以 `ImportError: cannot import name ... (unknown location)` 的形式炸在测试里——**桩要跟着路由层的新 import 一起补**，这其实是本地拦截，救了线上。
    📌 部署后**立刻**跑一次页面级自检（本仓 `_verify_live_notice_*` 那几个只读脚本就是干这个的），别等车主来报。

131. **静态读源码断言的"取函数体"必须配平花括号**（2026-10-12，PATCH-0104 实测踩到）。
    写"某函数是否引用了某常量"的断言时，用 `code.substringAfter(sig).substringBefore("}")` 取函数体 ⇒ 函数体里只要有一个 lambda（`.none { ... }` / `filter { }` / `.any { }`），第一个 `}` 就是 **lambda 的收尾**，真正的常量引用被切在区间外 ⇒ **断言永远不成立（恒假 = 假红）**，看着像"实现坏了"，实际是测试自己坏了。
    ✅ 正确写法：从签名后第一个 `{` 起**按深度配平**再截（`functionBody(code, signature)`，见 `ManualHotspotExclusionSplitTest`）。
    📌 同族两个小坑一起记：(a) Kotlin 编译器 `w: Condition is always 'false'` 的警告要当**红线**看——本次它当场抓出 `assertFalse(OK == null)` 这种永假式断言（换成"三个判定两两不相等"才有断言价值）；(b) 静态读源码的测试在 `:car:core-bridge` 里引用 `:car:api` 的类（`CarManualEndpointGate`）**必须显式 import**——包名 `com.dbtool.carplay.bridge.hotspot` ≠ `com.dbtool.carplay.api.hotspot`，同名前缀不会自动解析。

132. 🔴 **静态读源码的契约测试"读的是别人的源码"时，Gradle 不会因此判失效 ⇒ 必须 `--rerun-tasks`**（2026-10-12，PATCH-0105 实测踩到）。
    `:car:core-bridge` 的契约测试用 `File(...)` 去读 `:car:app` 的 `MainActivity.kt`（项目纪律 §46/§127：`:car:app` 没有 test source set，只能静态读源码）。做完 §117 非空转（故意把 `MainActivity` 改坏）却发现测试**照样报告 BUILD SUCCESSFUL** —— 原因是 Gradle 的 up-to-date 判定只看**本模块任务的输入**（编译产物、资源、测试源码…），**看不到"测试代码运行时读的那个文件"**。改 `:car:app` 的源码不会让 `:car:core-bridge:testDebugUnitTest` 失效，于是它 `UP-TO-DATE` **根本没跑**。
    ✅ 纪律：**凡是验证"跨模块静态读源码"的契约，一律加 `--rerun-tasks`**（或 `cleanTest`），否则会得到**假绿**——比假红更危险，因为它会让你以为修好了。
    📌 与 §33/§45 同族（"别被 UP-TO-DATE 骗"），但触发条件不同：§33/§45 是"产物陈旧/环境错"，这里是**输入依赖缺失**。反过来说，也**不能**靠"改一下被测文件"来强制它跑——那只在提交前的自检里成立，CI/别人复跑时仍然是 UP-TO-DATE。
    📌 顺带一条同批踩到的 Kotlin 语法坑：`Modifier.a(...)` 后面**先写逗号再写下一行 `.b(...)`** 会把 `.b(...)` 解析成"下一个实参"（`Box(modifier = A, B)` 非法），报错却是 `'infix' modifier is required on ...` + 一串 `@Composable invocations can only happen from ...` 的级联噪音 —— 看到级联的 `@Composable` 错误先怀疑**标点/括号**，别去改 Compose 代码。

134. 🔴 **"bearer 头鉴权"的接口会被全局 CSRF 守卫抢先拦成 400 `CSRF_FAILED` —— 计划任务类端点必须在 `csrf_protect()` 里显式豁免**（2026-10-13 真实事故：定时轮换在生产上等于瘫的）。
    现象：给外置 cron 用的 `POST /api/announcements/rotate-all`（鉴权 = `X-Rotate-Token` 头或登录会话二选一），线上匿名调它返回 **400 `CSRF_FAILED` 而不是预期的 401**，带**正确令牌**也照样 400 —— 令牌校验那行代码根本没被执行到。
    根因：`dbapi/security.py` 的 `csrf_protect()` 是 `before_request`，对所有 `/api/*` 写请求（除公开白名单）**先于路由**校验会话 CSRF token；cron 只有自定义头、没有会话 ⇒ 在路由执行前就被拦。§118 已记"未登录写 = 400 不是 401"，本条是它的**反向形态**：不是"预期写错"，而是**没有会话的合法调用方（cron/车机/IoT）永远过不了 CSRF 这道门**。
    修法：守卫里**带头即豁免**——`if request.headers.get('X-Rotate-Token'): return None`，令牌对错仍由路由内部 `compare_digest` 验。安全性论证：**自定义头浏览器跨站 POST 带不了**（非简单头触发 CORS 预检，本站不放开）⇒ 不存在 CSRF 面；登录态下该头为空，照旧强制 CSRF。⚠️ 豁免条件要判**非空**（空串 `-H "X-Rotate-Token: "` 手滑不该算豁免）。
    纪律：① 设计"给无人值守调用方用的写端点"时，**先想清楚它怎么过 CSRF**（公开白名单 / 自定义头豁免 / 改 GET+签名），别等线上验证才发现；② 验证脚本的鉴权预期要**分层断言**：裸请求 = 400 `CSRF_FAILED`（守卫层）、错令牌 = 401（业务层），两件事分开写，别混成一个"401"。

135. 🔴 **`grep -i p2p` 会命中 iAP2 协议层（`Iap2Parameter` 里的 `ap2P`）—— "移除 P2P" 这类需求动手前必须先分三层**（2026-10-13，收到"彻底移除 P2P 模式"需求时侦察发现）。
    `Iap2Parameter` / `Iap2ParameterList` 含子串 **`ap2P`** ⇒ 大小写不敏感的 `grep -i p2p` 会把
    `shared/.../iap2/wire/Iap2Wire.kt`、`iap2/body/Iap2BodyReader.kt`、`Iap2BodyBuilder.kt`、
    `iap2/message/Iap2Messages.kt` 与 `shared/src/test/.../Iap2ProtocolTest.kt` 全算成"P2P 引用"
    （实测 27 / 24 / 10 / 11 / 12 处命中，**全是假阳性**）。**这些是 iAP2 协议层，与 Wi-Fi Direct 无关，一个字符都不能动。**
    📌 这个代码库里 **"P2P" 有三个层次，必须先分清再动手**：

    | 层 | 是什么 | 落点 | 删了的后果 |
    | --- | --- | --- | --- |
    | ① 假阳性 | `Iap2Parameter` 的 `ap2P` | `shared/.../iap2/**` | 破坏 iAP2 协议层 |
    | ② 上游无线链路 | `WifiP2pGroupManager`（5GHz Wi-Fi Direct 组，可被 legacy AP 加入）/ `LegacyWifiP2pGroupManager`（PATCH-0064）/ `LegacyWifiP2pRecovery` | `shared/.../network/**`；由上游 `CarPlayController` 用来建**无线 CarPlay 的 Wi-Fi 链路** | **无线 CarPlay 直接报废** |
    | ③ 真正的"P2P 模式" | `CarHotspotMode.P2P_DIRECT`（Wi-Fi Direct 临时组网） | `car/api` 枚举+设置、`car/core-bridge` 解析/计划/建组/状态读取/诊断、`car/ui` 入口、`car/platform-geely` | 只是少一档热点模式 |

    ⚠️ `CarPlayConfigBuilder` 里 `P2P_DIRECT -> WirelessHotspotMode.WIFI_P2P_LEGACY` 是**唯一**产生
    `WIFI_P2P_LEGACY` 的地方 ⇒ 删 ③ 之后 ② 变成**无调用方的死代码**（但 ② 是**上游文件**，删不删要单独裁决）。
    🔴 两条与"删 ③"直接冲突的事实，动手前必须让车主知情：**(a)** `CarSessionSettings.hotspotMode` 的
    **出厂默认就是 `P2P_DIRECT`**（2026-10-11 起）；**(b)** 车主口径 verbatim 是 **"P2P 明确可以用"**。
    ✅ 纪律：收到"彻底移除 X"这类**大范围删除**需求时，先 `grep -rli` 摸清全部落点 + **区分同名不同物** +
    **标出哪些是上游文件**，把"爆炸半径 + 冲突点"报给车主定夺；**别按字面直接删**。

    ✅ **本次裁决与结果（2026-10-13，PATCH-0113）**：把上面两个冲突点报给车主后，车主裁定
    **「热点模式叫 WiFi Direct」**（⇒ 只删 ③，② 原样保留）+ **「MANUAL 复用车机热点」**（⇒ 新出厂默认）。
    实际落地：
    - **删**：`P2P_DIRECT` 枚举值（`CarHotspotMode`）、`car/api` 的 `CarRootP2p*` 3 文件 +
      `CarAdbHotspotContract.LOCAL_P2P_UDHCPD_CONF`、`car/core-bridge` 的 `CarRootP2p*`/`CarVendorP2p*`/
      `CarWifiP2pStateReader` 6 文件、`ensureP2pGroup`/`rewriteToManualPlan`/`hostLabel`/
      `p2pDirect()`/`p2pGroupPlan()`/`CarHotspotResolver` 的 P2P 分支、`CarDiagnosticPackager` 的
      Wi-Fi Direct 专项探针（`ROOT_P2P_PROBES` / `rootP2pProbe` / `FEATURE_WIFI_DIRECT` / `p2p0`）、
      UI 入口（`SettingsScreen` 的 P2P 卡与标签）+ 7 个测试文件（共 80 例）。
    - **保留（有意）**：① 全部 iAP2 文件；② 上游 `:shared` 的 `WifiP2pGroupManager` /
      `LegacyWifiP2pGroupManager` / `LegacyWifiP2pRecovery`（车主边界）；`car/platform-geely` 的
      `LynkWifiP2pGroup` / `LynkWirelessWatchdog`（DiPlay 移植的无线直连，**零外部消费者**、按边界保留）；
      **`CarErrorText.kt` 全部 P2P 条目 + `CarErrorTextTest`** —— 查证后确认那些字面量的**产生者全在
      保留的 `:shared`**（`LegacyWifiP2pGroupManager` / `WifiP2pGroupManager`），本文件是"上游错误串
      翻译字典"，与文件内既有的 `LocalOnlyHotspot*` 条目同一条既定政策（**留翻译比删掉稳妥**）；
      `KEEP_TAGS`/`KEEP_KEYWORDS_LOWER` 里只摘掉 `WifiP2p`/`wifip2p`，车机热点那几条留下。
    - **默认值迁移**：`SharedPreferencesCarSettingsStore` 新增 `migrateRemovedP2pHotspotMode`
      （标记 `hotspot_p2p_mode_migrated_v1`、判据用**裸字面量** `"P2P_DIRECT"` —— 枚举值已删，
      写 `.name` 会编译不过）。**同 `migrateAutoHotspotModeToSelfBuilt` 的坑：迁移必须各自独立标记。**
    - ⚠️ `CarDiagnosticPackager` 的输出文件 `wifi_direct.txt` / 函数 `collectWirelessSnapshot`
      是**混合体**（还含"车机热点网口识别 / Ecarx endpoint"等**保留模式**要用的诊断）⇒ 只做**外科式摘除**，
      不能整段删；且 `CarDiagnosticVendorInitContractTest` 的源码切片以 `ROOT_P2P_PROBES` 为边界，
      删它后切片自然落到 `KEEP_TAGS`，断言不受影响。
    - ⚠️ 仍留 `p2p0` 字面量的三处**是设备事实、不是我们的模式**：`CarPlaySessionBridge` 的
      "全量接口清单里只有 wlan0/p2p0 两张 Wi-Fi 网卡"（诊断包引文）、`CarIwDevOutputTest` 用 `p2p0`
      验"P2P 网卡不被当成热点"的解析健壮性、`REF-pitfalls` 本条的网卡候选表。
    - ✅ **文档 / 注释收尾（同一轮，Task #13）**：全仓扫 `grep -rn -E "P2P_DIRECT|CarRootP2p|CarVendorP2p|CarWifiP2pStateReader|WIFI_P2P_LEGACY|Wi-Fi Direct 临时组网"`（排除 `agent-memory`/`.git`/`build`）后，按**残留 / 保留物 / 历史记录**三分法逐条处置：
      - **改（加注或收窄）**：`DBPlay-UI-DESIGN.md` §8.2.2（"五种模式"→四种、删 P2P 的 UI 叙述与专属卡行）、§8.12（"枚举常量名不上界面"举的两档**都已不在枚举里** ⇒ 补注、**不删条目**）；`common/…/CarPlayHostActivity.kt`（**上游文件**）的 `WIFI_P2P_LEGACY` 分支注释加注"再无产生者但必须留着（穷尽式 `when`）"；`shared/…/network/LegacyWifiP2pGroupManager.kt` / `LegacyWifiP2pRecovery.kt` + `shared/src/test/…/LegacyWifiP2pRecoveryTest.kt`（**上游文件**）KDoc 末尾加"文中 `P2P_DIRECT` 现场属**历史证据**"注。
      - **不改（查证后判定不是残留）**：`README.md` L88 / `README.zh-CN.md` L75（**上游 README 原文**，讲的是**上游 App 自身**"Android 9 无 Wi-Fi P2P 5GHz"的能力约束，与二开层那一档模式无关）；`ARCHITECTURE.md` L143（描述的是上游 `:shared` 的模块清单）；`UPSTREAM.md` L77/L93 与 `ADB-HOTSPOT.md` L79-80/L902-910 里的 `WIFI_P2P`（**另一档**枚举值，2026-09-29 就已删，与 `P2P_DIRECT` 不是同一个）；`p2p0`/`p2p*` 网卡名（**设备事实**）；`docs/DiPlay-*.md`（分析的是**别家仓库** DiPlay）。
      - 📌 纪律：**日期报告不许改写正文**。`投屏修复与API防线-20261010.md` 记录了当年 P2P 的复现步骤，只在**文件头加 banner**说明"文中所描述的这一档已整体移除"，正文**一个字不动** —— 改写历史报告 = 伪造现场。
      - 📌 纪律：**"描述上游自身"的文档（上游 `README` / `ARCHITECTURE.md`）不要顺手改** —— 会造成与上游文档分叉，且它们说的本来就不是二开层的模式；要注就注在二开自己的文档里。
      - ⚠️ 这类"只动注释/文档"的收尾**仍要复验编译**：KDoc 里**绝不能出现 `*/`**（见 §18）；本轮 `:shared` / `:common` / `:car:app` 三处 `compileDebugKotlin` 全绿。
      - 唯一噪声：`apk/DBPlay-1.0.54-187-*.apk`（旧出包产物里的字符串）——与源码无关。

136. ⚠️ **出包后 `car/app/version.properties` 会显示成"已修改"但 `git diff` 是空的 —— 那是 stat-dirty，`git add` 一次就干净**（2026-10-13 出包 1.1.2(195) 时确认）。
    `car/app/build.gradle.kts` 的 `doLast` 用 Kotlin `File.writeText("versionName=…\nversionCode=…\n")` 写回，
    **只写 LF**；而仓库 `core.autocrlf=true` ⇒ 工作树期望 CRLF。于是出包后：
    `git status` 报 ` M car/app/version.properties`、`git ls-files --eol` 显示 `w/lf`，
    但 `git diff` / `git diff --cached` **都没有内容差异**（git 两侧都做了行尾归一）。
    ✅ 处置：`git add -- car/app/version.properties` 一次即可（不是内容变化，别去"修"它，更别手改版本号）。
    ⚠️ 出包流程本身（本项目铁律）：`assembleRelease` **必须带 `--no-configuration-cache`**
    （否则配置阶段被跳过 ⇒ 版本号不递增、APK 名沿用上次）+ **必须带 `-PallowRelease=true`**
    （否则闸门直接抛异常拦下）。构建成功后版本号由脚本自动 +1 回写，**手改会凭空多跳一号**。
    📌 `/apk/` 在 `.gitignore` 里（第 35 行）⇒ 它是**本地归档目录**，出包后把 APK `cp` 进去即可，不会入库。
    📌 **2026-10-13 起仓库有了 `.gitattributes`**（此前确实没有）：只声明两行
    `*.sh text eol=lf` / `*.py text eol=lf` —— shell / Python 脚本**必须保持 LF**，
    否则检出后 `#!/bin/bash\r` 会变成解释器名 `/bin/bash\r` ⇒ `bad interpreter: No such file or directory`
    （**只在"从 git 检出"时出现**，本地手写 LF 反而正常 ⇒ 典型的"我这能跑你那跑不了"）。
    其余文件仍走 `core.autocrlf=true`（工作树 CRLF、索引 LF）。
    ⚠️ 别再记成"仓库无 `.gitattributes`、全部文件一律 CRLF"。

137. 🔴 **"诊断包里查不到某条日志" ≠ "那件事没发生" —— 先分清日志走的是哪条通道**（2026-10-13 分析诊断包 `日志/8/1791886957013_…` 的仪表投屏失败时踩到）。
    本工程有**两条互不相通**的日志通道：
    - **落盘通道（可靠证据）**：`platform.diagnostics.log()` → `AndroidCarDiagnosticsAdapter` 的
      `Log.i("XCExt." + tag, msg)` —— **无条件写 logcat、无限流、无开关**，诊断包
      `logs/xcertplay.log*` / `logcat_system_filtered.txt` 里能查到。
    - **内存通道（不可作证据）**：`CarAppController.appendLog()`（`car/app/…/CarAppController.kt`
      约 L1884）**只写内存 `logBuffer`** —— 那是**界面日志浮层**的数据源，**不落滚动日志文件、
      不进 logcat**；且受 `debugLogs` 开关约束（默认 false）。诊断包**永远看不到**它。
    ⚠️ 因此排查"某功能没反应"时：**不能拿"内存通道的日志 0 命中"去推断事件没发生**。
    本轮实例：一度凭"三指手势路径日志 0 命中"判定"手势没触发"，随后发现该路径日志走的是
    `appendLog()` ⇒ 那条"证据"**根本不成立**（无论手势有没有发生，诊断包里都是 0 命中）。
    ✅ 正确的取证姿势：要证明"某函数**根本没被调用**"，必须找**同一个 tag 下其它确实落盘的日志**
    来反证"通道是通的、不是整体没打日志"。本轮最终证据就是：`GeelyClusterPresenter.start()`
    的 6 条 `diagnostics.log`（`显示器快照` / `仪表副屏已挂载` / `仪表抢屏` / `挂载快照` /
    `创建仪表窗口失败` / `未选仪表副屏`）**全包 0 命中**，而**同一 tag** 的 `DimMenu 探测`
    确实落盘了 ⇒ 通道正常 ⇒ `start()` 真没被调用（配合 `dumpsys window` 佐证 DBPlay 窗口只在
    `mDisplayId=0`，display 2 上全是 `com.geely.dimmenu` / `com.geely.hud` / `cn.navitool`）。
    📌 顺带的**可诊断性缺口**（建议项，未实施）：`CarAppController.showClusterByGesture()` 的关键
    分支用的是 `appendLog()` ⇒ "三指滑了没反应"时诊断包**查不到任何证据**；建议把这些分支改走
    `platform.diagnostics.log()`（**待车主确认后再动**）。
    📌 另一条**输入探针**建议项（未实施）：`CarThreeFingerGesture` 判据是
    `ACTION_POINTER_DOWN && pointerCount == 3`；若某车机触摸面板一次只上报 1 触点则**永不成立**。
    本轮日志出现密集 `ACTION_DOWN`（`18:19:28.538/.542/.553`，相隔 4ms/11ms）疑似单点连报 ⇒
    建议把 `pointerCount` 加进输入探针日志以便下次一眼判定（**同样待确认**）。
138. 🔴 **`send_file` 下 `Response.call_on_close` 永远不会触发 ⇒ **临时文件必泄漏****（2026-10-14 DBApi 批量日志打包踩到）。
    `send_file` 内部固定把 `direct_passthrough=True` 打开，响应体是**原始文件对象**直接交给 WSGI 服务器转发，
    **`call_on_close` 根本不被调用**（不是"偶尔漏"，是这条路根本不走）。实测 Flask 3.0 / Werkzeug 3.x，
    测试客户端与真实 HTTP 服务**都不触发** ⇒ `<tmp>` 里 `*.zip` 会**永久堆积**。
    同一结论对**任何** `direct_passthrough=True` 的 `flask.Response` 成立（不只 `send_file`）。
    ✅修法：自己分块转发，清理放 `finally`（正常发完 / 客户端断连 / 生成器被提前 close 都会走到）：
    ```python
    def generate():
        try:
            with open(str(path), 'rb') as handle:
                while (chunk := handle.read(256 * 1024)):
                    yield chunk
        finally:
            _safe_unlink(path)   # 幂等 + 吞 FileNotFoundError
    resp = Response(generate(), mimetype='application/zip')
    resp.headers['Content-Length'] = str(size)
    ```
    📌 更通用的判据：**凡有"临时文件 + 流式响应"，就不要指望框架帮你收尾**——
    要么 `finally` 清理，要么把生命周期显式挂到一个你确实能观测到的钩子上。
    📌 验证方法：打包一次后立刻 `ls <tmp>/devlog_pack_*` 数残留（本工程 `tools/_verify_device_logs_batch.py` 有这条断言）。

139. 🔴 **`.env` 的 `FLASK_ENV=production` 让本地预览/脚本的 POST 全部 400 `CSRF_FAILED`**（2026-10-14 排查 DBApi 批量接口时踩到，且**三处预览脚本同病**）。
    `dbapi/config.py` 里 `SESSION_COOKIE_SECURE = (FLASK_ENV == 'production')`，而 `.env` 正是 `production`
    ⇒ session cookie 带 `Secure`。**浏览器访问 `127.0.0.1` 时对 Secure 豁免，普通 HTTP 客户端（curl / 验证脚本 / requests）不豁免**，
    于是 cookie 根本收不到 ⇒ 服务端每个请求都**新生成** `csrf_token` ⇒ 任何 POST/PUT/DELETE 都 `CSRF_FAILED`（400），
    **而 GET 一切正常** ⇒ 极易误判成"接口写错了"。
    🔎 **一眼确诊法**：连续 GET 两次同一页面，比较 `<meta name="csrf-token">` 的值——**两次不同 = session 没落盘**。（同族：§116 登录 `session.clear()` 让 token 失效、§118 未登录写请求回 400 而非 401。）
    ✅修法：预览脚本的 `PreviewConfig` 显式覆盖
    ```python
    self.FLASK_ENV = 'development'
    self.SESSION_COOKIE_SECURE = False
    self.SESSION_COOKIE_SAMESITE = 'Lax'
    ```
    本机 `tools/_preview_device_logs.py` / `_preview_app_update.py` / `_preview_dbplay.py` **三处一并打了补丁**
    （后两个此前只跑 GET 所以潜在问题一直没暴露）。**新增预览脚本一律继承这个覆盖。**
