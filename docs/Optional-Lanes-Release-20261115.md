# 可选原车多车道启用版

用户授权出一组启用车道的配套包。基线DBPLAY1.3.57/code370（含苹果预发兼容）、饺子踏板0.7/code7（含管理页与日志）。桥另建HudBridge-Jiaozi-0.8-Lanes，versionName0.8/code8；DBPLAY由构建自动递增。

## 基础导航与可选车道解耦

DBPLAY仍先只校验code13的DBPLAY_LYNK_BRIDGE_V1；不匹配基础接口才拒绝。校验成功后先启用code3并重放基础导航，再查询code14的DBPLAY_LYNK_LANES_V1。缺失、抛异常、错误返回值只能让lanes=false，不能否定navigation=true。车道失败不更改基础导航接受结果、停止屏障、供应商和超时。

支持车道时启用code11发送、code12清空。lastSentLanes只在成功后更新；换路线/重连清理成功缓存，同样的车道也重新发送。旧桥可继续基础导航，但没有车道；完整车道需配套0.8。

桥在0.7代码上仅加入车道reader/model/accept/JSON/callback/replay，保留原状态发送成功后才记去重、管理页、默认开启且保存选择的3秒日志。没有拷回旧lynk.2里错误的预发送状态去重实现。

## 车道载荷

code11字段保持既有LynkHudLaneWireCodec格式：sequence、generation、group、timestamp、active、count，随后各lane的index、angles、highlight。16车道/每车道8角度，index唯一，signed16原角度保留；未知角度不编成直行。接受条件包括通道已启用、导航active、当前generation匹配、时间戳新鲜和sequence递增。无车道发送关闭，stop/禁用/新generation使旧车道失效。

原车百度LBS：add_on_lane_info_change_listener，JSON status1显示/status2关闭、laneInfo.itemList含directionList/validType/laneTypeInfo/laneVariationType。0直行、负45/90/135左、正45/90/135右、180回头；任意非离散角不伪造方向。普通lane isBright=false，推荐通过方向validType1表达，未推荐2。

初次订阅/重连/真正重订阅按最新状态回放，单向传输返回true后才记去重；失败后可由后续导航更新或回放重试。可选回调异常隔离，不能改变基础导航回复。日志新增lane接受/拒绝原因及回调受理结果，无道路/目的地原文上传。

## 验证边界

完整JVM模块测试、桥宿主/本机HTTP测试、车道回归、94项目标映射消费、精确源码范围/DEX/签名和最终APK检查分别记录。目标映射消费是原Smali规则的静态宿主模型，不是运行Android原车服务。没有设备安装、ART、实际Binder或原车多车道渲染验收，不承诺支持所有车系/任意角度。shield加固工具缺失，只交付未加固签名Release。
