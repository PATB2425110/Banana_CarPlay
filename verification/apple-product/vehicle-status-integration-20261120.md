# 燃油车Vehicle Status接入记录

> **后续安全开关阶段（2026-11-21）**：已按用户新要求加入默认关闭开关、异常退出下次启动关闭、独立prefs及旧控制器代次／通知乱序隔离。最终补丁后实跑141任务全部执行，`BUILD SUCCESSFUL in 45s`／exit0；7模块XML **2446项、0失败／错误／跳过**（专项139项／平台80项）。详见`vehicle-read-safety-switch-20261121.md`及独立20261121摘要。下文2406等保留为开关之前的阶段记录；已交付API文档与2244APK不变，本轮未出包／安装。

> **2026-11-21最终本地状态**：源码已接入燃油车A100/A101/A102、三条控制通道和严格权限门控的只读车辆源，最后清理异常分支亦修复；7模块JUnit合计**2406项、0失败／错误／跳过**，其中本功能专项99项（平台69项）。Geely／core-bridge重跑与App编译实际`BUILD SUCCESSFUL in 1m 6s`，最后增量补测`BUILD SUCCESSFUL in 5s`，均exit0。接口单文档已交付到Apple CarPlay目录，24项独立核验通过。**未生成新APK、未安装／读写实车；权限、HAL配置及iPhone接受仍未实车验证。**下文保留全过程阶段记录，最终数值以末节为准。

## 授权和边界

用户明确“我是燃油车……接入CarPlay，补齐CarPlay订阅；所有车辆接口及读写方法整理文档”。只在Apple CarPlay独立工程实现只读遥测，不操作车辆控制，不改原DBPlay-dev、地图／踏板APK、签名、包名或固定版本1.4.2/code375。不自动安装、清数据／配对，不启用ADB、不绕过厂商鉴权。

本记录随实际开发／验证补充；没有手机和车机运行验收。完整API参考另见`docs/OSN2-VEHICLE-API-REFERENCE-20261120.md`，不把源码存在等同每个车型可用。

## 本轮协议实现

`shared/.../transport/Iap2VehicleStatusClient.kt`实现用户提供的契约：

| 方向 | 消息 | 行为 |
| --- | --- | --- |
| iPhone→车机 | A100 | 严格解析void选择器0～3，去重；未知ID不扩展为“全部”；已知／未知选择器携带非void或TLV损坏时拒绝该请求、保留原有效订阅。 |
| 车机→iPhone | A101 | 0 Range u16/km；1 OutsideTemperature i16/℃；2 RangeWarning u8/0或1；3 NightMode u8/0或1。 |
| iPhone→车机 | A102 | 立即停当前通道订阅，释放它拥有的车辆源lease；后续不发送，直到新A100。 |

- 首次A100立即回一次所选字段的已知有效快照。后台尚未取得有效数据时该字段省略；若全部未知，首次帧为空A101，而不是虚构0公里／0℃／正常／白天。随后取得有效数据再发送。**这不是“立即取得所有真实车况”的保证。**
- 后续只发送已选字段中数值变化的项。SDK周期回调或相同内存样本不会导致A101重复。
- 重复同选择器A100立即回放当前已知快照，不额外重启车辆源。选择器改变时替换原lease；空选择器不假设“全部”。
- 字段不可用时不制造默认值，移除本地去重记录；同值恢复后重新上报。用户表未提供“不可用”wire标记，故不能在数值失效时通过伪造0来清空手机先前值，手机对省略字段的处理尚未验证。
- 严格检查u16／i16边界，不截断溢出值。
- 车辆源异常不泄漏成伪造值；iAP2真实send失败仍由既有传输关闭逻辑处理，不谎报发送成功。
- A1协议字段宽度按用户给出的表实现；本轮不宣称独立完成Apple授权规范或所有iOS／地图互操作认证。
- 审查发现并修复：`provider.open()`若一次失败，不能让已接受A100永久静默。现在把请求活动状态和lease是否取得分开，30秒限速重试；A102／close同时取消待重试状态。新增首次open失败后恢复及停止后不重开用例。open合同明确只能分配worker／内存，不能在控制线程IPC。
- 新能力声明后的早到A100/A102可在MFi阶段有界暂存最后一条有效请求；**只有AA05认证成功后**才打开车辆源／发送A101。未知MFi消息、AA04失败、challenge／证书和原deadline保持原语义；不是跳过认证。没有声称已在真机观察到这一早发时序。

