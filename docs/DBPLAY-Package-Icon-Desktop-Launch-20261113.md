# 原厂桌面导航卡拉起DBPLAY与安装身份/图标调整

## 用户授权范围

用户明确要求：原厂桌面导航卡通过已连接的open_map或未连接的SlashActivity兼容入口打开DBPlay；DBPlay应用名改成DBPLAY；包名用帆书io.dushu.car；核对并修正APP启动图标缩放。本轮不顺带修改导航启停、供应商切换、周期、多车道或卡片布局。

## DBPLAY安装身份

- car/app applicationId从osn.play改为io.dushu.car，内部namespace仍com.dbtool.carplay.app，不批量重命名源码。
- launcher label通过app_name改为DBPLAY；这是Android应用名，不修改用户单独配置的iPhone设备名称、OEM标签。
- FileProvider authority继续使用${applicationId}.fileprovider，实际应为io.dushu.car.fileprovider；媒体控制Receiver已原本使用io.dushu.car.receiver.MediaControlReceiver。
- 包名改变意味着新的安装数据目录：不能覆盖osn.play或自动迁移其设置。可以与旧osn.play并存但不应同时运行两份会话；与真正帆书/同包名盒子软件冲突。没有自动卸载或操作任何设备。

## 自适应图标

前一版将SVG前景按145.078 viewport铺到108dp层，白色圆环高度89.414/145.078*108≈66.56dp，略超Android自适应图标66dp保证安全圆，桌面遮罩可能造成过紧/裁剪。不能据此宣称已证明厂商桌面唯一显示原因或排除缓存影响。

新前景使用108×108 viewport，按原白色标记圆心85.225/85.256平移，再以0.6263等比缩放，圆环高度约56dp，居中54/54，半径28dp，保留安全余量。原SVG白色path和绿色背景不变；普通/round launcher同源。没有覆盖用户导入的AirPlay OEM图标，也没有改音乐/导航卡图标。

AppLauncherIconContractTest验证原路径保持、等比缩放、中心和安全半径；AppBrandingIdentityTest验证安装包名、内部namespace和全大写应用名。资源仍需真实Android编译及最终APK表检查。

本机WPF根据同一VectorDrawable几何生成修改前后圆形遮罩预览，只用于视觉复核，不是Android/实车截图。车机可能缓存旧图标，包名变更后的显示仍需实际安装环境验证。

## 踏板打开入口

在单项通知去重修正后的第一版基础上另建独立launch派生工程；保留该通知修复。固定目标io.dushu.car，通过PackageManager正常launcher启动，不写死DBPLAY内部Activity、不请求地图供应商、不发导航开始/停止。

目标是拉起DBPLAY已有主界面；不会强制跳CarPlay页面。DBPLAY连接时通常保留已有CarPlay画面；若用户此前停在设置页，仍保留设置页，不擅自增加深链或改变返回栈。

两个入口：已连接LBS收到open_map；未连接显式com.baidu.naviauto.SlashActivity。具体调度/错误响应与测试由独立桥工程INTEGRATION和交付记录说明，不将安排启动等同于目标Activity已显示。

## 验证与交付限制

最终记录必须包含真实Gradle/桥测试、签名、Manifest包名/label/入口和源码匹配。旧包、原图标ZIP、第一版踏板及通知修正版都不覆盖。没有ART/实车/Binder界面联调或设备安装，不把宿主模型说成设备验收。本机无shield加固工具，原生签名Release不标为protected-signed。
