# 仪表多媒体区域红线/黄色方块来源

## 新诊断

2026-11-20 18:18:54采集、18:19:01接收，当前下载索引3934。当天可见窗口主要为18:15—18:18；滚动日志仍有.txt过滤缺口。
最终设置immersiveNavigationEnabled=true、projectionEnabled=false、hudProjectionEnabled=false、hudGuidanceEnabled=true。出现instrument video output reset type=111 attached=true不能单独证明跨屏，该日志是共享ALT输出重置，也被主屏沉浸Surface使用。

## 明确存在的非正式绘制入口

MainActivity.kt setContent中的LaunchedEffect(Unit)无条件调用HudOverlayProbe.start(this@MainActivity)，没有产品、沉浸或调试开关守卫。

HudOverlayProbe.kt：
- 目标display 2。
- TYPE_APPLICATION_OVERLAY，窗口标题DBPlay-HUD-OVERLAY-PROBE。
- 位置x=0,y=720，宽710高187（底部907）。
- 横向红带ARGB(220,240,60,90)占窗口高46%—54%。
- 四角黄色描边框ARGB(255,255,210,60)，46px方框。
- 蓝色半透明底及DBPlay HUD等文字。

形状及位置与用户报告高度吻合，裁切可能只见两个角框；“只见两个”的具体裁切方式仍需屏幕图/窗口证据。
此入口绕过正式CarPlay仪表视频互斥，不是地图自动画过720流入仪表，不是新玻璃卡片、原车帆书上报或iAP2原车导航卡片。

## 证据边界

当前日志片段没有找到xcertplay-hudprobe的成功addView记录，不能冒充本次运行捕获已证明overlay添加成功；源码无条件调用和图形特征足以确定应优先排查/去除的遗留调试入口。
旧记录该探针曾因悬浮窗权限被拒，不意味着当前永远不会显示；一旦具备权限，旧调用就可能实际建窗。
此前只查正式投屏/Surface守卫后称未发现跨屏路径不充分，应明确纠正。

建议修复边界：删除生产启动探针调用（而非仅加沉浸开关）；确保不自动恢复。不要关闭原车媒体或导航数据来掩盖图形；若保留独立开发测试类，不让生产入口调用它。加生产源码接线回归检查。用户本轮要求查看日志，本轮只分析和记录，尚未改运行代码/出包。
