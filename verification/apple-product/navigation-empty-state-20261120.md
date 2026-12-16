# 沉浸导航卡片空状态简化

用户要求未导航时仅居中显示“等待导航信息”，删除未导航、上方距离横杠、左下剩余距离/时间横杠及右下“— 到”。

实现：ImmersiveGlassCards在routeActive不为true时只绘制原玻璃背景和等待文本，不画转向、车道、状态标记、底部分隔线和任何占位字段。550×300卡片文本x=275，垂直中心y=150，通过字体ascent/descent计算基线；不沿用导航指令组偏移。导航中布局、音乐卡、原生仪表和协议不改。不改变导航解析器的活动状态判据。

新增GlassNavigationEmptyStateTest检查独立空分支、水平/垂直居中及旧“未导航”文案不存在。七模块强制测试2280项，0失败/错误/跳过，exit0：BUILD SUCCESSFUL in 40s；Release exit0：BUILD SUCCESSFUL in 1m 8s。

验证器PASS固定1.4.2/code375、原证书、zipalign、原工程1044项hash及探针不存在。
交付：C:\Users\17900\Desktop\饺子互联\Apple CarPlay\AppleCarPlay-1.4.2-375-202611202024.apk
SHA256：945F7E80BA764FBCB140AEF25944719AFE237C8F44F04E21B2C786B4B0D765AE

旧包保留，签名Release未加固，未自动安装或实机验收。沿用2021包既有修改；百度再次导航断流、USB不拔线二次连接仍不能声称已解决。

## 后续：移除导航中状态文字

用户要求导航时也删除右上“导航中”。仅移除该drawText调用，转向/道路/距离/车道/剩余/到达布局不变；未导航仍只有居中等待信息。测试追加禁止“导航中”文案断言。

iAP2 PowerUpdate是iPhone与配件间电源状态消息，不是车机电瓶信息，也不是导航活跃证据。本次仅解释消息作用，不声称已解出现场具体电量百分比或充电值。

七模块2280项测试0失败/错误/跳过，exit0：BUILD SUCCESSFUL in 39s；Release exit0：BUILD SUCCESSFUL in 1m。固定版本/原证书/zipalign/原工程hash核验PASS。
交付C:\Users\17900\Desktop\饺子互联\Apple CarPlay\AppleCarPlay-1.4.2-375-202611202030.apk
SHA256：57036F93C9E1321823A76FCC07B4DF590AD80DEE519D9AEDE89142591B910C09
旧包保留、未自动安装、未实机验收、签名Release未加固。
