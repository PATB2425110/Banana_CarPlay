# DBPlay 调试参考（长尾细节，不自动注入）

被 `MEMORY.md` 引用。`MEMORY.md` 只留结论与指针，完整推理与日志证据放这里。

---

## A. 无线 CarPlay 出画面（2026-09-28 打通）

- **黑屏第一嫌疑永远是"UI 没进画面页"，不是解码器。** `showVideo` = `phase == ACTIVE`，而
  `CarPlayScreen` 必须被 compose 才会创建 `TextureView` → `attachVideoSurface`。上游链路全绿
  （session active / screen stream active / H265 帧不断）却黑屏时，**先查 `canvasSizeProvider()`
  报的是不是回落值**（`primaryDisplay()` = 屏宽 − 刘海 inset，真机 2400−87=2313）；是回落值 = UI 从未进过画面页。
- **本机硬解上限 `1920x1088`**（`/vendor/etc/media_codecs_holi.xml`，Holi/骁龙 6 Gen 1），
  而横屏全屏画布 `2314x1080` → 必须夹取，否则 `MediaCodec.configure()` 抛 `BAD_VALUE`
  且**只有车机端黑屏、iPhone 侧全绿**。夹取由 `car/core-bridge/CarVideoSizeLimiter` 做
  （整数运算，别用浮点：2314→1920 压线时浮点会抖掉一个对齐步长）。
- ⚠️ **HEVC 在本机硬解会间歇丢色度（整屏偏绿），已定位为"视频层专属的平台竞态"**：
  - `c2.qti.hevc.decoder` @1920x896 → 2/4 绿；`c2.android.hevc.decoder` @1056x492 → 0/4；
    `c2.qti.avc.decoder` @1920x896 → 0。
  - 像素 `(0, 95.2, 0)` = BT.709 limited 下 `Y=16,U=V=0` 的理论值 `(0,95.5,0)`。
  - **决定性判据**：同一张绿屏里我们 Compose 画的胶囊 R/G/B≈221/226/225（正常白），只有 iOS
    画面区绿 → 不是 screencap 失真、不是窗口合成，**只有视频层坏**。
  - 已逐项排除（绿与不绿逐字节相同）：hvcC、解码器输入/输出 MediaFormat（`dataspace=513` /
    `standard=1` / `range=1` / `color-format=2130708361`）、`Query output surface allocator BAD_INDEX`、
    `SurfaceUtils: connectToSurface(reconnect)`、AdrenoGLES/BLASTBufferQueue 日志；两轮全量日志
    归一化 diff 只有 GC/JIT 与随机数差异；首帧大小也无关。
  - ⇒ **媒体层无残留差异，纯属解码器之后的平台竞态**（机制假设：多平面图形缓冲的 fence/布局竞态，
    色度平面未就绪就被采样 → 读成全 0）。
  - 根治方向（未验证）：`TextureView` → `SurfaceView` 绕开 App 的 GL 外部纹理采样；但本机 HEVC
    与 H.264 画布相同（都 `chosen=1920x896`）、零收益，**不值得做**。
- **HEVC 在本机换不到任何画质收益**：`hevc=true/false` 的 `video size clamped` 都是
  `chosen=1920x896 decoderMax=1920x1920`。⇒ `CarSessionSettings.hevc` 出厂默认**已改 `false`**。
- **`hevc_software` 出厂默认 `true`**（Google 软解），但本机有可用硬解，软解只白烧 CPU；
  尺寸夹到 1920x896 后硬解一次 configure 成功。
- 设备侧开关：`shared_prefs/car_ui_settings.xml` 的布尔 `hevc` / `hevc_software`（`run-as ... sed -i`）。

## B. 本机环境坑（Windows + PowerShell 5.1 + Git Bash）

- **PowerShell 工具不回显 stdout**：要输出就 `Set-Content` 写文件再 `Read`。
- **含中文的 `.ps1` 必须存 UTF-8 with BOM**，否则 PS 5.1 按 GBK 解码、乱码破坏语法。
  校验：`[System.Management.Automation.Language.Parser]::ParseFile($p,[ref]$null,[ref]$e)` 看 `$e.Count`。
- **`PATHEXT` 只有 `.CPL`**：`Get-Command <名字>` 找不到 PATH 上的 `.exe`，要试 `<名字>.exe`。
- **无法从 PowerShell 执行 Git Bash 的 `openssl.exe`**（无输出无退出码）。需要密码学时用 .NET：
  .NET Framework 4.x **没有** `X509Certificate2.GetECDsaPublicKey()` / `ECDsa.ImportPkcs8PrivateKey()`；
  用 `CngKey.Import(pkcs8, CngKeyBlobFormat.Pkcs8PrivateBlob)` 拿私钥，公钥从
  `$cert.PublicKey.EncodedKeyValue.RawData`（65 字节 `04||X||Y`）手工拼 `BCRYPT_ECCPUBLIC_BLOB`
  （magic `0x31534345` + `cbKey=32` + X + Y，共 72 字节）经 `CngKeyBlobFormat.EccPublicBlob` 导入。
- **批量删除被守卫拦截**：`Remove-Item -Recurse -Force` 报 `[safe-delete][SAFE_DELETE_BULK_GUARD_ERROR]`；
  脚本/测试改成每次新建唯一目录，不要删。
- **Kotlin DSL 依赖声明必须带括号**：`testImplementation(libs.junit)`；中缀写法报 `Expecting an element`。
- ⚠️⚠️ **Kotlin 块注释是「可嵌套」的 ⇒ 注释正文里绝不能出现 `/*`**。
  在 KDoc 里写 `` `image/*` `` 会**再开一层注释**，整个文件从那一行起解析错位：
  后续所有声明被吞进注释 → 大量莫名其妙的 `Unresolved reference`（连定义在下面的
  private 函数也找不到），直到某处 `*/` 把注释提前关掉，又冒出
  `Syntax error: Expecting member declaration`（列号正好落在 `*/` 之后第一个字符）。
  2026-09-28 在 `MainActivity.kt:97` 踩过一次，症状极具误导性（报错行和真凶隔了 230 行）。
  ⇒ **写 MIME 类型时改成引用常量**（`[AIRPLAY_ICON_MIME_TYPES]`）或写 `image/…`；
  自查：`grep -n "^ *\(\*\|//\).*/\*" --include=*.kt -r .`
  （字符串字面量里的 `"image/*"` / `"*/*"` 无害，只有注释正文里的才致命）。
- **`strings` 命令不存在**；看二进制字符串用 `grep -a -o`。但 **APK 的 `AndroidManifest.xml` 是二进制
  XML、字符串池 UTF-16**，`grep -a` 搜 ASCII 一定搜不到 → 用 python
  `zipfile.ZipFile(apk).read("AndroidManifest.xml").decode("utf-16-le", errors="ignore")`；
  查 dex 类名 `unzip -p <apk> "classes*.dex" | grep -a -o "Lcom/dbtool/carplay/ecarx/[A-Za-z]*"`。
- ⚠️ **同一文件的多个 Edit 不能并行**（Edit 是读盘→替换→写回，并行时后写覆盖前写）：
  曾对 `CarPlaySessionBridge.kt` 并行发 3 个 import Edit **只有 1 个存活**；2026-09-28 又在
  `SettingItem.kt` 踩一次（报 `Unresolved reference 'MutableInteractionSource'` /
  `'collectIsPressedAsState'` / `'background'`）。
  → **同文件多处改动必须串行**，改完用 `grep -n` 把所有标记点一次性列出核对。
- ⚠️ **Bash 工具里出现 `powershell` 字样会被安全守卫拦截**（"Invoking PowerShell from Bash
  bypasses PowerShell security checks"）。改文档里的 powershell 代码块要用 Edit 工具，
  不要用 python heredoc 写。
- **`adb` 不在 PATH**：用全路径 `/c/Users/Santali/AppData/Local/Android/Sdk/platform-tools/adb.exe`。
- ⚠️ **ffmpeg 必须用 Windows 风格路径** `C:/...`（Git Bash 的 `/c/...` 读 webp 报 No such file）；
  写单张 PNG 必须加 `-frames:v 1`。ffmpeg 在
  `C:\Users\Santali\AppData\Local\Microsoft\WinGet\Links\ffmpeg.exe`。
- ⚠️ **uiautomator 在模拟器上不可用**（`null root node returned by UiTestAutomationBridge`）
  ⇒ 只能截图 + 像素采样（`_scratch/probe_px.py`）。
