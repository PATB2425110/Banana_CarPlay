# 0x5201字段表对照与平板功能核查

基准：用户本轮提供的0..20字段表；不声称已独立验证为Apple全部版本的官方完整规范。用户“踏板软件”暂按前文平板端理解，不涉及另一个未知产品或APK。本轮仅检查本工程源码、已有现场证据，新增现状复现测试，不修改生产逻辑、不出新APK。

## 字段矩阵

| ID | 用户字段 | 当前实现 | 缺口/风险 |
| --- | --- | --- | --- |
| 0 | ComponentIdentifier u16 | 5201没有组件过滤；5204要求marker=42；识别声明有component42 | 组件校验不统一；不能把42误当路线会话ID |
| 1 | RouteGuidanceState u8 0..6 | 0进入约3秒结束宽限；2立刻清；1/3/4/5/6及其他正数最终折为routeActive | 原始状态未保存；加载/定位/重算路不能区分，未知值无范围限制；过渡状态可保留旧指令 |
| 2 | ManeuverState u8 | 忽略 | 缺继续直行/初始/准备/执行阶段 |
| 3 | CurrentRoadName | 映射currentRoad | 已读，但字符串未规范去尾NUL；部分历史日志的id4路名不能据语义猜成id3 |
| 4 | DestinationName | 映射destination | 已读，需端到端验证显示及NUL处理 |
| 5 | ETA u64秒 | 8字节以上读取为Long，正值保留 | 未严格8字节；unsigned值用signed Long承载，极值/无效值规则需明确 |
| 6 | RemainingSeconds u64 | 读Long并压到Int范围，负值清空 | 基本支持，unsigned溢出/字段严格长度仍需校验 |
| 7 | RemainingMeters u32 | 读前4字节、压到Int最大 | 基本支持，未要求恰好4字节 |
| 8 | RemainingDisplayString | 忽略 | UI自行格式化米/公里，没有手机原显示字符串 |
| 9 | RemainingDisplayUnits | 忽略 | UI固定米/公里，未遵循英里/码/英尺等单位偏好 |
| 10 | NextManeuverMeters | 读取segmentMeters | 基本支持、严格长度待补 |
| 11 | NextManeuverDisplayString | 忽略 | UI自行格式化 |
| 12 | NextManeuverDisplayUnits | 忽略 | 同ID9 |
| 13 | 当前转向列表 | packed值仅取首u16；重复TLV循环覆盖，最终取最后TLV首u16 | 列表丢失、两种形式行为不同；空列表直接return使本帧其他上下文不落地；新索引缺详情时旧转向未清 |
| 14 | ManeuverCount | 忽略 | 无法用总数检查缓存关联完整性 |
| 15 | BeingShownInApp | 忽略 | 不知道前台/后台，不能诊断重新打开前后变化；不应把后台等同结束或停止订阅 |
| 16 | LaneCurrentIndex | 关联5204 group，0有效、ffff清空，缺组保持待选 | 支持基本关联；可接受大于2字节的整数而不严格u16 |
| 17 | LaneTotalCount | 忽略 | total=0未清旧车道，缺少总数状态 |
| 18 | LaneDescription UTF8 | 使用旧名LANES_VISIBLE常量，但实际处理Unit忽略 | 命名与定义冲突；未保存5201车道文字。5204另有laneInstruction，二者不应混淆 |
| 19 | SourceName | 保存routeSource、变源清缓存并有限保留post-zero预取 | source未向UI API暴露；名字改变不等于可靠路线generation；预取3秒有实证边缘问题 |
| 20 | SourceSupportsRouteGuidance | 旧名CLEAR，值0执行clear并return，1不动作 | 源不支持时清旧引导合理，但没有保存能力状态，整帧提前丢其他元数据；不是一般“清空标志”的语义 |

## 重点数据链路问题

1. **新转向索引找不到详情仍保留旧转向**：
   mergeRouteGuidance把maneuverIndex改为新值，cache miss只trace；maneuverType/description/nextRoad/路口几何沿用旧值。加载/重规划时可能显示上一转向，不是仅缺占位文案。
2. **索引列表处理不完整**：
   singleField用于trace时拒绝重复字段，但field walk重复覆盖，trace可显示indexBytes=null而实际仍选了一个索引。应明确同时支持packed/repeated并使用一致顺序规则，不能用日志空值证明手机没有发索引。
3. **hasContent契约不一致**：
   shared把maneuverType计作内容，API snapshot不计；shared不计destination/ETA而API计。因此仅转向或仅目的地/ETA的输入存在链路过滤差异。
4. **sessionId/revision是空壳**：
   CarNavigationState声明、下游传递，但本解析器没有赋值。此前将sessionId加入刷新键只是覆盖能力，不等于已经有有效路线代次或抗乱序。不能拿component42作为sessionId。
