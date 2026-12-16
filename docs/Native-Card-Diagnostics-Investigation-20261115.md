# 原车仪表卡片命名、诊断与本次日志复核

## 用户当前授权

原车适配的卡片统一称“原车仪表卡片”；增加DBPLAY发送端、桥服务生命周期、电源相关事件日志；对照原车地图与NaviService/NA；微信来电按证据决定单一音源。没有授权用不确定的坐标/车门ID伪造接口，不能无条件静音alert。本轮未生成新签名发布包，旧交付保持。

## 三种卡片必须区分

1. 原车仪表卡片：hudGuidanceEnabled → GeelyHudBridge → 饺子踏板 → 原车导航组件。当前UI原名HUD导航提示，现改为原车仪表卡片。
2. DBPLAY主页入口：localNavigationCardEnabled → HomeScreen。不是最近配套踏板适配的原车卡片。
3. DBPLAY自绘卡片/主题：由本应用Canvas/皮肤绘制。部分主题数据出口复用了localNavigationCardEnabled，另有独立InstrumentCards设置。这种复用不能证明它控制了原车卡片；之前把这两类等同原车适配卡片的诊断不准确。

本轮只改原车功能的用户可见名称、说明和状态；保留设置存储键，不迁移或重置用户设置。页面目录称“原车仪表卡片 / HUD”，保留HUD视频投屏子功能的独立含义。没有擅自拆分自绘开关。

## 已加入源码的诊断（不改变导航决策）

DBPLAY input记录drop_closed/drop_empty/drop_no_valid_turn/enqueue、机动类型、索引、lane数量、generation、可选车道能力；重复同状态5秒限频。统一transact记录code、是否存在binder、传输受理和业务accepted；code11记录尝试序号/代次/数量/时间，code12记录清理原因。seq仍在原载荷构造位置递增，没有因为记录日志多消耗序号。

连接记录connected/disconnected/binding_died/null_binding、原token/epoch，不改变重绑定退避和供应商。诊断沿用现有GeelyHudAdapter白名单。

桥在独立未签名工作目录HudBridge-Jiaozi-Diagnostics添加service.onCreate/onDestroy/onBind/onUnbind/onStartCommand，记录实际组件类与sticky重启，事务后记录导航态；不读写Parcel位置、不上传intent extras/路名/目的地。Fake服务补onUnbind仅记录后调用原Service父实现，不新增停止动作。保留现有0.8上传开关和网络任务。

音频仅记录start/stop、每type代次、替换前代次、音频类型、采样率/声道、单调时钟。未知外部铃声归属明确标unknown；原delegate开始/停止保持，不改音量/通道、不添Ringtone播放器。

电源记录现有vehicle娱乐模式/信息娱乐原始回调和时间；另记录Android SCREEN_ON/OFF、USER_PRESENT、SHUTDOWN广播。它们均不能等同物理熄火或开门。本工程没有已核实的独立车门回调实现/信号ID，物理开门日志尚未接入，不能冒称已做；当前不猜厂商广播或把SCREEN_OFF命名为开门。

## 新三份日志身份及版本切换

设备6421d7b5e3ec：14:01:13上传1.3.57、14:09:07上传1.3.58、18:06:49上传1.3.58。使用当天完整日志及轮转.1，不只查默认200条。日志副本位于Temp/opencode/issues-20261115。

14:06桥为0.8，14:07:45左右断开，14:07:59重新连接能力false；同服务器对应14:08起为0.7。不能把18时百度没有车道全算成0.8持续失败，因为这段实际上已退回不输出车道的0.7。

## 原车地图到NA/NaviService已发现的确定缺陷

保留lynk Smali中MapAutoAPI$9.onDispatch → LBSMapEventHandler$2.onLaneInfoUpdated：先append(laneInfo)做日志字符串，再TransformUtil.transformLaneInfo。LaneInfo.toString在实际168–170行直接调用position.toString，无判空。LaneInfo.position为GeoPoint引用，默认构造不初始化，Gson普通fromJson在缺字段时不会补对象。GeoPoint JSON字段lng/lat。

当前已交付桥0.8 BridgeRuntime.laneJson只生成remainDistance和itemList，没有position。显示status1与关闭status2都缺，故与该consumer契约不完整。status2＋非空laneInfo＋空itemList是合法关闭路径；不能改成laneInfo=null逃避，因为TransformUtil会返回错误，未必真正清旧。

0.8现场14:06:45.150 callback transportAccepted=true后14:06:45.709 LBS服务close，559ms；下一轮再次callback后567ms close。与该缺陷触发消费端异常相符，但没有NaviService系统崩溃栈，不称为已实车捕获NPE。

原NaviService supplier1选百度MapSDKManager、6选吉利GeelyMapSDKManager；切换有exitMap、延后初始化和destory/reinit，同vendor已有复用/异常重试机制。不能一看重连就认定supplier抖动。优先补齐JSON对象契约并执行consumer对象toString/完整转换测试，再考虑改变时序。

此缺字段是原车对照后新确认的修复范围，本轮未擅自改payload、塞零坐标或调整供应商。需要用户确认如何取实际有效/最近位置以及关闭态契约后另做最小修正。之前只检查94项方向映射而漏掉对象position非空条件，测试覆盖确实不足。

## 苹果与百度/高德的区别

同一DBPLAY实例共用踏板Binder、同服务和同重连回调，断开不是苹果专属。14:06:10苹果先预发、14:06:14.534才有来源主体，约4.35秒；当前上一轮兼容暂存窗口为3秒，是一个需要用完整明细复核的顺序边界，不是证明所有苹果空卡仅因计时。

苹果上层有距离/目的地但无底层导航输出，不能直接说桥接入就成功；input拒绝原因是本轮补的关键证据。百度同次0.8已有accepted=true、navigatingAfter=true和状态回调，随后consumer断连，需分层处理。三份日志未明确标出手机高德来源，不能把车机候选包com.autonavi.amapauto当成高德实测。

## 微信结论纠正

第三份18:02:12.982媒体TEARDOWN，13.015–.016旧媒体轨释放；13.578建立type100/alert，14.173播放；23.606–.683停止，23.715才重建media。不是已证明media与alert同时播放。代码未发现RingtoneManager/MediaPlayer主动铃声，媒体适配器的onAudioStreamActive无额外播放实现。

因此不执行“静音type102”或“静音所有alert”。只有确认外部HFP/原车铃声租约，或同进程音轨/重复RTP证据，才能实施对应互斥；不能把未知第二音源当成已找到。本轮只加关联日志，尚未完成双铃声修复。

## 验证与当前状态

DBPLAY六模块实际2112项，0失败/错误/跳过（新增4项诊断/名称源码契约测试）；BUILD SUCCESSFUL in 23s，172 actionable tasks:14 executed,158 up-to-date。版本仍1.3.58/code371，未执行assembleRelease。

桥新增诊断源码宿主414项通过，真实javac/D8/Smali/aapt未签名编译成功；没有新签名发布APK，没有ART/实车运行。桥历史verify-static是0.8车道版对0.7脚本，尚未更新适配新增观察hook，不能声称本轮该脚本也通过。

待明确/待完成：修position非空载荷、物理车门真实信号、双铃声第二音源及互斥、苹果本次完整帧解析结果。不能把本轮诊断增强当作这些功能全部修好。
