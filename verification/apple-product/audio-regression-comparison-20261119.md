# 无线音频回归：原工程及上传日志对照

## 范围

只读比较独立工程与 `C:\Users\17900\dbplay-build\DBPlay-dev`。本轮没有修改运行代码、出包或安装。
失败记录为上传时间2026-11-19 20:21:17、诊断时间20:21:06的log-8855；正常参考为11月15日log-47740。

## 已核对的实现

- AirPlaySession.kt、CarPlayController.kt、CarPlayMediaEngine.kt与原工程逐字节一致。
- FdBookBroadcaster.kt、EcarxCarMediaAdapter.kt与原工程逐字节一致。
- 扫描shared、platform-android、platform-ecarx生产源码，未发现已有音频实现文件相对原工程发生变化。
- CarPlaySessionBridge音频相关变化为增加活动音频流观察器；未删除原有媒体接线与焦点生命周期。
- UpstreamMediaSinkBridge新增状态观察，保留向delegate转发。
- CarPlayConfigBuilder保留microphone设置映射，增加实验102开关及沉浸显示配置。
- AirPlayInfoPlist的音频资源modes、features及audioLatencies没有变化；audioFormats改为新的生成器。
- Manifest相对原工程删除REQUEST_INSTALL_PACKAGES；未删除音频权限或媒体接收器。

## 上一包尚未补齐的旧声明

默认48k配置：

| 路径 | 原工程 | 当前 |
| --- | --- | --- |
| 100/media | 0xc3fc | 0x8800 |
| 102/media，实验关闭 | 0x800000 | 0xc00000 |
| 102/media，实验开启 | 0x800000 | 0x8800 |

100/media旧版含8/16/24/32k单、双声道及48k单、双声道；当前只保留44.1/48k双声道。
上一包在生成器中直接跳过所有media条目，仅恢复非media路径，不能称为完整旧版能力并集。
compatibility条目仍额外保留新版Opus位，也不是原声明的精确复刻。

## 日志事实

- 正常11月15日：/info microphone=true；23:00:35收到101/default Opus；23:00:39收到102/media AAC-LC 48k双声道。
- 失败11月19日：20:19:57和20:20:38 /info microphone=false；可见SETUP仅130控制和110视频，没有100—103音频SETUP。
- 两份/info的features均为418060152546、audioFormats条目数均为9。这排除显式关闭音频功能位，但不证明具体格式集合相同。
- 失败记录中未找到非200 AirPlay响应；不等于手机接受了所有声明。
- 新诊断最终快照higherQualityMedia=false，不能凭快照认定此前每次会话的实验开关状态。
- 麦克风关闭使audioInputFormats全部省略。旧代码关闭麦克风时同样省略，因此不是新增的代码缺失；是否影响此次手机路由尚无对照结论。
- 现有日志没有输出完整实际/info音频格式mask，只输出条目数和通用标签，不能从“wireless PCM+Opus”判断实际声明。
- 音频资源owner曾变化但没有音频SETUP，不能把owner值单独当作失败根因。

## 结论及后续边界

没有发现“帆书/音源申请或音频建链实现被删”的证据。明确遗漏是100/media没有参加旧能力合并。
此遗漏与mic设置差异均不构成已证实根因；正常会话使用的AAC48k位当前仍存在，不能声称只是缺少AAC或48k支持。
进一步修复应保留现有能力，在100/media补齐旧位并记录每次/info实际输出mask、输入mask及实验开关；不得强制开启用户麦克风或盲目抢占OneOS音源。
