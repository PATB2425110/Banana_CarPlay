# USB有线连接日志排查（2026-11-19）

## 范围与限制

只读下载既有日志服务器/download，本次未上传测试数据、未连接或操作车机、未修改应用源码、未出包。
下载流190024行，其中189945行可解析JSON，79行未解析；不能把未解析行当作已检查。
对有效记录的log字段执行USB/有线/usbmux等筛选，命中46份DBPLAY诊断包；不能把xcertplay-usb日志tag本身当作有线证据，因为无线也使用该tag。
这些诊断包最新为2026-11-15 23:03:48、1.4.1；未发现1.4.2诊断包。服务器的其它应用日志时间可到11月19日，不等于本产品有新日志。
本机交付验证目录是构建/单测资料，不当作实车连接证据。

原始下载和索引保存在：
`C:\Users\17900\AppData\Local\Temp\opencode\usb-log-audit-20261119`
含records.jsonl、inventory.json、log-记录序号.txt。含设备隐私，不对外发布。

## 已证实阻塞点

直接有线日志位于record 154235（11月2日1.3.17）、72997（11月11日1.3.28）、73269（11月11日1.3.29）、63937（11月12日1.3.43）。
上述包设备标识尾号均e3ec，报送model为QUALCOMM CX11，不能未经核对称为当前目标CS11设备。重复快照去重后共有31条不同时间/PID/TID的NCM控制接口claim失败记录。

11月12日record63937，原始文件log-63937.txt行264～276：

```text
00:39:20.007 wired iPhone USB permission already granted
00:39:20.007 wired iPhone USB permission granted
00:39:20.008 carplay config chosen=6 available=[1, 2, 3, 4, 5, 6] ...
00:39:20.008 wired opening iPhone USB data paths
00:39:20.014 setConfiguration 6 reported failure; claiming anyway
00:39:20.015 usbmux config=6 iface=1 alt=0 class=255/254/2 ...
00:39:20.017 ncm config=6 control=3/0 data=4/1 status=0x87 in=0x88 out=0x6
00:39:20.019 ncm descriptor hostMac=<redacted>
00:39:20.019 claim iface=3/0 class=2 subclass=13 proto=0 ok=false
00:39:20.020 UsbDeviceConnectionJNI: close
00:39:20.020 UsbDeviceConnectionJNI: close
```

其他日期同样出现setConfiguration失败、NCM控制接口3占用失败。这证明这些尝试不是单纯“未发现手机/未授权”，也不是视频解码阶段失败。并不排除线缆稳定性等另一个独立问题。

## 当前源码对应

- shared/.../transport/IphoneUsbHost.kt openIap2UsbSession：setConfiguration失败后仍继续claim USBMUX接口。
- shared/.../orchestration/CarPlayController.kt openDataPaths：先取得USBMUX session，再openNcm；只有NCM成功才进入runStack。
- shared/.../transport/NcmUsbBridge.kt open：claimInterface(first,true)失败即抛出DeviceUnavailable("Android could not claim the NCM interface 3")，清理并关闭连接。
- CarPlayController捕获后关闭USBMUX session并fail。因此这些尝试停在NCM接口获取，尚未进入runStack中的USBMUX协议协商、Lockdown配对、CarKit、iAP2控制建链和AirPlay视频。

## 尚未证实的底层原因

claimInterface布尔false与setConfiguration失败都未记录errno或占用者，无法仅据此判定：
内核cdc_ncm驱动/原厂服务/其他应用占用，还是设备配置状态及Android USB栈兼容问题。
当前已使用force=true，不能把“改成强制claim”当作未实现的修复。
需要新版本同设备复现日志及可用的系统USB/内核错误信息，才能进一步归因；不能直接归咎线缆、MFi证书、热点方案或新UI修改。

## 下一步取证

手机解锁→应用选择USB有线并重连→插入数据线、确认USB授权→等待失败→上传/导出诊断，提供尝试时间和版本。
优先补setConfiguration与claim失败的设备/配置/接口信息及能取得的errno/系统日志，不记录密码或证书私钥。若要修改连接行为，应在用户另行授权后仅修改独立工程并回归测试。
