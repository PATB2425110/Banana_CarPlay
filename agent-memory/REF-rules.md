# REF-rules.md —— DBPlay 项目规则与踩坑（原 MEMORY.md §一–§六 归档）

> 2026-09-30 因 MEMORY.md 超长（7487 字符 > 3000 上限）而整段迁出，**内容未删改**。
> MEMORY.md 现为薄索引 + 「最容易踩的十条」；本文件承载全部细则。

## 一、上游 / 版本 / 命名 / 签名

- **任何上游改动必须先登记 `PATCHES.md`**。已落地 0001/0004/0005/0006/0007/0008/**0009**/**0010**；0002/0003 未落地
  （⚠️ 0002 与 0005 同区域但不是一件事：新增工厂参数 vs 透传凭据）。
- **足迹复核**：`git status --porcelain -- shared common mobile automotive` 必须为空。⚠️ "上游动了同文件" ≠ "会冲突"，
  判据是**行区间是否重叠**。
- 当前上游 **`3753867`**（2026-09-30 合入 `dev`=`e49d2b5`，零冲突）。⚠️ 上游**不一定打 tag** ⇒ **基线必须记 SHA**；
  `dev` 已分叉 ⇒ `--ff-only` 不可行，必然 merge commit。
- ⚠️ **每次同步后必须改 `CarPlayCoreInfo`**（`car/core-bridge/.../CarPlayVpnConsent.kt`）的
  `UPSTREAM_VERSION_NAME/_CODE/_COMMIT` 与 `UPSTREAM.md` 状态表 —— 现场判断"装的哪版协议栈"的唯一依据。
- **DBPlay** 四处一致：`app_name`、`Theme.DBPlay`、出厂身份四项、APK 文件名；上游 import 与 manifest 类名不动。
- **版本自动递增**（🔴 **2026-10-08 口径变更**，`bc7cfa2`/PATCH-0032）：状态在 `car/app/version.properties`（入库），
  出产物时末位 +1 写回，**只 +1、不做任何进位**（`1.0.99` → `1.0.100`）；前两位（`1.0`）**只在功能有实质变化时手工改**。
  基准正式版 `1.0.0`。车主原话：「正式版本为1.0.0，以后出包不需要满10递增，举例：1.0.22 1.0.23」。
  ⚠️ 旧记录"每位 0..10、末位满 10 进位"**已作废**。
  `versionCode` 是**纯计数器**（只 +1、永不进位）才是覆盖依据；**构建失败不消耗**（写在 `doLast`）。
  APK 名（2026-10-08 起）`DBPlay-<版本名>-<versionCode>-<yyyyMMddHHmm>.apk`（`3853643`/PATCH-0036，补 versionCode）。
  🔴 **绝对不要手改 `version.properties`**（2026-10-12 实际踩到，出包前多此一举）：
  那个文件存的是「**上一次构建产出的版本**」，构建时脚本自己 `bumpVersionName` + `versionCode+1`
  （`car/app/build.gradle.kts:118-120`）。手改它 = **凭空多跳一号**。
  实例：本想把 1.0.56 出成 1.0.57，于是把文件手改成 `1.0.57/190`，结果构建从 1.0.57 递增
  ⇒ 产出 **1.0.58 (191)**，**1.0.57 (190) 被跳过**；补救是把文件改回 `1.0.56/189` 再重新构建。
  ⇒ **出包前一个字都不要动它**；要改版本形态就改 `bumpVersionName` 或前两位。
