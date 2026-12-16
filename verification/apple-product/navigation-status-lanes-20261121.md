# 导航卡三行手机状态、音乐占位居中及大转向样式车道（2026-11-21）

> **最终交付**：8模块2477项、0失败／错误／跳过；`BUILD SUCCESSFUL in 1m 28s`／182tasks全执行／exit0。签名Release `BUILD SUCCESSFUL in 59s`，338tasks（30执行／308UP-TO-DATE），exit0。新增`AppleCarPlay-1.4.2-375-202611212038.apk`，6,177,415 bytes，SHA256 `1289D7E1A16A640151504F72F02445C1B9AC12B54E71AB727D8846CA57C8C6EA`，原证书／SDK28验签／zipalign／入包检查通过。公开源码／Release已同步，导出仓库2477项再次通过（43s），APK重新下载摘要一致。未自动安装、未Android视觉／实车验收。

## 用户要求与澄清

用户要求信号图标缩至与电池图标相同大小，上信号／中电池／下百分比三行，三者右边缘对齐旧百分比右边缘；询问是否影响下面车道；音乐无播放／无封面的音符在封面框中水平居中；车道左转不再矮于直行，90°转角，并换成上方大转向指示样式。

用户再次明确“使用大转向指示，替换现有多车道里面的图标，现有太圆润且不直观”。本轮因此是**替换为大转向同资源实心图标**，不是保留旧cubic曲线后只拉高／加粗。

用户另确认“出包并同步仓库”：验证后交付新原证书／io.dushu.car／1.4.2(code375) Release并同步公开`PATB2425110/Banana_CarPlay`，踏板保持不动。没有安装／清数据／配对授权。

## UI变更

### 三行状态与车道隔离

以导航卡内物理px为准：

- 右边缘仍X518。信号整体宽＝电池主体56＋电极6的0.8倍＝**49.6px**，比上一版71.4px更小；信号保持原102:42纵横比，高约20.42px，top20。
- 电池主体仍44.8×24px，带电极总宽49.6px，中心Y60，右边缘518。闪电／描边同缩放，颜色与手机真实电量语义不改。
- 百分比仍原32px的0.8倍＝25.6px，第三行独立绘制；用实际字形bounds让可见右边缘对齐518，可见底部Y100。不让字体侧边留白造成视觉错位。
- 原车道区域top164、bottom212：百分比底部到车道顶部**64px净距**，路名基线136／车道行不下移，不挤压底部剩余里程／ETA。
- 距离行继续按实际状态列宽预留16px间隔，长文本只在必要时缩字，不丢数值／单位。不改变导航卡60/75/550×300、音乐卡60/410/550×252、35px卡间隔、662px最低高度。
- 无信号／无电量保持灰柱／—%，低电量／充电显示规则不改，无新手机状态订阅，无车机数据替代。

“一样大”按保持各自纵横比、整体同宽实现，而不是把信号强行拉伸成电池形状；真实字体／边缘抗锯齿仍需Android视觉验收。

### 使用大转向资源替换车道图标

- `osnLaneIcon`直接选择与上方`osnManeuverIcon`相同的OSN实心vector：直行／左转／右转／左前／右前／掉头均复用相应大箭头资源。直角左／右使用对应90°折向，不把整支直行箭头旋转成斜杆。
- 移除现有`drawLanes`中圆头描边＋cubic曲线＋空心箭头的实际绘制路径；旧OSN lane webp不再参与选择，本轮不改主转向资源内容。
- 复用缓存小Bitmap alpha bounds，所有方向按**实际可见高度**归一为48px、共同可见底部212，而非按各自vector透明外框缩放。对窄槽整排统一降尺度，左转／多分支不会独立比直行矮。
- 按底部竖杆中心对齐同一车道各个分支，非推荐灰先画，手机明确推荐的分支白色最后画。保留原车道索引排序、有效角度归一、多个分支、空／未知槽位和高亮，不用“当前主转向”覆盖所有车道。
- 不是将未知角度强行映射到直行：没有现成大vector的合法精确角度，用相同实心箭头头部轮廓＋直杆／折线作有限后备，保留其方向，**不使用旧圆滑cubic画法**。该后备不宣称与不存在的主转向资源逐像素相同。角度缓存限制24项，不随路线变化无限增长。
- 仍仅本地表现，不改iAP2原始车道／方向／推荐数据、原车／踏板协议或大转向映射。

