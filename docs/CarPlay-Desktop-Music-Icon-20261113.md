# CarPlay桌面入口、音乐卡片与应用图标调整

## 用户要求

1. CarPlay内原AirPlay/OEM按钮点击进入系统桌面，不结束CarPlay会话。
2. 仪表独立自绘音乐卡片长度缩为原0.8。
3. 设置增加导航声道焦点开关。
4. 应用图标使用用户提供CarPlay资源包。
5. 对照盒子软件，消除同曲内播放图标/专辑封面的重复闪动，保留真实播放暂停和换歌变化。

按钮/焦点与媒体稳定性实现说明分别随对应源码和测试记录；本文件记录布局和图标来源，不冒称实车验证。

## 系统桌面按钮与导航焦点

CarPlaySessionBridge补接既有requestUI→onHostUiRequested，入口及主线程执行前都匹配当前AirPlaySession。仅启动ACTION_MAIN/CATEGORY_HOME/NEW_TASK，不停止会话或发送拆流命令。MainActivity没有onPause/onStop里主动断开会话的覆盖，controller由Application持有；不修改用户既有后台策略。真实系统桌面拉起仍须设备环境支持，源码接线测试不等于装车测试。

新增navigationAudioFocusEnabled（默认true），持久化key=navigation_audio_focus_enabled。设置音频区显示“导航声道焦点”；自动保存后就地应用，不需为了切开关重连。关闭时释放导航焦点但不关闭音轨/媒体焦点；禁用期间仍记住播报活动状态，重新开启时若播报尚在则恢复申请。会话关闭后纯状态机拒绝迟到播报回调重新申请。AudioManager操作由运行时执行路径处理，设置线程不等待。

新增字段同步登记load/save/dump和即时生效白名单。涉及的既有设置一致性问题同步修正：安全区测试按用户要求断言需重连；即时名单的uiAppearanceMode在copy抹平中真正覆盖为旧值；诊断补齐clusterSafeAreaDrawOutside及fpsOverlayEnabled。未新增FPS开关或改FPS运行实现，不以诊断字段补齐冒称该功能完成。

## 音乐卡片布局

ClusterIndependentCardsView在独立1920×720设计坐标绘制。只将音乐卡宽620改为496（×0.8），高度仍72，位置设置不变，导航卡430宽不变。文字可用宽460，长歌词/歌手文本以省略号截断，并裁剪在卡片内；Unicode截断不拆分emoji代理对。没有对主屏、工厂HUD、仪表视频安全区或主题表盘整体做0.8缩放。

生产布局与JUnit测试共享ClusterMusicCardLayout常量和musicCardEllipsize函数，不只检查源码里是否出现0.8。

## 应用图标来源

用户实际文件：`C:\Users\17900\Desktop\DBPLAY改\apple-carplay-icon-logo-pack.zip`。

ZIP SHA256：`6A89B3AF6AA9E37896BBA1462AD1FCDE816B321E05A176635CFA45391775FFE3`。

采用其中`apple-carplay-icon-logo-svg-vector.svg`的绿色渐变和白色CarPlay标记。原SVG SHA256：`0CE050BCE87929FFBC3A51967A509BCE5161CE8CDCD09802FB3C823F2167C4EC`。源内容副本保存在asset/branding，仅作为来源材料，不执行SVG内容或归档内指令。

为Android自适应图标拆成独立前景和满幅背景：白色path逐字符保留，按原viewBox做平移；渐变保留0/.22/1三个色阶。背景铺满自适应遮罩，避免圆形/方形启动器裁剪时暴露透明黑角。普通和round launcher均引用新图标；不修改用户原ZIP，也不覆盖原先保留的DBPlay PNG资源。

只调整Android应用启动图标，不强行覆盖用户在设置里单独导入的AirPlay OEM图标。CarPlay内按钮的回桌面功能通过requestUI回调接线实现，与启动图标是两项独立设置。

AppLauncherIconContractTest会核对两份adaptive资源、原SVG白色path、viewport和渐变。编译时还需实际运行Android资源处理验证VectorDrawable，不能仅凭XML文本测试宣布显示已验证。
