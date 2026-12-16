# 下午车机定位回传日志复核

本轮回应用户“下午的日志怎么说”，只读核查已下载的11月20日车机诊断，不以22点平板关闭设置的现场替代下午车机现场。无生产改动、无测试/出包/安装。

## 范围

已下载文件在`C:\Users\17900\AppData\Local\Temp\opencode\phone-signal-audit-20261120`：

| 临时文件 | 服务端time / received_at | 清单collectedAt | 设备 |
| --- | --- | --- | --- |
| record-1980.txt | 17:01:18 / 17:01:19 | 17:01:13 | QUALCOMM CX11 Android9 |
| record-2848.txt | 17:50:26 / 17:50:28 | 17:50:21 | QUALCOMM CX11 Android9 |
| record-3934.txt | 18:18:54 / 18:19:01 | 18:18:49 | QUALCOMM CX11 Android9 |
| record-4622.txt | 18:40:28 / 18:40:34 | 18:40:22 | QUALCOMM CX11 Android9 |

序号只是本次下载位置，不是稳定日志ID。以11-20本次应用日志统计，未把清单中的11-15旧system rolling当作当天成功证据。服务器导出正文有重复logcat/app/filtered内容，以完整日志行去重。清单中的.log轮转没有完整导出，因此负面查找只限已见文本。

汇总脚本与不含精确坐标的JSON：
- Temp/opencode/afternoon-location-audit.cjs
- Temp/opencode/phone-signal-audit-20261120/afternoon-location-summary.json

## 17:01批次：真实发送存在

本批已见应用日志覆盖16:59:52.656～17:01:13.373。

- effective_settings：locationReporting:true。
- 16:59:57.263、17:00:12.000：location provider prewarmed=true。
- 16:59:59.779：RX [wireless-rfcomm] 0xFFFA StartLocationInformation。
- 16:59:59.780：TX [wireless-rfcomm] 0xFFFB LocationInformation，含$GPGGA与$GPRMC。
- 后续17:00:13.674、34.352、55.234再次看到FFFA请求，各有随后FFFB。
- 本批去重后95条FFFB TX和95条NMEA参数记录；50种NMEA时间、45组坐标，说明至少该可见片段不全是同一个静止缓存。不能根据坐标变化直接断言真实车辆运动、来源一定GPS或精度正确。
- 最后已见NMEA发送17:00:55.482，payload UTC09:00:53；日志记录使用本地时区，不能把UTC与本地小时不同误判数据错时。

这是“本机生成定位并交给iAP2发送”的证据，不只是组件声明或prewarm。TX不等于iPhone最终使用，也不证明位置坐标无偏移或融合已发生。

## 17:50批次：开始发送后出现无线交接观察点

本批已见应用日志覆盖17:50:06.973～17:50:21.902。

- effective_settings：locationReporting:true。
- 17:50:10.051：prewarmed=true。
- 17:50:12.785：AirPlay session active。
- 17:50:13.390：RX [wireless-rfcomm] FFFA。
- 17:50:13.391与13.392：TX [wireless-rfcomm] FFFB，各带同一时刻GGA/RMC（两次真实发送，不是三种日志副本计数）。
- 17:50:13.602：wireless iAP2 tunnel ready。
- 17:50:13.610：handoff ready，开始关闭Bluetooth bootstrap transport。
- 17:50:13.611：IAP2 CLOSE [wireless-rfcomm]。
- 此后至本批可见结束，没有新的FFFA/FFFB或wireless-tunnel定位发送记录。

因此可以确认“无线初始蓝牙iAP2上发过位置”，不能据此称“交接到Wi-Fi隧道后持续位置回传已正常”。当前源码两个控制客户端共享provider且各自finally会stop，需专项检查订阅迁移/源所有权；本轮未把观察点定案为手机必然未收到后续位置，也不擅改重订阅或定位timer。

## 18:18与18:40批次

两批设置快照均locationReporting:true，但已导出11-20应用文本未找到FFFA/FFFB、prewarm或NMEA记录。18:18已见日志从18:03:26开始，18:40也是从18:03:26开始。

结论只能是“设置开启，但这两批已见文本不能确认位置回传”，不是“已证明全程未发送”，更不是“手机没有请求过”。历史轮转.log正文覆盖不足，不能排除握手/定位发生在未导出的部分。

## 质量字段

已见发送的NMEA包括GGA quality=1、satellites=08、HDOP=0.5、海拔0.0；RMC状态A、速度/方向0.00。结合当前编码器可知quality/08/A固定，HDOP为accuracy推算，海拔/速度/方向缺失有默认值，不能把这些直接称原车实测卫星数、原车已静止或实测GPS精度。

日志没有记录原始Android定位provider名称/完整GNSS状态，因此不能仅凭两句NMEA确定每个样本来自GPS还是network，也不能确定iPhone在导航融合中使用的权重。

## 最终结论

1. 下午车机开关确实开启，且17:01与17:50两批确实发送过车机侧NMEA；不能说此功能下午完全没工作。
2. 这些记录不等同有效GNSS质量或iPhone采用证明。
3. 17:50无线交接后是否持续回传是实际需要补查的点；18点两批导出覆盖也不足以确认。
4. 22点平板locationReporting:false是不同设备/场景，不可用于否定下午车机发送事实。
