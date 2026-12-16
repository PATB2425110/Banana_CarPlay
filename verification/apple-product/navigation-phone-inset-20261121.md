# 沉浸导航两卡与右上角手机状态（2026-11-21）

> **最终交付结果**：8模块2472项JUnit、0失败／错误／跳过，`BUILD SUCCESSFUL in 41s`／182tasks全执行／exit0。签名Release实际`BUILD SUCCESSFUL in 1m 3s`，338tasks（30执行／308UP-TO-DATE）／exit0。新APK`AppleCarPlay-1.4.2-375-202611212006.apk`，6,173,107 bytes，SHA256 `304EF3835BCF843820B69735963A5DD269E98BF6A55918444C633B209E5CDB7E`；原证书SDK28验签、zipalign、入包检查与原工程／历史交付摘要均通过。已同步公开Banana_CarPlay源码／Release，导出仓库8模块2472项再次全绿，回下载APK摘要一致。踏板不变；尚未Android视觉／实车验收。

## 用户要求与交付授权

用户要求转向箭头最下方对齐右侧进入路名底部，信号缩小0.7倍，电量百分比及图标缩小0.8倍，放入原导航卡右上角竖排两行；取消独立手机状态卡，音乐卡移到原手机卡位置。

本轮按“上信号、下电池图标＋百分比”实现，不另找位置显示取电电流；初始说明已明确这一理解。数据订阅、手机信号／电量语义和异常值处理不改，只变UI呈现。随后用户明确选择“出包并同步仓库”：回归后保留原包名／证书／1.4.2(code375)出新包并更新公开Banana_CarPlay，踏板不改、不自动安装。

## 几何（物理像素）

| 元素 | 当前布局 |
| --- | --- |
| 导航卡 | 左上60/75，550×300，底部375，保持原尺寸／圆角。 |
| 音乐卡 | 左上60/410，550×252，底部662；相对旧545上移135，落在原手机卡顶部。 |
| 两卡间隔 | 35；完整显示最低视口610×662，小视口仍可单独保留完整导航卡。 |
| 独立手机卡 | 不再绘制／占位／留下点击区。 |
| 信号 | 导航卡内右边界518，上24；五柱102×42整体缩至71.4×29.4，间距／线宽／圆角一并按0.7缩放。 |
| 电池＋百分比 | 导航卡内第二行中心Y78，共同右对齐518；原56×30电池缩至44.8×24，原32px文字缩至25.6px，电极／间距／闪电／描边同按0.8缩放。 |
| 导航路名 | 起点X188、基线Y136、29px、最长320，原位置不移动。 |
| 转向箭头 | 宽高仍110、左X50；移除原固定额外Y=-20，按可见图形最下方对齐本帧实际显示路名字形最下方。 |

手机图标坐标均为导航卡内坐标，页面位置还需加60/75。无真实数据仍灰柱／—%，不拿车机电量／射频代替。低于20%红、充电绿／闪电、低电量优先规则保留；电流协议和数据字段仍保留，但新布局不绘制A数。

### 箭头底部对齐

不能只把110px图标外框底部对齐路名基线：原vector内部有透明留白，且文字基线不是可见字形底部。

- 路名仍走原超长省略，使用同一Paint对实际显示字符串`getTextBounds`得到文字底部。
- 每种OSN图标首次使用时仅渲染一次110×110透明小Bitmap，扫描alpha得到最后一行非透明像素；8种图标按资源缓存，不逐帧重测，不截取视频。
- 图标绘制top＝路名字形底部－图标可见像素底部偏移。保留白色tint、原形状／透明度；不修改OSN资源，不借此改变转向映射。
- 实际屏幕抗锯齿／分数像素位置可能有约1px光栅边缘差别，仍需车机验收，不将纯几何测试冒充像素截图。

### 距离与状态区不互压

右上状态两行会占用旧距离行的右侧空间。根据当前百分比实测宽度预留16px净距，只在距离过长时按可用宽度等比例缩小字号，完整保留距离字符串及单位、不改数值、不截成“…”；短距离仍55px。路名／车道行／剩余里程与ETA位置不变。

音乐封面、文字、进度条、媒体按钮图形及74×74点击区的卡内位置完全不变，只随整张卡上移；不接管手机触摸。

## 本轮改动范围

生产文件仅4个：

