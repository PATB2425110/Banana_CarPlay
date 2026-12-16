# Banana私有仓库源码与APK上传记录（2026-11-21）

> **后续可见性变更**：用户随后明确要求仅CarPlay公开，`PATB2425110/Banana_CarPlay`现为public，踏板仍private；源码commit／APK／Release未变，匿名访问HTTP200。详见`github-carplay-public-20261121.md`。下文“两仓库private”为最初上传时的历史状态。

> **最终结果**：已上传到用户再次确认的`PATB2425110`，两仓库均private，main与版本tag匹配；最新Release资产已重新下载核算SHA256，与原签名APK一致。CarPlay远端997文件／2468项本地测试全通过；踏板106文件／679项host断言通过。本地产品源码及原APK摘要未变，未安装、未实车验收。详见本页末节和`github-banana-upload-result-20261121.json`。

## 用户授权

用户要求把当前踏板和CarPlay上传自己的仓库，名称严格为：

- CarPlay：`Banana_CarPlay`
- 踏板：`Bbanana_HudBridge`（双b拼写按用户原文，不擅自纠正）

确认选择私有、源码＋最新APK。初选corbin1995后，本机已登录身份实际为PATB2425110；单独再次询问后，用户明确“改传PATB2425110”。最终owner仅为`PATB2425110`，未向corbin1995写入。

上传前发现CarPlay原0125 APK内置MFi身份文件，已告知用户私钥会随原APK上传；用户明确“这份MFI是公开的测试密钥，直接上传”。按这个限定授权上传原签名APK，不把它当作APK签名私钥，也不修改原包或擅自公开仓库。源码仍排除单独MFi身份文件；应用签名证书私钥、p12/jks、密码、DPAPI文件绝不上传。

## 操作边界

- 当前产品源目录不是git仓库，采用独立复制的初始快照，不伪造旧Git提交历史。
- 上传工程目录：
  `C:\Users\17900\AppData\Local\Temp\opencode\banana-github-upload-20261121`。
- 不在原产品／原DBPlay-dev／踏板源目录初始化Git，不覆盖原交付、不清数据、不安装。
- car/shared/common/mobile/automotive/gradle/configs及资源／测试等保留，GPL-3.0／原作者和上游说明保留。
- 源码文档与测试／注释中的现场VIN替换为稳定合成fixture，生成SOURCE-SNAPSHOT逐文件摘要及差异记录；只改上传副本，不改本地产品源及APK。
- 排除构建缓存、私钥口令、本地SDK配置、私人设备日志、agent记忆、跳板服务脚本、CI自动发布配置等。原包默认功能不因仓库名改变。
- 厂商JAR为用户目标ROM的内部compileOnly依赖，仅置于私有仓库，不声称GPL覆盖厂商闭源材料或取得公开再分发许可。踏板保留用户提供smali来源，不编造完整未混淆Java或统一开源许可证。
- 原始APK分别放Releases；源码与交付记录分两次commit，附SHA256和使用／构建说明。

## 工具与实际阻碍

1. shell默认PATH没有git／gh。找到WorkBuddy自带PortableGit，2.55.0.windows.3，仅以绝对路径运行，不全局改环境／Git配置。
2. GitHub匿名API查CLI最新版本HTTP403，转官方网页只读查版本／资产；官方GitHub CLI 2.105.0 zip实际SHA256=`8813a72c899900afaa10e3fec8fbc64b908c89dbfe837e95ed2fa500fc140627`匹配后解压到Temp，不全局安装。
3. gh自动使用已有系统keyring登录PATB2425110。未读取／输出Token明文、未索取密码或生成新Token；经用户确认用此owner。
4. PowerShell向gh传含引号jq表达式首次报function not defined；改由Node传argv后只读列表成功，两个指定仓库不存在后再创建。
5. 内置浏览器只读打开GitHub首页，无提交／上传操作；最终全部仓库操作使用gh＋Git，Git凭据helper仅per-command传入gh，未改用户全局credential helper。
6. 强模式扫描未发现GitHub／AWS凭据、实际PEM私钥体或含口令URL；17项宽泛候选人工按源行核对为设置键名、Binder descriptor、测试常量、Bearer说明等，不输出秘密匹配正文。扫描不是形式化无敏感信息证明。

## 上传副本验证

### CarPlay

初次8模块全量执行失败，`BlockGateTest`中真实VIN换成合成值后，预期掩码仍带旧VIN尾号；只有上传副本的fixture／预期不一致。源码原件／APK未变。修正预期成合成值对应掩码后，重跑完整8模块、未删测试／放宽断言：