- ⚠️ **adb TCP 设备每次 Bash 调用后掉线**：必须在**同一次调用内**先 `adb connect` 再用。
- 辅助脚本在**工作区根** `C:\Users\Santali\Desktop\CarPlay\_scratch\`（**不在仓库里**）：
  `adb_tap.py`（按文本点击，支持 `ANDROID_SERIAL`）、`dump.py`、`probe_px.py`（区域取色直方图）、
  `find_rects.py`（找纯色块外接矩形）、`make-icon2.py`（图标生成）。

## C. 构建与 Git 流程坑

- 构建：`export JAVA_HOME="C:/Program Files/Eclipse Adoptium/jdk-17.0.19.10-hotspot"`
  （**必须用 Windows 风格 `C:/...`**；Git Bash 的 `/c/...` 会被 Gradle 报成
  `C:\c\Program Files\...` 不存在）
  → `./gradlew :car:app:assembleDebug --console=plain --no-configuration-cache --no-daemon`。
  单测 `./gradlew :car:core-bridge:testDebugUnitTest --no-daemon`。2~3 分钟，用后台任务跑。
- ⚠️ **必须加 `--no-daemon`**（2026-09-28 实测）：Gradle 9.5 在 daemon 下做 **artifact transform**
  时会随机报
  `FileNotFoundException: ~/.gradle/caches/9.5.0/transforms/.internal/locks/*.lock (拒绝访问。)`，
  且只在"要为新依赖做新 transform"时出现（旧 transform 已缓存时不复现）。目录本身可写（`touch` 成功）。
  加 `--no-daemon` 后稳定通过；仍偶发时放开沙箱执行（`~/.gradle/caches` 在工作区之外，
  沙箱会拦写入）。
- ⚠️ **`refs/remotes/*` 的写入会被静默丢弃**（本机环境怪癖，`git update-ref` 报成功但不落盘，
  `find .git/refs/remotes -type f` 为空；`refs/heads/*` 与 `refs/tags/*` 正常）。
  ⇒ 已把 fetch refspec 改成 `+refs/heads/*:refs/origin/*` 与 `+refs/heads/*:refs/upstream/*`，
  现在 `git log upstream/master`、`git log origin/dev`、`git merge --ff-only upstream/master` 都可用。
  残留：`git branch -r` 仍为空，看远端用 `git ls-remote --heads`。
  **这也是历史上"只能用 tag、`git log upstream/master` 报 unknown revision"的真正原因。**
- ⚠️ **但别再用 tag 当"最新"**（2026-09-30 更正）：上游**可能不打 tag 就直接往前推 `master`**
  （那次 tag 列表一个没变，`master` 却前进了 5 个提交）⇒ **`upstream/master` 才是最新**，
  tag 只适合确认"某个版本的边界在哪"。同步基线**记 SHA**（见 `MEMORY.md` §二）。
- ⚠️ **脚本目录不能叫 `tools/`**：上游根 `.gitignore` 第 21 行有 `tools/`，**不带前导斜杠、匹配任意层级**
  （`git check-ignore car/tools/x.ps1` 也命中）。两个反直觉事实：① **嵌套 `.gitignore` 救不了**
  （父目录被排除时无法 re-include 其中文件）；② 搬到 `car/tools/` 也无效。
  ⇒ 唯一零上游足迹的解法是**换名字**，本项目用 `scripts/`。
- 对比两仓库**必须先规范化换行符**（`diff --strip-trailing-cr`）：本地 CRLF、上游 tarball LF，
  否则把 483 行差异虚报成 7114 行。`git ls-files --eol` 查状态。
- ⚠️⚠️ **绝对不要在 Bash 里跑 `git rm`**（2026-09-28 实测，代价惨重）：
  执行 `git rm -q car/ui/.../connection/CarPlayConnectionAnimation.kt` 时命令被 SIGTERM 打断，
  结果**整个 `car/ui/src/main/java/com/dbtool/carplay/ui/` 目录下 29 个 `.kt` 全部消失**，
  并且留下一个 0 字节的 `.git/index.lock` 让后续所有 git 命令报
  `Unable to create '.git/index.lock': File exists`。
  恢复：`rm -f .git/index.lock` → `git checkout -- car/ui/src/main/java/...`。
  **未提交的编辑无法恢复**（新建的文件因为不在索引里，直接永久丢失）。
  ⇒ 删文件改用：① 先 `git commit` 把当前改动落盘；② 再删；
  ③ 或干脆不删（留个死文件也比丢一整棵树便宜）。
- ⚠️ **长时间/长命令要留意 SIGTERM**：被中断的命令可能留下半完成状态（锁文件、部分写入）。
  关键改动先提交，再做破坏性操作。
- ⚠️⚠️ **Gradle 配置缓存：`doLast` 闭包不许引用脚本顶层 `val`**（2026-09-28 踩到，整个构建失败）。
  现象：`--dry-run` 都失败，报
  ```
  Configuration cache problems found in this build.
  - Task `:car:app:packageDebugResources` … : cannot serialize Gradle script object references …
  - Task `:car:app:packageDebug` … : cannot serialize Gradle script object references …
  ```
  **指纹**：报错的任务恰好等于被加了 `doLast` 的那些任务（这里是 `package` 前缀的两个），
  其余任务正常 —— 一看就能定位到"哪个闭包"。
  根因：Kotlin DSL 里脚本顶层 `val` 是**脚本类的成员**，`tasks.configureEach { doLast { … } }`
  里的闭包读它们就等于捕获脚本实例，而配置缓存要求任务动作可序列化。
  修法：在**配置阶段**先把值取成**局部量**，闭包只捕获 `File`/`String`/`Int`：
  ```kotlin
  tasks.configureEach {
      if (!name.startsWith("package")) return@configureEach
      val stateFile = versionStateFile      // ← 先落地成局部量
      val name = dbplayVersionName
      doLast { stateFile.writeText(...) }   // ← 只捕获局部量
  }
  ```
  验证：`./gradlew :car:app:assembleDebug --dry-run` 应输出 `Configuration cache entry stored.`
  （注意：本项目构建 APK 仍**必须** `--no-configuration-cache`，因为版本号与时间戳在配置阶段取值，
  缓存命中会跳过整个配置阶段 —— 见 `MEMORY.md` §四。）
- 截图查看：**无 PIL**。看全尺寸 PNG 直接用 `Read`；裁剪/抽帧用 `ffmpeg`。
  `wm size` 报的逻辑值可能与 PNG 实际尺寸不同（真机报 `1080x2400`，PNG 是 `2400x1080`）。
- **模拟器 `192.168.10.12:5555`**（Xiaomi 2304FPN6DC，`1920x1080` @ **density 160**）：
  1dp = 1px，**等价于"直接在 dp 坐标下看设计稿"** —— 判断圆角/间距比例时用它最准
  （真机有 density 缩放，看起来会"大一圈"）。
  改完 prefs 后**必须 `am force-stop` 再 `am start`**：不 force-stop 的话
  `am start` 只会把 intent 交给已在运行的实例，设置不会重读。
- ⚠️ **Kotlin 测试函数名（反引号）里不能有 `.`** —— JVM 层禁止方法名含 `.` / `;` / `[` / `/`，
  报错是 `e: …Test.kt:NNN:N Name contains illegal characters: ..`（**注意它会把一个点写成两个点**，
  照这个信息去找会找不到）。2026-09-29 踩过：用例名里写了 `softap.conf` ⇒ 编译失败。
  写文件名时用「softap 配置」这类说法，或换成 `_`。
- ⚠️ **别对同一个文件同时发多个编辑**：并行编辑各自基于同一份旧内容 ⇒ 后写的覆盖先写的，
  而两条都回"成功"。2026-09-29 踩过：给 `CarAppController.kt` 同时加两处 import，
  只落下一处 ⇒ 编译报 `Unresolved reference 'ExecutorService'`。**同一文件逐条改。**

### C.1 积压一堆改动后怎么拆成主题提交（2026-09-29 实操）

跨会话攒下的改动常常**一个文件里混着两个主题**，一次性提交会让历史没法读。
可用"hunk 级暂存"拆开，但有个**必须知道的坑**：

> ⚠️ `git diff -U0` 的 hunk 头部尾部那段文字（`@@ -1084,0 +1089,10 @@ private fun WindowSection(`）
> 是**该位置之前最近的那个函数**，**不是这段插入属于哪个函数**。
> 照着它判断归属会**把内容插到错误的位置**（实测：把 `LOG_TAIL_SIZE` 与诊断页 KDoc
> 插进了另一段 KDoc 中间，产出语法错误的文件）。
> **判据只能是 hunk 的 `+` 行内容本身。**

做法：

1. 先用 `git diff -U0 -- <file> | awk` 打出每个 hunk 的序号 + 前几行新增内容，
   按**内容**分组，不按标签分组；
2. 用一个小脚本按序号筛 hunk（只保留 `diff --git` / `index` / `---` / `+++` 头
   + 选中的 hunk），写到临时补丁；
3. `git apply --cached --unidiff-zero --whitespace=nowarn <patch>`
   —— `-U0` 的补丁**必须**加 `--unidiff-zero`；
4. **暂存后立刻回看** `git diff --cached -- <file>`：确认没有混入另一主题的行。
   这一步不能省，第 1 条的坑就是在这里被发现的。

其它要点：

- 先 `git status --porcelain` 数一遍，再 `git diff --stat` 核对。**两者数量不一致时，
  差额往往是"只有换行符差异"的文件**（`git diff` 显示为空但 `status` 报 `M`）——
  这类文件用 `git checkout -- <file>` 复位掉，别让它们污染提交。
- Windows 上 Python 是原生 exe，**`/tmp/xxx` 会被解释成 `C:\tmp\xxx`**；
  用 `cygpath -w /tmp` 换成 Windows 路径再传给脚本。
- 补漏（例如某个新单测忘了进上一个提交）用 `git commit --amend --no-edit` 即可
  ——前提是**那个提交还没推**。本项目 `origin/dev` 是要推的，推过就别 amend。
- 提交信息用 `git commit -F <临时文件>`（heredoc 写），避免多行中文与反引号被 shell 吃掉。

## D. 真机操作坑（vivo PD2271 / Android 14）

- **装 APK 前先 `adb shell svc power stayon usb`** + `settings put system screen_off_timeout 1800000`。
- **`adb install` / `pm install` 会卡死**，真因是设备弹了 vivo「安全守护提示」确认框
  （`com.android.packageinstaller/PackageInterceptActivity`），**必须人肉点两下**：
  ① 勾「已了解应用的风险检测结果」→ 约 `input tap 311 2118`；② 点「继续安装」→ 约 `input tap 540 2256`
  （屏 1080x2400）。**设备休眠时这个框弹不出来**，会直接判
  `INSTALL_FAILED_ABORTED: User rejected permissions`；关校验器
  （`verifier_verify_adb_installs` / `package_verifier_enable`）**不管用**。
- **`screencap` 在设备休眠时返回全黑**（并退回原生 `1080x2400` 竖屏），不是"保留最后一帧"。
- **`input keyevent 26` 熄屏再唤醒后 keyguard 会回来**，`am start` 起不来、截到锁屏充电界面；
  唤醒后必须补 `wm dismiss-keyguard`，并用 `dumpsys window | grep mCurrentFocus` 确认焦点在
  `com.dbtool.carplay/.app.MainActivity`。
- ⚠️ **拿不到日志的真因不是 vivo 压日志，是 `adb daemon` 每次 Bash 调用都被重置**：
  后台 `logcat > 文件 &` 会被**下一次** Bash 调用连进程一起杀掉，`logcat -d` 只剩 37~442 行。
  **「起 logcat → 跑实验 → 收 logcat」必须在同一次 Bash 调用里完成**：
  ```bash
  for t in CCodec CCodecBufferChannel CCodecBuffers CCodecConfig MediaCodec SurfaceUtils \
           BufferQueueProducer Codec2Client; do "$ADB" shell setprop "log.tag.$t" VERBOSE; done
  "$ADB" logcat -G 16M
  ( timeout 330 "$ADB" logcat -b all -v time > "$S/x.txt" 2>&1 ) & LP=$!
  # ... 同一次调用里跑实验 ...
  wait $LP
  ```
  CCodec 的 D 级日志靠 `setprop log.tag.<TAG> VERBOSE`（native `__android_log_is_loggable` 也认）。
- **会话可能被对端拆掉**：`airplay control closing reason=peer EOF` → `Airplay session ended`
  → `IAP2 RX FAILED: iAP2 link ended`。这是 **iPhone 主动关的**，不是我们栈崩了。
- ⚠️ **`am force-stop` 后紧跟 `am start` 可能报 "intent has been delivered to currently running
  top-most instance"**（vivo `preStart_up` 已把进程拉回）。
- ⚠️⚠️ **连续多轮 `am force-stop` 会让 RFCOMM 连接"卡死"（可持续半小时以上、不自愈）**：
  失败点在 `BluetoothSocket.connect()` 的**第一读**（RFCOMM 通道协商），`dumpsys bluetooth_manager`
  报 `ConnectionState: STATE_DISCONNECTED`（ACL 根本没建），关闭日志 `channel: -1`。
  **恢复**（实测立即生效）：
  ```bash
  adb shell am force-stop com.dbtool.carplay
  adb shell svc bluetooth disable ; sleep 4 ; adb shell svc bluetooth enable ; sleep 8
  adb shell am start -n com.dbtool.carplay/.app.MainActivity
  ```
  复位后立刻 `RFCOMM connected` → `IAP2 READY` → `AuthenticationSucceeded`。
  **成因**：`am force-stop` 绕过 `CarPlayController` 的 `closeWireless*` 收尾（代码本身齐：
  `CarPlayController:1079` + `BluetoothRfcommDuplexStream:188` 都有 `close()`），本地/对端都留旧
  RFCOMM 会话 → 新连接被拒。**App 侧修不了**（Android 13+ 应用不能关自己的蓝牙适配器），
  只能复位或重配对。正常退出路径不受影响 ⇒ **调试期特有的坑**。
- **`RFCOMM attempt=1/1` 的 `1/1` 是候选设备序号**（`attempt=${index+1}/${devices.size}`，
  `CarPlayController.kt:1472`），**不是重试预算**；失败后无外层重试。
- **`dumpsys bluetooth_manager` 里 `directlyConnected=0` 是常态**（成功轮也是 0），不能当失败判据。

### D-2. 网络模拟器（2026-10-07 实测：192.168.10.12）

用于**验证服务端链路**（如灰度更新下发）——不需要 CarPlay 硬件，能装 APK、能发网络请求即可。

| 项 | 实测值 |
| --- | --- |
| 设备 | Xiaomi 2304FPN6DC（ishtar）/ Android 12 / **sdkInt 32** / **x86_64** |
| **adb 端口** | ⚠️ **不是 5555（被拒），是 `5556`** —— 端口扫描后逐个试出来的 |
| 屏幕 | `wm size` 报 1080x1920，但**截图实际是 1920x1080（横屏）** |
| VIN | 无（上报 `vin` 为空，属正常） |
| `run-as` | ❌ release 包 `package not debuggable`，看不到应用私有 prefs/文件 |

**踩坑（都值得复用）**：

1. ⚠️ **每次新 Bash 调用都会重启 adb daemon ⇒ 连接丢失**（`device not found`）。
   ⇒ **`adb connect` 必须和后续操作写在同一条命令里**（与 D 章节"logcat 必须同一次调用"同源）。
2. ⚠️ **`/sdcard` 会被 Git Bash 转成 Windows 路径**（`adb pull /sdcard/x.png` → `无法 stat C:/.../sdcard/x.png`）
   ⇒ 需要 **`MSYS_NO_PATHCONV=1`**（用 `adb shell` 时同理）。
3. 🔴 **截图被 `Read` 缩放显示，不能按显示图尺寸算点击坐标**：
   显示图宽 1080 但真实 1920 ⇒ 按显示坐标点会**误触别的 App**（实测误触了车机自带高德）。
   ⇒ **先读 PNG header 拿真实宽高**（`struct.unpack('>II', data[16:24])`），
   坐标 = 显示坐标 × (真实宽/显示宽)。
4. ⚠️ **`uiautomator dump` 对本项目 Compose 界面常返回 `null root node`** ⇒ 拿不到控件坐标，
   只能靠截图目测 + 换算。
5. ⚠️ **模拟器后台跑着车机自带的导航 App**（高德），它会持续刷
   `DBTool-NL: onNotificationPosted` 日志并占前台 ⇒ **`am start` 后要 `dumpsys activity | grep ResumedActivity` 确认焦点**。
6. 💡 **`CarUpdateManager` 全程不打日志**（只有 UI 状态变化）⇒
   **验更新弹窗必须看截图，看 logcat 是白费**。相对地 `dbplay-profile` 有 `车辆档案已上报：deviceId=…`。

---

## E. USB 主机能力 —— 有线 CarPlay 的环境硬约束（2026-09-29 定论）

### E.1 怎么判一台机器能不能当 USB 主机

有线 CarPlay 的第一步是枚举 iPhone（`UsbManager.deviceList`）。**这一步失败时应用侧
完全看不出原因**：列表恒为空，界面一直停在「等待 iPhone 接入」，看着像"插了没反应"。
用 shell 看三处即可定性：

| 探针 | 有 USB 主机 | 没有 USB 主机 |
|---|---|---|
| `ls /sys/bus/` | 列表含 `usb` | **不含 `usb`** ← 最可靠 |
| `ls -d /dev/bus/usb` | 存在（`001/002/...`） | 不存在 |
| `grep -i usb /proc/devices` | 有 `189 usb_device` | 无 |

⚠️ `android.hardware.usb.host`（`pm list features`）**不能**当判据：车机 ROM 常声明它，
但内核没有 USB 子系统。实测那台云手机就声明了该 feature。

### E.2 两台实测结果

- **`192.168.10.12:5555`（云手机 / 虚拟化 Android，`ishtar`）**：三处全无 ⇒ **不能做 USB 主机**。
  宿主是 Intel i5-12600KF（`/proc/cpuinfo` 的 `model name`；`uname -m` 报 aarch64 是假象），
  `/sys/class/` 是 x86 PC 的集合（`dmi`/`msr`/`cpuid`/`pci_bus`/`nvme`/`ata_port`）。
  ⇒ **有线 CarPlay 在这台机器上物理不可能，与 DBPlay 代码无关。**
  同理可解释它的另两个"故障"：热点 `WifiService: Permission denied`、蓝牙无适配器。
- **`10CD8G0XC6001JJ`（vivo V2271A / Android 14）**：`/dev/bus/usb` + `/sys/bus/usb/devices` 都在
  ⇒ 可做 USB 主机（端到端还要 OTG + 真 iPhone）。

### E.3 应用内探测的坑（写这条时踩到的）

想把这个事实回显到诊断页，用 `File("/sys/bus/usb/devices").list()` 探测，
**在 vivo 上误报成"不可用"**。原因：

> `File.list()` 对 **SELinux 拒绝（EACCES）** 和 **路径不存在（ENOENT）**
> **都返回 `null`，不抛 `SecurityException`**。

所以"读不到" ≠ "不存在"，两者无法区分。正确写法是**只在能证明时下结论**：

1. `/sys/bus` 可读 → 看列表里有没有 `usb`（唯一能给出**否定**结论的判据）；
2. `/dev/bus/usb` 可读 → 判"支持"；
3. 两条都读不到 → **无法判定**（正常手机大多落这里，SELinux 不开放这两条路径）。

实现：`AndroidCarSystemAdapter.probeUsbHost()`（`car/platform-android/`）+
三态类型 `CarUsbHostSupport`（`car/api/.../system/CarSystemAdapter.kt`）+
回显在 设置→诊断→「有线连接 / USB 主机」。**只做回显，不拦连接流程**。

> 通用教训：用 `File.list()` / `File.exists()` 做能力探测时，
> **"读不到"必须与"不存在"分开处理**，否则在 SELinux 收紧的正常设备上必然误报。

### E.4 有线链路的静态配置（已核对，无缺陷）

- `car/app/src/main/res/xml/usb_device_filter.xml` 声明了 **Apple VID 1452**（只写 vendor-id，
  不枚举 product-id）+ 上游的 CH341 `6790/21778`。app 层资源会**覆盖** `common/` 的同名文件，
  已用 `aapt2 dump xmltree` 确认打包结果里两条都在。
- 合并清单里只有 `.MainActivity` 带 `USB_DEVICE_ATTACHED` + `meta-data`，且 `launchMode="singleTask"`
  ⇒ 插拔不会重建 Activity（不会打断会话）。
- `CarPlayRuntimeConfig.iphoneDevices` 二开层**不赋值** ⇒ 上游回落到 `IphoneUsbMatcher.appleVendor()`
  （匹配任意 Apple 设备），这是期望行为，不是漏配。
- 有线依赖的 `com.shilapi.xcertplay.network.CarPlayVpnService` 已在合并清单里。
- `CarPlaySessionBridge` 起本地 MFi 环回服务与 transport 无关 ⇒ 有线 + 本机软件认证可用。

⚠️ **已知缺陷（未修，属上游文件）**：`shared/.../IphoneUsbHost.kt:permissionPendingIntent` 用
`FLAG_IMMUTABLE`，而 `UsbManager.requestPermission` 在 **Android 12+ 要求 `FLAG_MUTABLE`**
（系统要往那个 PendingIntent 的广播里填 `EXTRA_PERMISSION_GRANTED`）⇒ **授权结果永远收不到**。
本车机是 Android 9，走不到这条路径，所以现场无感；一旦换 Android 12+ 车机就会踩到。
**要改必须先登记 `PATCHES.md`，并会破坏"足迹复核为空"这条硬规则——改前先问用户。**

### E.5 ★ 有线 USB 在本车永远起不来（2026-09-30 实车实证；机制见 §E.5.6，修复 = PATCH-0009）

**现象**：插上 iPhone 后，有线链路**从未**建立过。`logcat_app.txt` 时序：

```
13:38:15.713  IAP2 CLOSE [wireless-tunnel]        ← 无线先被拆掉
13:38:21.712  wired iPhone USB permission requested
13:38:28.891  wired opening iPhone USB data paths
13:38:28.893  usbmux iface=1 ok
13:38:28.894  ncm config=6 control=3/0 data=4/1
13:38:28.896  claim iface=3/0 class=2 subclass=13 proto=0 ok=false   ← 第一次
13:38:28.896  UsbDeviceConnectionJNI: close
   …22 秒内共重试 9 次（到 13:38:50.377），ok=true 零次…
```

全程**没有** `0x4301 carplay-start-session` ⇒ 有线一次都没起来。

**根因假设（未证实）**：`claim iface=3/0`（class `0x02` / subclass `0x0d` = 标准 CDC-NCM 控制接口）
是 `UsbDeviceConnection.claimInterface()`；**内核已经绑定该接口时它必返回 false**
（userspace 抢不过内核驱动）。最可能是本车内核的 `cdc_ncm` 驱动已经认领了它。
⇒ **2026-09-30 15:13 包的新证据把这条钉得更死**（同一配置里 iface 1 可 claim、iface 3/0 不可），见 **§E.5.2 推论 1**。

**排除项**（说明"不是挑错接口"）：
- `NcmFunctionDiscovery.findCdcNcm` 用的是标准 CDC-NCM 判据，且 `readNcmHostMac` **成功**读到
  `hostMac=c2:6c:0c:61:b9:4e` ⇒ 接口挑得没错。
- `describe` 里有两组 NCM 形态（`3/0:2.d.0x1` 与 `5/0:2.d.0x0`），`firstOrNull` 取 **3/0**，
  1 个 endpoint，形态合理。
- 与 DiPlay 同源工程 `diff` 两边 `NcmFunctionDiscovery.kt` **完全相同** ⇒ 不是"选接口"的问题。

**⚠️ 连带影响**：上游 `transport` 是**配置项**（`CarPlayTransport{WIRED,WIRELESS}`，无 AUTO，见 §E.5.1），
**不是自动切换**；但一旦设成 `WIRED`，本车就 **无线不启用 + 有线起不来 = 彻底没画面**，必须改回无线才恢复。
（旧表述「插线即切有线」**不准确**，已按 `CarPlayController.start():314` 更正。）

**上游代码位置**（全在 `shared/`，要动必须先登记 `PATCHES.md`）：
- `transport/NcmUsbBridge.kt` `open()`：`:256` `claimInterface(first, true)`、`:257-261` 打 `claim iface=`
  日志、`:262` 失败即抛 `IphoneUsbException.DeviceUnavailable`、`:269` claim data、`:282` `setInterface`。
- `orchestration/CarPlayController.kt` `openNcm()` `:1374-1388`（自己 `usbManager.openDevice` 新建 connection）。
- `transport/IphoneUsbHost.kt` `openIap2UsbSession()` `:261-262`（claim USBMUX iface）。
  另 `:246-251` `setConfiguration 6 reported failure; claiming anyway`（不是主因）。

**⚠️ 证据缺口**：`logcat_system.txt` 的时间窗只覆盖 13:39:51–13:39:59（**8 秒**），
**没有盖住 13:38 的故障段**，也缺 kernel/dmesg ⇒ 当时无法证实"内核占用"。
⚠️ **0.7.8 包同样缺**：`logcat_system.txt` 覆盖 15:13:45.7–15:13:53.1，而有线尝试在
15:13:16–15:13:26 ⇒ 依旧没盖住。**别指望系统通道解释 app 日志里更早的事件。**
⇒ 补证据的做法（2026-09-30 晚落地）：插线窗口快照（§E.5.3）+ 采 `bConfigurationValue`
/ 接口 `driver` / `id -u`（§E.5.6）。**要坐实根因只能靠这个，继续在应用日志里猜没有出路。**

**0.7.6 的只读探测（A 方案）**：诊断包新增 `system/usb_topology.txt`，
读 `/sys/bus/usb/devices/` 下每个节点的 `idVendor`/`bInterfaceClass`/`driver` 软链，
解析成 `CarUsbInterfaceBinding`/`CarUsbTopology`（`car:api` 纯函数，可单测）。
- 判据：`driver=usbfs` = Android USB 栈接管（**正常，可 claim**）；
  `driver` 为其他名字（`cdc_ncm` / `rndis_host` …）= 内核功能驱动占用（**userspace 抢不到**）。
- `occupiedAppleNcmControls` 非空 ⇒ 坐实根因。
- ⚠️ **Apple NCM 控制接口只认 class `0x02` + subclass `0x0d`**；NCM **数据**接口 class 是 `0x0a`
  （CDC-Data），**不算**控制接口（否则会把"数据口被绑"误报成"控制口被抢"、指向错接口号）。
- ⚠️ **命令必须单行**（`;` 分隔、末尾 `true`），否则踩 §F 那个 `unexpected 'do'` 坑。
- ⚠️ 走 `CarSystemShell`（root），**只 `peek()` 不 `ensure()`**；拿不到通道 ⇒ `available=false`
  （**"未采集" ≠ "本机没问题"**）。

### E.5.1 上游有线实现链路（2026-09-30 逐行读码，全部在 `shared/`）

**入口是配置项，不是自动切换**：`CarPlayTransport { WIRED, WIRELESS }`（`orchestration/CarPlayRuntimeConfig.kt:8`，**无 AUTO**）。
`CarPlayController.start():314` 只有 `transport == WIRED` 才注册 USB 权限/attach receiver，然后 `startMfi()`。
⇒ **「插线即切有线」的说法要改口**：不是自动，是用户把设置从无线改成有线（见 §E.5.2 的实测）。

**状态机**（`CarPlayController.kt:160`）：`Phase { IDLE, MFI, WIRELESS, IPHONE, REENUMERATION, DATAPATHS, CONTROL }`
有线路径 `IPHONE →(REENUMERATION)→ DATAPATHS → CONTROL`。

1. **发现/授权**：`checkIphoneAvailability():1215` → `iphoneHost.discover()`（按 Apple VID `0x05ac` 过滤，
   `IphoneUsbMatcher.appleVendor()`）；`requestIphonePermission():1231` + 轮询兜底 `pollIphonePermission():1288`
   （有些 ROM 不广播授权结果）。
2. **分支判据 `:1265`**：`IphoneCarPlayConfiguration.find(device) != null` ⇒ 直接 `openDataPaths()`；
   否则 `beginReenumeration()`（最多 `MAXIMUM_REENUMERATION_ATTEMPTS` 次），再不行才 fail
   `"iPhone did not expose a complete CarPlay USB configuration"`。
3. **重枚举 `:1314` → `IphoneUsbHost:141`**：`controlTransfer(0xc0, request=0x52, value=0, index=4, 1B)`
   —— LIVI 实证的 Apple vendor request；发完**立刻 close 连接**，等 `ACTION_USB_DEVICE_ATTACHED` 拿新 device。
4. **选配置 `IphoneCarPlayConfiguration.find():30`**：遍历**所有** config（id 因机型而异，不能写死），
   优先「USBMUX(`ff/fe/02`) + CDC-NCM(`02/0d`) + Apple Ethernet(`ff/fd/01`)，退化「USBMUX + CDC-NCM」。
   → 打 `carplay config chosen=N available=[…] detail=…`。
5. **通道 A：USBMUX（iAP2 控制）`openIap2UsbSession():233`**
   `setConfiguration(config)`（**:246 失败只 `Log.w` 继续**）→ `usbMuxInterface()` → `usbMuxEndpoints()`
   （优先 `0x04` OUT / `0x85` IN，否则唯一 bulk 对）→ **`claimInterface(usbMux, true)` `:261` 失败即抛**。
   返回 `Iap2UsbSession`（`UsbRequest` + `requestWait` 阻塞读写）。
6. **通道 B：NCM（以太网，跑音视频）`openNcm():1374` + `NcmUsbBridge.open():244`**
   ⚠️ **自己又 `usbManager.openDevice(device)` 新建一个 connection**（`:1387`，与 USBMUX 那条**独立**）；
   `NcmFunctionDiscovery.find()`：control = class `0x02`/subclass `0x0d`，data = class `0x0a` 且有 bulk 对（优先 alt=1）；
   `NcmUsbBridge.open` 顺序：`readNcmHostMac()`（CDC Ethernet functional descriptor `0x24`/`0x0f` 取 MAC 字符串索引
   → `GET_DESCRIPTOR(string)`）→ **`claimInterface(control, true)` `:256` 失败即抛**（日志 `claim iface=`）
   → control.id != data.id 时再 claim data → `setInterface(data)` 选 alt 1 → 起 `ncm-status-in` 守护线程 drain 中断端点。
   数据面：`send()` 以太网帧→NTB16 block→bulk OUT；`recv()` bulk IN→重组 NTB16→拆帧（`Ntb16Codec`）。
7. **上层 `runStack():1392`**：`Iap2UsbMuxHost.open()`（USBMUX v2 多路复用）→ `LockdownPairingClient` 配对
   → `LockdownCarKitClient.open()` 开 `com.apple.carkit.service` → `Iap2Session.open()` 建 **iAP2 CSM**
   → `attachVpn(ncm, hostMac)` 把 NCM 挂进 `CarPlayVpnService` → `Iap2WiredControlClient(csm, MFi).run()`。
8. **有线 vs 无线的 AirPlay 差异**：无线 = AirPlay over Wi-Fi TCP（Bonjour + RFCOMM 引导 + iAP2 over BT → Wi-Fi 隧道）；
   有线 = AirPlay over **NCM 以太网 + IPv6 link-local**（`config.linkLocal`）+ VpnService tun，桥在 `network/Ipv6NcmBridge.kt`
   （NCM 承载 Ethernet II，tun 是 L3 ⇒ 桥负责剥/补以太网头，NDP 交给内核）。

### E.5.2 ★ 0.7.8 包（15:13:52）把失败点钉死在 `claim iface=3/0`，并**修正 §E.5 的两处旧判断**

日志 → 代码行一一对应：

```
15:13:20.230  wired iPhone USB permission granted            CarPlayController:1261
15:13:23.519  wired opening iPhone USB data paths            :1355
15:13:23.519  carplay config chosen=6 available=[1..6]       IphoneCarPlayConfiguration:34
15:13:23.521  setConfiguration 6 reported failure; …anyway   IphoneUsbHost:249   ← 只 warning
15:13:23.521  usbmux iface=1 alt=0 out=0x4 in=0x85           IphoneUsbHost:258
15:13:23.521  carplay config chosen=6（第二次，openNcm 重选）  :1375
15:13:23.521  ncm config=6 control=3/0 data=4/1 status=0x87  CarPlayController:1382
15:13:23.523  ncm descriptor hostMac=c2:6c:0c:61:b9:4e      NcmUsbBridge:250   ← EP0 通
15:13:23.523  claim iface=3/0 class=2 subclass=13 ok=false   NcmUsbBridge:259   ← ★ 卡这里
```

- **★ 推论 1（推翻"本包不支持 cdc_ncm 假设"）**：`openNcm` **只在 `Iap2SessionResult.Connected` 回调里**执行
  （`:1360-1362`）⇒ 日志里出现 `ncm config=` 就**证明 USBMUX iface 1 的 claim 成功了**
  ⇒ **config 6 实际是生效的**。同一配置里 iface 1 能 claim、iface 3/0 不能
  ⇒ **更强烈指向 iface 3/0 被内核驱动占用**（§E.5 旧假设成立）。
- **★ 推论 2（`usb_topology.txt` 是第三种假阴性）**：`appleNcmControls: 0` **不能**用来否定内核占用。
  采集时（15:13:52）所有 `UsbDeviceConnection` 早已 close，Android 把设备退回**默认配置**
  （`1-1:2.0` snd-usb-audio / `2.1` 无 driver / `2.2` usbhid，**没有 3/0**）
  ⇒ 这时 `/sys/bus/usb/devices` 里**根本看不到 NCM 接口**。与 §E.7-3「拔线太晚」是**不同成因的同类假阴性**：
  这次是「配置已回退」。**要抓现场只有插线快照一条路**，而这份包的快照又没落盘（见 §E.5.3）。
- **★ 推论 3（`readNcmHostMac` 成功 ≠ 接口可用）**：它走 **EP0 控制传输**、且在 claim **之前**，
  所以"读到 hostMac"只证明**控制传输通、描述符可读**，**不能**证明接口可 claim。别拿它当"接口没问题"的证据。

### E.5.3 0.7.8 插线快照未落盘 —— **已定位并修复**（2026-09-30 晚）

`system/usb_snapshots.txt` 只有一条 `2026-09-30 15:13:52.355 采集诊断包前补采`；
插线发生在 15:13:20–15:13:27，**那一刻的滚动快照不在**。

**根因（已坐实，读码）**：`CarUsbSnapshotStore.capture()` 全工程**只有一个调用点**
—— `CarDeveloperMode.collectAndUpload()` 里的"采集诊断包前补采"。它自己的 KDoc 写着
"在插线那一刻落盘"，但**插线那一刻根本没有代码调它**。所以 `CarUsbSnapshotStore` 的 KDoc
第 25 行那句"本对象在**有线链路每次尝试打开时**（无论成败）就采一份"是**没兑现的设计意图**。

⚠️ 连带发现：`collection_manifest.txt` 里那句 `1 次有线尝试（插线当时落盘、**才是判断有线根因的现场**）`
是**硬编码文案**，不是证据 —— 它把"补采那一份"说成了"插线现场"，现场的人据此以为拿到了证据。**已改**：
清单现在把每份快照的 `reason` **原样列出来**（`CarDiagnosticPackager`）。

**修复**：新增 `CarUsbAttachWatcher`（`car/core-bridge/.../developer/`），在
`USB_DEVICE_ATTACHED`（按 vendor `0x05ac` 过滤）时**从插线那一刻起连采 6 份**（间隔 2 s，
覆盖"权限弹窗 → vendor request 重新枚举 → 再 attach → 切配置"那 10 秒窗口），
`DETACHED` 时再补一份。用**本应用自己的动态接收器**（`car/app` manifest 已有 Apple
`vendor-Id=1452` 声明）⇒ **零上游足迹**。
⚠️ 不变量：`WINDOW_INTERVAL_MILLIS(2000) ≥ CarUsbSnapshotStore.MIN_INTERVAL_MILLIS(1500)`
（否则 `capture` 会静默 return false，"插线了但没快照"与"没插线"无法区分）——
已由 `CarUsbAttachWatcherTest` 钉死。
⚠️ **限制**：读 `/sys/bus/usb/` 要 adb 通道（应用 uid 读不到）⇒ **通道没起来的那次插线仍采不到**。
这一点由清单如实体现（文件缺失 = 当时没通道），不要再用"有没有快照"反推"有没有插过线"。

### E.5.4 断连归因别过度解读

`AirPlaySession.kt:318` 的 `closeReason = "control I/O failed: ${error.message}"`，
`Socket closed` 是 `SocketException` 的通用消息 ⇒ **只能说明控制 socket 已关闭，无法区分「对端断」还是「本地 teardown」**。
另注：0.7.8 包 `effective_settings.txt` 写 `transport: WIRED`，但 15:12:53 跑的是**无线**
⇒ **中途改过设置**（无线→有线），15:13:09 的断开很可能是**改设置触发 controller 重建**的本地 teardown。
（推断；`debugLogs: false` 时切换痕迹不打日志，无法直接证实。）

### E.5.5 DiPlay（同源二开）有线方案对比 —— **claim 逻辑逐字节相同，差异全在数据面**

DiPlay = `shihabal3amri/DiPlay`（本地 `C:\Users\Santali\Desktop\CarPlay\DiPlay`），基于 xcertplay，包名 `com.shihab.diplay`，
目标车机 **BYD DiLink**；README 明确宣称 "Wired USB and wireless CarPlay" 可用。

**★ 结论 1：claim 逻辑一模一样 ⇒ DiPlay 也没解决 `claim iface=3/0`。**
`IphoneCarPlayConfiguration.kt` / `IphoneUsbHost.kt` **逐字节相同**；`NcmUsbBridge.open()`（含 `claimInterface`）也相同
⇒ 它**没碰**那段。而 DiPlay 在 BYD 车机上有线**能用**
⇒ **变量在车机内核，不在代码**：BYD 内核没占用 iPhone 的 NCM 控制接口，我们（Flyme Auto / QUALCOMM CS11）占用了。
**这是对 §E.5「内核占用」假设的强力旁证**（同样的代码，一边通一边不通）。

**★ 结论 2：DiPlay 自主加了 3 处**有线数据面**改进**（`94c7563 Add BYD navigation and connection improvements`，2026-09-26；
`git log -S "directReadBuffer"` 实证是它引入的，**不在上游**）：

1. **NCM bulk-IN 改用持久异步 `UsbRequest`**（`ByteBuffer.allocateDirect` + 常驻 request），替掉同步 `bulkTransfer()`。
   其注释给的理由很关键：`bulkTransfer()` 在**整个等待期**把 `byte[]` 钉在 **JNI critical section**，
   **阻塞 ART 的 GC thread flip**，进而**阻塞该连接上所有其他 USB 传输** ⇒ 表现为**视频/音频 ~0.8 s 卡顿**。
   超时的 request 仍留在队列 ⇒ 两次调用之间**不丢数据**；该连接上它是**唯一**的 `requestWait()` 使用者。
2. **NCM 状态端点改短轮询**（`STATUS_POLL_TIMEOUT_MILLIS=20` + `sleep(500)`）替掉 1000 ms 长阻塞，同理为少占 JNI critical section。
3. 关闭时显式 `cancel()` + `close()` 那个 request（唤醒阻塞在 `requestWait()` 的读线程）。

**★ 结论 3：上游 xcertplay 走的是另一条路，两条互补不冲突。**
上游 `24ac767 fix: Rendering lag`（2026-09-13）做的是**消除内存分配**：预分配 `readBuffer` + `bufferedSize` 游标
+ `appendBuffered` 原地扩容，替掉 `buffered += chunk` 与 `buffered.copyOfRange(...)`（减 GC 压力），
**但保留了同步 `bulkTransfer`**。
⇒ 上游治「分配/GC」，DiPlay 治「JNI critical section 钉住」。**两边都没做对方那半**。

**⚠️ 结论 4：DiPlay 的 `shared/` 不是「上游新版」，不能整体照抄。**
它的 `transport/Iap2ControlDeadline.kt` 在上游已被重构为 `deadlineAfter(...)`，且缺 `onReady/onStopped` 回调与
`Iap2HidMessages`（HID）支持 ⇒ DiPlay 基于**更早**的快照（`3b67c80` 2026-09-25 重置公开源码）+ 自己的改动；
xcertplay 的 `shared/` 反而**更新**（含上游 `3753867`）。⇒ **只挑它独有的改动**，别整目录覆盖。

**可借鉴性**：持久异步 `UsbRequest` **只作用于有线 NCM 路径**（无线不走 USB bulk）
⇒ 我们车上**触发不到**（有线起不来）。**一旦有线修好，这是必做项**（否则 ~0.8 s 卡顿）。
⚠️ 但它**解释不了**我们无线 `fps=28`（协商 60）—— 无线不经 USB bulk，fps 另有原因，别记混。

### E.5.6 ★ 两条独立的 `-EBUSY` + 修复（PATCH-0009，2026-09-30 晚）

**核心洞察：应用日志里那两个现象，各自对应一种完全不同的根因，而它们长得一模一样。**

| 日志现象 | 内核侧机制（源码依据） | 后果 |
|---|---|---|
| `setConfiguration 6 reported failure; claiming anyway` | `proc_setconfig()`（`drivers/usb/core/devio.c`）切换前遍历**当前配置**的接口，任一 `usb_interface_claimed()` 为真即返回 `-EBUSY` | 配置**可能没切过去** |
| `claim iface=3/0 class=2 subclass=13 proto=0 ok=false` | `usb_claim_interface()`（`drivers/usb/core/driver.c`）见 `intf->dev.driver != NULL` 即返回 `-EBUSY` | 接口抢不到 |

⇒ **配置没切过去**时，接口 3 在当前配置里**根本不存在** ⇒ claim 返回 `-ENOENT`（也是 false）；
**配置切过去了但被 `cdc_ncm` 抢走**时才是真 `-EBUSY`。**两者要解绑的是不同的驱动。**

**唯一能分开它们的判据 = "当时设备生效的配置号"**：sysfs 只为**当前生效配置**创建接口节点，
所以接口节点名 `<设备>:<配置>.<接口>` 里的配置号就等价于生效配置。实车 0.7.8 包的 dump
（采于默认配置态）只有 `1-1:2.x` 节点 ⇒ 那一刻生效配置是 **2**（audio+hid），
而 CarPlay 配置是 **6**。⚠️ **这份 dump 采于 claim 失败之后**（所有 connection 已 close、
设备退回默认配置），所以它**证明不了 claim 那一刻的生效配置**——这正是要补插线快照的原因（§E.5.3）。

**修复 = 在切配置/claim 之前，用 root 通道把内核驱动从 iPhone 的接口上解绑。**

- **上游改动 `PATCH-0009`**（已登记）：新增 `shared/.../transport/IphoneUsbInterfacePreparer.kt`
  （`fun interface`，`prepare(device): String?`，默认 `None` = 恒返回 null），
  `CarPlayController` 构造函数尾加带默认值的 `interfacePreparer`，并在
  **两处**调用：`openDataPaths()`（切配置**前**）与 `openNcm()`（切配置**后**、claim **前**）。
  - ⚠️ **必须两处**：内核在**每次配置切换后**会重新给新配置的接口做驱动匹配
    （`usb_set_configuration` → 逐个 `device_add` → 同步 probe）⇒ 切配置前解掉的会被**重新绑回来**。
  - ⚠️ 为什么没有 Adapter 出路：`IphoneUsbHost` 是 **final class** 且被 `CarPlayController` 内部 `new`；
    `openDataPaths`/`openNcm` 都是 `private` ⇒ 二开层两头都够不着（论证见 `PATCHES.md` PATCH-0009）。
  - ⚠️ **一处真实行为变化**：`openDataPaths` 原来在**主线程**直接调 `openIap2UsbSessionAsync`
    （调用链走 `mainHandler.post`），现在整段挪到 `executor` —— 因为解绑要发 shell 命令，
    在主线程会卡 UI。`onStatus` 仍先发、`phase` 仍同步设置，只有真正打开晚一个 executor 排队时间。
- **二开层实现**：`car/core-bridge/.../usb/CarUsbKernelDriverRelease.kt`。
  按 `UsbDevice.deviceName`（`/dev/bus/usb/001/005`）换算 `busnum`/`devnum`，在 sysfs 里
  **精确匹配这一台**（busnum + devnum + vendor **缺一不可** —— `devnum` 会被内核**复用**），
  把每个 `driver` 非 `usbfs` 的**接口节点名**写进 `/sys/bus/usb/drivers/<drv>/unbind`。
  - ⚠️ 脚本**单行**、末尾 `true`（同 §F 那条 adb shell 逐段执行的坑）。
  - ⚠️ 必须用 **`echo`（带换行）而不是 `echo -n`**：sysfs 的 bind/unbind 用 `sysfs_streq` 比对、
    会自己去掉行尾换行；而 mksh 的 `echo` **不保证**认 `-n` ⇒ 真写进去的是 `-n 1-1:2.0`、**静默不解绑**。
  - ⚠️ 刻意**不按 vendor 全扫**：那会把车上别的 Apple 外设（键盘的 `usbhid` 之类）一起干掉。
- **注入点**：`CarAppServices` 新增 `peekSystemShell()`（**函数**而不是属性 —— `adbSession`
  声明得更晚，属性初始化顺序会取到未初始化值）→ `CarUsbKernelDriverRelease` →
  `CarPlaySessionBridge(usbInterfacePreparer = ...)` → `CarPlayController`。与诊断采集**共用同一条** adb 通道。

**⚠️ 这条修复成立的前提是"通道是 root"**：`unbind` 是 `root` + `0200`，`shell`(2000) 写不动。
所以本次**同时**在诊断里采了 `id -u` / `id -un`，`usb_topology.txt` 会写 `shellIsRoot`。
若实车 `shellIsRoot: false` ⇒ 解绑会全部 `FAILED`（结论里会点明"需要 root"），方案作废、要另想办法。

**诊断增项（本次，全在 `car/`，零上游足迹）**：
- `bConfigurationValue`（★ 分开两种根因的唯一依据）、`bInterfaceNumber`、`bAlternateSetting`；
- `/sys/bus/usb/drivers/` 清单 —— **`hasCdcNcmDriver` 语义修正**：旧实现是"原始输出里出现过
  `cdc_ncm` 这个词"，而输出里只有接口的 `DRIVER` 行 ⇒ 它实际问的是"有没有接口**正绑着**它"，
  却对外宣称"本机存在 cdc_ncm 驱动"。二者在"驱动存在但没绑任何接口"时**结论相反** ⇒ **是会撒谎的判据**。
- `id -u` / `id -un`（root 能力），放在 `ROLE CONTEXT` 节点里（**不是** DEVICE/INTERFACE，
  所以不会污染接口列表）。
- `CarUsbTopology` 新增 `activeConfiguration` / `interfaceConfigurations` / `shellIsRoot`，
  `render()` 把它们放在最前面（现场第一眼要看的）。

**⚠️ 待实车验证（未在车机验证，车机不在手边）**：
1. `logcat_app.txt` 里有没有 `usb interface prepare: ...` / `usb interface prepare (post-config): ...`；
2. 那行里是 `解绑 N 个` 还是 `⚠️ 失败 N 个 —— unbind 需要 root`；
3. `usb_topology.txt` 的 `shellIsRoot` 与 `activeConfiguration`；
4. `claim iface=3/0 ... ok=true` 是否终于出现。
5. ⚠️ **别把 `setConfiguration 6 reported failure` 当主因**：上游 `Log.w` 之后照常继续，
   它在 `None` 钩子下是**无害的常态**；真正的判据是 `activeConfiguration` 读到了几。

**下一步（有线通了之后才是必做项）**：移植 DiPlay 的持久异步 `UsbRequest`（§E.5.5 结论 2），
消除 `bulkTransfer` 把 `byte[]` 钉在 JNI critical section 造成的 ~0.8 s 卡顿。

### E.6 ★★★ 颠覆性发现：车机热点根本不在 wlan0 上（2026-09-30 0.7.6 包实证）

**0.7.6 包 `1790750973269_981bfaa0` 的 `XCExt.hotspot.probe` 段给出了全网唯一的完整网络快照**，
它推翻了 §五 里"车机原生热点在 eth0.3"的旧记录 —— **正好相反**：

```
ip addr:  没有任何 192.168.15.x 地址！全部只有 198.18.34.15/16
12: wlan0: <BROADCAST,MULTICAST> mtu 1500 qdisc noop state DOWN   ← wlan0 是 DOWN 的
13: p2p0:  <BROADCAST,MULTICAST> ... state DOWN
iw dev:   wlan0  type managed      ← 不是 AP！
          p2p0   type P2P-device
ps -A:    hostapd / udhcpd / dnsmasq —— 一个都没有
[22] 本地反射: ssid=Lynk & Co runningSsid=null security=WPA2 iface=null addr=null passphrase=已读到
hotspot plan: 复用车机热点「Lynk & Co」（WPA2） · 来源本地反射（ADB 不可用）
```

⇒ **车机的 Wi-Fi AP 压根不是本机 Linux 网络栈在跑**（`wlan0` DOWN、无 AP 接口、无 hostapd）。
热点是**另一个处理器/模块**（车机 T-Box 或 MCU）广播的，本机只通过
`WifiManager.getWifiApConfiguration()`（日志实证 `call tcam getWifiApConfiguration`）
**读到一个存储配置**，**根本碰不到它的网络接口**。

- **★ 结论 1**：凡是"复用原生热点"的路径，我们**拿不到热点接口名，更拿不到它的 IP**
  ⇒ `CarNativeHotspotInfo.iface` / `hostAddress` **必然为空**（本次 `iface=null addr=null runningSsid=null`，
  与 `CarNativeHotspot.kt` 的 `hostAddress: String? = null` 默认值吻合）。
- **★ 结论 2（解释"通告地址 198.18.34.15"）**：既然复用路径拿不到热点接口/地址，
  上游 `ManualHotspotManager` 只能自己挑 —— `interfaceScore()` 给名字打分
  （`ap*`/`softap`→100、`p2p*`→80、`wlan*`→70、**其他→0**），本机 `wlan0` **是 DOWN 的**、
  于是**全 0 分**里靠地址加分胜出的是 **`eth0` 家族（`198.18.x`，site-local +20）**
  ⇒ 通告 `198.18.34.15`。**这不是"枚举顺序随机"，是"没有一张网是热点网"时上游退到了车载内网**。
- **★ 结论 3（为什么居然还能连上）**：iPhone 侧 `peer=192.168.15.8` 照样连上了，
  且 `airplay connection accepted from /192.168.15.8` 一路成功
  ⇒ iPhone 是**走车机热点那张网**发起的，而我们**监听在 `::`（全接口）**所以收得到；
  但**回给 iPhone 的 RTSP URL 是 `rtsp://198.18.34.15/...`（32 次）** ⇒ iPhone 如果能直达就没问题，
  这张网大概率有路由（车机两层 NAT）。**这是本车能用的原因，也是最大的不确定性来源**。
- ⚠️ 这条**推翻了 §五"车机原生热点在 eth0.3（以太网 VLAN）"** —— 那是把"存储配置里的接口线索"
  当成了实际 AP 接口。`eth0.3` 名字得 0 分、地址 `198.18.34.15/16` 是 `ecarx_ap_vp_route` 表里的
  车载内网地址，**与 iPhone 所在的 `192.168.15.0/24` 毫无关系**。

### E.7 0.7.6 暴露的我方实现缺陷（`usb_topology.txt`）

1. **`DRIVER .` 误判**：`basename "$(readlink "$i/driver")"` 在软链**不存在**时，
   `readlink` 无输出、`basename ""` 返回 `.`（当前目录）⇒ `driver="."` 通过
   `driver != null && driver != "usbfs"` ⇒ **全部误报 `★ 内核占用`**。
   修：`[ -e "$i/driver" ] && basename "$(readlink …)" || echo ""`，或解析侧把 `.`/空当未读到。
2. **非接口目录被当接口**：`/sys/bus/usb/devices/*` 下还有 `power`/`subsystem`/`ep_00`/`ep_81`/
   `of_node`/`driver`，被一并列出（实测 24 行里绝大多数是垃圾）。修：只收 `:N.M` 形式节点
   （或含 `bInterfaceClass` 的才当接口）。
3. **采集时机太晚**：探测只在用户点"采集诊断包"那一刻跑（14:49:27），
   而插线是 14:46:29–14:47:03、**早已拔线** ⇒ 本次结论"未发现 Apple NCM 控制接口"**是假阴性**。
   修：插线事件触发时就落盘一份（或采集时提示用户插线再采）。

## F. 实车诊断包怎么读（2026-09-29 起）

用户从车机导出的包放在 `C:/Users/Santali/Desktop/CarPlay/日志/<N>DBPlay_Diagnostic/`。
结构：`logcat.txt`（全量）、`logcat_app.txt`（只本进程，**先看这个**）、
`system/collection_manifest.txt`（**appVersion / Android 版本 / 车型都在这里**）、
`system/system_property.txt`、`system/package_status.txt`（多半只有权限拒绝）。

⚠️ **`logcat.txt` / `logcat_app.txt` 只有本应用自己的 pid** —— 采集走的是应用自己的 uid，
而 `READ_LOGS` 是 signature|privileged。要看 system_server / SurfaceFlinger / WMS
那一侧，认 **`logcat_system.txt`**（2026-09-29 起新增，走 adb 通道，uid = `shell`）。
**有没有这份文件由清单里的 `systemLogcatLines:` 一行说了算**：报行数＝采到了，
写"未采集"＝当时没有可用的 adb 通道（`AdbShellSession.peek()` 为空，即本次进程
从没起过会话），**不是**采集失败。判断任何"主线程某段时间没日志"之前先看这一行。

### F.1 先看这两行，别急着下结论

```bash
grep -nE "hotspot plan|ADB hotspot failed|热点方案" logcat_app.txt
```

`hotspot plan:` 一行就决定了整条链路的走向：

- `复用车机热点「XXX」` ⇒ 走的是车机自带热点，**根本用不到随包二进制**；
- `ADB 独立热点「DBPlay」` ⇒ 要自建，才会去查 `lib/arm*/` 里的二进制。

⚠️ **两次采集可能是完全不同的分支**（2026-09-29 那两份就是这样：1 号包复用车机热点、
真跑通了；2 号包走自建、第 1 步就挂）。不要拿一份包的结论去解释另一份。

⚠️ **先看 `hotspot plan:` 那一行里的凭据**（2026-09-30 补）：行尾现在带
`ssid=… 加密=… 密码 N 位`（`CarHotspotCredentials.summary`）。**必须与自建第 8 步
「写入本地配置」detail 里的那组逐字相同**——不同就是"两个真相"回来了（那次故障的形态：
网卡广播 `WPA2/12345678`、报给上游 `WPA3/空密码`）。对照命令：

```bash
grep -nE "hotspot plan|热点凭据|写入本地配置|校验实际广播的 SSID" logcat.txt
```

`probe done:` 那行现在也带 `加密 …` 与（不一致时）`⚠️ 实际广播「X」≠ 存储配置「Y」`。
⚠️ **自建成功后再跑探测，`iw dev` 读到的是我们自己的 AP**（名字就是自建那个），
所以"存储配置 ≠ 实际广播"这条 mismatch 有可能是**我们自己造成的**，不是车机的锅。

### F.2 AirPlay 流类型映射（别记错，会误判故障点）

| type | 含义 | 备注 |
|---|---|---|
| **110** | 主屏（视频 H.264） | `STREAM_TYPE_MAIN_SCREEN` |
| **111** | 副屏 | `STREAM_TYPE_ALT_SCREEN` |
| **100 / 101** | 主 / 副音频 | |
| **102** | 主音频（高码率，AAC_LC） | 实车走的是这条 |
| **130** | 数据（iAP2 隧道） | `STREAM_TYPE_DATA` |

定义在 `shared/.../airplay/AirPlaySession.kt` 的伴生对象。
⇒ `airplay TEARDOWN types=[102] activeBefore=[130, 110, 102]` 拆的是**音频**，不是视频。

### F.3 判断"画面到底出没出"

```bash
grep -nE "video decoder configured|rendered first frame|video stats|video decoder detached" logcat_app.txt
```

- `video decoder configured name=…` ⇒ 编解码器选对了；
- `video decoder rendered first frame` ⇒ **画面真的出到 Surface 了**；
- `video decoder detached from surface` ⇒ 用户离开了画面页（**不是故障**）；
- `video stats …` 每 5 秒一条，是唯一的流畅度证据。

2026-09-29 车机实测（1920x1080 H.264）：`inputFps`/`decodedFps` 在 **18~56**、
均值约 30，偶有 `syncSkips=53` / `maxOutputAgeMs=2060` 的停顿。
⇒ **能用但不流畅**，这是当前基线，不是新问题。

### F.4 两条已修的坑（都是实车日志逼出来的）

**① `CarVideoSizeLimiter` 在 API 28 上会选错解码器。**
症状是日志里那句误导性极强的
`E video size clamp exhausted codec=video/avc requested=1920x1080@60 decoderMax=256x256`。

根因：`isHardwareAccelerated` / `isSoftwareOnly` 都是 **API 29** 才有的属性，
API 28 上原来两个判断都返回 false ⇒ 落到 `usable.first()`＝列表里**任意**一条，
取到的那个声明上限只有 256x256；而真正被用的是 `OMX.qcom.video.decoder.avc`（1920x1088）。
已修：API < 29 时按命名约定判断（`isSoftwareDecoderName`，前缀
`OMX.google.` / `c2.android.` / `OMX.ffmpeg.` / `c2.ffmpeg.`），
并且**三处日志都带上 `decoder=<名字>`**——缺了名字根本没法判断
是"设备真这么弱"还是"我们挑错了"，这是定位的关键。

**② 「LOH 中毒」**（`ADB-HOTSPOT.md` §3.5 有完整版）。
Android 9 车机上 `LocalOnlyHotspot` 的三条回调一条都不来 ⇒ 60 秒超时 ⇒
框架侧请求泄漏（`cleanupFailedStart` 没有 reservation 可关）⇒
**同进程内此后每次 LOH 都秒失败** `Caller already has an active LocalOnlyHotspot request`。
已修：`bridge/hotspot/LocalOnlyHotspotPoison.kt`（纯函数，只认上面两条文案）+
`CarPlaySessionBridge.localOnlyHotspotUnusable`（**进程内**，刻意不持久化）⇒
第二次起**快速失败**，文案可执行。
⚠️ 第一次仍要白等 60 秒，中毒只能靠试出来。

### F.5 卡在「无线通道就绪」怎么查（2026-09-29 实车，根因已修）

症状：手机提示 CarPlay 已连接、**封面能投到车机**，但声音画面都不上车，界面停在
「无线通道就绪」（= 上游 `RunningWireless` → `CONNECTING`）。

**先分开两条链路，否则一定查错方向**：

- 封面 / 歌名走的是 **iAP2 蓝牙 RFCOMM**（`0x5001 NowPlayingUpdate`，再由
  `LocalCoverHttpServer` 用 `200 OK` 交给车机媒体卡片）——它**与 AirPlay 音视频无关**。
  "封面能投"只证明 iAP2 通，**不能**用来推断 WiFi 侧正常。
- AirPlay 走 **WiFi**：`RunningWireless → WirelessActive` 要
  `wirelessHandoffRequested && wirelessTunnelReady`，即 iPhone 先加入车机热点、
  再在 WiFi 上建第二条 iAP2 隧道。

**第一条要查的：把我们发出去的 SSID 与车机实际在广播的 SSID 摆在一起比。**

```
0x5703 → [1] SSID: "Lynk"                        ← 发出去的（来自 getWifiApConfiguration，存储配置）
iw dev → Interface wlan0 / ssid car / type AP     ← 实际在广播
```

不一致 ⇒ iPhone 去连一个不存在的网络 ⇒ 永远关联不上 ⇒ 卡死，**且没有任何报错**。
`hostapd` 只在启动时读一次配置，改名不会让它重启 ⇒ 这种漂移会长期存在。
**自建分支一样会中**：判据只查 hostapd / udhcpd / 地址，不查网卡实际广播谁的 SSID
⇒"别人家的 AP + 我们加的地址"也能凑成「热点已就绪」。

**确认口径**：`airplay connection accepted` 与 `rendered first frame` **全为 0**
= 手机从没连上 7000（就是本条）；有这两行才是"连上了但画面没出"（另一类，见 §F.3）。

已修：`native hotspot probe result` 现在带 `ssid=` / `runningSsid=`，不一致时写 ⚠️
到诊断日志与界面日志；自建多一条「校验实际广播的 SSID」步骤（**只记录、不参与判据**）。

⚠️ **已结案（2026-09-29 用户确认）**：包里连上来的设备蓝牙名是 `华为Mete 90`，
那**就是这台 iPhone 的蓝牙名**（用户自己改的）。全日志无 iPhone/Apple 特征是因为
**只看蓝牙名与字符串特征**，不要据此怀疑测试机 —— 设备是 iPhone，
**无线握手本来就该发生**，`airplay connection accepted` 为 0 就是真问题。

### F.6 诊断包完整性：`package_status.txt` 可能整篇是"权限拒绝"

`system/package_status.txt` 由 `dumpsys package <pkg>` 采集，而 `CarShell` 用的是
**应用自己的 uid**（不是那条有 root 的 adb 通道）⇒ 没有 `android.permission.DUMP`
⇒ **每次只会拿到权限拒绝文本**。2026-09-29 实车包 310 字节全是两行
`Permission Denial: can't dump PackageManager …`，而 `collection_manifest.txt` 还写着
`packageStatusBytes: 310` —— 看起来像采到了，**实际一个字的有用内容都没有**。