- `car/ui/.../screens/ImmersiveGlassCards.kt`
- `car/ui/.../screens/ImmersiveGlassCardLayout.kt`
- `car/ui/.../screens/ImmersiveGlassAppearanceSettings.kt`
- `car/ui/.../screens/SettingsScreen.kt`

回归文件3个：`ImmersiveGlassCardsTest.kt`、`PhoneStatusCardTest.kt`及core-bridge的`ProductionHudProbeRemovalTest.kt`。后者的旧3背景计数按新需求改为2，探针缺失检查及其它隔离守卫保留。设置文案从“三卡／手机卡”更正为导航＋音乐双卡，颜色／透明度偏好键和值不变。

**不改** shared／协议、OEM读口、VehicleReadSafety、MFi、热点／蓝牙／USB、音频、踏板、110／111首帧切换与手势、原生导航卡片、签名及版本文件。此次也没有加入BlurView／真实模糊／视频取样，不把图标小Bitmap扫描混淆为视频回读。

## 已知车辆读取兼容问题保留

用户已实测关闭车辆读取后恢复连接，日志明确带A1声明会被当前iPhone以1D03拒绝。本次仅UI需求，**尚未修复该协议问题或自动回退**；新包及公开Release应明确提示保持“读取车辆状态”关闭，不自动重新开启、不强制改写用户偏好，不能把本UI包说成连接修复包。

## 验证状态

8模块JUnit及App编译已实际全量执行，带`-PallowRelease=false --no-configuration-cache --rerun-tasks`。新增几何／缩放／省略隔离和源码守卫，原信号、电池颜色与未知值、车道／媒体／触控隔离仍保留。

构建前939项源码／资源／构建配置摘要保存在Temp/opencode/navigation-phone-inset-20261121/before-source-manifest.json，完成后核对只允许上述7文件改变，并继续检查原DBPlay-dev／历史交付。

首次8模块实跑exit1：UI156项已通过，但core旧`allThreeCardBackgrounds...`仍强制3个背景，和删除手机卡的新需求冲突；实际只这个源码守卫失败。将它更新为“两卡共享背景＋没有手机卡高度常量＋导航内状态调用”，不删除探针／触控隔离断言，随后完整重新实跑，不将首跑说成全绿。

### 最终本地测试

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
BUILD SUCCESSFUL in 41s
182 actionable tasks: 182 executed
GRADLE_EXIT_CODE=0
```

逐份解析XML实际结果：

| 模块 | tests | failures / errors / skipped |
| --- | ---: | --- |
| shared | 469 | 0 / 0 / 0 |
| car/api | 153 | 0 / 0 / 0 |
| car/core-bridge | 1311 | 0 / 0 / 0 |
| car/platform-android | 8 | 0 / 0 / 0 |
| car/platform-ecarx | 62 | 0 / 0 / 0 |
| car/platform-geely | 291 | 0 / 0 / 0 |
| car/ui | 156 | 0 / 0 / 0 |
| car/app | 22 | 0 / 0 / 0 |
| **合计** | **2472** | **0 / 0 / 0** |

相比前版2472－2468＝新增4项，其余旧布局断言按用户新需求更新而非删除。UI实际字体bounds／vector raster测量调用仅有源码接线守卫和纯几何验证，不冒充Android仪器化／截图测试。

`verify-navigation-phone-inset-release.cjs preflight`实际exit0：939项源码／资源中只允许7文件变化，shared／API／OEM／app／连接／原资源摘要无变；原DBPlay-dev1044项摘要一致；出包前冻结109个历史交付顶层文件，交付时再次相同。

### 签名Release及交付

```text
gradlew.bat :car:app:assembleRelease -PallowRelease=true
  -Pdbplay.signingDir=C:\Users\17900\dbplay-build\DBPlay-dev\car\keystore
  --no-configuration-cache

