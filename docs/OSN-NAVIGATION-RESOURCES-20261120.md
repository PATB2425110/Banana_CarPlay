# OSN导航UI素材引用及GPS状态核对

## 输入与范围

用户提供APK：E:\123pan\Downloads\领克01.03.05专用_OSN2.0-地图卡片\oneOS_NaviServiceUI\oneOS_NaviServiceUI.apk

SHA256：AAEACA3390970CE56BD8A24FE70746DB60D15563D93E2D6AAA17052D883FFF6E。
使用现有JADX1.5.3只读解码资源和Java，退出0/done；aapt资源表校验名称。不安装/运行/修改原APK。资源作者/权利仍属于原提供方，本地移植不赋予再分发授权。

## 接入

用户要求沉浸卡片使用此包箭头/车道素材。仅car/ui新增osn_前缀资源，不替换原车仪表适配或iAP2解码：

- navi_turn_front/left/right/back/ring、navi_left_front/right_front、navi_dest矢量XML原样引用；运行时白色tint。
- global_image_landfront_0/1/3/5.webp原样引用，分别为目视核验的直行/左/右/掉头基础车道白色图。
- 车道分支按现有iAP2 bearing合成；斜向用基础直行旋转，右侧掉头用镜像，未套用原包全部复合车道编码。此为同套基础素材组合，不声称所有复合图片均已映射。
- 原包NaviWidgetHandlerBase.getGaoDeResourceIdByIconId按(icon%100)-1索引navi_turn_icons；该索引不是iAP2码。路线起步11仍使用现有本地语义STRAIGHT选直行，不索引成环岛/掉头。
- 不引入腾讯导航数据源；不更改上游导航状态/仪表桥接。位置、尺寸和空车道留白/推荐纯白策略保留。
- 原转向字体符号/自绘车道箭头被本地资源绘制替代，Drawable缓存避免每帧读取资源。资源读取仅限打包内已知ID。

## GPS强弱

当前iAP2导航快照/接收器未发现已确认的手机GPS强弱字段，不据此断言完整授权协议绝不存在该能力。
现有0xfffa/0xfffc是手机请求开启/停止车机定位上报，0xfffb NMEA是ACCESSORY_TO_IPHONE，不是iPhone GPS质量回传；HDOP/accuracy不是手机GPS强度。
OSN NaviWidgetHandlerBase.initLocationServices调用本机LocationManager.requestLocationUpdates("gps")/addGpsStatusListener，startAnim据本机状态选强弱/无权限图标。不能把原包的GPS图标存在当作CarPlay会下发信号的证明。
不新增GPS强弱显示、不增加定位权限/监听；现有右上“导航中”仍只表示routeActive。