⚠️ **仍未修**（`641ff4d` 只修了 logcat 那一半）：`shell` uid 有 `DUMP` 权限，
所以走 adb 通道这条命令**本来是能成功的**；没顺手改的理由是按包逐个 `adb shell`
（每个一次进程往返）会明显吃掉 90 s 采集预算，而且会改变一个服务端已在解析的
文件的语义。要做时见 `CarSystemShell`（通道已就绪，直接把 `CarShell.run` 换掉即可）。

**读包时别把 `package_status.txt` 当数据用。** 已修：命中拒绝时在原文**之前**加一行
`# ⚠️ 采集失败：…`（原文保留，不丢"到底是哪种失败"的证据）；输出为空时另标一条。
真想拿到包版本得改走 adb 通道（需给采集器注入 adb 宿主，尚未做）。

### F.7 探测输出会被裁剪，而 `hostapd.conf` 可能是**厂商模板**

**① 三个预算常量**（`:car:api` `CarNativeHotspot.kt` + `CarNativeHotspotProbe.kt`）：
展示 `DISPLAY_LIMIT=4000`、原始日志 `RAW_PER_COMMAND_LIMIT=20000`、logcat 分块 `LOGCAT_CHUNK=3000`。
logcat 里 `[15/1]` `[15/2]` 是**同一步的字符分块号**（`[步/块]`），**不是**"第 2 个文件"——
实车那份 `[15/2]` 是从半句话中间接上的（`# configura` + `tion and open raw sockets`），
看着像串了文件，其实没串。