- 🔴 **出包闸门：`assembleRelease` 必须加 `-PallowRelease=true`**（`car/app/build.gradle.kts:119`）。
  不加就**直接 FAILED**，报"出包被闸门拦下：本次构建会产生 APK/安装包，但没有得到出包许可"——
  这是**有意设计**（斌哥的规矩：版本号只在许可的那次构建里递增）。想只验证编译用 `compile*/test*`，
  或 `-PallowRelease=false`。**完整出包命令**：
  ```
  ./gradlew :car:app:assembleRelease -PallowRelease=true --no-configuration-cache
  ```
  成功标志是日志里那行 **`DBPlay 打包完成：x.y.z (code)`**（去日志里找，别口算版本号）。
  ⚠️ **Gradle 控制台输出在 Windows 上是 GBK 编码** ⇒ 重定向到文件后，Git Bash 里
  `grep "DBPlay 打包完成"` **搜不到**（UTF-8 不匹配，显示乱码 `DBPlay �����ɣ�`）。
  验版本号别只靠 grep 日志：**同时看 `car/app/version.properties`**（脚本已写回），
  或 `grep -a "DBPlay" <log> | iconv -f GBK -t UTF-8`。
- **签名**（2026-09-30 起）：release 用 `car/keystore/dbplay-release.jks`（PKCS12 / RSA 4096 / 别名 `dbplay`，`CN=DBPlay`），
  凭据 `car/keystore/keystore.properties`。⚠️ **这两个文件 2026-09-30 已入库**（原记录"整目录不入库"已作废）——
  目的是多机/CI 复现同一签名身份，**代价是仓库内含明文口令 ⇒ 仓库必须保持私有**。
  读不到凭据就不签名（产 `*-unsigned.apk`，构建不失败）。
  ⚠️ 与车上 debug 变体签名不同 ⇒ **装不上去，必须先卸载**（设置会丢）。
- **验签别用 `unzip -l | grep META-INF/*.RSA`**：AGP 默认只出 **v2 签名**，签名在 APK Signing Block 里，
  `META-INF` 下**没有** `.RSA`/`.SF`/`.MF`。看到为空**不代表没签名**。正确做法：
  ```
  "$ANDROID_SDK/build-tools/<ver>/apksigner.bat" verify --print-certs -v <apk>
  ```
  期望 `Verified using v2 scheme: true` + `CN=DBPlay, OU=CarPlay Extension, O=DBPlay, L=Shenzhen, ST=Guangdong, C=CN`。
  v3/v1 为 false 是**正常**的（`minSdk=28` 只需 v2）。
- **出包后顺手核 `lib/` 里的随包二进制**（ADB 热点全依赖它们，丢了热点直接废）：
  `lib/{arm64-v8a,armeabi-v7a}/libdbplayadb.so`（2546616 B）+ `libdbplaybusybox.so`（836560 B）。

## 二、代码硬约定

- 依赖方向由构建脚本强制：`:shared` → `:car:core-bridge` → `:car:api` → `:car:ui`/`:car:steering`/`:car:platform-*` → `:car:app`。
  **只有 `:car:core-bridge` 可 import `com.shilapi.xcertplay.*`**；⚠️ 上游 `implementation` 依赖（如 media3）**不传递**。
- ⚠️ **源码路径是 `car/<module>/src/main/java/`**（不是 `kotlin/`）；`car:api` **没有 test source set** ⇒ 单测全放
  `car:core-bridge/src/test/`。
- ⚠️ Kotlin `internal` 是**模块级** ⇒ 跨模块（`:car:api` → `:car:core-bridge`）声明必须 **`public`**。
  ⚠️ Kotlin **不把成员属性智能转换进 lambda** ⇒ 先读进局部变量。
- ⚠️ **KDoc 里写路径别带 `/xx/**`**：`/**` 开启**嵌套注释** ⇒ `Unclosed comment` 编译失败。
- 穷尽式 `when` 不写 `else` ⇒ 上游新增枚举值编译失败，强制显式决策。`:car:api` 自有枚举加值会**连锁**；
  **上游给自己的枚举加值不会连锁到我们**。**例外**：`CarPlayStatusMapper.kt` 的 `when (CarPlayStatus)`
  是**故意**穷尽的（编译期护栏）。