## 能力声明与三个接入口

`Iap2IdentificationConfig`新增默认false的`vehicleStatusUpdatesEnabled`。只在有只读车辆provider时，wired／wireless控制客户端实际identify前启用：

- MessagesSentByAccessory追加A101；
- MessagesReceivedFromDevice追加A100和A102；
- 保留原导航520x、电源AE0x、通信415x、位置FFFx、HID和无线身份／能力，不改变音频、热点及110／111逻辑。

`CarPlayController`向有线、无线RFCOMM、无线隧道三处控制run传入provider，controller关闭时兜底关闭全部车辆lease。`Iap2Endpoints`补充A1字段schema，日志能按正确类型显示。

每个控制通道独立拥有`Iap2VehicleStatusClient`和来源lease；关闭旧RFCOMM不会停止已经收到A100的隧道lease。**不把旧通道请求擅自复制到另一通道或另一部手机。**隧道仍以其手机A100为订阅依据；真实iPhone在无线交接时是否重新请求，需实车日志验证，不能称已解决此前定位路径的订阅迁移问题。定位功能源码不在本轮修复范围。

## 平台边界与燃油语义

- `car/api/.../vehicle/CarVehicleStatusSource.kt`独立只读接口，普通Android／平板的`CarPlatform.vehicleStatus`默认null，不宣告虚假的车况数据。
- `UpstreamVehicleStatusBridge`将四个协议字段映射到平台字段，不依赖具体OEM；每个lease幂等释放、controller关闭后不能重新open，旧lease不能停新lease。
- OEM IPC只能在平台worker中进行；控制循环每约1秒读取内存快照，不在主线程或iAP2接收线程直接进行车辆IPC。没有新建iAP2发送线程。
- 燃油续航使用燃油一路，不叠加电续航、不采用厂商总续航的未经单位归一求和。低油警告使用原车信号，不以手机电量或地图10%门槛替代。
- NightMode应使用已核实枚举的车身Twli昼夜输入，不能用App主题、realTheme或“自动灯光控制模式”冒充实际车身状态。物理近光／远光／示宽反馈有接口，但逐项vendor枚举未证，不猜0／1来替代。
- 车辆写方法仅列入API文档；本接入不执行灯光、车门、档位等任何setter。

平台实现与完整验证结果以本记录后续补充为准；原件／续航证据见`vehicle-range-osn2-framework-20261120.md`及灯光调查笔记。

### 平台首版的真实阻断（2026-11-21跨日复核）

平台实现已加入独立后台lease、字段选择、完整property读取、runtime公开ID校验、权限保留、重试／日志限速、3秒本地缓存TTL及关闭／迟到结果守卫。但本轮进一步读到：

- `SignalHalService.getProperty`第109～135行直接返回服务缓存，未缓存时才查询HAL；
- `handleHalEvents`第219～246行将转换值存入缓存，未在这里保留／检查HAL状态；
- `CarPropertyUtils.toCarPropertyValue`第20～38行只包装ID、area及value，丢弃HAL原始status/timestamp。

所以，“完整property非null且返回合法整数”仍不能证明当前HAL AVAILABLE或车辆测量新鲜度。不能通过给缓存重新盖本机时间戳来伪装新样本。首版平台因此要求无独立质量信号的字段具有公开AVAILABLE元数据；在所查旧wrapper上，燃油续航、低油和昼夜返回未知，温度仅在独立quality=3时可继续映射。**截至这个节点不能把三项写成已可靠接通。**正在专项核查是否存在保留状态／时间的官方公开读取路径，不绕过权限、不弱化成默认0。

这里3秒TTL只描述本应用收到／处理缓存的时限，不是原车HAL样本年龄的证明。即使温度quality=3，上层服务缓存缺少原始时间仍是必须记录的覆盖限制。

## 已完成的第一轮编译与测试

实际运行：

```text
gradlew.bat :shared:compileDebugKotlin :shared:testDebugUnitTest
  :car:core-bridge:compileDebugKotlin :car:core-bridge:testDebugUnitTest
  -PallowRelease=false --no-configuration-cache

> Task :shared:compileDebugKotlin
> Task :car:core-bridge:compileDebugKotlin
> Task :shared:testDebugUnitTest
> Task :car:core-bridge:testDebugUnitTest
BUILD SUCCESSFUL in 51s
Exit code: 0
```