**② 实车包里有 6 处 `…（本条已裁剪到 4000 字符…）`**：`[8] 路由表`、`[15] hostapd.conf`、
`[19] netstat`（每轮各 3 处，两轮共 6）。**`[15]` 最要命**：
`/data/vendor/wifi/hostapd/hostapd.conf` 是 **AOSP 模板**，前面两百多行全是注释，
按字符裁 ⇒ 4000 字符预算被注释吃光 ⇒ `wpa_passphrase=` / `channel=` / `hw_mode=` / `wpa=`
**一个都没留下**，而这一步的标题偏偏承诺"含明文密码"。而运行中 AP 的 SSID 与密码
正是 `0x5703` 里发给 iPhone 的那两个值（§F.5）。
已修：`CarConfigFileDigest.compact()` 在裁剪**之前**去掉整行注释与空行
（只认 `#` / `;` / `<!--`，`wpa_passphrase=abc#def` 里的 `#` 不动），略去行数写在首行，
`=== 路径 ===` 分隔行保留，全是注释时返回原文（不把一步显示成空白）；
`ssid2=<hex>` 顺手解码成可读 SSID 附在原行后。
未修：`[8]` / `[19]` 的裁剪（非注释型，压缩帮不上，要么抬 `DISPLAY_LIMIT`——会影响界面展示长度，要么各自加更细的 grep）。

