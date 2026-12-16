# 独立沉浸导航工程：实现与验证

## 范围

本工程从DBPLAY1.4.2/code375复制为`C:\Users\17900\dbplay-build\DBPlay-ImmersiveNav`，不是在旧工程打补丁。复制基线1044个文件的SHA保存在verification/immersive/original-source-manifest.json。原构建镜像、Desktop主源、踏板工程与历史APK不改。

## 当前实现

- 新增独立`immersiveNavigationEnabled`，默认false；独立保存card/alignment/mapLayout/safeArea/drawOutside。
- 沉浸模式独立声明ALT(111)为1920×1080、60fps目标，不需要真实副屏displayId。没有捏造主屏物理毫米尺寸；iPhone实际帧率及硬解负载仍取决于设备。
- 复用原内容URL构造，但沉浸只读自己的导航卡片/对齐/仅地图布局参数；仪表的同名设置不读取、不覆盖。
- 主屏CarPlay页面使用双TextureView；111通过独立`attachImmersiveVideoSurface`接线，不创建原车Presentation，也不请求原车模式3。
- 两层都保留渲染Surface，目标层先在后方更新；收到目标首帧才调整前后顺序，不用alpha0阻断待切换TextureView的首帧回调。等待期间保留当前画面并显示提示，5秒仍待首帧记录有界timeout，不抢显示空层。
- 111不转发一指/两指触摸给iPhone；两层都使用同一套本地三指识别，左111/右110；三指阶段释放已报告手机的触点，切换不重连。
- UI按当前连接的`CarSessionState.immersiveNavigationActive`选择模式，不按未应用的保存草稿冒用新屏幕配置。独立设置全部需要重连；连接组装时冻结沉浸配置，showUI使用同一份内容参数。
- 会话active或111流稍后ready都会尝试发对应showUI；事件走工作线程，不在主线程做网络。
- 沉浸功能启用时先停止旧仪表/HUD窗口并解绑旧Surface；建窗、手动模式请求、模式守护开关、HUD应用、Surface重绑、流回调均受互斥保护。关闭设置但尚未重连时，旧沉浸连接仍不能建立仪表窗口。
- 传统投屏、原车仪表卡片结构化数据、媒体/音频静音修复、独立卡片布局保留。传统仪表仍沿用原可视高度和底360px排除，不能把中控1080安全区套回它。

## 仪表主题删除

已删除生产主题页、扫码兑换UI/状态机、MainActivity同步/扫码/授权方法、主题仓库/云端目录/授权HTTP客户端、ClusterSkinView、皮肤创建/应用工厂、5套主题JSON资源、主题选择/皮肤使能设置及其存储。移除主题页面枚举和导航入口；原图层存储值THEME_ONLY/BOTH不能再隐藏视频或触发主题建窗，统一为CARPLAY_ONLY。

删去已不存在模块的单测，并以ImmersiveForkRemovalTest核验文件/资源/入口和旧模式失效。不能把删测试本身说成修复；其它模块回归仍真实运行。

保留与主题无关的基础Compose配色`CarPlayTheme`，以及被全应用/地图明暗设置共用的ClusterAppearanceMode枚举。原主题文件中被普通视频变换页和封禁页使用的滑条、VIN显示脱敏函数已抽到VideoTransformSlider.kt/DeviceIdentityText.kt，不删除封禁机制或改变其授权规则。

部分通用窗口布局结构仍保留历史theme字段/注释作为共用契约和旧配置解析兼容，但本工程已没有主题实现、资源、网络调用或皮肤渲染工厂；不能因为历史字段尚可解析就误说主题功能仍可开启。

## 测试与证据

初步编译、切换策略6项和内容配置/隔离5项、接线5项、删除范围3项均包含在core回归中。最终七模块统一强制回归**2202项**（shared400、api127、ecarx62、geely211、core1279、ui104、app19），0失败/错误/跳过，`BUILD SUCCESSFUL in35s`，177任务全部执行。最终输出与JUnit汇总见verification/immersive/final-all-tests.log、final-test-summary.json。与原工程基线相比删除了不存在的主题功能测试，不把测试总数下降掩盖成原测试全保留。

真实测试覆盖的是JVM状态/配置/源接线与Android模块编译，不是iPhone、TextureView、多路硬解、Surface或原车模式的设备执行。没有确认特定手机地图一定持续产生111、没有实测1080p60双路负载，也不声称60fps声明必然达到60fps。

## 构建与身份材料

仅编译/单测使用`-PallowRelease=false --no-configuration-cache`，本轮没有APK产物任务、不消耗版本号。新工程保留包名io.dushu.car，不能与原APK并列安装；用户没有授权改包名，本轮不擅自改身份。

复制未带生成目录/Gradle工程缓存/应用签名keystore或DPAPI文件；原有离线CarPlay运行身份资源在新工程本机保留，内容未打印，不应放入公开文档或无授权源码归档。未新造认证身份，未改变原会话认证。

没有自动安装、卸载、清数据、启停车机服务或远程发布；未构建签名Release，不能说已有新的可安装APK。后续若获准打包，需要合法原签名材料，且本机缺shield，不能冒充protected-signed。

## 人工验收

1. 开沉浸并重连，诊断核对声明1920×1080/60及当前连接immersive标志。
2. 总仪表开关无论旧值如何，原车不应建Presentation或请求模式3。
3. 111有首帧再展示；没有流/没有帧保留110并提示，不黑屏占仪表。
4. 三指左111/右110；111一指/两指不能误操作110；110正常触摸保留。
5. 单独更改沉浸卡片/安全区，重连后仅沉浸生效，传统仪表同名设置不变。
6. 关闭沉浸并重连，传统投屏恢复可用；没有主题入口、主题网络或主题建窗。
7. 会话断开/重连、切页面、Surface重建验证首帧失效/释放，测试来电音频、原车卡片和百度车道未退化。