新增纯逻辑用例XML实际统计：

- `Iap2VehicleStatusClientTest`：17 tests，0 skipped／failures／errors。
- `UpstreamVehicleStatusBridgeTest`：3 tests，0 skipped／failures／errors。

这些覆盖字节序／负温度、字段选择、首次快照、变化去重、A102／关闭、非法请求、无数据／源失败、恢复、双通道lease、能力增量等，不是实车／iPhone验收。后加源码接线守卫和平台测试不在这次结果内，需要最终复跑。

日志：`C:\Users\17900\AppData\Local\Temp\opencode\vehicle-status-integration-first-build.log`。配置阶段提示未发现本地release签名属性，因此release不签名；本轮为compile/test而非release出包，没有绕过出包门闸。另有既存`CarPlaySessionBridge`override参数命名警告，不虚称无警告。

本轮截至这次验证未生成新APK；最新人工交付仍为2244。最终完成状态、完整测试与文档交付路径后续据实补录。

## 官方质量保持通道与权限核对

进一步查到标准`android.car.hardware.property.CarPropertyManager.getProperty(...)`确实返回完整`CarPropertyValue`，其公开`getStatus()`／`getTimestamp()`和标准CarService转换路径保留HAL元数据，和eCarX旧wrapper不同。不能用`CarVendorExtensionManager`普通getter代替：它返回`.getValue()`会再次丢失外层，而其默认callback注册全部配置也不符合本次按需范围。

权限事实（已静态复核，不是车机运行结果）：

- 原件`CarService.apk` Manifest定义`android.car.permission.CAR_VENDOR_EXTENSION`为`system|signature`；
- `CarPropertyService.getPropertyList()`按合法读权限过滤配置；`getProperty`先检查实际config存在，再执行读权限校验；
- 通过eCarX `Authority.verifyAuthority`不等于已获得Android vendor property权限，普通runtime申请也不能授此系统／签名级权限。

将以**已经合法获授权限时才启用**的可选读取路径接入。无权限不自动申请、不改Manifest／系统配置、不绕过服务权限。必须实际config发布且type／access／area符合，并读到AVAILABLE及可信时间信息，不能仅知道HAL ID就声称可用。ON_CHANGE时间戳是最后变化时刻，不能因白天／低油状态长时间不变就当过期；CONTINUOUS量则要检查HAL样本新鲜度，区分本机receipt时间与车辆timestamp。最终实现／测试结果另据实补录。

后续清单复核更正上段初始“无Manifest改动”的计划：产品原清单没有请求该权限，会阻止OEM合法授予它。本轮因此仅在**本产品Manifest**新增`uses-permission android.car.permission.CAR_VENDOR_EXTENSION`声明和`uses-library android.car required=false`，不是运行时请求／授权，不改系统Manifest或权限白名单、不增加sharedUserId、不更换证书、不安装／提权。真正读取仍需checkSelfPermission获准和车服务二次校验；普通平板不要求车载库。没有声明独立车辆写功能或执行setter；该vendor权限在系统中不是细分只读权限，故应用代码严格只调用读接口，不把声明描绘成系统授予“只能读”的独立权限。

六个HAL ID由原车服务实际映射表提取，不按位猜：燃油续航`0x21407956`、单位`0x21407957`、外温`0x214077AA`、质量`0x214077AB`、低油`0x2140792D`、当前Twli日夜`0x2140779B`。运行时Twli不等于所查30619时，没有该版本HAL映射证据则停该字段。

## 协议追加验证与审查

- 第二轮shared/core-bridge接线测试：实际`BUILD SUCCESSFUL in 24s`、exit0；部分未改任务UP-TO-DATE，不能说全部强制复跑。
- 加入早到A1暂存与open失败恢复后：实际`BUILD SUCCESSFUL in 21s`、exit0，shared/core-bridge重新编译／执行测试。
- 独立源码审查发现并修复两个限速恢复细节：open失败永久静默；重复同selector A100清掉退避会绕过30秒。后者已改为仅selectors改变时stop，同selector保留退避但仍立即回复当前已知／未知快照，增加对应测试。MFi层也显式限定暂存回调只可能接收A100/A102，不把其它未知认证消息交给任意回调。
- 原始纯逻辑／源码guard不等于实传输、iPhone认证时序或实车接口成功。无线订阅重新请求、空A101的手机处理及NightMode地图呈现仍待现场验证。

