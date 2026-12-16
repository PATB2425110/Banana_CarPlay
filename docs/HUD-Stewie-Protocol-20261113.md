# HUD协议前缀配套更新

用户授权仅同步更改绑定Action、Binder描述符以及当前注释/文档/检查预期。新协议：

- Action：`com.stewie.carplay.hudbridge.BIND`
- descriptor：`com.stewie.carplay.hudbridge.ICarPlayHudBridge`

DBPLAY由1.3.55/code368构建自动递增。桥从Launch/code5独立派生HudBridge-Lynk-Stewie，版本0.1.0-lynk.1-stewie.1/code6。双方必须配套使用，不提供旧描述符兼容别名；旧客户端即使显式绑定成功也不能用旧令牌调用新接口。

DBPLAY只更改GeelyHudBridge的两个常量及注释、HudTargetResolver的Action注释。桥只更改Manifest Action及a.smali的attachInterface、INTERFACE_TRANSACTION返回、enforceInterface三处描述符；应用版本元数据另行递增。应用包名io.dushu.car/com.baidu.naviauto、服务类、事务码、Parcel数据、百度LBS接口、启动目标均不变。导航生命周期、通知去重、定时、供应商、车道、媒体、布局不改。

历史反编译台账/每日记录/PATCHES中的旧前缀是原样本或旧版本事实，不篡改为新样本证据。历史文件注明此后配套协议以本文件为准，旧交付与原APK不覆盖。当前代码、打包Manifest和DEX不得含旧协议前缀。

测试必须区分：源码/最终APK的一致性检查与宿主回归，不是Android ART、真实Binder拒绝测试、原车桌面或实车导航验收。本机未具备设备验证条件；无shield加固链路，只能交付未加固签名Release，不能命名protected-signed。