**③ ⚠️ `[15]` 读到的 SSID 不是事实。** 2026-09-29 核实 `/data/vendor/wifi/hostapd/hostapd.conf`
是**厂商没改过的模板**：`#ssid=QualcommSoftAP` 还注释着、`ssid2` 是出厂默认
`AndroidShare_4682`（`416e64726f696453686172655f34363832`）、`interface=wlan1`
而 `ip addr` 里**根本没有 wlan1**（全文 "wlan1" 只出现在这两处 dump 里）。
运行中的 hostapd 是 init 拉起的 **pid 2724（用户 `wifi`）**，用的不是这个文件。
⇒ **"网卡实际在广播什么名字"只认 `iw dev`（步骤 `[13] 无线网卡详情`）**，别拿 `[15]` 的 SSID 当事实。

**④ 那四步 `needsRoot` 到底读到了什么**（⚠️ 我先误判成"基本是空的"，纠正如下）：

| 步骤 | 结论 |
|---|---|
| `[15] hostapd.conf` | 读到了，但是**厂商模板**（见上 ③） |
| `[16] WifiConfigStore.xml` | 读到了：`/data/misc/apexdata/...` 与 `/data/vendor/wifi/...` 不存在，**真正在用的是 `/data/misc/wifi/WifiConfigStore.xml`**，内容里 `<NetworkList />` 为空、**没有 SoftAp 段** ⇒ 这台 ROM 的 SoftAP 配置**不在这个 XML 里** |
| `[17] softap.conf` | **读到了，而且有料**：`/data/misc/wifi/softap.conf` 存在，含 `LYNK&CO` + `12345678`（`�` 是结构字段的非 UTF-8 字节；密码与出厂默认一致） |
| `[18] dnsmasq` | 三条路径两条不存在，`dnsmasq.leases` 存在但为空 |

⇒ 于是"这台车机在广播谁的 SSID"现在有**四个**候选：
`getWifiApConfiguration()` 的 `Lynk`（**我们发出去的那个**）、
`softap.conf` 的 `LYNK&CO`、模板里的 `AndroidShare_4682`、`iw dev` 的 `car`（**唯一物理存在的**）。

**⑤ 新扫出的工具缺陷（已修）**：`catMany` 里 `cat` 之后没补换行，而
`/data/misc/wifi/softap.conf` **结尾没有换行** ⇒ 下一个 `=== 路径 ===` 分隔行
跟上一个文件的末尾挤在同一行（实车原文
`…12345678=== /data/vendor/wifi/softap.conf ===`）⇒ **归属当场串掉**，
而"这行来自哪个文件"正是 dump 唯一的产出。已修两处：
`catMany` 每个文件后补 `echo`；`CarConfigFileDigest.compact()` 里兜底把
粘在行尾的 `=== /路径 ===` 拆回行首（只认 `=== ` 后紧跟 `/`，不误拆 `=== pid N ===`）。

**⑥ 新增步骤 `[20] hostapd 真正在用的配置（启动参数 + 配置目录时间戳）`**：
`cat /proc/<pidof hostapd>/cmdline`（`\0` 换成空格）+ `ls -l /data/vendor/wifi/hostapd /data/misc/wifi`。
**刻意排在最后**，免得把已有步骤编号整体挪位（本文档按编号引用过 `[13]`/`[15]`/`[19]`）。
用意：③ 暴露了"读到的 conf 可能是模板"，那就直接问 hostapd 自己用的哪份；
配置目录的 mtime 能进一步佐证哪个文件是老早没动过的。

**⑦ ⚠️ `source=ADB_SHELL` 不代表 SSID/密码来自 adb —— 磁盘上那三份文件全是过期的。**

实车逐条核实（**我一开始就被这个标签误导过**）：

| 来源 | 内容 | 是不是真的 |
|---|---|---|
| `[10] dumpsys wifi` 的 SoftAP 段 | **一条都没匹配上**（grep 无输出、fallback 也没产出） | — |
| `[15] /data/vendor/wifi/hostapd/hostapd.conf` | `interface=wlan1`（**没有这张网卡**）、`#ssid=QualcommSoftAP` 还注释着、`ssid2=AndroidShare_4682` | ❌ 厂商模板 |
| `[16] /data/misc/wifi/WifiConfigStore.xml` | `<NetworkList />` 为空、**没有 SoftAp 段** | ❌ 不含热点配置 |
| `[17] /data/misc/wifi/softap.conf` | 二进制，含 `LYNK&CO` + `12345678` | ❌ 老早的旧值 |
| **本地反射 `getSoftApConfiguration()`** | **`Lynk` / `12345678`** | ✅ **真正被采用的那份** |