### 音乐占位

原无专辑图的“♪”固定X68改为实际字形bounds计算，使可见图形中心等于封面框中心X83（cover左32／宽102）。只水平居中，保留原Y101、46px字号；有真实专辑图时仍原样显示，不因暂停强制丢弃封面。

## 限定改动

5个生产UI文件：`ImmersiveGlassCards.kt`、`ImmersiveGlassCardLayout.kt`、`GlassLaneGeometry.kt`、`OsnNavigationIcons.kt`、`SettingsScreen.kt`。

4个测试文件：`ImmersiveGlassCardsTest.kt`、`PhoneStatusCardTest.kt`、`GlassLaneGeometryTest.kt`、`OsnNavigationIconsTest.kt`。

不改shared／车辆读取保护／连接／MFi／音频／触摸／111首帧／踏板／签名及版本；没有BlurView或视频读取。**车辆读取的IdentificationRejected未修复，仍需保持“读取车辆状态”关闭**，新包／公开说明不能冒称连接修复。

## 验证与交付状态

源码改动后8模块JUnit及App编译实际执行通过，带`-PallowRelease=false --no-configuration-cache --rerun-tasks`。开始前939项源码／资源摘要保存在Temp/opencode/navigation-status-lanes-20261121，实际核对只有上述9项差异（其余930项一致）。

新增／更新测试将覆盖同资源映射、直角／等高、整排缩放／多分支隔离、三行右对齐及64px净距、音符字形居中、未知数据和旧圆滑renderer缺失；纯JVM／源码守卫不代表实际Android光栅／字体／实车验收。

### 本地编译／测试真实结果

```text
gradlew.bat :shared:testDebugUnitTest :car:api:testDebugUnitTest
  :car:core-bridge:testDebugUnitTest :car:platform-android:testDebugUnitTest
  :car:platform-ecarx:testDebugUnitTest :car:platform-geely:testDebugUnitTest
  :car:ui:testDebugUnitTest :car:app:testDebugUnitTest
  -PallowRelease=false --no-configuration-cache --rerun-tasks

> Task :car:ui:compileDebugKotlin
> Task :car:ui:testDebugUnitTest
> Task :car:app:compileDebugKotlin
> Task :car:app:testDebugUnitTest
> Task :car:core-bridge:testDebugUnitTest
BUILD SUCCESSFUL in 1m 28s
182 actionable tasks: 182 executed
GRADLE_EXIT_CODE=0
```

逐份XML统计及scope preflight实际exit0：

| 模块 | tests | failures / errors / skipped |
| --- | ---: | --- |
| shared | 469 | 0 / 0 / 0 |
| car/api | 153 | 0 / 0 / 0 |
| car/core-bridge | 1311 | 0 / 0 / 0 |
| car/platform-android | 8 | 0 / 0 / 0 |
| car/platform-ecarx | 62 | 0 / 0 / 0 |
| car/platform-geely | 291 | 0 / 0 / 0 |
| car/ui | 161 | 0 / 0 / 0 |
| car/app | 22 | 0 / 0 / 0 |
| **合计** | **2477** | **0 / 0 / 0** |

比前版2472新增5项，其余相关布局断言按新需求更新，不删除协议／触摸／独立数据来源守卫。实际alpha bounds测量／Android vector光栅／字体调用未在真机跑，测试为纯几何与源码接线，不能冒称Android像素截图验收。既存deprecated API／旧override命名等警告保留。

原DBPlay-dev1044项摘要一致，历史交付113个顶层文件出包前已冻结，本次939输入在交付时再次核对，禁止夹带连接／OEM改动。日志Temp/opencode/navigation-status-lanes-20261121/full-tests.log；摘要`navigation-status-lanes-test-summary-20261121.json`。

### Release真实结果及交付

```text
gradlew.bat :car:app:assembleRelease -PallowRelease=true
  -Pdbplay.signingDir=C:\Users\17900\dbplay-build\DBPlay-dev\car\keystore
  --no-configuration-cache

> Task :car:ui:compileReleaseKotlin
> Task :car:app:compileReleaseKotlin
> Task :car:app:minifyReleaseWithR8
> Task :car:app:packageRelease
> Task :car:app:assembleRelease
BUILD SUCCESSFUL in 59s
338 actionable tasks: 30 executed, 308 up-to-date
GRADLE_EXIT_CODE=0
```

