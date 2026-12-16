# USB二次连接代码修复与全量地址/音频核对（不出包）

## 覆盖

按最近一次完整下载inventory定位56份appId=dbplay诊断，读取其服务端文本，按完整日志行去重638004行。私人原始数据和详细逐条地址列表仅在本机临时目录保留，摘要写本文件。
上传器漏传.log及轮转文件的已知限制仍在，因此“没有找到”不代表车机本地ZIP没有相关记录。

## 地址

11月19日：16条去重AirPlay connection accepted记录，手机来源均192.168.15.8；可见无线通告均198.18.34.15。手机来源端口变化，不是IP每次随机变化。
11月12、13、15日：可见车机通告198.18.34.15，手机来源192.168.15.11。
11月11日：除上述路由热点地址，还出现192.168.175.1通告、192.168.175.2来源。
11月2日多模式历史：车机通告集合含192.168.124.3、192.168.175.1、198.18.34.15、192.168.176.1；来源集合含192.168.124.7、192.168.175.2、192.168.176.2。不能把地址集合笛卡尔配对当成会话映射。
失败且无入站连接的会话只能确认通告地址，不能假装已知手机当时实际IP。
22:14—22:15前三轮失败与第四轮成功通告同一198.18.34.15；手机“用于互联网”开关无遥测，不能逐轮凭地址标注开关。MFi认证在失败轮次也已成功，排除“没有调用MFi”为这些轮次的解释。路由/接口选择为重点嫌疑，不是已证明手机路由表变更。

## 音频

全56份服务端可见文本：102/media AAC_LC48000双声道格式记录62条，AAC_LC44100双声道57条；100用途为speechRecognition/alert，不存在可见100/media SETUP或格式成功记录。
有线建链历史确实纳入扫描，存在wired opening USB data paths及旧NCM失败证据，但缺少可归因的有线100/media成功协商。不得拿无线记录回答有线实际选中格式。
当前默认100/media声明0xcbfc，LPCM16位：8/16/24/32k单、双声道；44.1k双声道；48k单、双声道。无96/192k、24/32位能力。此为声明/实现能力，不是手机实际选择或DAC规格。102实验开关不修改100。

## USB代码修复

- CarPlayController新增可选onWiredDisconnected(owner)通知，拔线、当前有线AirPlay结束、有线控制通道结束单次关闭旧controller并通知owner，涵盖无AirPlay会话的拔线。
- CarPlaySessionBridge按controller身份、generation、wired及closed状态在串行worker中退休旧handle，等待awaitClosed后关闭sink/focus/localMfi，再建立新controller以注册新USB监听、等待设备。
- stop/reconnect/切无线或新controller替换会使旧任务失效；清理超时不自动叠加新栈；start可识别遗留closed wired handle。
- wired runStack正常退出finally也释放已接管VPN；迟到的USB打开结果遇closed立即关闭，不继续建NCM。
- 没有修改音频能力、实验按钮、上传器或热点地址选择。未运行assemble/package/install或交付脚本，无新APK。

## 本地验证

七模块强制重跑testDebugUnitTest：BUILD SUCCESSFUL in 41s，177 actionable tasks: 177 executed，exit code 0。
XML汇总2238 tests，0 failures/errors/skipped；新增6个USB恢复策略与源码接线测试，不是Android实机两次插拔测试。
原工程1044项文件hash通过，未修改原工程。
测试输出：wired-second-connection-tests.log；汇总：wired-second-connection-test-summary.json。