## 后续人工实车验收清单（未执行）

以下只为后续已有合法权限的车机验收准备，不是本轮安装／车控／权限变更授权：

1. 核对设备确为下午QUALCOMM CX11车机而非晚上平板，记录固件、已加载API／ID、实际权限结果和字段配置；不导出密码／私有身份。
2. 无vendor权限／无config／鉴权失败：只见明确不可用诊断，相关A101字段缺省，不能出现0公里、正常、白天等伪造值；CarPlay既有导航／媒体／音频不应因此异常。
3. 各连接identify的MessagesSent包含A101、Received包含A100/A102，原导航／通信／HID／位置能力不被删除。
4. 手机真实发A100后，核对其void选择器和首次A101；有效源尚未到来时首次空帧的iPhone接受行为须专项观察，不把TX记录当手机采用。
5. 续航只对照燃油剩余续航和同路单位，不能拿路线剩余距离／电续航对照；公里／英里设置变化应先验证映射，不在未授权时替用户改设置。
6. 温度正负／质量失效、低油原车事件和Twli日夜要分别对照。NightMode代表车身日夜，不承诺与手动开大灯完全等同，也不承诺每个iPhone地图必然强制切主题。不要为测试故意制造低油、温度或危险驾驶条件。
7. 无数值变化时A101不重复；值失效不填默认；恢复同值重新发送。ON_CHANGE稳定状态的旧事件时间不可误判成连续传感样本过期；连接／读值／权限失效须停止使用缓存。
8. A102、拔线、退出、切连接清理对应lease；旧RFCOMM退出不得停止隧道已独立订阅的源。新隧道若没有A100不得擅自转移订阅；确认真实手机是否会重新订阅。
9. 车门、灯光、制动、转向、档位、钥匙等写操作不属于本接入；不得拿API总表执行“遍历setter验证”。

## 标准质量保持通道已实现（最终本地验证阶段）

`car/platform-geely/.../vehicle/GeelyStandardVehiclePropertyClient.kt`及`GeelyStandardPropertyPolicy.kt`已完成上述可选路径，`GeelyVehiclePropertyClients.kt`组合到Geely源；不是仍停留在候选调查：

- 先检查实际已合法获得vendor权限；未获准不加载／创建／绑定标准Car。获准后仍调用官方eCarX `Car.create`经过native鉴权，再使用官方Android `Car.createCar(Context, ServiceConnection, Handler)`独立实例与`getCarManager("property")`。
- `getPropertyList()`只读真实权限过滤配置；只对本次选择的已核实HAL输入解析配置并读取完整property，拒绝缺配置、重复配置、非整数、无读权限、不明确area／changeMode。
- global area按配置使用0，而非套旧getter的1；其它area必须唯一可确定。不强行改写原HAL header为Manager ID；内部保留真实HAL ID／area／config和timestamp来源，规范化Signal ID独立存储。
- 完整值须AVAILABLE、ID／area／Integer类型一致；时间非未来／非回退，真实HAL纳秒时间不被本机receipt时间覆盖。CONTINUOUS原始样本寿命最多3秒，不因反复读缓存续期；ON_CHANGE允许AVAILABLE旧的最后变化时间。STATIC的timestamp0因未获有效契约证据而保守拒绝，可能使部分合法静态单位保持未知，须实车验证，不假称全部已可读。
- 无权限／配置或连接失败时，续航／低油／日夜不退回丢失质量的旧整数；温度只能整组回退到旧值30634及quality30635=3，不能混标准温度与旧quality。此温度回退仍缺HAL原始时间，是明确质量边界，不宣称绝对新鲜。
- 未执行任何setter、未注册全量监听、不调用私有字段或手写Binder事务，不直连HAL。每lease独立worker和绑定，清理不关闭进程全局eCarX实例。

这些都是实现／本地测试事实，不是“当前车机权限已授予、配置已发布、采样合同已满足或手机已采用”的保证。声明并实现协议不代表2244交付包已改变。

## 七模块回归与App编译实跑

使用现有Android Studio JBR，均带`-PallowRelease=false --no-configuration-cache --rerun-tasks`，没有调用assemble／package／install任务：

