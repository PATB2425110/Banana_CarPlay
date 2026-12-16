# xcertplay 在 192.168.10.13 模拟器实测

- **日期**：2026-09-24
- **相关**：[项目概览](2026-09-24-xcertplay-项目概览.md)

## 结论

模拟器上**只能验证 UI，无法跑通协议栈**。应用卡在 `Waiting for MFI coprocessor`，因为没有 MFi 协处理器、也没有 iPhone。

## 设备环境

| 项 | 值 |
| --- | --- |
| adb 地址 | `192.168.10.13:5555`（`adb connect` 后可用） |
| 本机 adb | `C:\Users\Santali\AppData\Local\Android\Sdk\platform-tools\adb.exe` |
| product / model | `ishtar` / `2304FPN6DC` |
| 系统 | Android 12（API 32），x86_64 |
| 物理 density | 160 |
| 屏幕 | 1920x1080（横屏） |
| 触屏设备 | `/dev/input/event4`（`Xiaomi Input`），MT type B，ABS_MT_POSITION_X 0..1080、Y 0..1920 |

## 安装状态

- 包名 `com.shilapi.xcertplay`，`versionName 1.2.1` / `versionCode 1201`，与仓库 HEAD 版本一致
- `firstInstallTime` = 2026-09-24 11:06:31

## 运行日志

路径：`/sdcard/Android/data/com.shilapi.xcertplay/files/logs/xcertplay.log`

```
Host started; MFI target=USB/CH341; transport=wireless
Display detected: 1920x1080
Starting CarPlay controller at 1920x1080 -> 1920x1080 (1.0x) physical=200x113mm video=HEVC decoder=hardware microphone=true location=disabled mfi=USB/CH341
mfi discovery backend=CH341 devices=[UsbDeviceId(vendorId=6790, productId=21778)]
STEP mfi/start: preparing the configured MFi authentication provider
STEP mfi/wait: MFi coprocessor not present; polling
```

- `vendorId=6790` = `0x1A86`，`productId=21778` = `0x5512` → 模拟器上**确实透传了 CH341 USB 设备**，但 CH341 后面的 I2C 上**没有 MFi 协处理器应答**，因此一直轮询
- 界面停在 "Waiting for MFI coprocessor"

## 三指下滑打开设置页（实测可用）

- 判定逻辑在 `common/.../CarPlayHostActivity.kt` 的 `onHostTouch`：`pointerCount == 3` 时开始跟踪；`ACTION_MOVE` 中 `deltaY >= dp(72) && deltaY >= deltaX * 1.15` → `openSettingsMenu()`
- `openSettingsMenu()` 会主动 "Settings opened; CarPlay handshake reset"（开设置页即断开当前 CarPlay 会话）
- **adb 无法直接模拟三指**：`input` 命令走框架层注入，只支持单指。必须用 `sendevent` 直接写触屏设备
- 坐标映射（该模拟器实测）：**raw X 递减 → 屏幕 Y 递增（向下）**；三指沿 raw Y 展开（如 600 / 960 / 1320），raw X 从 900 → 250 递减滑动即可触发
- 注意 `ABS_MT_POSITION_X` 上限 1080，超过会失效

脚本模板（推送到 `/data/local/tmp/gesture3.sh` 后 `sh` 执行）：

```sh
D=/dev/input/event4
# down: slot 0/1/2 + tracking id 100/101/102，POSITION_X=起点，POSITION_Y=600/960/1320
# BTN_TOUCH(1 330 1) 按下，每帧 SYN_REPORT(0 0 0)
# move: 逐帧只改 POSITION_X，从 900 递减到 250
# up: 各 slot tracking id 置 -1，BTN_TOUCH 0
```

## 设置页完整设置项（截图核对）

- **Connection**：MFI certificate & signing target（USB/CH341｜I2C｜Remote）、Wireless CarPlay、Wi-Fi session（Wi-Fi P2P 5GHz｜LocalOnlyHotspot｜Manual hotspot + Band / Channel / Password / Security）、Hotspot status
- **Location**：Report location to iPhone
- **Startup**：Auto-start on boot
- **Audio**：Advanced audio channel mapping
- **Identity & appearance**：Manufacturer / Model / OEM label / AirPlay icon / Driving side（Left｜Right-hand drive）
- **Display & video**：Resolution 0.3x~1.0x、Frame rate 30~60、Physical size basis（Widest width｜Longest height）、Physical length、HEVC(H.265)、HEVC software decoder、Safe area（Set / Reset）、Draw outside safe area
- **Window**：Fullscreen、Hide top bar、Hide bottom bar
- **Diagnostics**：Debug logs + 状态回显（分辨率 / 身份 / OEM label / 帧率 / 检测最大分辨率 / 物理参考 / CarPlay 物理尺寸 / 驱动侧 / 全屏与顶底栏 / 视频传输与解码器 / 定位 / 音频通道映射模式 / 安全区）
- 底部：`Save and reconnect`（绿）、`EXIT APPLICATION`（红）

## 持久化键（`AirPlayPersistence.kt`，SharedPreferences 文件 `xcertplay_airplay`）

`identity_private` / `identity_public` / `pairing_id` / `pairing_ids`、Lockdown 相关 8 个键、`display_scale_tenths` / `display_fps` / `display_width_physical_mm` / `display_physical_size_basis` / `display_max_detected_width|height`、`hevc_enabled` / `hevc_software_decoder`、`advanced_audio_channel_mapping`、`wireless_enabled` / `wireless_hotspot_mode` / `manual_hotspot_*`(4)、`debug_logs_enabled`、`manufacturer` / `model` / `oem_label`、`right_hand_drive` / `hide_top_bar` / `hide_bottom_bar` / `safe_area_draw_outside`、`auto_start_on_boot`、`location_reporting_enabled`、`mfi_target` / `mfi_i2c_path` / `remote_mfi_server` / `remote_mfi_token`，另有 `safe_area_` 前缀键

## 后续动作

- 要真跑协议栈，需接入真实 MFi 芯片（CH341 转接板或板载 I2C）并配 iPhone
- `MainActivity`（I2C 自检页）可在模拟器上跑，但 native 库对模拟器 ABI 需为 x86_64（`abiFilters` 已含）
