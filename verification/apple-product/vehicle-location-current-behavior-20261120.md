# 当前“向iPhone上报位置/使用车机定位”实现核查

本轮依据当前2244版源码只读核查，无生产改动、无新APK、未实车验证。

## 功能与配置

设置实际文案为“向 iPhone 上报位置”（SettingsScreen.LocationSection，归于VehicleSection），键locationReporting，默认false。该项不在CarSettingsReconnectPolicy的LIVE_FIELDS等价copy中，保存后须重连才能使新的识别声明/位置provider生效。MainActivity在开启时申请ACCESS_FINE_LOCATION与ACCESS_COARSE_LOCATION；本机系统定位/Provider是否真可用另算。

CarPlayConfigBuilder把开关同时写入Iap2IdentificationConfig.locationInformationEnabled和runtimeConfig.locationReportingEnabled；CarPlaySessionBridge只在本次连接启用时创建UpstreamLocationBridge(platform.navigation)。

## 实际数据源

GeelyCarPlatform→EcarxCarPlatform→AndroidCarPlatform，定位域没有厂商专门覆写，使用AndroidCarNavigationAdapter/LocationManager。不是独立读取百度车机地图坐标，不接CAN速度/轮速/惯导，不是读取手机GPS。

AndroidCarNavigationAdapter.start：
- GPS Provider已启用时选择GPS；
- GPS未启用、网络Provider启用时选择网络；
- 两者均未启用则没有订阅；
- 请求间隔1000ms、最小距离0，主Looper回调。

这是启动时选一个provider，不是在GPS精度变差或暂时失锁后自动融合/切换网络。available仅基于GPS feature或provider列表存在，不能代表已经定位。runCatching吞定位订阅异常，UpstreamLocationBridge.start可能仍报告启动true；不能把prewarmed=true等同有有效fix。

平板上运行时读的是该平板位置，不能仍称实际来自车辆天线。默认坐标声明WGS84，不额外执行GCJ02转换；usesNonWgs84Coordinates接口在此桥没有被用于转换。

## 数据与协议方向

CarLocationFix包含经纬度、海拔、速度、航向、时间、水平精度。UpstreamLocationBridge检查经纬度有限性和范围并转NmeaLocationEncoder.encode，缓存最近$GPGGA+$GPRMC字符串。

CarPlayController.startPhone在开关开启时预热provider。实际给手机发送由iAP2订阅控制：
1. 手机0xFFFA StartLocationInformation；
2. startLocationUpdates启动/复用provider；
3. 有缓存时以0xFFFB LocationInformation（参数0字符串）发送GGA/RMC；
4. 手机0xFFFC停止/会话结束，stop provider。

有线Iap2WiredControlClient和无线Iap2WirelessControlClient处理相同。开启不等于不经手机请求持续强推，更不等于替换手机系统位置。是否融合/使用由iOS/导航应用决定。

定位采样请求约1秒级；控制接收循环在locationActive时用1000ms poll并每轮尝试发缓存，无独立按新样本去重/固定1Hz发送节流，控制消息繁忙时可能重复发送同一条NMEA。不能称严格每秒一条新定位。

## 重要质量限制（已由源码确认）

- 无独立数据新鲜度/age阈值；latestNmea直接返回缓存，停止时latest也未清除，重启订阅可能先发旧数据。
- 没有明确拒绝(0,0)，有限且经纬范围合法即可通过。
- GGA fix quality固定1，satellites固定08，不是实测卫星数量。
- RMC状态固定A，不是按定位有效/无效动态编码。
- HDOP由accuracy/5推算并截到0.5..50；缺精度默认1.0，并非GNSS实测DOP。
- 缺海拔编码0.0、缺速度0.00、缺航向0.00；无有效时间时以系统当前时间补齐。
- 仅生成GGA/RMC，不透传车机原始全部NMEA，也没有GSA/GSV/陀螺仪/轮速等高质量辅助信息。

以上使它只能称基础定位共享，不能称完整原车GNSS/惯导接入。GPS在车库/隧道是否有益取决于车机真实来源；没有额外惯导就不能承诺失锁时仍准确。

## 与导航卡/踏板区别

车机位置→手机为0xFFFB；手机导航→车机卡/踏板为5201/5202/5204。方向不同，手机信号柱4158也不是GPS强度。关闭位置共享不会关闭手机导航、iAP2导航卡订阅或踏板桥；不等于关闭整个系统定位（某些系统无线连接仍需要系统定位权限/总开关）。

最后已核对22:00:26采集的诊断（临时record-5128）effective_settings显示locationReporting:false；只能证明该次采集时本设置关闭，不证明用户当前实时设置，也没有据此声称该次已发送车机定位。

## 源码定位

- car/ui/src/main/java/com/dbtool/carplay/ui/screens/SettingsScreen.kt：LocationSection
- car/api/src/main/java/com/dbtool/carplay/api/settings/CarSessionSettings.kt：locationReporting
- car/api/src/main/java/com/dbtool/carplay/api/settings/CarSettingsReconnectPolicy.kt
- car/platform-android/src/main/java/com/dbtool/carplay/android/AndroidCarNavigationAdapter.kt
- car/core-bridge/src/main/java/com/dbtool/carplay/bridge/UpstreamLocationBridge.kt
- car/core-bridge/src/main/java/com/dbtool/carplay/bridge/CarPlayConfigBuilder.kt
- shared/src/main/java/com/shilapi/xcertplay/transport/Iap2LocationClient.kt：NmeaLocationEncoder
- shared/src/main/java/com/shilapi/xcertplay/transport/Iap2WiredControlClient.kt
- shared/src/main/java/com/shilapi/xcertplay/transport/Iap2WirelessControlClient.kt

本轮仅解释现状与记录缺口，未擅自修定位逻辑、测试或出包。建议先确认车机原始定位质量，再考虑样本新鲜度/质量字段的专项修复，不能为证明“开启有用”伪造位置或GNSS数值。

## 下午现场补核

用户追问后核对下午四份车机日志：均设置开启；17:01批次95条去重FFFB发送、17:50批次2条，均为wireless-rfcomm上真实GGA/RMC发送，不只是prewarm。17:50:13.611关闭蓝牙bootstrap后，在该批可见窗口内未见隧道定位继续发送；18点两批仅能确认设置开启、导出文本缺少相关记录。不能把22点平板关闭快照套到下午车机，也不能把早期发送当全程/融合质量证明。完整证据与边界见vehicle-location-afternoon-logs-20261120.md。