而 `merge()` 里 `ssid = adb.ssid ?: local.ssid ?: adb.runningSsid ?: local.runningSsid`
⇒ `Lynk` 来自**本地反射**；可 `source` 照样写 `ADB_SHELL`（因为网卡名、地址确实是 adb 读的）
⇒ **标签在撒谎**，读包的人会把 `[17]` 里那份过期的 `LYNK&CO` 当成车机热点名。

**怎么确认 `Lynk` 就是车机的存储配置**：`ManualHotspotManager` 的校验**通过了**
（我们成功发出了 `0x5703`）⇒ 我们发出去的值 == 平台存储配置 ⇒ 存储配置就是 `Lynk`。
（用户之前填 `car` 被拒的那条 `does not match … 'Lynk'`，`'Lynk'` 指的就是存储配置。）

已修：`CarNativeHotspotInfo` 新增 `credentialSource`（凭据实际来自哪条通道）+
`credentialSourceNote`；`native hotspot probe result` 现在同时打
`source=` 与 `credentialSource=`；`summarize()` 带上提醒。
`merge()` 抽成 `:car:api` 的 `CarNativeHotspotMerge`（纯函数）并补了 9 条单测
—— 它原先埋在要 `Context` 的类里，**这两处优先级一直没有用例兜着**。

### F.8 ⚠️ `Slow dispatch` 先看 `m=` —— 3822ms 是**冷启动**，不是某段代码卡主线程

**判据**：`MainThreadMonitor: Slow dispatch took Nms main h=… m=…` 里
**`h=` 与 `m=` 才是定性依据**，`N` 只说明慢。

| `h=` | `m=` | 含义 |
|---|---|---|
| `ActivityThread$H` | **110** | `BIND_APPLICATION` —— **进程冷启动那一条消息** |
| `Choreographer$FrameHandler` | 0 | 首帧渲染（第一次组合/布局/绘制） |

实车 5 份包全量统计（`for d in 日志/*/`）：

| 时长 | handler | m | 性质 |
|---|---|---|---|
| 1079 / 1083 / 1120 / 1121 / **3822** ms | `ActivityThread$H` | 110 | 冷启动 |
| 820 / 986 ms | `Choreographer$FrameHandler` | 0 | 首帧 |

⇒ **3822 ms 不是"某处代码把主线程卡了 3.8 秒"**，而是**进程冷启动本身**。
`BIND_APPLICATION` 的绝大部分花在**进入 `CarPlayApplication.onCreate` 之前**
（zygote fork、Application 类加载、ContentProvider 安装），**应用侧看不到也管不到**。
（ANR 阈值：输入 5s、广播 10s、服务 20s ⇒ 这个数值本身不构成 ANR 风险，
它影响的是**首帧延迟**。）

**⚠️ 纠正我 2026-09-29 的一个误判**：我当时说"找到了元凶 = `refreshHotspotHint()`
在 `Application.onCreate` 里做 Wi-Fi 反射"——**说重了**。逐毫秒拆开（1120 ms 那一次）：

| 时刻 | 事件 |
|---|---|
| `56.025` | 进程起（`Late-enabling -Xcheck:jni`） |
| `56.130` | `BIND_APPLICATION` 开始（= 57.250 − 1120） |
| `56.130 → 57.056`（**926 ms**） | **无任何应用日志** ⇒ 类加载 / ContentProvider 安装等 |
| `57.056 → 57.204`（**148 ms**） | 我们的 `Application.onCreate`（装平台 / 建服务 / 建控制器） |
| `57.204 → 57.225`（**21 ms**） | `LocalSoftApReader`：`getWifiApState` / `getWifiApConfiguration`（本车机套了厂商 `tcam` 代理）+ `WifiConfiguration->apBand/apChannel` 反射 |
| `57.220` | `avc: denied … name="bus"` = `refreshModel()` → `platform.system.info` 读 `/sys/bus` |
| `57.250` | 派发结束 |
| `57.274` | `Activity onCreate Start` |

⇒ Wi-Fi 反射**只占 1120 ms 里的 21 ms（2%）**，而且落在窗口**尾部**，不是窗口主体。

**顺带钉死一条**：`avc: denied { read } for name="bus"` **全包只出现 1 次**
⇒ `platform.system.info` 是**有缓存**的，**不是**"每写一行日志就读一次 `/sys/bus`"。
（`appendLog` → `refreshModel` 只在 `settings.debugLogs` 打开时才走。）

**仍然修了**（虽然只占 2%）：`CarAppServices.hotspotBriefing` 的文档自己写着
「内部会做 `WifiManager` 的 binder 调用与网卡枚举，**不要在渲染路径上调用**」，
而它恰恰在 `Application.onCreate` 里被调 —— **代码违反了它自己的警告**，
而且这段是**纯浪费**（简报只给设置页看，设置页不是启动页）。

改法（零上游改动）：`CarAppController.refreshHotspotHint()` 把计算丢到
`dbplay-hotspot-briefing` 单线程执行器，算完 `mainHandler.post` 回主线程再落值，
带**世代号闸门**（⚠️ **有线那一支也要 +1**，否则"切到有线 → 在途的无线结果回来"
会把 `hotspotBriefing` 又填回去）。旧值**故意不提前清空**：`hotspotBriefing`
走 `nativeHotspotProbe.cachedInfo(...)`，**从不触发新的 ADB 探测** ⇒ 重算窗口
只有几十毫秒，提前清空反而让设置页那行"本次将使用"闪一下。

**新增启动阶段计时日志**（TAG `carplay-startup`）：
`启动阶段耗时：装平台=Xms 建服务=Yms 建控制器=Zms（本方法合计 …）`。
目的：下次拿包能直接定位那 **148 ms** 落在哪一段，不用再猜。
另：`CarAppServices` / `CarUpdateManager` / `AdbShellSession` 的构造函数已核对
**不起线程、不起进程**（`AdbShellSession` 只 new 一个 `AdbShellRunner`），
不要再往它们身上找冷启动时间。

### F.9 首帧 ≈ 0.8~0.95 s（稳定复现）—— 拆法与已加的实测

**判据**：真掉帧证据是 `Choreographer: Skipped N frames!`（`I` 级，主线程）。
⚠️ **N 的含义**：`N = 距上一帧过了多少个 16.67 ms` ⇒
**间隔起点 = 日志时刻 − N×16.67ms**，不是"从日志时刻往前数 N 帧的渲染时间"。
实车 3 份包稳定出现 `Skipped 46 / 47 frames`（`20:42:40.048`、`20:56:58.220`）
⇒ **首帧 0.78~0.95 s**。`MainThreadMonitor` 那条 `m=0`（`Choreographer$FrameHandler`）
是同一件事的另一个说法。

**逐毫秒拆开 14237 那次**（`Skipped 47 frames` 在 `58.220` ⇒ 起点 ≈ **57.437**）：

| 时刻 | 事件 |
|---|---|
| `57.274–57.309` | Activity onCreate / onStart / onResume（含 `setContent` 注册） |
| `57.320–57.353` | `addView` / `setView` / `Added window` |
| `57.353 → 57.653` | **300 ms 空窗（见下方"读不出来的东西"）** |
| `57.653` | WindowInsets 兼容层反射（`WindowInsets->CONSUMED`、`ViewRootImpl->mAttachInfo` …） |
| **`57.704`** | 首次 `Measuring DecorView`（Compose 首次组合在 `onMeasure` 里跑） |
| `57.967` | 文字布局（`SpannableStringInternal`） |
| `58.004` | 第二次 `Measuring` |
| `58.013–58.033` | 窗口参数 `vsysui=HIDE_NAVIGATION…` → relayout → `Laying out` |
| `58.045–58.046` | 一大批 `RenderNode` 反射首次链接 |
| `58.050–58.075` | RenderThread 起 EGL / 加载 Adreno 驱动（**硬件，不是我们**） |
| `58.115–58.216` | **主线程在跑会话启动的媒体接线**（见下） |
| **`58.220`** | `Skipped 47 frames!` |
| `58.232–58.241` | 第三次 `Measuring` → `Laying out`（**第二帧只要 ~10 ms**） |

⇒ 量级构成：组合 ~270 ms ／ measure+文字布局+二次 measure+layout ~330 ms ／
绘制 + RenderThread/EGL/Adreno 冷启动 ~190 ms。
（⚠️ 这是**量级**，不是精确切分；三段之间有重叠。）

#### F.9.1 ⚠️ 读不出来的东西：这份 dump **只有应用自己的 pid**

`logcat.txt` 里的全部 pid：`14237`(2753 行) / `7867`(670) / `14283`(81) / `8566`(7) / `16480`(5)
—— **全是本应用进程**，**没有 system_server、没有 SurfaceFlinger、没有 WMS**。

⇒ 所以**不能**用"那 300 ms 一条日志都没有"去推断它发生在应用内。
恰恰相反：应用没打日志 + 系统侧**根本没采集** ⇒
**无法区分「应用内计算」与「等 binder 回来 / 等 vsync」**。
以后写结论前先跑一遍 `awk '{print $3}' logcat.txt | sort -u`，确认这份包到底采了谁。

**根因不是"读哪个 buffer"，是"用哪个 uid 去读"**（2026-09-29 已修，提交 `641ff4d`）：
`CarShell.run` 走应用自己的 uid（`ProcessBuilder("sh","-c",…)`），
而 `READ_LOGS` 是 signature|privileged ⇒ `logcat -b main,system,crash` 里
**只有本进程的行**，`dumpsys` 更是直接被 `Permission Denial` 拒
（这就是 §F.6 那个 310 字节文件的来源）。
工程里**本来就有**一条有 root 的 adb 通道（`AdbShellSession`，热点探测在用），
`shell` uid 有 `DUMP` 权限 ⇒ 现在诊断包会多采一份 **`logcat_system.txt`**
（走该通道，同一窗口 / 同一 `-t` 上限），清单里对应 `systemLogcatLines:` 一行。
⚠️ 只 `peek()` 不 `ensure()` —— `ensure()` 会顺手把车机的「ADB 调试」打开。
**新包先看 `systemLogcatLines:`：报行数＝有系统视角；写"未采集"＝当时没有通道。**

#### F.9.2 那 300 ms 是**稳定成本**（跨运行交叉验证）

| | pid 739（20:42） | pid 14237（20:56） |
|---|---|---|
| `Added window` | `39.187` | `57.353` |
| 帧间隔起点（= `Skipped` 时刻 − N×16.67ms） | `39.281` | `57.437` |
| WindowInsets 反射 | `39.479` | `57.653` |
| **`Added window` → WindowInsets（空窗）** | **292 ms** | **300 ms** |
| WindowInsets → 首次 `Measuring` | 55 ms | 51 ms |
| `Skipped` | 46 帧（767 ms） | 47 帧（783 ms） |

两次独立冷启动差 **8 ms** ⇒ 这是**可复现的固定成本**，占首帧约 **38%**。
已加 `Choreographer.postFrameCallback`（见下）来判它是"遍历内部"还是"遍历之前"：
回调**准时**（onCreate 后 ~16 ms）⇒ 帧起点正常，300 ms 花在首次
`performTraversals` 里（`relayoutWindow` / 建 Surface）；回调**迟到 ~300 ms**
⇒ 主线程根本没在跑帧，与遍历无关。两种结论指向完全不同的方向。

**空窗的边界已确认落在应用侧**：`Added window` **不是系统打的** —— 它是
`ViewRootImpl.setView` 自己打的（tag `ViewRootImpl[MainActivity]`，
**pid 14237 = 本进程**，`V` 级）⇒ 窗口注册**已经完成**，那 300 ms 在 `setView`
返回**之后**。`57.300~57.750` 这 450 ms 里全 pid 一共只有 **25 行**，全是我们自己的：

```
57.305–57.309  Instrumentation: onCreate End / onStart / onResume End
57.320         WindowManager-TAG: addView() called with: view = [DecorView@b426911[]]  ← 标题还是空的
57.320         OpenGLRenderer: Skia GL Pipeline
57.330         WindowManager: root.setView: view = [DecorView@b426911[MainActivity]]
57.338         ViewRootImpl: WindowLayout in setView
57.353         ViewRootImpl: Added window
               ← 300 ms 空白（这 25 行里没有一行落在这里）
57.653         Accessing hidden field WindowInsets->CONSUMED (light greylist, reflection)
57.655         … getViewRootImpl / mVisibleInsets / mAttachInfo / Insets->left …
57.704         ViewRootImpl: Measuring DecorView
```

⇒ `addView` → `Added window` 只花 **33 ms**（含 `addToDisplay` 那次 binder）
⇒ **"窗口注册慢"可以排除**；空窗在其**之后**、首次 `Measuring` 之**前**。
⚠️ `WindowInsets->CONSUMED` 那几行是 **AndroidX 兼容层首次转换平台 insets** 触发的
hidden-API 反射（grey list），**不是**我们的代码主动调隐藏 API。
⚠️ `DecorView@b426911[]` 标题为空 → 同地址 10 ms 后变成 `[MainActivity]`，
说明 `addView` 那一刻 `Window` 标题还没设上 —— 这类细节**不要**当因果用。

⚠️ 另：`ViewRootImpl[...]` / `WindowManager-TAG` / `Ooops, something changed!` /
`Measuring … in display …` 这些**都是这个 ROM 打的补丁日志，不是 AOSP 原生** ——
它们的先后顺序**不能**按 AOSP 源码结构去推。

**本轮发现的真问题（只量，未改）**：`CarPlaySessionBridge.start()` 里
`nowPlayingClient.connect()` + `platform.media.attachNowPlaying(...)` 跑在
**调用线程**上，而调用方是主线程 —— 就在下方那段「**不能**把 `startInternal()`
留在调用线程上」的注释**上面**。日志实证 tid=14237：

```
58.115  Context->getOpPackageName 反射
58.119  WifiManager tcam getWifiApState / getWifiApConfiguration
58.145  MediaController: Init
58.183  DBPlay-CoverHttp: 封面 HTTP 服务已启动   ← 绑 loopback ServerSocket
58.216  DBPlay-EcarxMedia: 媒体卡片上报已开启
58.220  Choreographer: Skipped 47 frames!
```

即 `PackageManager` 查询（`canSeeReceiver`）+ loopback `ServerSocket` 绑定
（`LocalCoverHttpServer.start`）+ OneOS `bindService` + 广播器构造，
约 **80–100 ms** 压在首帧上。

⚠️ **本轮刻意不挪它**：挪进 `workExecutor` 会与 `stop()` 里"撤卡片 + 断开
MediaController"的**顺序**耦合（`stop()` 的同步部分先跑、worker 里的接线后跑
就会漏掉一次拆卸），这是会话生命周期里被反复踩过的区域。**先量再改。**

**已加的三处实测（TAG 见括号）**：
- `MainActivity`（`carplay-startup`）：`OnPreDrawListener` 打
  `首帧：onCreate 起 Xms（布局完成、绘制前）`。
  ⚠️ 量"布局完成"必须用 `OnPreDrawListener`，**不能**用 `Choreographer.postFrameCallback`
  —— 后者在帧**开始**时回调（组合还没跑）。