```text
gradlew.bat :shared:testDebugUnitTest :car:api:testDebugUnitTest
  :car:core-bridge:testDebugUnitTest :car:platform-android:testDebugUnitTest
  :car:platform-ecarx:testDebugUnitTest :car:platform-geely:testDebugUnitTest
  :car:ui:testDebugUnitTest :car:app:testDebugUnitTest
  -PallowRelease=false --no-configuration-cache --rerun-tasks

BUILD SUCCESSFUL in 1m 13s
182 actionable tasks: 182 executed
GRADLE_EXIT_CODE=0
```

最终XML由发布脚本逐份核算后才允许push：实际8模块2468项、0失败／错误／跳过；结果记录放仓库`verification/upload-source-tests.json`。既存deprecated等警告保留；本地源副本测试不代表设备／iPhone／native恢复验收。

### 踏板

独立上传副本实际javac编译生产Java＋host fixtures，运行10个host组：

```text
PASS: 56 / 141 / 200 / 10 / 9 / 47 / 46 / 14 / 114 / 42 assertions
EXPORTED_HUDBRIDGE_HOST_EXIT_CODE=0
```

合计679断言。HTTP组仅本机loopback，不上传生产日志；不是ART／Binder／真实仪表实显。原有开发机硬编码构建路径保留并在README说明，不虚称全新机器无配置可复现。

## 仓库／Release状态

两个仓库已创建并API确认`private=true`：

- `https://github.com/PATB2425110/Banana_CarPlay`
- `https://github.com/PATB2425110/Bbanana_HudBridge`

源码push和APK上传已完成；最后独立核对远端main commit、私有性、tag、latestRelease、资产state／size和GitHub返回SHA256，并重新下载两个原APK重算一致。没有force-push、覆盖既有仓库内容或修改可见性。

已上传原包（未重新打包）：

| 项目 | tag | APK SHA256 |
| --- | --- | --- |
| CarPlay 1.4.2/code375/0125 | v1.4.2-375-202611210125 | `42775B7FBF1664BDED474D4E532141F038957AEE9D67886E4E1FE2D43045C314` |
| 踏板0.13/code13 | v0.13-13 | `8B3AEF812B5A767243A7750AE86B9FB8A5D57E17DB942B4A6F0EC50FA1505511` |

不新出APK、不修改应用产品名／包名／版本／证书，不自动安装／清数据或更改原仓库。

## 最终远端结果

| 项目 | Banana_CarPlay | Bbanana_HudBridge |
| --- | --- | --- |
| 仓库 | https://github.com/PATB2425110/Banana_CarPlay | https://github.com/PATB2425110/Bbanana_HudBridge |
| 可见性／分支 | private／main | private／main |
| 源码commit | `de0e5532bfe964fe746fe342e90aecf4df80b2a3` | `7874be0d93325f9e862b934794e0aca89c904007` |
| 交付commit／tag目标 | `64558a42e2f76457b832cdf37f35e41eb332d883` | `b12c564f7b050c3e49639c96075a1a5df7ad37c0` |
| 远端文件数 | 997 | 106 |
| tag | `v1.4.2-375-202611210125` | `v0.13-13` |
| Release | https://github.com/PATB2425110/Banana_CarPlay/releases/tag/v1.4.2-375-202611210125 | https://github.com/PATB2425110/Bbanana_HudBridge/releases/tag/v0.13-13 |
| 资产 | 原签名0125APK＋SHA256SUMS.txt＋RELEASE-NOTES.md | 原签名0.13APK＋SHA256SUMS.txt＋RELEASE-NOTES.md |
| 上传／回读 | GitHub digest与原APK相同，下载后重新计算亦一致 | GitHub digest与原APK相同，下载后重新计算亦一致 |

上传后API返回`private=true`／默认main；annotated tag解引用后与远端main一致；Release非draft／非prerelease且latest匹配。递归tree未截断，未见offline-mfi／签名目录、独立私钥／密码文件、build／Gradle缓存、APK／私人日志等禁止源码路径。

本地原产品输入按SOURCE-SNAPSHOT中sourceSHA256逐一回读一致（包括被脱敏的原件仍保留原摘要），未修改本地产品／踏板源与原APK。上传副本Git工作树clean。仓库不包含源码历史迁移；只新增用户授权的私有初始快照和交付commit。

本地保存：

- 结构化记录：`verification/apple-product/github-banana-upload-result-20261121.json`。
- 上传／复测／回读原始证据：Temp/opencode/banana-github-upload-20261121下两仓库、两次CarPlay导出测试日志、host日志、upload-plan、upload-result及download-verification。
- 不保存凭据明文，不把MFi测试身份与APK签名私钥混为一谈；仓库未来若转公开需重新审查测试身份、OEM材料和来源授权，不由本次私有上传推定公开许可。
