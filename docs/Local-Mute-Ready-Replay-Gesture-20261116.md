# 本地媒体静音、开始状态后首快照与三指诊断修复

基线DBPLAY1.4.1/code374＋饺子踏板0.11/code11。用户明确授权修复：audio focus mute只有日志、开始状态成功后未补最新内容、三指手势漏判及诊断不足。成功构建自动递增DBPLAY1.4.2/code375；踏板独立0.12/code12，不覆盖旧源/包。

## 1. 本地媒体静音

原CarAudioFocusGuard.mute/duck只有log，restore也无真实输出调用；21:06:39.392的mute日志不代表静音。此次增加CarPlayMediaSink.setMediaOutputGain→AndroidCarPlayMediaSink.delegate→AndroidMediaSink.MediaOutputGain→实际媒体AudioTrack.setVolume，检查Android返回SUCCESS并把localApplied结果写日志。LOSS/TRANSIENT同步设媒体增益0，GAIN恢复1；DUCK0.5不能解除现有LOSS。

MediaOutputGain同步串行化现存音轨增益、建轨注册、通话结束refresh、销毁detach；音轨在focus loss期间新建，首次注册即取得0，不能短暂用1开始播放。resumeAfterCommunication不再硬设1，改为重新应用当前gate，防止通话结束绕过焦点丢失。只注册MediaAudioBuffer.isMediaType(media)的音轨，通话/Siri/导航/其它非媒体流不注册；不改系统音量、AudioManager路由或其它App音轨。

静音不是暂停/销毁音轨：解码/写入/播放时钟继续排空，已排队PCM也受音轨增益0控制，避免用停止解码制造积压；本轮没有改写压缩解码缓冲、做跨线程codec.flush或宣称丢尽所有硬件缓冲。解除静音不会向手机发送PLAY，原手机暂停命令链保持。实际扬声器静音时刻、AudioTrack/HAL响应仍需实车测量，localApplied=true只是本地API返回成功。

本轮未新增“物理车门”接口，也不把娱乐电源恢复当关门。用户场景21:06:39.391焦点-2、39.396娱乐电源OFF、39.397发送PAUSE、40.744手机playing=false、44.655电源ON（5259ms，未满原15秒宽限）。本次落实最先收到的焦点事件本地静音，未改变电源宽限/暂停策略。若某固件开门根本不派发焦点loss，本修复不能保证开门瞬间静音。

测试：8项纯gain门、3项实际focus listener→宿主sink增益测试、2项真实AudioTrack接线源契约。Android AudioTrack和扬声器未在设备执行。第一次合并回归发现旧describe字符串与手势源契约失配，保留describe原格式、更新源契约要求真实释放分支，没有放宽音频行为验证。

## 2. 开始状态就绪后补一次最新首快照

现场22:57:19.421 turn/remain已受理，22:57:20.721 request26=16、.722 navi-status=1才受理；其后turn内容不变没有再回调。此时序已证实，但原厂consumer是否因此忽略早到内容尚无内部日志，不把它定性为高德独有根因；展开来源未覆盖高德不能据此证明高德不存在。

BridgeRuntime新增每服务Replay.contentReady。已登记request26需成功16，已登记navi-status需成功1；至少一个状态订阅、所有当前已登记状态成功、状态仍active/有效、callback/PID仍当前时，清remain/turn成功基线，借既有contentTick立即补最新。该ready边界只触发一次；失败内容不记成功，之后沿既有tick重试。没有新postDelayed/timer、sleep、供应商动作或status改值。

stop/close/新导航scope/callback重连/状态撤订阅或重订阅使ready失效；status提交加generation校验，单向transact中重入stop不允许迟到true建立ready。读取执行时最新数据，不捕获旧快照。若只有一种状态订阅，另一种未登记不阻塞；可选车道不作基础导航就绪前提。

ReadyReplayTest在旧生产helper实际失败“late start completion replays identical turn”；修后10断言通过，覆盖内容先受理、两个已登记状态齐备后补、同边界不洪泛、停止、不成功状态、重试、最新内容、过期。继承的660断言保持，总670。48范围检查：原smali/resources/入口/编译stub不变，车道codec/JSON/content传输不变，无新增postDelayed点。新增范围脚本verify-ready-scope.cjs，历史范围脚本不作为本版结果。

## 3. 三指手势

仍限DBPLAY CarPlay视频TextureView，本应用其它页面/系统桌面不接管；投屏总开关需开启。第三指释放已发给手机的一二指，余下整段不再转发给手机。80dp、1500ms、三指一致方向/纵横比0.65沿用；不靠随意降阈值宣称根因。

旧实现POINTER_UP先cancel，仅MOVE判断；新实现利用POINTER_UP仍含三指末次坐标，在取消前评估最后样本，成功一次后不能重复触发。超时/触点身份/数量变化/CANCEL仍保守取消。新增4测试覆盖抬指左/右、超时原因和系统取消。

新增元数据诊断：MainActivity.window_multi_touch记录窗口是否收到≥3触点（每序列一次，至少500ms间隔）；视频层three_pointer_start记录触点数、开关和阈值；result记录left/right或拒绝原因、enabled/dispatched。start/result各自至少500ms节流，不逐MOVE打日志，不记录坐标/轨迹/路名。通过CarUiActions.reportProjectionGesture→CarAppController诊断出口接入，不新增特权/全局触摸监听。

若窗口没有三指记录，不能仅凭日志未命中就武断断定硬件不支持；需结合场景/输入窗口。窗口有、视频层无说明可能页面或控件命中；result且enabled=false为开关拦截；dispatched=true但不显示再查建窗/模式链。23:03:48旧现场开关false，无法用该快照解释此前开关true时期所有无效操作。

## 验证与未变范围

六模块强制2175测试：shared400/ecarx62/geely211/core-bridge1312/ui162/app28，0失败/错误/跳过；BUILD SUCCESSFUL in52s，172任务全执行。Release BUILD SUCCESSFUL in1m36s，metadata确认为1.4.2/code375。桥670断言，48范围检查；最终DEX/签名以交付记录为准。没有ART/Binder渲染、触摸硬件、AudioTrack/HAL或扬声器实车验收。

保留苹果候选、百度车道、无车道清空、踏板管理/日志/入口分流、Stewie、原证书、1920×720与底360px排除区、独立布局、导航自动投屏取消和显隐意图。微信双铃声未修、物理车门未实现。没有自动安装/卸载/清数据/远程发布。签名Release未加固，不用protected-signed命名。接入手册旧基线1.4.1/0.11保持，不静默把新代码拼进旧SHA附录。