- `MainActivity`（`carplay-startup`）：`setContent` 之后 `Choreographer.postFrameCallback` 打
  `首帧回调：onCreate 起 Xms（onCreate 结束起 Yms）`。
  ⚠️ 它挂在 **CALLBACK_ANIMATION**（同一帧里**早于** CALLBACK_TRAVERSAL）⇒ 回调时刻
  ≈ 帧的开始。**两个点配对**才构成判据：`onCreate 结束 → 帧开始` 与 `帧开始 → 布局完成`
  两段谁占大头，决定那 300 ms 是"等帧"还是"帧内干活"。单看任一个都判不出来。
- `CarPlaySessionBridge.start()`（`XCExt.session`）：
  `媒体接线耗时 Xms（线程 <名字>，上报车机卡片=<bool>）` —— 耗时与**线程名**一起打。

**另**：`ProfileInstaller: Installing profile for com.dbtool.carplay`（`20:57:02.811`）
说明基线 profile 有装 ⇒ **首次安装后那次冷启动最慢**，之后应更快；比较数据时要确认是第几次启动。

### F.10 ★★ 「提权失败」先翻 `system/system_property.txt`，别信异常文案

诊断包里那个 `system_property.txt` 是一份**属性快照**（40+ KB），提权类问题一条就能定案：

```bash
grep -nE "^\[(init.svc.adbd|service.adb|persist.adb|ro.debuggable|ro.secure|ro.build.type)\]" \
  system/system_property.txt
```

**2026-10-06 实证（诊断包 `1791279270080`，deviceId `e46faf699c07`）**：
界面报的是

```
第 5 步「提权探测（adb root → shell → root）」失败：既不是 root，也没有可用的 su。
```

光看这句会以为"车机 ADB 没开 / 不给 root"。**属性快照直接推翻**：

| 属性 | 值 | 说明 |
|---|---|---|
| `init.svc.adbd` | `running` | ADB 开着 |
| `service.adb.tcp.port` | `5556` | 我们自己的口，已生效 |
| `persist.adb.tcp.port` | `5556` | 持久化也生效了 |
| `ro.build.type` | `userdebug` | 允许 `adb root` |
| `ro.debuggable` | `1` | 同上 |
| `ro.secure` | `1` | 所以 adbd 默认跑 shell(uid=2000) |
| **`service.adb.root`** | **`1`** | ⚠️ **`adb root` 其实成功了！** |

最后那条是决定性的：`service.adb.root=1` 说明 adbd **已经被切成 root 模式**。
配合日志里那两行

```
adb root 第 1 次验证未生效：退出码 1：error: device '127.0.0.1:5556' not found
adb root 第 2 次验证未生效：退出码 1：error: device '127.0.0.1:5556' not found
```

⇒ 结论：**`adb root` 成功了，是"验证"这一步把自己绊倒**。根因在
`AdbShellRunner.requestAdbRoot()` 第 3 步循环：

```kotlin
while (attempt < SERIAL_ATTEMPTS) {
    Thread.sleep(...)
    reconnect()                 // ⚠️ 它会【先 disconnect】再重连
    val id = shell("id", ...)   // 用旧 serial(-s 127.0.0.1:5556) → device not found
    ...
}
```

`reconnect()`（`AdbShellRunner.kt:640`）内部：
`disconnect $serial` → `disconnect 127.0.0.1:5556`（**同一个值，重复**）→
`connect 127.0.0.1`（**不带端口**）→ `devices` 解析。
注册出来的序列号与 `resolvedDevicePort` 不一致时，循环体后半段的 `shell("id")` 就落到
一个不存在的设备上。重试 4 轮全是同一个错误 ⇒ 预算耗尽 ⇒ 回落 `su`（走**同一条已删掉
的通道**，同样 `not found`）⇒ 被报成"既不是 root 也没有 su"。**实际是误报。**

**三条可复用教训**：

1. **`reconnect()` 这种"看起来无害的自愈函数"在关键路径上必须先问它的副作用**——
   它会 `disconnect`。凡是"循环里调自愈"的地方，循环体后半段用的句柄可能已经失效。
2. **异常文案只说"哪一步失败"，不说"为什么失败"。** 给用户的指引文案必须先回日志
   取证，否则会出现"让用户去开一个本来就开着的开关"这种自相矛盾的指引
   （本次初版就踩了，见 `HomeScreen.ADB_ENABLE_STEPS` 的 KDoc）。
3. **同一次会话里第二次 acquire 往往成功**（本例 `17:30:48` 第 5 步直接
   `adb shell 本身就是 root：uid=0(root)`，压根没进 `requestAdbRoot()`）。
   所以"重试一次"本身就是一条有效的用户指引，而且成本最低。

**✅ 2026-10-06 同日晚已修**（用户「都修」）：

- `reconnect()` 的 `connect` 由裸 `LOOPBACK` 改为 **`connectTarget`**（带 `resolvedDevicePort`）；
- 新增 `pickResolvedSerial()`：优先挑 == `connectTarget` 的序列号 → 同主机端口 →
  退回宽松的 `parseSerial()` 兜底（**不新增判据、不让"挑不到精确口"变成失败**）；
- 回归钉：`CarAdbDeviceListTest`「重连场景优先挑带端口的目标口而不是裸 loopback」。
  （该测试同时钉住了"厂商口 `192.168.175.1:5555` 不会被误选"这个更危险的形态。）

⚠️ 这条 bug 早在本次修复前就记进过 `MEMORY.md` §29，**当时只记录未修**，
结果实车又踩一次。**教训：能把可用车机判成不可用的 bug，"记录"之后要立刻排进修复队列。**

### F.11 ★ "提前算好的参数" ≠ "实际生效的参数" —— `plan` 与 `ready` 会分叉

同一份诊断包里发现的第二类矛盾（**已修**）：

```
hotspot plan: 自建热点「DBPlay」：wlan0 / 192.168.176.0/24 / 网关 192.168.176.1 / 信道 1
adb hotspot ready iface=wlan0 host=192.168.175.1 subnet=192.168.175.0/24 channel=1
adb hotspot step 7 OK  …网段 192.168.175.0/24；网关 192.168.175.1…   ← 实际值
```

`ifconfig` 确认网卡上就是 `192.168.175.1`。**三代日志全是这一对矛盾。**

**成因**：`CarHotspotResolver.explicit()` 在**建热点之前**就把网段/网关算进 plan，
而 `CarAdbHotspotManager` 拉起时会**沿用网卡上残留的地址**或重新规划
（见 `CarAdbHotspotPlanner` 里"接管残留 AP 时沿用已有地址"那一段）——两组值就此分叉。

`ensureAdbHotspot()` 原先**只把 `channel` 写回**（2026-09-30 为 channel 单独修过一次，
注释里还写着"只在实际读到 >0 的信道时覆盖"）。host / subnet **漏了**。

**危害（本次因为运气好没炸）**：

- `hotspotAlreadyRunningLocally()` 拿 `plan.adbNetwork.hostAddress` 去网卡上找地址
  —— plan 说 `.176.1`、网卡上是 `.175.1` ⇒ **找不到** ⇒ 这条「零 ADB 快路径」静默失效
  ⇒ 每次开机白等约 10 秒（单条 `adb connect 127.0.0.1` 实测 9983ms）；
- 诊断/设置页读到的网段与真实网络对不上，排障时误导现场；
- 上游 `validateApConfiguration()` **只校验信道、不校验网段**，所以它静默通过。

**修复**：host/subnet/channel 三件一起写回 `plan` + `plan.adbNetwork`；
并新增顶层纯函数 `rewriteHotspotSummaryText()` 同步改写 `summary`
（只替换 `：` 之后的参数段、保留决策句、拿不准原样返回；单测 `HotspotSummaryRewriteTest`）。
不改 `summary` 的话，读日志的人会一直看到那两行自相矛盾的数。

**教训**：**一个字段修了就要问"还有没有同类字段"。** 凡是"提前算好、稍后才执行"
的参数，执行完都要把**实际值**写回——否则诊断日志里会出现两个都像真的、互相矛盾的数。

### F.12 ★ 非阻断步骤的"假 FAIL"也要治

`step 12「清理网卡占用者（killall hostapd / busybox）」` 在 0.10.7 包里**每一次都 FAIL**：

```
退出码 1：killall: hostapd: No such process
          killall: busybox: No such process
```

`killall` 的语义是"**一个都没杀到就退出 1**"，而"网卡上本来就没有占用者"
恰恰是**最正常**的情况（首次开机、上一轮已清理干净）⇒ 这是预期结果，不是失败。

**代价**：它成为 `firstFailure`（第一个失败步）的常客，而诊断页与失败页都按
`firstFailure` 定位 ⇒ 读日志的人先被它带偏，真正的失败步反而被推到后面。

**修复**：纯函数 `CarKillallExitCode.isNoTarget(exitCode, output)`（放 `:car:api`，有单测）
——只在"输出含 `no such process` **且不含任何其它错误关键词**"时折算成功；
`permission denied` / `not found` / `invalid argument` 等一律**保留 FAIL**
（把真实失败一起吞掉正是"判据过宽"的老毛病）。

**教训**：**不阻断 ≠ 不影响排障。** 假 FAIL 会污染人类唯一定位入口。

---

## L. 诊断包采集能力（2026-09-30 扩强，对齐 DBTOOL 3.0）★

起因：用户反馈「**开发者-日志采集不够强大，许多数据采集不到**」，并给了 DBTOOL 3.0
的安卓 9 方案（`C:/Users/Santali/Desktop/DBXM/DBBBBB/DBtool3.0`，车机 = 领克 03 /
SDK 28 / userdebug / permissive，**与本工程实车同平台**）。

### L.1 ★ 四条采集缺口（0.8.0 那份包实证，别再重踩）

| 缺口 | 后果（0.8.0 实车包） | 现在怎么修 |
|---|---|---|
| **`-b main,system,crash -t 8000` 合并取** | `logcat_system.txt` 8124 行**只覆盖 9 秒**；`main` 的行**全被挤掉** | 分缓冲区各自取（`logcat_main/system/events/crash.txt`，各 4 万行上限） |
| **只报行数、不报时间跨度** | `systemLogcatLines: 8124` 看着"日志很全" | 清单 + `logcat_access.txt` 都带 `首 → 末` 时间戳（`CarLogSpan`） |
| **`peekSystemShell()` 丢掉 `CommandResult` 的退出码** | 几份 dumpsys 全空，**分不出**"没开 ADB / 超时 / 命令不存在 / 车机真没这服务" | 通道契约升级为 `CarShellResult`（退出码 + `timedOut`），六态落盘 |
| **零个显示信息、零个通道自证** | 「检测不到屏幕」只能靠翻 logcat 里偶然的 `displayId=0` 反推 | `display_app.txt`（**不依赖 adb**）+ `display.txt`（dumpsys）+ `shell_command.log` + `logcat_access.txt` |

### L.2 ⚠️ `-t N` 的时间窗陷阱（本工程最贵的一个量级误判）

`logcat -d -t N` 取的是"**最近 N 行**"，而**上限是缓冲区大小，不是 N**。
车机 `system` buffer 被 `VehicleHal` / `AbsSensorFunction` / `MediaCenterController`
以 **约 900 行/秒**刷 ⇒ **8000 行 = 9 秒**。
⇒ **把 `-t` 调大无效**；`main` 单独取才是有效修法（`main` 的行是 framework 侧 Info，信号最密）。

### L.3 ★ adb 通道契约：本工程**不需要** DBTOOL 的 `__EXIT__$?` 包裹法

DBTOOL 3.0 的 S7-B 是 `"(" + cmd + ") 2>&1; echo __DBTOOL_EXIT__$?"` ——
那是**通用 adb client（`Runtime.exec("adb shell …")`）拿不到退出码**时的补救。
本工程用**自建 adb server + 原生 adb 客户端**（`AdbShellRunner`），
`shell` 协议**本来就返回真实退出码**（`CommandResult.exitCode` / `timedOut` / `ok`）。

⇒ 缺的从来不是退出码，是**上游把它丢了**：`CarAppServices.peekSystemShell()` 里
`.takeIf { result -> result.ok }?.output`。**修法是把退出码带上去，不是解析字符串标记。**

落点（2026-09-30 已改）：
- `CarSystemShell.run(command, timeout): CarShellResult?` —— **null 只表示通道不可用**；
  命令跑过就一定返回结果（哪怕失败）。
- `CarShellResult(output, exitCode, timedOut)` + `ok` / `bytes` / `summary`。
- 消费者全部适配：`CarSystemStateCommand` / `CarUsbTopologyCommand`（**超时但有半截输出
  仍然解析** —— 旧契约把超时压成 null ⇒ 整份证据丢掉 ⇒ 假阴性）/ `CarUsbKernelDriverRelease`。

### L.4 六种"没采到"必须分得开（`DiagnosticStatus`）

`ok` / `无通道` / `超时` / `失败`(退出码非 0) / `被拒` / `为空` / `超时跳过` ——
**下一步动作完全不同**（换时机 / 加预算 / 改命令 / 放弃 / 接受结论 / 调大预算）。
压成一句"未采集"就只能猜，而"为空"**本身就是一条结论**（车机确实没这东西）。

⚠️ 判序不能改：`null` → 超时 → 退出码 → 空 → 被拒。
**超时必须在退出码之前判**：被强杀时退出码是哨兵值，拿它当"命令不存在"会得出相反结论。

### L.5 清单格式（对齐 DBTOOL `collection_manifest.txt`）

每行 `文件名 状态 字节 耗时ms` + 段首汇总（`成功 N / 为空 N / 失败 N / …`）；
**非 ok 的项才附 `why`**（全打会让清单膨胀三倍）。
⚠️ 行数**必须**用 `CarLogSpan.lineCount`：`"".lineSequence().count()` 是 **1**、
`"a\nb\n".lineSequence().count()` 是 **3**（末尾换行多算一行）—— 0.8.0 两个坑都占。

### L.6 ★ `CarPlayMediaSessionService` 是 `exported=true` ⇒ 回环风险

`shared/src/main/AndroidManifest.xml` 里它 `exported="true"` 且带
`<action android:name="androidx.media3.session.MediaSessionService" />`
⇒ **车机上任何应用都能连上它**，而 `handleSetPlayWhenReady` 会**真的把 PLAY/PAUSE
转发给 iPhone**（`Iap2MediaRemoteCommand`）。

已用 `javap -p -c` 反汇编 media3-common-1.11.1 `SimpleBasePlayer.class` 确认：
**`handleSetPlayWhenReady` 只有一个调用点**（`setPlayWhenReady()` 自身，无"值相同就跳过"守卫）
⇒ **不是自激回环，一定是外部有人在调**。

⚠️ 但**我们从未向 iPhone 发过命令**：0.8.0 实车包里 `IAP2 TX` 计数 **0**、`0x68xx` 计数 **0**
（全日志 IAP2 只有 RX：`0x5001`×138 / `0xae01`×4 / `0x4158`×3）。
⇒ 暂停**不是我们发的**。要验证"谁在调"看 `media_session.txt`（每个会话的 controller 包名与 pid）。

### L.7 ★ iAP2 原始帧解析法（0.8.0 包里解出来的，别再重推）

```
raw-body = <u16 参数总长> <u16 参数ID> <值>
```

- `00 11 00 01 …` = body 17B，**group1 = PlaybackAttributes**，内含
  `00 05 00 00 <status>`（**组内** param 5、u32）与 `00 08 00 01 <elapsed>`（param 8）。
