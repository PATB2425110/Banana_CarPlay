# 开发者音频输出扫描

- 入口：关于页解锁开发者模式 → 音频输出扫描 → 扫描并分析音频输出。
- 单次后台只读扫描，本地显示报告，不上传、不播放测试音、不申请新权限。
- CarPlay输入快照由session.activeAudioStreams提供。
- 实际AudioTrack由ActiveAudioTrackProbe登记，在音轨释放前移除；扫描时读取sampleRate/audioFormat/channelCount/playState/session及routedDevice类型/ID，不采设备名称/地址。
- PROPERTY_OUTPUT_SAMPLE_RATE仅作为系统参考参数，不认作实际当前输出。
- 无DUMP权限不执行dumpsys；有权限限时读取AudioFlinger，报告最多保留16000字符。未做可靠音轨→输出线程关联，不能自动报告最终HAL/DAC规格。
- OSN只检查已知管理器类可见性，不加载不可信外部DEX或执行未解明HAL方法；类不可见不等于系统没有该服务。
- 当前自动分析覆盖无活动输入、无应用音轨、权限不足、转储拒绝/空/超时、转储未关联等；最终DAC/DSP格式仍未知。不能据此承诺已完成原车输出协议研究。
- 这不是其他应用的全局音轨扫描，也不证明bit-perfect/24bit/192k输出。
- 首轮编译遇Kotlin中文插值边界问题，改用${...}后重跑通过。
- 七模块强制重跑：BUILD SUCCESSFUL in 34s；177 actionable tasks: 177 executed；exit code 0。
- XML计2242 tests，0 failures/errors/skipped（含新增4个结论边界测试）。
- 输出：audio-output-scan-tests.log / audio-output-scan-test-summary.json。
- 初次实现阶段未出包；随后用户明确要求出包，Release实际完成：BUILD SUCCESSFUL in 1m 3s，338 actionable tasks: 80 executed, 258 up-to-date。
- 已通过verify-and-deliver.ps1原证书、包名、版本、对齐及原工程1044项hash检查，交付AppleCarPlay-1.4.2-375-202611200121.apk，保持1.4.2/code375，签名Release未加固。
- SHA256：5B31B4C7BB5DB8E83734B2A0F60FB3CF3285AC412F86B36D270799879D622496。
- 未自动安装，未进行车机运行验收。
