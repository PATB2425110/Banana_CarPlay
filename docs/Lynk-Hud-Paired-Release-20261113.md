# 领克配套踏板与 DBPlay 导航发送改造

## 范围

用户授权保留原踏板 APK 文件不动，复制全部现有实现构建独立领克适配版本，并调整 DBPlay 后出包。不替换原车 NaviService，不自动安装或卸载任何应用。

本轮不修改仪表视频坐标/1920×720与底部360px排除、主屏设置、拖动预览、XYWH输入、导航/音乐独立叠加、歌词/封面策略、原生音频焦点和语音按键。

## DBPlay 实现

- HudNavigationState：有界stop屏障＋最新完整状态。null停止不是“空队列”，同一批次先停止旧导航再发送新导航。
- HudStopBarrier：停止已出队但接收方尚未受理时继续保留交付屏障；无Binder/拒绝/通信失败后重连先补停止，受理前不发送新路。
- HudSubscriptionEpoch / HudLifecycleEpoch：旧观察者回调、已取出旧batch、排队旧start与旧连接回调不会因为stop/start而重新有效。
- GeelyHudBridge：连接状态和Binder均进入同一专用工作Handler；旧连接回调按绑定token拒绝；只有一个自调度的2秒心跳。
- 心跳只刷新wire updatedAtMs；不调用offer、不续实际来源有效期、不安排另一份心跳、不重复发送车道清空。
- 原120秒本地窗口保留为**真实来源无更新**的单调时钟失效窗口；不再由发送成功或心跳自续。踏板自身入站超时另为30秒，不混同。
- CarPlayNavigationHudClient：来源重复快照仍交给有界mailbox续来源活性，内容不变时发送侧去重；connect/disconnect/开关/输入受同一监视器排序，断开后不接收旧回调。
- LynkHudNormalizer：移植盒子可用的raw family、几何角度、文本优先级，使用领克接收映射；不再发156“未知方向”占位；START=23，expected=200。没有虚构trip/leg/waypoint确认或后续机动。
- LynkHudWireCodec：生产与测试共用字段写入接口；legacy精确16槽，modern33槽（含完整legacy）；没有路段秒数时写0，不再重复整程秒数。
- 新桥code13握手必须返回DBPLAY_LYNK_BRIDGE_V1，才能启用并发导航。旧踏板不会被误当作本次配套桥。
- 身份明确不匹配时拒绝；通信暂时失败则释放绑定、冷却3秒再重试，不把通信异常当作永久版本拒绝。

## 领克踏板约定

保持com.baidu.naviauto包名和原Service类名/descriptor，因为领克SDK绑定包名固定。另设明显领克标签、版本与独立签名。不同签名不能覆盖安装，同包名不能作为两个独立应用并存；不得通过修改系统签名校验绕过。实际安装步骤以最终交付说明为准。

复制的是原完整DEX反汇编实现，不冒称取得作者原始Java/Kotlin工程。原始APK/SHA256保留，补丁在独立目录可追溯。

## 验证边界

运行编译、JVM逻辑测试、字段顺序记录测试、静态接线断言与APK签名验证；最终命令、退出码、测试计数及APK摘要写入交付记录。未做设备安装或实车运行，不保证静态风险整改等于整机卡死已根治。

仓库约定的dbplay_pipeline.sh / shield工具在本机尚未找到：只能如实区分原生签名Release与加固包，不用protected-signed命名冒充加固。原生构建成功不构成加固闸门通过。
