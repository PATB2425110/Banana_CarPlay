# 热点开关动作：11月21日上传日志覆盖核查

用户提醒刚才应有多次热点开启／关闭动作，要求按日志找实际入口。本轮只读下载／分析，不操作设备、不修改生产代码或APK，不上传原始日志。

## 本轮取得的记录

读取现有诊断服务`/download?date=2026-11-21`，本次返回流完整结束（HTTP200、7,912,864 bytes、2894物理行、2893条有效JSON、1行无法解析）。按上次已选车机的设备标识匹配到两条完整记录，不能把下载序号当稳定ID：

| 设备时间 | 收到时间 | 诊断正文大小 | 当日去重logcat覆盖 |
| --- | --- | ---: | --- |
| 2026-11-21 19:31:12 | 19:31:18 | 1,898,165 bytes | 19:29:11.417～19:31:07.390，2736行 |
| 2026-11-21 19:36:18 | 19:36:26 | 1,709,575 bytes | 19:31:20.473～19:36:15.498，4881行 |

前条正文SHA256与已保留诊断一致；后条为本轮补取得。正文、解析脚本、逐行来源与SHA256仅保留在`C:\Users\17900\AppData\Local\Temp\opencode\hotspot-actions-20261121-1795267669076`，不进入公开仓库。

coverage限制：本次只对指定日期请求返回流及其中可解析记录完成清点，不代表覆盖服务端所有目录／轮转文件、新到上传或其它设备。同日`.1`、`.2`的`/logs`查询返回0条，不能据此证明不存在其它来源。`/logs`默认最多返回200条，测试`appId/app/limit`参数并未形成预期筛选，不能把默认页面／前200条当完整最新清单。

## 看到的是查询，不是开关

按完整时间／PID／TID／正文逐行去重，避免app、filtered副本重复计数：

| 方法文本 | 19:31记录 | 19:36记录 |
| --- | ---: | ---: |
| getWifiApState | 14 | 11 |
| getWifiApConfiguration | 13 | 11 |
| getSoftApConDevInfo | 14 | 11 |
| setWifiApEnabled | 0 | 0 |
| startTethering / stopTethering | 0 / 0 | 0 / 0 |
| startSoftAp / stopSoftAp | 0 / 0 | 0 / 0 |

这些是方法文本出现次数，不等同于硬件状态转换次数。未观察到这些常见控制方法，不代表用户没有切开关、厂商没有执行其它方法或操作失败。

19:36记录实际行3892～3895：

```text
19:35:44.352 WifiManager: call tcam getWifiApState callpkg: io.dushu.car
19:35:44.353 WifiManager: call tcam getWifiApConfiguration callpkg: io.dushu.car
19:35:44.354 WifiManager: call tcam getSoftApConDevInfo callpkg: io.dushu.car
```

同时可见`mIsIpcpService = true`。这证明本应用这次调用由厂商WifiManager转到TCAM读取路径，不是单纯按AOSP标准WifiService推断；仍没有服务端鉴权代码／真实原厂开启请求证据，不能由这些get日志推定开启权限。

## 主要缺口：当天系统日志没抓到

两条诊断的采集清单第19、20行均明确：

```text
systemLogcatLines: 0（未采集：本次没有可用的 adb 通道，logcat.txt 只有本应用自己的日志）
dumpsysSections: 0（未采集：本次没有可用的 adb 通道）
```

第32行：`logcat_system_rolling.txt: 未运行，累计 0 行`。

附带的`logs/logcat_system_rolling.txt`最后写入是**2026-11-15 23:24:27**，文本时间覆盖11-15 23:20:23.732～23:24:27.608；不能拿它当11-21开关操作。`.txt.1/.2/.3`虽在打包清单里，但当前上传器只拼`.txt`结尾文件，不能把“清单列出”当作“服务器正文含其内容”。

因此，用户在系统设置／原厂设置中做的热点开关动作可能发生在其它进程，当前App-only日志权限看不到。现有资料能确认采集缺口，不能还原此次开关时间线，也不能说明用户未操作或热点本身异常。

## 下一步证据与边界

若用户指的是更晚／另一份上传，先确认上传时间或取得对应原件，不把当前两条等同于用户所指的那一份。要分析真实原厂开启接口，应通过用户已授权的外部ADB采集同一操作时间窗的系统logcat，保留WifiManager、TCAM／厂商服务、WifiService／SoftAP、tethering及系统设置进程；不按本应用PID过滤。

采集与控制分开：不为抓日志关闭热点、不改凭据、不恢复产品ADB、不猜Binder码，不因“开关了很多次”直接接回旧hostapd自建方案；只在实际原厂调用和状态变化证据齐全后评估开启实现及耗时。
