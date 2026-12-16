# 主页111入口

用户改为要求主页设置/定位旁增加进入111按钮，不再要求新增CarPlay手机应用网格图标。

- HomeScreen右上按钮组顺序：沉浸导航、已有定位（满足原条件才显示）、已有设置。
- 新屏幕/三角图标，语义“进入沉浸导航111”；已有定位、设置入口不改。
- 仅showVideo且当前连接实际immersiveNavigationActive且设置仍开启时可用；未连接/未重连启用时禁用，不默默改配置或发起重连。
- 点击只写已有rememberImmersiveNavigationWindow(true)并进入CarPlay页面，视频创建沿原策略requestNavigation并等111首帧。
- 不调用仪表投屏，不替换OEM图标，不改iPhone应用/图标。
- 同时包含此前用户已授权的USB VPN应用隔离修改；平板日志下载两次后台任务均返回Shell.NotFoundError，不能声称已拿到平板证据或兼容修复完成。此任务不猜改平板USB流程。

验证：七模块强制测试2271项，0失败/错误/跳过，BUILD SUCCESSFUL in 41s；Release BUILD SUCCESSFUL in 1m35s。原证书、1.4.2/code375、zipalign、原工程1044项hash及探针不存在检查通过。交付AppleCarPlay-1.4.2-375-202611201958.apk，SHA256 D42E023DA06E025B66CA5E483D385A95A92943B23887BC23D0AFAB2B77D045D1。旧包保留，Release未加固，未自动安装或实车验收。
