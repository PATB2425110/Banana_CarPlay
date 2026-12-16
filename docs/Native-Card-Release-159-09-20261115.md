# DBPLAY1.3.59＋饺子踏板0.9

用户授权出包。基线1.3.58/code371、踏板0.8/code8；DBPLAY构建自动递增为1.3.59/code372；独立桥工作目录HudBridge-Jiaozi-Diagnostics签名发布0.9/code9。

## 已完成并包含

- 最近适配的原车组件卡片统一可见名称“原车仪表卡片”，开关仍hudGuidanceEnabled；主页入口仍localNavigationCardEnabled，不批量改成同一名称，不改数据存储键。
- DBPLAY发送前输入过滤原因（无效转向等）、code11尝试数量/序号/代次、code12原因和各事务受理，连接token/epoch与断连类型。保留原发送决策，不更改供应商/重绑定策略。
- 踏板车道JSON加入原车LaneInfo.position:GeoPoint必需对象；显示/关闭都补齐。当前HUD协议不提供坐标，使用GeoPoint默认零值元数据，不是真实定位；已核对原车transformLaneInfo不使用此字段，原toString却无判空。
- 服务生命周期和事务后内存导航状态日志；仍默认开启且持久记住用户选择，3秒有界上传，地址/目录不变。
- 音频开始/停止代次日志，保留原音频播放调用，不做未证实静音；电源已有车辆状态原始回调和系统亮灭屏/解锁/关机事件，不把它们命名为物理开门。

## 仍未解决/确认

苹果有效机动选择/来源后到时间边界、百度实车车道显示、旧0.8连接循环是否因消费异常导致（无系统崩溃栈）、物理车门接口、微信第二铃声音源和互斥。名称改进不是“解决了所有自绘/原车覆盖冲突”。ECarX独立HUD反射错误也不在本补丁内。

## 验证

DBPLAY六模块2112项0失败/错误/跳过，强制执行172任务；BUILD SUCCESSFUL in52s。Release BUILD SUCCESSFUL in1m16s，339任务54执行285已更新。新增4项源码诊断/名称接线契约检查属于静态JVM，不是Android界面或实际Binder测试。

踏板456项宿主/本机HTTP断言，含新增42项真实Gson和按保留Smali建模的DTO/toString前置条件；旧生产JSON实际使该测试失败，修后通过。原94项方向消费规则和边界fixture保持。26静态断言、原18类64方法签名、1054内部引用、最终46类和完整DEX重组通过。消费者DTO模型不是运行原车NaviService。

签名、最终APK和源码哈希另见交付记录。原APK保留，不安装、不卸载、不发布远程更新；未加固签名Release，不能标protected-signed。没有ART/真实Binder/车机渲染验收。
