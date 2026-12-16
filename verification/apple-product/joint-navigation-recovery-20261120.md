# CarPlay与饺子踏板双端导航恢复修复

## 范围与工作目录

用户明确授权把当前CarPlay和提供的踏板完整源码一起修复。

- CarPlay仅改DBPlay-ImmersiveNav，保持Apple CarPlay/io.dushu.car/1.4.2(code375)/原证书。
- 踏板原始0.12源码/APK不改。复制为`C:\Users\17900\dbplay-build\Jiaozi-HudBridge-NavRecovery-20261120`，升级0.13/code13、保留com.baidu.naviauto/Stewie接口及原签名身份。
- 不修改DBPlay-dev，不安装、卸载、清数据/配对，不触碰原车系统USB/网络。

## CarPlay发送端

1. 保留5201主状态、转向提示阶段、完整有序转向索引列表、转向总数、前台标记、车道总数/描述、来源支持能力，以及手机距离字符串/单位；传到UI安全快照。
2. packed与repeated ID13统一解为有序去重列表，选择首项。空列表清转向、不丢同帧道路/目的地/里程等上下文；不凭空选择缓存的第一条转向。
3. 新索引缺5202详情时清旧turn/路名/路口几何，没有新距离时清旧段距离，等匹配详情补齐。加载/定位/重算路不向原生桥重复上一条转向；UI隐藏旧箭头和车道，使用对应状态说明。
4. 进入state5重算路时，在已有转向的情况下清旧转向/车道缓存和过期路线摘要，建立新本地generation。结束后再次开始也有新generation。该本地值不是component42、更不是声称手机提供了sessionId；仅作为HUD既有session字段的本地关联值，现有wire顺序不变。
5. ID17=0清选中车道和相关缓存，后到预取不能在明确无车道时复活；有效lane选择和ffff清空保持。
6. ID0出现时校验为已声明component42，5201/5202与原5204一致；字段宽度/已知枚举范围校验，畸形整帧不部分覆盖。已知单值字段重复拒绝，ID13允许重复。未知扩展不擅自拒绝其重复。
7. UTF8去尾NUL，百度常用名称归一；共享和UI hasContent统一计入转向与目的地/ETA，避免仅转向被下游过滤。
8. UI按手机格式化字符串与单位显示距离（原始米数继续供原生桥使用），缺字段仍回退本地米/公里格式。电量/充电/颜色和空状态布局保留。
9. 原生桥遇未解析转向/过渡状态明确清旧卡，匹配有效新转向到达再恢复，避免用旧内容维持假正常。HUD去重签名包含本地generation。

## 踏板接收端

独立源码BridgeRuntime中修复两条可复现路径：

- **停止回报失败后旧start收据残留**：原cancelNavigation取消待任务和contentReady，但保留delivered的16/1成功记录；若结束时17/0回报失败，下一轮相同16/1可被当重复吞掉。现取消导航清delivered，新route scope也清基线。
- **启动状态失败缺乏已有输入重试**：contentTick原先只重试remain/turn，不主动重试尚未成功的开始状态。现每次有效输入/心跳tick对当前已登记状态通道执行恢复，使用原身份去重；成功后停止重发。加recoveringStart防止ready触发contentTick递归；重入stop后检查generation/active/service身份。

不新增postDelayed位置、不添加轮询定时器，不改原供应商指令/16/17/1/0数值，不改车道JSON/坐标兼容契约、Parcel编码、原始smali/resources/stubs、管理页入口、原生仪表turn映射。旧版本CarPlay可继续使用原接口；新CarPlay也保留旧踏板接口。

## 测试与失败记录

- 首次CarPlay强制测试失败：旧“现状缺陷复现”仍断言旧错误行为，另两项旧预取测试假定空列表整帧丢弃。现将其转为修复回归：保留新帧上下文但不虚构转向/routeActive，预取边界、旧路线隔离继续保留。
- 第二轮CarPlay七模块强制测试成功`BUILD SUCCESSFUL in 1m24s`。之后追加新索引距离隔离、实际HUD订阅发送链和UI单位/状态回归，需最终重跑。
- 踏板第一次直接脚本调用被Windows执行策略拒绝，未改变系统策略；改用UTF8读取已知脚本的scriptblock方式运行。PowerShell5对javac正常stderr警告按Stop处理的问题通过运行包装处理，原脚本每个工具的exit code闸门仍保留。
- 踏板基础670断言通过；加入8项start恢复断言后，版本UI测试仍期待0.12而失败，已同步0.13版本断言，需最终全套重跑。
- 新增verify-recovery-scope.cjs按用户原始0.12源做56项检查，已PASS：原smali/res/compile-stubs/tools逐文件hash、非授权源码差异、wire/JSON区域和无新增postDelayed检查。
- CarPlay最终七模块测试、踏板最终host测试及踏板编译已后台启动；尚未返回前不能称最终通过或交付。

## 本轮不能承诺的内容

1. 手机不发送导航消息的空窗，不会因补字段或桥接重试凭空获得新路线。没有擅自反复重订阅、强行打开手机地图或伪造routeActive。
2. Apple迟到source超过3秒的有界预取边缘尚未延长；保持已有旧路线隔离测试，不通过无限保留旧缓存掩盖。
3. USB原地二次连接NCM/AirPlay问题独立，未修改或宣称解决。
4. 5202当前仍以带type的记录为详情更新门槛，未未经定义改变成任意字段补丁；需进一步核实其独立协议。
5. JVM/host模型不等于真实Android Binder、系统消费者或仪表实显。最终需两APK覆盖后连续导航/重算路/结束重启实测。

