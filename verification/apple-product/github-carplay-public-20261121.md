# CarPlay仓库改公开（2026-11-21）

用户明确要求“先把CarPlay设置公开模式”。本轮只变更`PATB2425110/Banana_CarPlay`的GitHub可见性，踏板`Bbanana_HudBridge`保持private；不改源码、提交、版本、原签名APK或Release。

## 实际执行与核验

- 操作前API核对当前登录PATB2425110、CarPlay仓库private、具有admin权限，main仍为`64558a42e2f76457b832cdf37f35e41eb332d883`，无新增提交。
- 递归tree未截断，未见独立MFi／APK签名私钥、签名目录、密码／本地配置／缓存／日志等禁止源码路径。原0125 APK包含用户此前明确确认为公开测试身份的MFi资料，原包不变。
- 操作前已告知公开范围包括源码／历史提交、OEM编译JAR／接口文档及APK Release。本次用户公开请求不是第三方资料获得新的再分发许可，不作该保证。
- 实际执行`gh repo edit PATB2425110/Banana_CarPlay --visibility public --accept-visibility-change-consequences`，exit0。
- 操作后API确认CarPlay`private=false`、`visibility=public`，踏板仍`private=true`。
- main commit及Release ID、全部资产ID／大小／digest与操作前一致；无新commit／push、无APK重打包。
- 不带Token／Cookie的独立HTTP请求访问仓库页返回200，匿名可见；不是仅凭本机登录状态判定公开。

仓库：https://github.com/PATB2425110/Banana_CarPlay

原Release：https://github.com/PATB2425110/Banana_CarPlay/releases/tag/v1.4.2-375-202611210125

APK SHA256仍为`42775B7FBF1664BDED474D4E532141F038957AEE9D67886E4E1FE2D43045C314`。

结构化核验为`github-carplay-public-20261121.json`。本轮无代码／构建改动，不以历史单测数量假称重新测试；没有安装或实车操作。此前“两仓库private”的上传记录是当时状态，已被本次仅CarPlay公开覆盖。