Release为增量构建，不冒称338任务全部强制执行；调试8模块已全部强制。历史既存警告不隐瞒。原签名目录仅Gradle读取，不复制口令／私钥到交付或GitHub。

交付：

`C:\Users\17900\Desktop\饺子互联\Apple CarPlay\AppleCarPlay-1.4.2-375-202611212038.apk`

- 大小6,177,415 bytes，SHA256 `1289D7E1A16A640151504F72F02445C1B9AC12B54E71AB727D8846CA57C8C6EA`，COPYFILE_EXCL新建后重算一致。
- 产品Apple CarPlay／io.dushu.car／1.4.2(code375)，原证书SHA256 `30ded7ab47342f2b3a4746f42c37544cdd6ed181d1e257c37d3c3cc93756a97e`。
- SDK28 `apksigner verify`退出0、v2=true，`zipalign -c -p 4`退出0。Release非debuggable，Manifest无sharedUserId／安装其它APK权限，可选android.car不变。
- DEX含新三行／同宽／大转向样式说明，旧两行／0.7倍手机信号文案不在；源码实际复用大vector、车道cubic绘制缺失和音乐bounds居中守卫通过。静态入包不等于视觉像素或实车成功。
- 原有导航／媒体桥和手势等标记保留；无HUD探针、ADB/BusyBox二进制、赞助／主题assets。
- 939冻结输入交付前再核对一致，原DBPlay-dev1044项和历史113个交付顶层文件hash保持；没有覆盖旧2006／0125APK、文档或通用旧清单。
- 签名Release未加固，不标protected-signed，不自动安装／清数据／配对。

核验脚本`verify-navigation-phone-inset-release.cjs`以`--status-lanes`运行preflight／deliver，均exit0；另存本阶段summary／delivery JSON，未覆盖前版阶段记录。

证据目录为原交付目录`验证记录/AppleCarPlay-1.4.2-375-202611212038`，保存309份JUnit XML、原始Gradle日志、9文件源码增量、验签／清单／APK entries／R8 mapping及核验脚本，不含签名材料。

### GitHub同步

同步目标仍为公开`PATB2425110/Banana_CarPlay`。事前API回读main及本地导出clean均为前版`941014773a62e5863240cec7a90be0fce3d3d59d`；踏板仍private／commit不变。只复制9个授权代码／测试文件及本版说明／摘要／快照清单，保留导出副本旧脱敏fixture，不夹带原始诊断日志。

公开导出副本8模块全量复跑实际通过，全部带`-PallowRelease=false --no-configuration-cache --rerun-tasks`：

```text
> Task :car:ui:compileDebugKotlin
> Task :car:ui:testDebugUnitTest
> Task :car:app:compileDebugKotlin
> Task :car:app:testDebugUnitTest
> Task :car:core-bridge:testDebugUnitTest
BUILD SUCCESSFUL in 43s
182 actionable tasks: 182 executed
GRADLE_EXIT_CODE=0
```

XML逐份再次核算2477项0失败／错误／跳过，模块数与上表一致。只在通过后提交／push，无force-push：

- 源码commit：`f1a6b3301885d943ce5e1bc7179ead1cbadbdb6f`。
- 独立交付commit：`a373a87011bcae2d6f30b19ceff8ab27957562f7`。
- tag：`v1.4.2-375-202611212038`，解引用与远端main一致。
- Release：https://github.com/PATB2425110/Banana_CarPlay/releases/tag/v1.4.2-375-202611212038 ，已设latest。
- 原签名APK＋SHA256SUMS＋RELEASE-NOTES上传完成；GitHub资产digest与本地一致，独立重新下载后SHA256仍`1289D7E1A16A640151504F72F02445C1B9AC12B54E71AB727D8846CA57C8C6EA`，6,177,415bytes。
- 旧0125／2006 Release及其APK digest未变；踏板仍private且main仍`b12c564f7b050c3e49639c96075a1a5df7ad37c0`。
- 仓库public、递归tree未截断，无签名／独立MFi／密码／原始日志／APK入Git等禁止路径，导出工作树clean。README及Release保留车辆读取关闭警告。

`sync-navigation-phone-inset-github.cjs --status-lanes`prepare／publish与独立远端回下载核验均exit0。另存`navigation-status-lanes-github-20261121.json`和`navigation-status-lanes-github-verification-20261121.json`。本地证据额外冻结309份导出JUnit XML、实际日志／上传／回下载记录，避免未来build覆盖后误引。