## 后续进度与验证

- 踏板最终host10组共678条断言通过：56/141/200/10/8/47/46/14/114/42，exit0。包括8条新增开始状态恢复断言。历史HTTP测试为本机loopback，不向生产端上传。
- 踏板编译exit0，原smali组装+helper javac/D8+重新组装+AAPT2+zipalign链路完成。签名Release verify v1/v2/v3均true；包名com.baidu.naviauto/version0.13/code13/min23，原新证书SHA256相同`f2cedbed94d0090d5ffc4d1686886a0bc0aeed9748942be4c93f9f6a2dc98862`。
- DEX检查PASS：保留原18类/64方法签名、1174内部引用可解析、最终47类。不是ART执行验证。当前Stewie action/descriptor及lane capability双端检查PASS（旧脚本输出中的0.9是历史文案，不是本包版本）。
- 踏板签名文件暂位于独立工程release目录，SHA256 `336AB50D6FBA96FFA51E8EAF64420699A50EDE6CF1F051CA95C909DA01A5042D`。双端最终交付尚未进行。
- CarPlay第三轮完整测试失败于新增联动测试：android.util.Log未mock，非ART故障。给HudClient注入默认真实日志函数，测试提供空logger，继续执行真实订阅/publish/转换/bridge.update，不以删除联动测试或放宽全部Android mock掩盖。已重跑。
- 随后复查补充清理新索引缺详情时的旧格式化距离字符串；最终交付前需测试覆盖该最后修改。

## 最终测试

最后距离字符串清理定向回归exit0，`BUILD SUCCESSFUL in 19s`。在生产代码与测试稳定后重新强制跑完整七模块：exit0，`BUILD SUCCESSFUL in 1m18s`，177任务全部执行；XML汇总2306项、0失败/错误/跳过（shared440/api127/ecarx62/geely211/core-bridge1302/ui142/app22）。

新增实际HUD订阅测试不是只读源码：通过CarPlayNavigationBridge.publish→CarPlayNavigationHudClient→记录型CarHudBridge，验证重算路/缺转向会清旧native输入，后到详情和下一轮同内容可带新本地scope恢复。平台日志用注入sink隔离，未放宽全工程Android默认mock规则。另一项核对UI adapter仅转向hasContent与状态字段。

踏板仍为上述678断言/56范围检查/DEX检查；无源代码变更后再签名，等待CarPlay最终Release/交付。

## 交付前启动顺序复查

发现如果输入tick在原有供应商启动/状态调度前主动发16/1，可能把首快照边界提前，破坏原0.12的晚就绪保护。因此进一步约束：只有原有路径已尝试过的start通道才允许tick重试；不改变原始首发时序。新增“首tick不抢跑”断言，start恢复组由8增至9条，总host断言应为679，正在全量重跑/重建。之前签名0.13是未交付中间产物，会归档保留而不是覆盖或冒充最终包。

CarPlay最终Release已exit0，`BUILD SUCCESSFUL in 1m50s`，原证书/固定1.4.2(code375)/zipalign/原工程1044项hash/无探针验证器PASS：
`AppleCarPlay-1.4.2-375-202611202129.apk`
SHA256 `7468E01C70227AB24016879E9FCB757567B8BC00547566D3D1F1E490E0D1286C`。
已落用户Apple CarPlay目录，等待踏板最终包一起形成配套交付记录。

启动顺序保护后的踏板最终结果：host10组679断言全通过、build exit0、56范围检查PASS。最终DEX保留18类/64原方法，1184内部引用可解析、总47类。最终签名APK SHA256 `8B3AEF812B5A767243A7750AE86B9FB8A5D57E17DB942B4A6F0EC50FA1505511`，v1/v2/v3 verify true、zipalign成功、原证书不变。上一中间签名文件已移到独立工程build/prior-signed保留，未交付。

## 最终配套交付

目录：`C:\Users\17900\Desktop\饺子互联\Apple CarPlay`

- `AppleCarPlay-1.4.2-375-202611202129.apk`
  SHA256 `7468E01C70227AB24016879E9FCB757567B8BC00547566D3D1F1E490E0D1286C`
- `Jiaozi-HudBridge-0.13-13-20261120213344.apk`
  SHA256 `8B3AEF812B5A767243A7750AE86B9FB8A5D57E17DB942B4A6F0EC50FA1505511`

`双端导航恢复-20261120213344`子目录保存双端清单、测试/编译/签名/DEX/范围检查记录、手动回归说明和踏板完整源码ZIP（不含build/release/签名材料）。另提供13文件CarPlay本轮源码增量ZIP与逐文件hash，基于此前2055工程，不是原DBPlay-dev完整工程；其ZIP SHA256为`962D5ECD8B6D53726C4D76BB61C5A06AAA8186CD9172FC856011E597150D7EA6`。归档初次因PowerShell未载入System.IO.Compression失败，补显式程序集后成功，不涉及编译代码改动。

两APK均保留原签名身份、签名Release未加固；旧包/用户原0.12完整源码保持。未安装、未实车验收、未提交/推送。已确认的双端解析/恢复缺陷修复与“手机不再输入导航消息”“USB二次连接”“Apple迟到source边界”仍是不同结论，不能将本次交付表述为所有现场问题均已根治。