> Task :car:ui:compileReleaseKotlin
> Task :car:app:compileReleaseKotlin
> Task :car:app:minifyReleaseWithR8
> Task :car:app:packageRelease
> Task :car:app:assembleRelease
BUILD SUCCESSFUL in 1m 3s
338 actionable tasks: 30 executed, 308 up-to-date
GRADLE_EXIT_CODE=0
```

Release增量构建，不声称338项全部强制执行；调试8模块是全量强制。既存deprecated／override命名等警告仍存在。

交付文件：

`C:\Users\17900\Desktop\饺子互联\Apple CarPlay\AppleCarPlay-1.4.2-375-202611212006.apk`

- 6,173,107 bytes，SHA256 `304EF3835BCF843820B69735963A5DD269E98BF6A55918444C633B209E5CDB7E`，复制后重算相同。
- Apple CarPlay／io.dushu.car／1.4.2(code375)／原证书SHA256 `30ded7ab47342f2b3a4746f42c37544cdd6ed181d1e257c37d3c3cc93756a97e`，`apksigner --min-sdk-version 28`通过，v2=true，zipalign通过。
- 新双卡／缩放／662高度说明在DEX，旧三卡／独立手机卡说明不在；保留既有导航媒体桥／手势等标记，无旧HUD探针、ADB/BusyBox二进制、赞助／主题assets。静态入包不是实车零回归保证。
- 原Manifest非debuggable、无sharedUserId／安装其它APK权限，android.car仍可选；原版本文件未改变。
- `verify-navigation-phone-inset-release.cjs deliver`实际exit0，新建APK／独立清单／SHA文件，不覆盖旧交付／通用旧清单。
- 签名Release未加固，不标protected-signed；未自动安装／卸载／清数据／清配对。

结构化记录：`navigation-phone-inset-test-summary-20261121.json`及`navigation-phone-inset-delivery-20261121.json`。

证据目录：原交付目录下`验证记录/AppleCarPlay-1.4.2-375-202611212006`，保存309份JUnit XML、两份Gradle日志、核验脚本、原证书验签／Manifest／badging、R8 mapping、APK entries及7文件源码增量摘要，不含签名材料。

## 公开仓库同步

用户明确授权出包并同步`PATB2425110/Banana_CarPlay`，踏板不改。同步前确认本地导出仓库clean、远端main仍`64558a42e2f76457b832cdf37f35e41eb332d883`／public；踏板private且commit未变。只复制7个授权UI／测试文件，保留既有脱敏／私钥排除，不将本地累积原始排障文档或设备日志一并上传。

README及本次公开Release说明突出“车辆读取保持关闭，本次未修复IdentificationRejected”，不再把仓库描述为私有。公开导出源码的8模块再次全量强制复跑：

```text
> Task :car:ui:compileDebugKotlin
> Task :car:ui:testDebugUnitTest
> Task :car:app:compileDebugKotlin
> Task :car:app:testDebugUnitTest
> Task :car:core-bridge:testDebugUnitTest
BUILD SUCCESSFUL in 39s
182 actionable tasks: 182 executed
GRADLE_EXIT_CODE=0
```

XML再次实算2472项0失败／错误／跳过。保持旧导出副本里的脱敏fixture和既有源码，不把开发机原始VIN／日志重新覆盖上去。sourceDelta为7代码／测试文件＋README／快照清单／新说明与两份测试摘要；源码／交付分两commit，无force-push：

- 源码commit：`1d92a31444c6cf3189ab99c1b54d7b9974961626`。
- 交付commit：`941014773a62e5863240cec7a90be0fce3d3d59d`。
- tag：`v1.4.2-375-202611212006`，解引用指向上述交付commit，与远端main一致。
- Release：https://github.com/PATB2425110/Banana_CarPlay/releases/tag/v1.4.2-375-202611212006 ，已设latest；原0125 Release和资产digest未变。
- 上传原签名2006APK＋SHA256SUMS＋RELEASE-NOTES；GitHub资产state=uploaded、digest／size与本地相同，独立重新下载后SHA256仍`304EF3835BCF843820B69735963A5DD269E98BF6A55918444C633B209E5CDB7E`。
- API确认仓库public，递归tree未截断、无禁止源码路径；踏板仍private且main仍`b12c564f7b050c3e49639c96075a1a5df7ad37c0`，本轮未修改它。
- 上传副本工作树clean，无新CI自动发布配置／私钥／密码／私人原始日志上传。

脚本`sync-navigation-phone-inset-github.cjs`prepare／publish及独立下载校验均exit0。结构化记录为`navigation-phone-inset-github-20261121.json`和`navigation-phone-inset-github-verification-20261121.json`。证据目录额外冻结309份导出仓库JUnit XML及其日志、上传／回下载记录，不依赖将来被覆盖的build结果。