- ⚠️ **脚本目录叫 `scripts/`**（上游 `.gitignore` 的 `tools/` 匹配任意层级）；新增规则放 `car/.gitignore`。
- **开发者模式**（版本号 7 连击）：契约 `car/api/.../api/developer/`，实现 `car/core-bridge/.../bridge/developer/`。
- ⚠️ **探针/诊断命令一律单行 `;` 分隔、末尾 `true`**（多行 `for…do…done` 会被 adb shell 逐段执行 ⇒ `syntax error: unexpected 'do'`）。

## 三、设置项硬规则（`SharedPreferencesCarSettingsStore`）

- **迁移不许共用标记**（共用 ⇒ 后来者因老标记已 true 而 return ⇒ "代码默认值对、设置页还是旧值"）。
- **新增设置项一律新建 key**；新 key 天然取默认值 ⇒ 不需迁移。**只有改已有字段默认值**才必须配迁移。
- **同步 5 处 + UI**：`CarSessionSettings` → `SharedPreferencesCarSettingsStore`（load/save+新 key）→ 用到它的实现
  → 设置页分区 → 摘要 `summary*`；⚠️ 别用 grep 人工列字段（`linuxI2cPath` 含数字被漏过）。
- ⚠️ **`CarDiagnosticSettingsDump` 的 `(未设置)` 占位串会撒谎**（空串与真未设置不可区分）。

## 四、UI 硬约定（细则 `REF-ui.md` §A–J）

- **inset**（§H）：宿主恒定 edge-to-edge；**只在 `CarPlayApp` 根节点消费一次**，各页面不许再各加。
- **启动页：不要做**（§G.1）——Android 9 无 `SplashScreen` API，用户已要求"直接移除启动动画"⇒ **别再提案**。
- **UI 只用 Design Token**：禁裸 `Color(0x…)` / 裸 `N.dp` / `N.sp`。界面一律中文（§F）。
- **设置页分区内统一不显示行图标**（§J）；`CarDestination` 里 6 个 `override val icon` 是**零调用的死元数据**。
- ⚠️ **`CarSettingRow.description` 是 `maxLines = 3`**，超了**静默截断且不补省略号**（看着像文案没写完）
  ⇒ 长解释放 `SectionHeader.subtitle`（**不限行数**）。
- ⚠️ **文案里不许写 markdown `**`**：全仓没有渲染器，会**原样显示成星号**。
- ⚠️ **数字输入框不能直接绑 `Int`**（删空会弹回原值，须用本地文本状态）。
- ⚠️ **同一组互斥选项之间要"隐藏"不要"禁用"**（与 §零.4"不隐藏"不矛盾：那条讲的是"前置条件不满足"）。

## 五、热点 / USB / 显示 / v32 移植 —— 细则在 REF 文件

- **热点**：出厂 `hotspotMode=AUTO`、SSID `DBPlay`、`WPA2`、8 位 `12345678`；**自建固定 2.4 GHz**（车机射频只有
  2.4 GHz ⇒ 参考实现的 5 GHz/36 必失败）。**决策顺序**：① 探测并复用原生热点（只读）→ ② 没有才自建（需 root）；
  两条**共用同一把 adb shell**（`killServer()` 不幂等）。⚠️ **车机热点根本不在本机 Linux 网络栈里**
  （`REF-debug.md` §E.6）：`wlan0` **DOWN**、无 hostapd/udhcpd、全机唯一地址 `198.18.34.15/16` ⇒ "复用"路径
  **必然拿不到热点接口/地址**；iPhone 仍连得上因为 **AirPlay 监听在 `::`**。
  ⚠️ **推翻旧记录"原生热点在 eth0.3"**。★ 2026-09-30 实车**修复生效**。
