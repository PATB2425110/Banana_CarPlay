# xcertplay 连接动画优化（Phase 3）

- **日期**：2026-09-24
- **仓库**：`c:/Users/Santali/Desktop/CarPlay/xcertplay`
- **相关**：[项目概览](2026-09-24-xcertplay-项目概览.md) · [二开架构落地](2026-09-24-xcertplay-二开架构落地.md) · [UI 二开](2026-09-24-xcertplay-UI二开.md)
- **验证设备**：模拟器 `192.168.10.13:5555`（1920x1080 / density 160 / API 32）

## 结论

投递通道（连接线 / 箭头 / 粒子）此前**完全不随插画缩放**，在 1920x1080 上
细到几乎看不见。已改为"基准值 × scale"，并补上"通道通电"动效。

## 证据（改动前的实测值）

插画在本机按可用空间放大 **1.82 倍**（`fitScale` 推导，非主题缩放），
但通道几何写的是裸 dp：

| 元素 | 代码 | 实际渲染 | 应有尺寸 |
| --- | --- | --- | --- |
| 连接线线宽 | `1.1.dp.toPx()` | **1.1px**（两行各 56% 覆盖，色值 219/222） | 2.0px |
| 粒子亮核半径 | `0.9.dp.toPx()` | **0.77px** | 1.4px |
| 箭头 | `5.6.dp.toPx()` | 5.6px | 10.2px |

- 根因：`.toPx()` 只读 `LocalDensity`（屏幕密度），**不知道插画缩放**。
  同文件里模糊半径早已改成比例（`GLOW_BLUR_RATIO`），通道几何漏了。
- 后果实测：粒子与连接线的亮度差只有 **10/255**，整幅插画读成
  "手机和卡片中间什么都没有"。

## 改动（`car/ui/.../components/ConnectingIllustration.kt`）

1. 新增基准值常量组（`CONNECTOR_LINE_BASE` / `CONNECTOR_ARROW_BASE` /
   `PARTICLE_RADIUS_BASE` / `PARTICLE_RADIUS_STEP_BASE` / `CONNECTOR_BAND_HEIGHT_BASE` /
   `PHONE_BOB_BASE` / `SETTLE_RECOIL_BASE`），全部 `× scale` 后使用。
2. 粒子核心透明度谷值 0.19 → 0.22（峰值仍封 0.28，不越规格上界）。
3. **新增"通道通电"**：图标飞行时，用 `sin(π·progress)` 求 energy（0..1），
   线宽增粗 35%、叠一层粒子色的亮线（alpha ≤ 0.5）。
   用连续量而不是布尔标志——布尔会在翻转帧闪一下。

## 验证结果

- 线宽 1.1px → **2.0px 实色**（两行均为 `#C7CCD6` 本色 199/204/214，
  改动前是 219/222 的 56% 覆盖）
- 粒子在放大图上**肉眼可见**（7 颗、间距 40.5px，与 `PARTICLE_COUNT` 一致）
- 箭头清晰可辨
- `:car:app:assembleDebug` 通过，已安装到模拟器实机确认

## 顺带修掉的编译级阻塞（非本次改动引入）

`car/ui/.../theme/CarIllustration.kt` 里 `phoneBody` 被**传了两次**
（`#F8F3ED` 与 `#F1E6D6`），Kotlin 报 `Argument already passed for this parameter`，
`:car:ui:compileDebugKotlin` 直接失败。文件 mtime 17:09，是手工编辑遗留。

- 处理：按紧邻注释的判断（"机身底色取可见的暖米色，不是近白"）**保留 `#F1E6D6`**，
  删掉 `#F8F3ED`，并同步修正浅色板顶部那句写死 `#F8F3ED` 的说明。
- 副作用：机身从近白变成暖米色。**这是视觉可见的变化**，若本意是近白，
  把那一行换回 `#F8F3ED` 即可。

## 已知待办

1. **iPhone 机身模型**（用户提出）：机身只可见约 2~3px（bezel 仅 8px，
   外框 4.8px + 内框 1.6px 吃掉了大部分），读起来是"一块米色板 + 一圈白边"；
   屏幕内除光晕外全空；光晕圆心在机身宽 74% 处、无亮核，像脏斑而非光源；
   外框 `#FCFCFB` 比页面底色 `#F4F4F6` 还亮，读成"发光"而非"金属反光"。
   用户发来一张参考图但**附件未送达**（见下），目标形态待确认。
2. 卡死态（Stuck）动画本轮未审。
3. 拖影（3 个延迟副本 + 1.9 倍横向拉伸）对多色图标（地图）会产生
   彩色涂抹感，未处理。

## 环境注意

- **用户发来的图片附件可能只以 `@image#N:<uuid>.png` 文本形式到达**，
  本轮 `@image#1:dd59f462-…` 在磁盘上找不到对应文件（blobs / workspace / AppData
  全查过），需请用户重发。
- 用 `adb root` 后可直接改写 App 私有 SharedPreferences
  （`/data/data/<pkg>/shared_prefs/`），写完要
  `chown <uid>:<uid>` + `chmod 660` + `restorecon`。
  上游 App `com.shilapi.xcertplay` 已按此方式写入完整配置。