- `00 0c 00 01 00 08 00 01 <elapsed>` = PlaybackAttributes 里只有 `ELAPSED_TIME`（18B）。
- `00 0e 00 01 …` = 23B（含 `00 0d 00 07 <APP_NAME>`）。
- ⚠️ **`00 05 00 00 04/05` 不是播放状态**！它是 `0x4158 CommunicationsUpdate` 的 `[0] param`
  （上一轮把它误读成 PLAYBACK_STATUS，本轮已纠正）。
  `Iap2NowPlayingAccumulator` 的常量 `PLAYBACK_STATUS = 0` 是**组内 param id**，
  上层 `body.optionalGroup(PLAYBACK_ATTRIBUTES = 1)` 才是**组 id**。

实证（QQ音乐上报，`00 0d 00 07 51 51 e9 9f b3 e4 b9 90` = QQ+音+乐）：
- iPhone 侧**真的在交替上报 PLAYING(01) / PAUSED(02)**（`00 11 00 01 00 05 00 00 01/02` 交替）；
- **两套元数据在交替**：`playing=true` 时 title 正确；`playing=false` 时 title 变垃圾、
  artist/album **整组错位**（`title=肥皂剧到了结尾, artist=快乐阿拉蕾, album=邵雨涵`）
  ⇒ 第二个来源**把组顺序搞错了**；
- `ELAPSED_TIME` 在 118975 ↔ 119795 之间**来回跳**（非单调）⇒ 也是两套交替；
- **进度推进只有墙钟的 1/15.7**（118.0 s 墙钟推进 7.9 s 媒体时间）⇒ **频繁的短停顿**；
- 音频流 SETUP/TEARDOWN **完全由播放状态驱动**：5 次 TEARDOWN 前最后状态全 `false`、
  5 次 SETUP 后第一个状态全 `true`，而会话本身一直在（`activeBefore=[130, 110, 102]`）；
- 视频帧率同步掉到 **0.8 fps**；`AudioTrack.pause()/stop()/~AudioTrack()` 紧跟 TEARDOWN 后 17 ms。

⇒ 结论：**iPhone 侧（QQ音乐）自己在交替报 PLAYING/PAUSED**，链路跟着它启停。
我们的角色是"忠实转发"，而 `exported=true` 的媒体会话是**唯一已知的注入点**，
必须靠 `media_session.txt` / `audio.txt` / `avc_denials.txt` 验证（`io.dushu.car` 樊登读书
在 `logcat_system` 里出现过活动）。

### L.8 新增/改动的文件（`car:core-bridge`，全在扩展层，**上游足迹未变**）

新增：`CarDiagnosticSnapshot.kt` / `CarLogSpan.kt` / `CarAppStateCommand.kt` /
`CarSystemStateCommand.kt` / `CarShellRecorder.kt`。
改动：`CarSystemShell.kt`（契约升级）/ `CarDiagnosticPackager.kt`（分缓冲区 + 清单 + 自证）/
`CarAppServices.kt`（带上退出码）/ `CarUsbTopologyCommand.kt` / `CarUsbKernelDriverRelease.kt`。

清单：**22 项 adb 侧**（`CarSystemStateCommand.SPECS`）+ **2 项应用内**（`CarAppStateCommand.SPECS`），共 **24 项**。
新增采集项**只加 `SPECS`** —— 打包器、清单、`shell_command.log` 会自动带上。

### L.9 实车包复核（0.8.0，19:28:45 采集）——**媒体键链路首次实锤**

包：`日志/1790767726049_4f268150_241c10985291/DBPlay_Diagnostic`（0.8.0，无线，Android 9，CS11）。
完整报告：同目录 `诊断包分析-0.8.0-20260930-1928.md`。

**⚠️ 修正上一轮的结论**（"0.8.0 包里 IAP2 TX = 0 ⇒ 暂停不是我们发的"）：
那份包只是**没人按方控**。本包 `IAP2 TX` = **164**，其中 `0x6802` × 4（两次按键各 press+release）。

#### 一次物理方控按键 = **3 条媒体命令**（两条通道各发一遍）

| 时刻 | 通道 | 内容 |
|---|---|---|
| 16.739 | AirPlay `hidSendReport` uuid `2a2a2a2c` | `0x03`（`0x00CD` Play/Pause usage） |
| 16.745 | 同上 | `0x00`（抬起） |
| 16.926 | 同上 | `0x03` |
| 16.931 | 同上 | `0x00` |
| 17.351 | iAP2 `0x6802` | raw-body `00 06 00 00 00 00 00 05 00 01 **01**` |
| 17.454 | iAP2 `0x6802` | raw-body `… 00 01 **00**` |

- **AirPlay 那路为什么 4 条**：`Ecarx-Input 方控 key=PLAY_PAUSE action=0/1/**0**` ——
  **一次物理按键车机上报了两次 ACTION_DOWN**；`CarKeyHidMap.shouldForward` 只放行 DOWN
  ⇒ `sendMedia()` 被调 2 次，每次自带 press+release ⇒ 4 条。
- **`XCExt.session steering wheel driving CarPlay HID` 每会话只打一次**
  （`steeringWheelForwardLogged.compareAndSet`）⇒ **不能用它判断"有没有转发"**。
  第 2 次按键没这行日志，但 CSeq 17–20 确实发了。
- 发的是 `index=3`（`0xCD` toggle）不是显式 Pause：`nowPlayingClient.current()?.isPlaying`
  当时是 **null**（`CarPlay-NowPlaying` 直到 19:28:23 才有第一条数据，前 36 秒全空）。

#### `0x6802` 的 report byte = `Iap2MediaRemoteCommand.reportMask`

`PLAY(1) / PAUSE(2) / NEXT(4) / PREVIOUS(8)`；实测两次都是 **`0x01` = PLAY**。
调用链（上游）：外部客户端调我们 MediaSession 的 `play()`
→ `CarPlayMediaSessionService.CarPlayRemotePlayer.handleSetPlayWhenReady()`
→ `send(PLAY)` → `CarPlayController.sendMediaRemoteCommand()` → `0x6802` → iPhone。

**车机侧实锤**（`logcat_system.txt`）：
- `##NotificationMonitor: Notification posted StatusBarNotification(pkg=com.dbtool.carplay … category=transport groupKey=media3_group_key actions=3)`
  —— 我们那条 media3 通知被车机抓走；
- `DimMenu[1.0.20251121L(d2)] MediaInteractiveManager: getIndexById(null, [MediaModel{playState=1, title='鼓：告五人 哲谦-…'}])`
  —— 我们的条目在车机媒体菜单里；
- `DimMenu: updatePlaybackInfo= MediaModel{…, albumCoverUri='content://com.xiaoba.smartcontroller.fileprovider/…_1790767723734_3277.jpg'}`
  —— 时间戳 = 19:28:43.734，正是我们那一刻更新的元数据；
- `MediaCenter(23516) MediaCenterController: getCurrentAppSource / getCurrentAudioSource / onCsdSourceActivated`。

⇒ **车机 `DimMenu`/`MediaCenter`/`com.xiaoba.smartcontroller` 把我们的媒体会话+通知当本地媒体源接管。**
调用**只可能来自外部**（`CarPlayNowPlayingClient` 是只读 `MediaController`；`car/` 全局无 `.play()`/`.pause()`）。
链路延迟也对得上：按下 16.746 → iAP2 17.315（**+569 ms**）；按下 22.813 → 23.439（**+626 ms**）。

#### 后果时间线（"音乐莫名暂停一下"的机制）

```
22.808/22.812/22.936/22.950  AirPlay 0x03/0x00/0x03/0x00
23.002  playing=**false**          ← iPhone 真的暂停
23.439  iAP2 0x6802 0x01 (PLAY)    ← 车机要求播
23.839  iPhone 重新 SETUP 一条**全新**音频流 type=102 (audioLatencyMs=1000)
24.188  audio playback started type=102
24.327  playing=**true**           ← 恢复
```
**一次按键 = 暂停 → 拆掉旧音频流 → 重建新流 → 播回来，中间 1.3 秒无声。**
车机那步没跟上来时就是**永久暂停**（只能在 iPhone 上点播放）。

#### 其它

- **仪表盘**：`XCExt.session: cluster map is enabled but no cluster display was found
  (outputDisplayId=-2)` 本包**落地了**；`Display id 0`（1920×1080，`local:0`）是唯一一块屏；
  车机原厂 `DimMenu: FullMapPresentation[main] … measuredW:0 measuredH:0` 也是 0×0。
  ⇒ **环境限制，闭环。**
- **会话 19:28:36.587 是"我们自己"关的**：日志等级是 `I` 而代码里只有
  `if (!closed.get()) Log.e(...)` ⇒ `closed` 已是 true（别人先调了 `close()`）；
  无 `peer EOF`、无 `airplay event command failed`、无手机 `TEARDOWN`。
  前 1 秒：窗口失焦（`onWindowFocus: null`）+ 搜狗输入法被拉起 + `contentInsets=[0,72]`
  → Compose 视图重建 → `SurfaceUtils disconnecting from surface` → `video decoder detached`。
  已核对 `attachVideoSurface(null)` **不关会话** ⇒ 调用点未定位（`AirPlaySession.close()` 无调用点日志）。
- **`XCExt.hotspot.probe` 曾是"多行脚本"**：`/system/bin/sh: syntax error: unexpected 'do'` ×6
  （19:27:48.95–49.68）。**真 bug，已于 0.8.2 修掉**，见 §L.10。
- **元数据**：19:28:24.840 帧逐字节解出
  `00 5f | 00 00 | 00 25 | 00 01 | <33B UTF-8>` = 外层 param len 95、组 0、
  内层 param len 37、**内层 param id = 1 = Title** = `"音乐设计：王皓@WONDERWALL"`。
  ⇒ **是 iPhone 把制作人员署名塞进 Title 本身**，不是我们解析错。
  映射常量 `TITLE=1/DURATION=4/ALBUM=6/ARTIST=12/ARTWORK=26` 与规范一致（用 `00 05 00 1a 81` 交叉验证）。
  ⚠️ artist/album 也整体下移一格这一半**未定论**（原始帧被日志截断 `(+71B)`）。
- **iAP2 链路帧格式**（`Iap2LinkEngine` companion）：
  `HEADER_BYTES=9` / `CHECKSUM_BYTES=1`；
  `ff 5a | u16 总长 | u8 control | u8 seq | u8 ack | u8 sessionId | payload | u8 checksum`；
  **checksum = 所有字节和 & 0xff == 0**；`CONTROL_ACKNOWLEDGEMENT=0x40`；
  `CONTROL_SESSION_ID=10` / `EA=11` / **`FILE_TRANSFER=12`**。
  ⇒ `0x6802` 帧的 session = `0x0a`；同一时刻那两条 12 字节帧 session = `0x0c`（**封面文件传输**，不是 HID）。
  **CSM 帧**（`Iap2CsmFramer`）：`0x4040 | u16 总长 | u16 messageId | body`，无 checksum；
  **param**：`u16 总长(含 4 字节头) | u16 paramId | payload`。
  `IAP2 TX … frame=NB` 里的 NB = **CSM 帧大小**（6 + body）。
- **`logcat_system.txt` 只有 3.09 秒**（19:28:43.376→46.466，9069 行）⇒ 17.315/23.439
  那两个时刻系统侧无记录，这是"谁调的 play()"缺的一半。0.8.1 已提到 40 000 行（≈44 秒）。
- `package_status.txt` 走应用内通道（uid 10085）被 `DUMP` 权限拒；adb 通道实测 `shellUid: 2000`。

---

### L.10 0.8.2：两个修复（2026-09-30 晚，**全在扩展层，上游足迹未变**）

产物：`car/app/build/outputs/apk/release/DBPlay-0.8.2-202609302021.apk`（39,719,010 B，V2 签名）。
`version.properties` → `0.8.2 / 88`。单测 `:car:core-bridge:testDebugUnitTest` 全绿（无失败）。

#### 修 D：热点探测**一律**套 `sh -c`（治 `syntax error: unexpected 'do'` ×6）

**根因**：`CarNativeHotspotProbe` 的步骤走朴素 `prefix + body`
⇒ `su 0 for f in …; do …`。`su 0 <cmd>` 把后面的参数当**一个命令**执行，
外层 shell 执行完 `su 0 for f in a b c` 就撞上 `do`。

**为什么兜底也没跑**：`needsFallback()` 当时只认"退出码非 0 / 输出为空 / 含 `not found`"，
而 `syntax error` **三种都不沾**（退出码 0、输出非空、无 `not found`）。

**改法**：
- `CarAdbHotspotCommands.shellScript(prefix, script)`（新）：
  `"$prefix/system/bin/sh -c " + singleQuote(script)`；
  `singleQuote` = POSIX `'\''` 转义（脚本内 `$f` / `$(pidof …)` 因此留给**内层** sh 展开）。
- `CarNativeHotspotProbe.commandFor(prefix, body)`（新）**无条件**走它 ——
  **不再判断"这段算不算复合语句"**（单条简单命令套壳与不套等价，判断权交给 shell）。
- `needsFallback()` 增加 `result.output.contains("syntax error")`。
- `hostapdProbe` / `hostapdOwners` 也改用 `singleQuote`；
  ⚠️ **顺带修掉一个从未被发现的同源 bug**：`hostapdOwners` 脚本里含
  `tr '\000' ' '`，旧代码用**未转义**的 `'$script'` ⇒ 外层引号提前闭合、
  `su` 只拿到半截脚本。现象同样是"读不到"、同样不报错。
- 顺手合并了 `catMany` 上**重复了两遍**的 KDoc。

**回归保护**：`CarAdbHotspotCommandsTest` 新增 5 项（共 16），含**实车命令逐字回归**。

#### 修 A：方控同键去重（治"一次按键 = 3 条媒体命令"）

**根因**：车机方控驱动把**一次**物理按键上报成**两次** `ACTION_DOWN`
（`Ecarx-Input action=0 / 1 / 0`，实测间隔 **187 ms** 与 **128 ms**），
而 `CarKeyHidMap.shouldForward` 只放行 DOWN ⇒ `sendMedia()` 被调 2 次。

**改法**：
- 新文件 `car/core-bridge/.../bridge/CarKeyRepeatGuard.kt`：
  **只对 `CarKeyAction.DOWN`** 去重（`MULTIPLE` 是长按自动重复，去重会把"按住下一首"
  压成只跳一首 —— 实车那对重复**两次都是 DOWN**，只钉 DOWN 就够）；
  同一个键在 **300 ms** 窗口内再次按下即丢弃；时钟由调用方注入
  （`SystemClock.elapsedRealtime()`，**不要** `currentTimeMillis()` —— 会被 NTP 拨动）；
  `@Synchronized`；`reset()` 在新会话 `onSessionActive` 里调。
- 接线点 `CarPlaySessionBridge.forwardToCarPlay`：
  `if (intent !is CarKeyHidMap.Intent.Knob && !guard.accept(key, action, now)) return true`
  —— **旋钮必须排除**（转动本来就是高频重复，去重会把"转十下"压成"动一下"）；
  重复时返回 **true（消费）**，否则同一个键还会流向车机/系统一遍。
- 该分支**每次都记一行** `steering wheel key repeat dropped: …`
  （刻意不用"每会话只记一次"—— 上一轮查不出"方控到底有没有转发"，
  正是那条日志被 `compareAndSet` 限制成每会话一行）。

**未做（等裁决）**：B（MediaSession 不反控 iPhone）/ C（把 `isPlaying` 拿稳）/
E（`AirPlaySession.close()` 加调用点日志）—— 三者都要动**上游文件**，需先登记 `PATCHES.md`。

**回归保护**：`CarKeyRepeatGuardTest` **13 项**（含 187/128 ms 两个实车数字、窗口边界、
时钟回拨、不同键互不影响、被吃掉的那次不刷新窗口、**`MULTIPLE` 与 `UP` 不被吃掉**、reset）。
