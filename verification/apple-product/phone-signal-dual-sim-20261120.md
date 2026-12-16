# 手机四格但卡片一格：日志核查与双卡补充

## 本次证据

用户反馈2155包手机卡显示1格，而手机状态栏显示4格，并上传新日志。

本次只读下载记录：time=2026-11-20 22:00:27、received_at=22:00:28；采集清单collectedAt=22:00:26，Xiaomi M2105K81AC / Android13。临时下载序号5128只用于本次定位，不是固定日志ID。私有日志原文留Temp/opencode/phone-signal-audit-20261120，不复制进源码。

去除logcat/app/filtered重复收集后，导出文本只有一条详细0x4158回复：

21:59:26.963 TX 0x4157，请求0/1/2/3/4/5/8/9。
21:59:27.024 RX 0x4158：
- id0 u8=1；
- id1 u8=1；
- id2 单字节00；
- id3 单字节00；
- id4 文本“无SIM卡”；
- id5=1、id8=1、id9=00。

21:59:46.703 AirPlay session active，比该通信快照晚约19.7秒。导出到本次采集前未见新的4158；通信详细帧不像5201/5001那样有每秒节流，但导出仍只有.txt内容，不等于完整轮转.log全部覆盖。

源码核查：2155版decodePhoneCommunicationsUpdate从id0取1，API/UI无缩放/反转，绘制一根亮柱；没有“收到4却只画1”的证据。先前未校验注册有效性就称“手机当前信号”，表述不够严谨。

## 用户追加实测（本轮决定性补充）

用户明确更正：实际有两张卡；开启另一张卡后，软件可以正常识别信号格数。

这强烈支持问题与双卡状态、iAP2通信状态的上报线路/来源选择相关。先前“不存在第二张卡”的假设不成立；但同样不能凭本次记录认定具体是哪一物理卡槽或iOS内部选择算法。

“无SIM卡”只能作为该通信快照中的原始文本，不能推论整个iPhone没有SIM、用户SIM未启用或手机整体无网络。用户后续开启另一卡后正常是用户实测反馈；尚未收到该操作后的新4158 raw-body，不能编造“已在新日志看到id0=4”。

目前解析的4158字段没有SIM卡槽/订阅标识关联，不能保证显示的是状态栏主卡，也不能在车机端强制选择读取卡1/卡2或同时显示两卡。

## 处理范围调整

下载前曾计划注册有效性保护和AirPlay建立后单次重订阅。用户开启另一卡恢复后，收窄本轮为日志核查/结论记录：不新增重订阅、定时器、1→4换算、SIM选择或UI修补，不出新APK，不以隐去数据冒称根治双卡上报源问题。

当前有效交付仍为2155包。没有生产代码改动、没有重跑编译/测试、没有安装或清数据操作。本轮只增加临时日志分析脚本和本Markdown记录。

## 协议表的另外一处更正（不是四格变一格的原因证明）

交叉查阅以下公开工程记录和实现：
- https://github.com/maxim-smirnov/mhi2-carplay-cluster/blob/main/docs/cluster-and-rgi/IAP2_COMMUNICATIONS.md
- https://github.com/maxim-smirnov/mhi2-carplay-cluster/blob/main/hook/telephony/tel_hook.c
- https://github.com/lvalen91/CPC200-CCPA_resources/blob/main/documentation/02_Protocol_Reference/iap2_message_catalog.md

其通信映射一致保留id0=SignalStrength、id1=RegistrationStatus、id2=AirplaneMode，但CarrierName为id4、MuteStatus为id9、CurrentCallCount为id10；id3是TTY或跳过，id8属于能力标记。与用户上轮给出的id3/8/9表不同。2155代码中这些非信号元数据仍按上轮表解释，应列为待独立纠正，不能继续把id3命名为运营商、id8当静音、id9当通话数量。当前卡片不显示上述三项，因此不是现有1根信号柱的数值来源。

这些是外部工程证据，不声称本轮独立反编译或验证了Apple全部版本官方协议。不以这项发现擅改导航协议或扩大到电话控制功能。