5. **字符串NUL**：
   Iap2RouteTlv.text直接UTF8构造，未剔除尾NUL；sourceKey仅trim/lowercase。需要验证有NUL/无NUL、中文/英文别名是否误判变源。Baidu别名归一也未实现。
6. **解析/注释不一致**：
   文件头声称未移植车道store，但后文已经有8组store；lane注释前半说id18控制可见，后半又说不参与。5200订阅注释把u16(0,42)称MaxRouteGuidanceDescriptions，但识别代码及5201/5202/5204链路把42用作组件。应核实5200定义后纠正文档，不能仅因这里数值相同就改报文。
7. **过期判断双层且非全程定时**：
   shared 120秒stale通常只在新导航帧/已挂起结束检查中评估；UI另有120秒timer。不能声称完全静默时shared会自动每秒执行120秒清理。HUD有自己的来源有效期，需分别验证。
8. **5202不是自动完整增量合并**：
   当前mergeManeuver要求index和type同帧，否则return，详情样本按本帧默认值重建。用户本轮表的增量保证针对5201，不能未经核对直接推定5202也相同，但必须补5202协议/记录替换语义检查。

## 既有现场与本轮定义的边界

- 百度平板20:11:55.775手机发state0，3秒后结束；至20:13:16.864无新的导航消息而其他链路仍活。字段表确认state0本身表示无路线，不会凭空证明手机在空窗期间发了state5或15=0。新增解析字段不能制造不存在的导航输入。
- Apple Maps20:10:23先预取6转向/6车道，20:10:26.909迟到source变更已超过3秒候选窗口，清缓存并selection_missing。应单独评估候选生命周期，而不是无限延长旧路线显示。
- 原生HUD与UI同源，解析错误可共同影响；但平板没有原车Binder服务，不能验证Geely实际受理/重新显示。

## 平板软件检查

1. **协议解析共享**：车机/平板、有线/无线均汇入共同导航解析器，以上字段缺口在平板也存在，不是改一个平板Activity即可解决。
2. **本地沉浸卡**：已显示转向、道路、距离、剩余、ETA、车道；已补maneuver/lanes/sessionId刷新键；未导航居中等待，右上电量/充电颜色保留。不具备加载/定位/重算路的原始状态模型；未知或缺失不能伪造。
3. **首次平板断连**：通用Android沉浸模式跳过旧main-thread仪表恢复timer，111内容保留worker发送，车机owner提前return仍在。已有测试只检查源码结构，不是真平板网络线程/生命周期执行验收。
4. **二次连接**：既有小米日志第二轮USBMUX/carkit/MFi成功但NCM/AirPlay恢复阻塞的问题仍未解决。5201字段表不能验证USB/NCM重连。
5. **车机原生仪表**：平板不提供Geely服务，不把平板无原生仪表当协议故障；只检验本地卡和视频路径。车机须另看实际HudBridge input/发送/停止/重新激活记录。
6. **电量/充电**：独立PowerUpdate增量模型，不受state0/5/15导航状态控制，不读平板电池。
7. **日志覆盖**：服务器文本上传器仍仅选.txt，清单存在的.log/轮转正文不保证已上传。可能漏掉第二/第三轮关键操作，需修过滤后再采集完整回归；本轮不擅自更改上传范围。

## 优先级建议

- P1：完整保留主状态/阶段/前台/能力；索引与缓存失配时不显示上一转向；明确结束/加载/定位/重算路生命周期。
- P1：列表两种编码一致、空列表不丢其他元数据、ID17=0清旧车道；保留原有有效lane选择/预取保护。
- P2：ID0统一组件校验、source规范化/本地generation、UI与shared内容门槛一致、字段宽度/枚举/unsigned严格处理。
- P2：保留总数、显示单位/原文本、车道文字；修正文档与常量名，增加缺字段/乱序/重复/变源回归。
- 另立问题：手机导航输入空窗、USB二次重连、车机原生桥状态不能仅靠补字段解决。

## 本轮验证

新增RouteGuidanceSchemaAuditTest八项**现状复现**测试，明确不是把缺陷认定为正确协议行为。覆盖3..6被折叠、缺详情旧转向、重复/packed索引、空索引丢上下文、组件未过滤且session为空、阶段/前台忽略、laneCount=0不清车道。

已启动shared/core-bridge/ui/app四模块强制测试，结果尚未返回；不得据此称已经全部通过。无生产代码修改、无Release、无新APK，不影响此前2055交付包。

最终结果：四模块强制测试exit0，`BUILD SUCCESSFUL in 1m 9s`，162任务全部执行。XML统计shared436、core-bridge1300、ui140、app22，共1898项，0失败/错误/跳过；其中新增八项现状复现全部通过。结果表示缺陷现象已可在JVM复现，不表示这些缺口已修复，也不表示实机平板或原生仪表验收。输出/汇总见本目录route-schema-audit-tests.log、route-schema-audit-test-summary.json。
