# USB VPN应用隔离与平板兼容排查

## 后续取得本地平板日志并修复

用户提供WorkBuddy目录，定位DBPlay_Diagnostic_1.4.2_20261120192712_xiaomi.txt及meta.json。机型Xiaomi M2105K81AC、Android13，采集19:27:12/收到19:27:13；私人原文只在用户目录，不复制进源码。

19:26:22.699 NCM控制iface3、数据iface4首次claim成功；22.760 carkit打开；23.111 MFi成功；23.927读取wired /info；24.377渲染视频首帧。24.945主线程showUI报NetworkOnMainThreadException，24.947 AirPlay结束并退休控制器。其后EBADF在释放TUN时出现，是关停伴随日志，不能倒因为首次断连根因。类似showUI失败还出现在19:23/24/25。

根因接线：通用Android平台没有platform.cluster，scheduleReapplyProjection没有像车机一样被platformOwnsClusterWindow挡住，启动main Handler定时器→setProjectionEnabled→ensureClusterContentSent→socket写；沉浸主屏111不应进入这条仪表恢复路径。修复在原车机提前return之后加入settings或connection immersive判据提前return，非沉浸通用投屏保持原逻辑，车机原分支不改。111现有onSessionActive和screenStreamActive后台workExecutor发送仍保留。不通过permitAll/放宽USB权限/假称平板缺MFi服务解决。

## 同份日志第二轮仍需拔插：不是旧handle单一问题

19:26:25.568第二轮USBMUX重新打开，25.623 carkit、26.032 MFi成功、26.064发送4301。NCM日志26.128/27.130/28.130收到手机发往fe80::2:7000的84字节TCP包，控制端未出现新accepted。可见旧35053/33347端口数据重复到达；出站从27.666起多次约2.016秒间隔，33.713向旧端口发送、37.745才有7000回复。与NcmUsbBridge.send的2000ms bulkTransfer预算相符，但包摘要不含TCP标志/传输结果，不直接定案为手机哪条USB状态残留。不能再声称“未收到accepted”等于手机没发起连接或必然MFi失败。

用户反馈车机也可能同样需要拔插，故第二轮恢复问题不是仅限Android13。当前平板主线程showUI修复只解决首次主动断连触发源，不能宣称解决所有原地重连。后续应分析NCM写超时/手机会话残留及是否需要有界重枚举，禁止直接全机USB reset或改原车系统网络。此轮尚未为第二问题修改USB数据通路。

本轮交付2005包仅包含平板沉浸模式跳过主线程仪表恢复定时器（并保留1958已有VPN应用隔离/主页111入口）。2273项七模块强制测试0失败/错误/跳过，BUILD SUCCESSFUL in 1m12s；Release SUCCESSFUL in 1m11s。验签/1.4.2(code375)/zipalign/原工程hash通过，文件AppleCarPlay-1.4.2-375-202611202005.apk，SHA256 47C5BE8F26217653DFD07CD5E68BB659B005EAE20CA1E564729553B1C9C5E783。未安装/未实机验收、签名Release未加固。原地二次连接不可声称已修复。

## 用户事实/授权

最新1911包有线VPN建立后车机外网不可用，VPN断开立即恢复；用户授权限制VPN至本应用并对本应用外网请求选非VPN出口。另报告平板USB刚连即断，要求只增加平板兼容、不能替换车机流程；已启动新日志后台下载，未收到下载完成前不宣称分析了平板现场。

## 本轮已实现

- CarPlayVpnService.Builder加入addAllowedApplication(packageName)，其他应用不属于USB VPN。
- allowBypass允许本应用指定非VPN网络连接；保留AF_INET放行及fe80::/64专用路由，不加互联网默认路由，不更改DNS或系统默认网络。
- CarPlayInternetConnection仅在本应用USB TUN已建立且系统当前默认是VPN时，选择INTERNET + NOT_VPN网络（优先VALIDATED）并以Network.openConnection同时处理该网络DNS及socket。
- 不使用bindProcessToNetwork，不request/开启网络；没有可用非VPN出口则保留原连接失败语义，不伪造联网成功。不重复POST。
- 已有日志上传、车辆档案、状态同步、更新查询/状态回报及APK下载使用此专用HTTP入口，不改URL/请求体/更新策略；没有新加上报。
- MFi本地环回、AirPlay/iAP2/USB本地socket保持原实现；第三方VPN在本应用USB VPN未激活时不受此辅助入口处理。
- TUN释放后立即取消本应用网络辅助标记，保留既有退出清理。

## 验证与未完成

- 七模块强制测试实际完成：BUILD SUCCESSFUL in 39s，177任务全部执行，exit code 0。
- 新增3项源码接线约束测试；无车机/平板运行或外网连通性验收。
- 平板故障必须以新日志定位，当前未改平板条件分支；未凭猜测关闭USB保护或放宽所有车机流程。
- 本文件建立时未出包。待日志下载完成继续平板分析，最终测试/交付另记。

后续：两次后台下载返回Shell.NotFoundError，未取得可确认的平板现场；不擅改平板USB。隔离修改随用户新增主页111入口一同交付1958包。最终七模块测试2271项全通过、BUILD SUCCESSFUL in 41s，Release SUCCESSFUL in 1m35s，验签/固定版本/对齐/原工程hash通过。联网恢复及平板兼容未实车验收，详细包hash见home-immersive-entry-20261120.md。
