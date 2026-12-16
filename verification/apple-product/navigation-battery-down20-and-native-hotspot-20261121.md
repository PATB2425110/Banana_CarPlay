# 电池图标／百分比下移20px及原生热点权限核查（2026-11-21）

## 本轮范围

用户要求沉浸导航卡内电池图标、百分比各下移20物理px；追问当前读取热点是否需要系统权限，以及能否通过ADB快速开启Android原生热点。用户称原车热点正常，Android原生设置中能关闭、似乎无法打开。

仅修改本工程UI坐标及测试；热点为只读源码／AOSP核查。不恢复产品内ADB、不改热点后端、系统权限或连接行为，不发送车机命令，不出包／上传／安装。上一次2038 APK与公开Release不包含本轮20px调整。

## UI坐标

导航卡原点仍页面(60,75)，550×300物理px。改动：

| 项 | 改前卡内 | 改后卡内 | 改后页面 |
| --- | ---: | ---: | ---: |
| 电池图标中心Y | 60 | 80 | 155 |
| 百分比实际字形底边Y | 100 | 120 | 195 |
| 信号topY | 20 | 20 | 95 |
| 车道区域topY | 164 | 164 | 239 |
| 车道区域bottomY | 212 | 212 | 287 |

百分比到车道区域的最小垂直净距从64变为44px；车道整排缩小时底部不变，实际图形顶部下移，净距只会增大。右边缘X518、信号大小、电池／百分比0.8缩放、音乐和箭头资源均不变。没有为了下移改变道路文字或其他布局；未Android字体／像素或实车视觉验收，不扩大为所有长路名都无碰撞的结论。

## 当前读取热点的真实调用路径

`CarAppServices.hotspotBriefing()` → `LocalSoftApReader.read()` → Android9分支`readLegacyApConfiguration()` → 反射`WifiManager.getWifiApConfiguration()` → 取`WifiConfiguration.SSID/preSharedKey/apBand/apChannel`。

这条路径在本应用进程UID下执行，不经过ADB，也不自动获得系统权限。异常降级为空结果；`withReadCarHotspot`在密码为null时保留保存密码，明确空串才认为OPEN，故设置页仍有值不证明此刻读取成功。自动填入的实际调用在`CarAppController.autoFillCarHotspot`，日志只报密码可读布尔值，不打印密码。

`GEELY_ROUTED`地址后端仍独立枚举`eth*`上的198.18.x.x；地址读取不等于读取原厂热点明文密码。产品强制`GEELY_ROUTED`、`enableBuiltInAdb=false`。`AdbShellSession.kt`是fail-closed兼容占位，明确没有ADB后端，不能把残留历史类误认为现有ADB功能。

## Android9权限事实及限制

本轮直接读取AOSP `android-9.0.0_r61`源码，不能替代车机OEM服务实现：

- `WifiServiceImpl.getWifiApConfiguration()`先检查`ACCESS_WIFI_STATE`，再经`checkConfigOverridePermission`检查`OVERRIDE_WIFI_CONFIG`；后者为`signature|privileged`。普通Wi-Fi或位置权限不足以读取标准AOSP保存热点配置。
- Android9 `ConnectivityService.startTethering()`调用`ConnectivityManager.enforceTetherChangePermission`。存在运营商provisioning配置时检查`TETHER_PRIVILEGED`，否则检查`WRITE_SETTINGS`及AppOps／调用包UID。不能笼统声称每个Android9固件唯一要求都是`TETHER_PRIVILEGED`，也不能认为ADB shell必定拥有可用权限。
- `WifiServiceImpl.startSoftAp()`检查`NETWORK_STACK`。开启、读取和关闭是不同调用路径；能够关闭不证明开启权限／硬件路径相同。
- 标准Android9 `WifiShellCommand`的switch与help没有`start-softap`，还存在root调用门槛。厂商可能有扩展，必须读本机help与实际服务确认；不提供未经核实的一行开启命令。
- 反射或加载OEM类不改变调用UID、不绕过服务端鉴权。OEM可能放行当前UID，亦可能拒绝或返回空；本轮未读取新实车日志，不能断言本车当前授权状态。

来源：

1. https://android.googlesource.com/platform/frameworks/opt/net/wifi/+/android-9.0.0_r61/service/java/com/android/server/wifi/WifiServiceImpl.java
2. https://android.googlesource.com/platform/frameworks/opt/net/wifi/+/android-9.0.0_r61/service/java/com/android/server/wifi/util/WifiPermissionsWrapper.java
3. https://android.googlesource.com/platform/frameworks/base/+/android-9.0.0_r61/core/java/android/net/ConnectivityManager.java
4. https://android.googlesource.com/platform/frameworks/base/+/android-9.0.0_r61/services/core/java/com/android/server/ConnectivityService.java
5. https://android.googlesource.com/platform/frameworks/opt/net/wifi/+/android-9.0.0_r61/service/java/com/android/server/wifi/WifiShellCommand.java

## ADB开启可行性

方向上可以研究通过**已授权外部ADB**调用车机真正的原厂热点开启服务，而不是重写SSID／密码、起hostapd或改成随机LocalOnlyHotspot；但本轮没有本车执行与OEM开启路径证据，不能保证可用或更快。

现有`tcam_wifi`客户端只实现状态／客户端读取，未实现开启。`LynkHotspotFallbackChain.carTethering()`是旧候选，未作为当前生产路径；它向`startTethering`传null callback，而标准Android9要求callback非空，所以不能原样恢复并认定成功。历史表格／注释与候选类不是实车验收。

用户“原生设置能关、似乎开不了”是重要线索，不等于硬件不支持AP，也不足以确定只是权限问题。后续应对照原车能够正常开启的入口与Android原生入口，确定是否为TCAM服务／标准WifiService的不同通道，核实shell或合法特权执行身份后再做一次受控开启测试：

- 已开启则不动；开启中仅等待；确认关闭时才发一次开启请求；
- 不先关再开，不改原厂凭据，不启动第二张AP，不猜Binder交易码；
- 同时验证真实广播／手机可连、原厂状态和本机CarPlay可回连路由，不能只凭存在198.18地址或API未抛异常就报成功；
- 收集并比较请求、状态变化、SSID可见及CarPlay就绪耗时后，才能称为“快速”。

本轮未实施以上设备操作，不恢复已移除ADB功能。

## 实际验证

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

八模块均带`-PallowRelease=false --no-configuration-cache --rerun-tasks`。逐份XML统计2478项、0失败／错误／跳过（UI162项，其余模块与前版一致）。

939冻结输入仅`ImmersiveGlassCardLayout.kt`、`PhoneStatusCardTest.kt`两文件变化。原DBPlay-dev1044项摘要保持。新增测试明确+20px、信号／车道不动、页面Y195、最小44px及整排缩放边界。日志与309份XML冻结在`Temp/opencode/navigation-battery-down20-20261121`，摘要见`navigation-battery-down20-test-summary-20261121.json`。既有deprecated等警告保留；未签名Release、未安装、未视觉／实车验收。