```text
第一组：
:shared:testDebugUnitTest :car:api:testDebugUnitTest
:car:core-bridge:testDebugUnitTest :car:platform-android:testDebugUnitTest
:car:platform-ecarx:testDebugUnitTest :car:ui:testDebugUnitTest

BUILD SUCCESSFUL in 1m 5s
91 actionable tasks: 91 executed
Exit code: 0

第二组：
:car:platform-geely:compileDebugKotlin :car:platform-geely:testDebugUnitTest
:car:core-bridge:testDebugUnitTest :car:app:compileDebugKotlin

> Task :car:platform-geely:compileDebugKotlin
> Task :car:platform-geely:testDebugUnitTest
> Task :car:app:compileDebugKotlin
BUILD SUCCESSFUL in 46s
94 actionable tasks: 94 executed
Exit code: 0
```

实际JUnit XML汇总（两组完成后）：

| 模块 | tests | failures / errors / skipped |
| --- | ---: | --- |
| shared | 469 | 0 / 0 / 0 |
| car/api | 127 | 0 / 0 / 0 |
| car/core-bridge | 1310 | 0 / 0 / 0 |
| car/platform-android | 8 | 0 / 0 / 0 |
| car/platform-ecarx | 62 | 0 / 0 / 0 |
| car/platform-geely | 262 | 0 / 0 / 0 |
| car/ui | 150 | 0 / 0 / 0 |
| **合计** | **2388** | **0 / 0 / 0** |

Vehicle Status相关新增／专项套件共81项，其中平台7个测试类51项，协议23项、bridge3项、源码接线guard4项。`summarize-vehicle-status-tests.cjs`实际读取XML核算，不只信子代理汇报。源码guard不当成完整控制会话／iPhone认证／OEM实车测试；所有本地用例不代表物理大灯或导航主题验收。

日志：

- `C:\Users\17900\AppData\Local\Temp\opencode\vehicle-status-base-regression-tests.log`
- `C:\Users\17900\AppData\Local\Temp\opencode\vehicle-status-geely-app-verification.log`

构建仍有原文件Android deprecated API、override参数命名和旧测试字符等警告，不谎称无警告；目前上述产品验证没有编译／单测失败。最终审查如有修复，须继续重跑对应任务并追加实际结果，不能沿用本表冒充修复后已测。

### Manifest单独验证

发现单独`compileDebugKotlin`不能证明Manifest合并已更新，不能只看到旧merged文件就误认新权限丢失。因此另实际执行：

```text
gradlew.bat :car:app:processDebugManifest -PallowRelease=false --no-configuration-cache
> Task :car:app:processDebugMainManifest
> Task :car:app:processDebugManifest
BUILD SUCCESSFUL in 12s
20 actionable tasks: 3 executed, 17 up-to-date
Exit code: 0
```

合并后实际XML确认包名`io.dushu.car`、1.4.2/code375、新权限声明、`android.car required=false`和原icon引用；未新增sharedUserId或安装其它APK权限。这是清单合并验证，不是系统授权或APK签名核验。日志`Temp/opencode/vehicle-status-manifest-verification.log`；没有产出新APK。

### 辅助清单工具踩坑

`make-vehicle-status-source-manifest.cjs`首跑exit1：历史`phone-card-100-source-manifest.json`含UTF-8 BOM，Node `JSON.parse`直接读取失败。仅在新脚本中剥离开头BOM后重跑exit0，未改历史清单。五个2244卡片／设置源码与测试摘要实际一致；版本仍1.4.2/code375、合并Manifest边界也由脚本核查。最终源码清单会在接口文档定稿后刷新，不能把中间文档摘要当最终交付摘要。

## 最后静态审查发现的两个平台P2（修复后需复跑）

即使2388项本地测试通过，静态审查仍发现两个未被原测试覆盖的条件性路径，不能把全绿当作问题不存在：

1. 标准SDK的typed `getProperty`在某个样本类型错误时会主动抛`IllegalArgumentException`，原实现会将一个坏字段扩大成全部标准通道关闭并30秒退避。应仅让确定的样本／参数错误失效该字段，权限／连接异常仍清理整个通道。
2. 本份`android.car.Car`在`onServiceDisconnected`中先将内部state设0，再调用`disconnect()`；后者state0直接返回，可能未解绑。再次调用同一个`disconnect()`不能证明清理完成。应通过传入的独立公开Context绑定封装记录SDK实际传来的ServiceConnection，SDK正常清理后显式释放仍属于自己的绑定，关闭后拒绝迟到重试；不读SDK私有connection字段、不靠重连伪装解绑，也不影响其他lease。

