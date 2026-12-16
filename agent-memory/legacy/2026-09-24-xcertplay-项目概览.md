# xcertplay 项目概览

- **日期**：2026-09-24
- **来源**：https://github.com/shilapi/xcertplay
- **本地路径**：`c:/Users/Santali/Desktop/CarPlay/xcertplay`
- **HEAD**：`3ac55e34c6add69c13c90ef6d55a767391d3fbd5`（2026-09-23 13:12 +0800）
- **许可**：GPL-3.0

## 结论

xcertplay 是把 **Android 车机变成 CarPlay 接收端（head unit）** 的开源实现：车机侧主动发起 iAP2 握手并用 MFi 芯片完成 Apple 认证，再以 AirPlay 协议接收 iPhone 的屏幕与音频。它不做 CarPlay 发送端。

## 关键事实

### 模块划分

| 模块 | 类型 | namespace | 说明 |
| --- | --- | --- | --- |
| `shared/` | library | `com.shilapi.xcertplay.shared` | 协议栈主体（116 个 .kt + 1 个 native .c） |
| `common/` | library | `com.shilapi.xcertplay.host` | 共用宿主 UI / 设置 / 持久化 |
| `mobile/` | application | `com.shilapi.xcertplay` | 普通 Android 目标 |
| `automotive/` | application | `com.shilapi.xcertplay` | AAOS 目标，音频总线映射更细 |

- 版本：`versionCode 1201` / `versionName 1.2.1`
- `compileSdk 37`、`minSdk 28`、`targetSdk 37`
- AGP `9.3.0`、Kotlin `2.2.10`、Compose BOM `2026.02.01`、BouncyCastle `1.79`
- NDK `28.2.13676358`；`shared/build.gradle` 是唯一 Groovy DSL（其余为 `.kts`），因为要挂 `ndkBuild` 编译 `src/main/jni/linux_i2c_jni.c` → `libxcertplay_i2c.so`（`ioctl(I2C_RDWR)`，无第三方 so 依赖）
- release 签名走环境变量 `ANDROID_KEYSTORE_PATH` 等；本地无 keystore 只能出 unsigned release

### shared 子包

`airplay`(27) `iap2`(9, 含 catalog/body/message/session/wire/trace) `mfi`(5) `media`(6) `network`(7) `orchestration`(3) `transport`(28) `location`(1) `shared`(3, Car App 样板)

### 端到端链路

```
CarPlayHostActivity
└─ CarPlayController.start()                    ← 总编排（1838 行，shared/orchestration）
   ├─ startMfi()      → MfiRuntime.scan() / MfiAuthenticationClient / RemoteMfiAuthenticationClient
   ├─ startPhone()    → IphoneUsbHost → Iap2UsbMuxHost → LockdownPairingClient
   │                    → LockdownCarKitClient → Iap2Session.open()
   ├─ Iap2Wired/WirelessControlClient(csm, Iap2MfiAuthenticationClient)
   │                    识别 → MFi 0xaa00~0xaa05 挑战签名 → 电源/订阅 → CarPlay 可用
   ├─ CarPlayVpnService.attach(ncm) / attachWireless()
   │                    Ipv6NcmBridge + NcmUsbBridge + Ntb16Codec（有线，走 VPN tun）
   │                    CarPlayBonjour（无线 mDNS）+ WifiP2p / LocalOnlyHotspot / Manual
   └─ AirPlaySession
        /pair-setup (SRP-6a) → /pair-verify (X25519+Ed25519) → /auth-setup (MFiSAP)
        → /info → SETUP / RECORD → 流 110/111(视频) 100/101/102(音频) 130(iAP2 隧道)
        └─ CarPlayMediaEngine → AndroidMediaSink
             ├─ VideoDecoder: MediaCodec(H.264/HEVC) → Surface（软/硬解可切）
             ├─ AudioRenderer: MediaCodec → AudioTrack
             └─ MicrophoneUplink: AudioRecord → OpusEncoder → MicrophonePacketizer → RTP 上行
```

### MFi 三条认证路径（`MfiTarget`）

| 取值 | 实现类 | 说明 |
| --- | --- | --- |
| `USB_CH341` | `Ch341UsbHost` + `Ch341I2cTransport` + `Ch341I2cStreamEncoder` → `MfiAuthenticationClient` | USB-I2C 桥；可选 GPIO 复位（D0..D5） |
| `I2C` | `LinuxI2cTransport`（native `libxcertplay_i2c.so`）→ `MfiAuthenticationClient` | 板载 `/dev/i2c-N` |
| `REMOTE` | `RemoteMfiAuthenticationClient` | HTTP `/mfi/certificate`、`/mfi/sign`、`/mfi/reset`，支持 Bearer |

- 统一契约：`mfi/MfiAuthenticationClient.kt` 的 `interface MfiAuthenticator`（`protocolMajor` / `readCertificate` / `signChallenge` / `baaCertificates`）
- **BAA 认证仅在 `REMOTE` 路径支持**（`parseBaaCertificatePackage` 按 8 字节包头切分 leaf/intermediate）；本地路径 `certificateType` 固定为 `MFI`

### 设计要点

- **分辨率变更靠整栈重启**：`TextureView` 尺寸变化 → `restartCarPlay()` → `restartGeneration++`，`close()` 旧 controller 后重建整条栈，重新 `/info` + SETUP 与新分辨率握手，用 generation 丢弃旧代回调
- **无线 CarPlay 双通道**：控制面走蓝牙 RFCOMM（iAP2），再 handoff 到 Wi-Fi 上的 type-130 隧道（`Iap2Session.openTunnel`）
- **音频多通道**：`media/AudioChannelMapping.kt` 两套策略 —— `MOBILE_COMPATIBLE`（mobile）与 `AUTOMOTIVE_BUS`（AAOS，把 alert 压到 NAVIGATION 避免占用媒体总线）
- **可复用工具类**：`BplistCodec`（手写 bplist00）、`Tlv8Codec`、`Srp6a`（RFC5054 3072 位）、`Ntb16Codec`、`EthernetIpv6Codec`、`Iap2FrameFormatter`（帧追踪）
- `CarPlayRuntimeConfig` **刻意不内置任何 Apple / CH341 的 VID/PID**，必须按目标硬件部署时配置，否则构造期 `require` 失败

### CI

`.github/workflows/android.yml`：非 tag push 跑 `:shared:testDebugUnitTest` + 三个 lint + `assembleDebug`；tag push 出签名 release 并用 `gh release upload` 上传。

## 后续动作

- 上游 TODO 未完成项：debug log 卡顿、麦克风回传 bug、蓝牙弹窗、更多设置手势
- 若要本地跑通协议栈，必须有真实 MFi 芯片 + iPhone，模拟器只能验 UI
