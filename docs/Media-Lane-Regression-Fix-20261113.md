# 1.3.52 用户反馈：多车道与媒体停刷修正

## 用户实际反馈与责任边界

用户确认1.3.52播放图标不再反复跳动，但歌曲名/封面连真正切歌也不更新；多车道不正常显示。该反馈是实际现象，不等于已抓取手机每一帧或原车接收端堆栈。

静态代码确认上一版有两类遗漏/错误，不能用原有单测总数否认用户现象：

- 车道：DBPlay已有0x5204解析及code11发送，但原桥和lynk.1只保留空车道对象/size占位，没有生成百度LBS车道JSON。DBPlay自己的CarNavigationSnapshot/独立自绘卡也没有车道字段或箭头绘制。这不是已完成的多车道显示。
- 媒体：把原车兼容刷新限于queue变化，无法处理queue缺失/固定但歌曲/封面变化；封面传输只要8位ID已缓存便直接ACK完成，手机重用该ID时新字节到不了发布端。这两处足以产生停刷，不能假定用户手机必定更新queue或ID永不复用。

## 媒体修正

1. 去掉queue作为完整媒体快照刷新的唯一门禁。歌名、歌手、时长、实际封面URL或真实MediaItem ID变化都会通过有界防抖发布；单纯进度和完全重复快照不制造刷新。
2. 重新核对盒子`va.a:298–307`：兼容刷新值是**0**，之后才发当前真实状态；不是之前DBPlay的假暂停2→3。采用0→真实状态，真实暂停时不发送假播放。首帧也清除接收端可能保留的旧状态门禁。
3. 补齐盒子`va.b:541、599`存在的BOOK_ID/FRAGMENT_ID（long）。为兼容歌词标题，ID从稳定MediaItem ID派生，而不是每句歌词重新hash。Media3标准getMediaMetadata链已按1.11.1真实字节码核对，不为此恢复每次歌词重建MediaItem。
4. 封面到达不再只发一条同状态、可能被原车忽略的数据；进入同一完整快照发送入口，保持最新曲名、真实状态和有效封面URL一致。
5. iAP2新SETUP不再凭transferId命中缓存就回SUCCESS。该ID是8位传输槽，SETUP没有内容hash；接收手机主动提供的字节后按contentEquals去重，相同图片复用对象、不改HTTP URL、不重复发布。没有添加主动轮询或每句歌词主动请求封面的行为。
6. 保留缓存metadata选择A→B→A的路径，以及真实播放/暂停/停止、来源UNKNOWN粘滞、旧attachment隔离。

测试新增：队列/MediaItem ID固定但歌曲/封面改变仍通过同状态接收端模型；封面晚到；首次接收端已在播放；暂停下更新不假播放；稳定媒体ID与相同字节；同一transfer ID同一长度的新图片由真实file-transfer handler送到production bridge，重复字节不再发布。

## 车道两端补齐

- lynk.2：保留所有原类/方法，code11真正保存index/angles/highlight，生成`add_on_lane_info_change_listener` JSON，按内容差分，订阅/重连回放，清空和导航结束发status2且laneInfo非null。经提供的领克映射消费模型核对，不将lane当3407；系统出站仍是3418。
- 原始signed16值不强行限制到±180：225/270/315和负等价值按有限bearing域归一化；域外未知值不默认直行、不导致其它有效车道整组丢弃。highlight比较精确canonical angle，不因同属left就混同。
- DBPlay：失败不记lastSentLanes成功，后续可重试；新route generation即使箭头相同也重发。新增code14能力读取`DBPLAY_LYNK_LANES_V1`，旧占位桥不会被当作已支持多车道。
- 自绘导航：另补Snapshot→UI箭头数据链，具体几何与绘制测试随相应源码记录；不改音乐卡496宽、主屏或1920×720/底部360px隔离。

## 不夸大验证

发送0而非暂停2是原盒子真实协议证据，但外部原车接收端是否在所有ROM上无中间可见帧，不能由JVM接收门禁模型证明。生产bridge/decoder的单测、宿主映射消费、DEX引用/roundtrip、签名验证都不是ART/Binder/实车验收。

原`HudBridge_修复版.apk`、lynk.1已发布APK、图标ZIP均保持原样。新桥lynk.2与lynk.1同证书可覆盖升级；DBPlay必须和具备code14车道能力的新桥配套，不能仅换DBPlay后继续使用旧占位桥。