依据是本地原件代码和当前源码，不是本车实测泄漏／错误事件。平台正在按这两个限定点修复和补测，最终复跑结果以追加记录为准；协议／接口表不因此改变。

### 两处P2源码修复已落地

- `GeelyStandardPropertyGetter`只剥离反射InvocationTargetException信封；确定的IllegalArgumentException返回字段InvalidSample，其它异常继续走整连接清理。新增5项实际从被反射getter内部抛出的测试，不再只测decoder收到坏类型。
- `GeelyStandardCarContext`和`GeelyOwnedBindingRegistry`记录实际SDK通过公开Context接口传来的ServiceConnection（按对象身份）。因为原件`Car.java:497`实际使用`bindServiceAsUser`，同时覆盖它与`bindService`，原样转发UserHandle／flags，不改变用户／UID或读SDK私有字段。SDK正常unbind后去掉记录；无效state0的disconnect之后，wrapper兜底只解绑本实例仍持有的连接；关闭后拒绝迟到bind，在途bind完成后补清理。
- 新增11个registry生命周期用例，覆盖旧SDKno-op断连、重复退休、迟到和在途绑定、正常SDK解绑与多lease隔离。共新增16项，须以修复后Gradle结果确认通过，不能引用前面的2388项结果代替。
- 实际wrapper在Android车机的绑定／解绑调度仍未现场验证；既有API签名、纯registry测试和源码路径不冒充Android运行验收。

## 车辆接口文档已交付

工程真源：`docs/OSN2-VEHICLE-API-REFERENCE-20261120.md`。

已用COPYFILE_EXCL新增、不覆盖历史资料的交付副本：

`C:\Users\17900\Desktop\饺子互联\Apple CarPlay\OSN2.0-车辆接口与读写方法-20261121004020.md`

- 大小：7,295,828 bytes；78,035行。
- SHA256：`98A06B66223C19B3A60F72074B812742190ADAC745A3836BFC5FD09D5F6529EB`，复制后实际重新计算相同。
- 限定用户提供OSN2.0三份框架的选定车辆域，50个car下I接口文件、10198条公开方法／构造器声明、14559项常量／枚举／公开字段；不是10198个当前车型可用车控。
- 类／方法签名、读／写／订阅分类、ID命名空间、常量／枚举、来源物理行、权限、单位未知项、版本冲突、反编译／native缺口均在一个可检索文档中。读写示例不执行车辆控制，不等于写车授权。
- 生成器实际20项PASS；主代理再次执行独立核验实际24项PASS／exit0，原件／SDK字节摘要未变。
- 文档第5.5节是**两个最终P2修复前的2388项阶段快照**，不是修复后最终测试；两日志及296份JUnit XML已按不可变副本保留，不绑定未来会被Gradle覆盖的活动build目录。最终源码测试以本接入记录后续结果为准。

交付记录：`vehicle-api-document-delivery-20261121.json`。本次交付只有Markdown，无新APK或安装。

## 两项P2修复后的最终实跑结果

实际重新执行（所有94项任务强制执行，不是UP-TO-DATE冒充复跑）：

```text
gradlew.bat :car:platform-geely:compileDebugKotlin :car:platform-geely:testDebugUnitTest
  :car:core-bridge:testDebugUnitTest :car:app:compileDebugKotlin
  -PallowRelease=false --no-configuration-cache --rerun-tasks

> Task :car:platform-geely:compileDebugKotlin
> Task :car:platform-geely:testDebugUnitTest
> Task :car:core-bridge:testDebugUnitTest
> Task :car:app:compileDebugKotlin
BUILD SUCCESSFUL in 1m 6s
94 actionable tasks: 94 executed
Exit code: 0
```

主代理完成后再次执行XML汇总脚本exit0：

| 模块 | 最终tests | failures / errors / skipped |
| --- | ---: | --- |
| shared | 469 | 0 / 0 / 0 |
| car/api | 127 | 0 / 0 / 0 |
| car/core-bridge | 1310 | 0 / 0 / 0 |
| car/platform-android | 8 | 0 / 0 / 0 |
| car/platform-ecarx | 62 | 0 / 0 / 0 |
| car/platform-geely | 278 | 0 / 0 / 0 |
| car/ui | 150 | 0 / 0 / 0 |
| **总计** | **2404** | **0 / 0 / 0** |