- **USB**：`usb_device_filter.xml` 必须声明 **Apple `vendor-id=1452`**（否则系统不自动授权、不拉起应用）。
  ⚠️ 上游 `IphoneUsbHost.permissionPendingIntent` 用 `FLAG_IMMUTABLE`，Android 12+ 要 `FLAG_MUTABLE`
  （**属上游文件 ⇒ 改前先问用户**）。★ 有线修复已落地 **PATCH-0009**，待实车验证。
  ⚠️ **不是"插线即切有线"**：`CarPlayTransport{WIRED,WIRELESS}` 是**配置项、无 AUTO** ⇒ 设 `WIRED`
  = 无线不启用 + 有线起不来 = **彻底无画面**。
- **实车**：Android 9（API 28）/ QUALCOMM CS11 / Flyme Auto，systemVersion `23.01.10.30531.54761`，
  `abilist32=armeabi-v7a`（**能跑 32 位**）。诊断包 `…\CarPlay\日志\<N>DBPlay_Diagnostic\`。
  ⚠️ **先看 `hotspot plan:`** 判是哪条分支；⚠️ **`appVersion` 只在 `collection_manifest.txt` 里**；
  ⚠️ `Slow dispatch` 的 `m=` 不是主线程耗时，`Skipped N frames!` 的 N 是**帧数不是毫秒**（实车首帧 0.78~0.95 s）。
- **显示协商**（`REF-features.md` §I）：**CarPlay 协议里没有 dpi 字段** ⇒ **给 dpi 就等于给物理尺寸**
  （`mm = px/dpi*25.4`）；换算在 `CarCustomDisplay`（纯函数）；⚠️ **自定义像素只在一处夹取**
  （`CarPlaySessionBridge`，且在 `CarVideoSizeLimiter` **之前**），`CarPlayConfigBuilder` **不再二次 `resolve`**。
- **v32 盒子移植**（`CarPlay盒子_v32.apk`，细则 `REF-features.md` §G/§H/§J/§K）：用户裁决系统栏**双实现都做**、
  Dock 高度**不做**、仪表盘**做完整版**、声音**全选**；eCarX **加钩子**、级别 B **暂缓**、路由模式**两档**。
  **五项已收口：#8 ducking ✅ → #9 eCarX ✅ → #10 系统栏双实现 ✅ → #11 仪表盘 ✅ → #12 麦克风 ❌（裁决不做）**。
  三条最容易踩的：
  - **#11 仪表盘**：**上游 altScreen 通道本来就完整 ⇒ 零上游改动**；**参考实现 16 项里只有 6 项有效**
    ⇒ **别摆假开关**；投屏**必须 `Presentation` + `SurfaceView` + 窗口透明 + 无 dim**（主界面用 `TextureView`
    是**相反**选择）；**双 Surface 拆分是前置条件**；**本车没有第二块 Display** ⇒ 「未检测到仪表屏」是**正常状态**，
    且**其余 6 项仍必须可预配置**（见 §零.4）。
  - **#9 eCarX**：⚠️ **`getAudioAtrributesUsage` 是上游拼错的真实方法名**（少一个 `i`），不许"修正"；
    ⚠️ **车机没 `Policy` 类时根本不装钩子** ⇒ **本车没有该类，这一档永远走不到**。
  - **#12 麦克风延时**：`rangeCS11VoiceSleeps` **只写不读** ⇒ **死设置**（要做真的必须改上游，且语义要自己定）。
    ⚠️ `_decompile/tools/baksmali.jar` 曾是个坏的 404 页面，已重下；**`dexlib2`/`util` 的 groupId 是 `org.smali`**。

## 六、跨任务通用纪律

- **"抄错不报错"是这类移植最大的风险**：凡"两个值都能编译、只有一个对"的地方（判据边界、常量上限、方法名
  拼写），都要**回原始 smali / 参考实现**核一遍，并写一条单测钉死。
- **验证顺序**：改上游常量 → 编译 → 单测 → 出包。
- **依赖/方法签名不匹配时，先读上游源码而不是猜**（`:car:api` 契约层看不到实现）。
