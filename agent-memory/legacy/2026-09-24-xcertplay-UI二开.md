# xcertplay UI 二次开发（Phase 2）

- **日期**：2026-09-24
- **仓库**：`c:/Users/Santali/Desktop/CarPlay/xcertplay`
- **相关**：[项目概览](2026-09-24-xcertplay-项目概览.md) · [二开架构落地](2026-09-24-xcertplay-二开架构落地.md)

## 结论

把上游的命令式 View UI 替换为一套自研 Compose 车机 UI，
**上游 `CarPlayHostActivity`（3427 行）一行未改**，仅新增扩展模块。
新增 `:car:app` 可运行宿主，`applicationId = com.dbtool.carplay`（与上游可共存）。

## 现状扫描的关键事实

| 项 | 实测 |
| --- | --- |
| XML 布局 | **全项目 0 个** |
| 上游主 UI | `common/CarPlayHostActivity.kt` 3427 行**纯 Kotlin 手工 new View** |
| Compose | 仅 `common/MainActivity.kt`（I2C 自检页）用模板主题（Purple + dynamicColor） |
| Theme | `Theme.Xcertplay` = `android:Theme.Material.Light.NoActionBar`，**只有浅色** |
| colors/dimens/styles/drawable | **全部不存在** |
| Dialog | 无 `AlertDialog`/`PopupWindow`，全是自建全屏覆盖层 |

→ 所以"基于 XML 优化"无对象可优化，直接用 Compose。

## 用户反馈驱动的两次返工

1. **"UI 太丑"** —— 实测截图后定位 4 个缺陷：
   默认走了浅色主题、缩放上限 1.5 过大、左侧导航栏白占宽度、
   状态卡信息失衡。改为：深色默认、缩放上限 1.25、去掉导航栏、重做状态卡。
2. **"设置入口要放右上角、二级界面"** —— 导航改为
   `主页 + 右上角齿轮 + 页面栈`，删除 `CarNavRail` 组件。

## 发现并修掉的真实缺陷

**设置改动被立即写盘。** 用户点进设置页浏览时，
`transport` 被静默改成 `WIRELESS`、`mfi_target` 改成 `REMOTE`，
首页随即显示"无线"这个错误状态。
改为**草稿 → 显式提交**（与上游 "Save & Reconnect" 一致），
增加"放弃修改"，未保存时底部提示变警示色。

## 新增产物

| 模块/文件 | 说明 |
| --- | --- |
| `:car:app` | 产品宿主：权限（VPN/无线/麦克风/定位）、系统栏、进程级会话 |
| `:car:core-bridge/A CarAppServices` | 应用层唯一上游入口（`:shared` 用 implementation，应用层 import 不到） |
| `:car:ui/theme/` | Design System：Colors / Typography / Dimensions / Shapes / 自绘图标 |
| `:car:ui/components/` | Card / StatusCard / SettingItem / DeviceCard / Button / Dialog / 分段选择 / 信息格 |
| `:car:ui/screens/` | Home / CarPlay / Devices / Settings（索引+6 分区）/ About |
| `:car:core-bridge/SharedPreferencesCarSettingsStore` + `CarIdentityStore` | 自有 prefs（`car_ui_settings` / `car_ui_identity`），不复用上游 `:common` |

## 关键设计决策

- **`:car:app` 不依赖 `:common`**：避免把上游 3427 行 Activity 及其清单入口带入产品，
  也让上游改宿主 UI 不影响我们的构建。代价是自研 ~200 行持久化。
- **图标全部自绘**（24 个 SVG path）：不引入 `material-icons-extended`，
  既避免改上游 `libs.versions.toml`，也避免 Material 味过重。
- **视觉层级用描边 + 表面色阶，不用阴影**；**不用真模糊**（Android 12 以下不支持且耗能）。
- **触控 60dp 起**（Material 是 48dp），整行可点。
- **分辨率整体缩放 0.9~1.25**，基准 1280x720。

## 验证结果

- `:car:app:assembleDebug` 通过，APK 40.1 MB；上游 2 个 APK 照常构建
- 上游 93 个单测全过；上游三模块 lint 0 error
- 模拟器 192.168.10.13 实机验证：首页 / 设置索引 / 设置分区 三屏截图正常
- `tools/footprint.ps1`：91 个新增文件全在扩展路径，上游仅 `settings.gradle.kts` 被改（已登记）

## 已知功能缺口（相对上游 UI，需告知用户）

1. 自定义 AirPlay 图标（选图 + 1:1 裁剪）—— 上游实现在 `:common`，复用会破坏依赖边界
2. 分通道音量（媒体/导航/Siri）—— 上游 Core 未暴露接口
3. 安全区可视化编辑器 —— 同上，保留了数值设置 + 一键重置

## 环境注意

- 模拟器无 MFi 硬件，协议栈跑不通，只能验 UI
- `adb shell screencap -p /data/local/tmp/x.png` 再 `pull`（PowerShell 直接重定向会损坏 PNG）
- `appops` 在模拟器不存在，要用 `cmd appops`；VPN 授权用 `pm grant` + 手动点对话框