与上阶段相比Geely新增16项；Vehicle Status专项97项，其中平台67项、shared协议23项、bridge3项、源码guard4项。其它模块分别在本轮前组强制复跑，最终组又重编依赖；不能把所有模块说成在同一条最终命令里执行。真实XML汇总保存`vehicle-status-test-summary-20261120.json`；最终构建日志`Temp/opencode/vehicle-status-final-p2-verification.log`。仍有历史警告，无编译／单测失败。

源码／资料清单`vehicle-status-source-manifest-20261120.json`已最后刷新，36项相关源码／测试／API文档摘要；版本与合并Manifest边界有效，五个2244卡片／设置源码和测试摘要保持一致。总接口文档在活动XML被最终测试替换后，主代理再跑独立验证仍24项PASS／exit0：阶段证据快照没有被覆盖，最终交付doc哈希不变。

### 最终不作出的承诺

- 不把24项文档一致性检查、97项专项或2404项本地测试当作实车/iPhone验收。
- 不把Manifest权限声明、框架类存在或接口IDL当成当前`io.dushu.car`已获OEM／系统授权。
- 缺权限／配置／合法状态／可信数据时，相关字段仍省略，不能冒充0公里、正常或白天。
- Twli是车身昼夜量，不是手动大灯物理点亮反馈；未猜5种vendor灯状态枚举、不保证强制iPhone地图切主题。
- 未执行车辆setter，不自动安装／清数据／配对，不修改原地图／踏板／DBPlay-dev或原证书。不提交／推送／发布。
- 没有新APK；历史`AppleCarPlay-1.4.2-375-202611202244.apk`仍不包含本次源码能力，不能用它验证此次接入。

## 最后失败绑定尝试的清理补强与最终2406项结果

复审继续指出，Android 9 `ContextImpl.bindServiceCommon`在调用系统bind前已经登记ServiceDispatcher，因此后端返回false或抛异常也可能要清理；原registry直接删除记录会丢掉责任。主代理独立读取本地SDK Android28源`ContextImpl.java:1658～1682`和`LoadedApk.java:1492～1508`确认调用顺序后：

- registry将“实际进入过后端的自有尝试”也纳入清理，即使false／异常也对该原始Connection安全解绑一次，同时保留原false／异常语义；
- 因owner已关闭而根本没调用后端的请求不解绑；不会解绑不属于此实例的Connection；
- 原一项测试的“失败尝试不unbind”错误预期已更正，新增2项dispatcher已登记后失败／抛异常及未进入后端的对照用例；这不是隐藏测试失败，而是审查暴露原断言缺口后按平台事实修正。

实际运行对应增量编译／测试：

```text
gradlew.bat :car:platform-geely:compileDebugKotlin :car:platform-geely:testDebugUnitTest
  :car:core-bridge:testDebugUnitTest :car:app:compileDebugKotlin
  -PallowRelease=false --no-configuration-cache

> Task :car:platform-geely:compileDebugKotlin
> Task :car:platform-geely:compileDebugUnitTestKotlin
> Task :car:platform-geely:testDebugUnitTest
BUILD SUCCESSFUL in 5s
94 actionable tasks: 5 executed, 89 up-to-date
Exit code: 0
```

本次没有`--rerun-tasks`，App/core-bridge等未变任务为UP-TO-DATE，不能称又强制执行全部。实际变更的Geely源码／单测重新编译并执行；前述其他模块本轮已真跑。

完成后XML再次汇总：**2406 tests，0 failures／errors／skipped**。模块顺序为shared469、api127、core-bridge1310、platform-android8、platform-ecarx62、platform-geely280、ui150；专项99项，其中平台69项，registry13项。`vehicle-status-test-summary-20261120.json`、36项`vehicle-status-source-manifest-20261120.json`均已刷新。最后日志`Temp/opencode/vehicle-status-final-binding-attempt-verification.log`。

最后重新核对历史2244 APK SHA256仍为`7DD6F09B85B926F4E4A3CB6159730A8E6234A3E78BD68B2C6BDF6989BD991F9A`，交付Markdown仍为`98A06B66223C19B3A60F72074B812742190ADAC745A3836BFC5FD09D5F6529EB`。没有覆盖旧APK／资料，也没有新APK或安装记录。
