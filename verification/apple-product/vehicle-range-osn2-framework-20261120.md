# 用户提供OSN2.0：剩余续航的框架实现与单位

## 结论

用户新指定`E:\123pan\Downloads\OSN2.0`后，直接核对该目录中的框架JAR和原厂测试应用，**已经找到从SDK到仪表车辆信号的续航实现，不再只是地图SDK中的常量／通用getter候选**。

- 燃油剩余续航：`ISensor.SENSOR_TYPE_ENDURANCE_MILEAGE_FUEL (0x101800)` → 仪表信号`DstToEmptyIndcdDstToEmpty`。
- 电剩余续航：`ISensor.SENSOR_TYPE_ENDURANCE_MILEAGE_EV (0x101900)` → 仪表信号`DstEstimdToEmptyForDrvgElecIndcdDstToEmpty`。
- 通用续航`0x100800`在这份SDK中直接将上述两条整数信号相加后转float，不能理解为SDK已经做了两路有效性和单位归一。
- 找到了两路独立的距离单位getter；配套`DstUnit`枚举明确`0=km`、`1=miles`。
- 另外确认`IVirtualSensor.TYPE_FUEL_PERCENTAGE=0x404500`确实由同一`ISensor`实现处理，修正前一轮“只看到地图适配器使用、尚未建立SDK对应关系”的证据缺口。

这些是该目录文件的静态事实，不是本车读值成功证明。本轮不调用车辆服务、不修改原APK/JAR／系统身份、不安装、不出包，也不实现A100/A101/A102。

## 输入身份与分析产物

本轮输入根为`E:\123pan\Downloads\OSN2.0`，未将另一份“领克01.03.05专用”卡片包当作此目录原件。下表路径相对该根：

| 文件 | 字节数 | SHA256 |
| --- | ---: | --- |
| `framework/framework/ecarx.jar` | 87073 | `4802009FC6ADEEA7BE234575D3D3A864CBF72581F8FD7022CFE37FBDE88AA9B9` |
| `framework/framework/ecarx.car.jar` | 638555 | `D6285F64CF039A8C2484339ADB439369DBF51354F2D435EE339BEE9D5DEA4E14` |
| `framework/framework/ecarx.adaptapi.jar` | 1299174 | `300A334133C6C44D2AD085C79BB4B44910401F4BAA455F54F6D496E2C2EAF814` |
| `App/App/AdaptApiTestApp/AdaptApiTestApp.apk` | 2368628 | `44030318AFADB4B0BF07BACD1B85DFEB2F534523925A81468A87CAC01533382F` |
| `App/App/CarSignalTestApp/CarSignalTestApp.apk` | 1464108 | `11971D36F745CD118F07D5929CEA29B7FDC5EE25195C0DCF7AB390D0A301EEF1` |
| `App/App/oneOS_CarEnergyAdapter/oneOS_CarEnergyAdapter.apk` | 2955904 | `62F1088B9630BAD6789FC58EBF906DCBA70055B7FD81D3083166B8F151A09774` |

三份eCarX JAR的字节摘要与本工程`car/platform-ecarx/libs/`中对应文件一致，已实际比较，不是仅凭文件名判断。每份包含`classes.dex`，没有普通JVM`.class`条目。不能因为`javap`读不到类就说接口不存在。

这仍不证明用户当前车机安装的框架文件与这份目录相同；实际固件一致性和运行权限需要另验。

**重复类的来源限定：**联合JADX输出出现“Classes with same name are omitted”。本轮另行解析实际DEX class_defs，确认`ecarx.adaptapi.jar`和`ecarx.car.jar`都定义了`CarSignalManager`／`DstUnit`／`ECarXCarPropertyManagerBase`，不是仅有引用；`SensorNew`及`CarImpl`则在所查两个DEX中只由adaptapi定义。为避免联合解码择一来源造成错认，又从**单独的ecarx.car.jar**定点解出上述三个类，三次均exit0/done。单独输出中四个续航／单位ID、四个getter方法体、0=km／1=miles和property-null回0均与报告所引行为一致。整个`CarSignalManager`去注释文本并不完全相等，不能把这次定点一致扩大成两份重复类全量等价或ROM的实际类加载顺序已证实。

临时根`T=C:\Users\17900\AppData\Local\Temp\opencode\osn2-vehicle-range-20261120`：

- `sdk/sources/`：该目录三份JAR的本轮JADX输出；下文SDK路径相对这里。
- `adapt-test/sources/`、`signal-test/sources/`：原厂测试应用本轮部分解码输出。
- `energy/sources/`：能源适配应用部分解码输出，不作为续航实现的核心证据。
- `artifact-inventory.json`：13个定向选定APK/JAR的原件路径、大小、摘要、DEX／资源条目和已见优化侧文件；不是全ROM普查结果。
- `dex/ecarx.adaptapi.dex`：从输入JAR只读提取，SHA256=`890389E746409D25F0BC544C7879695DF059BEA956DBB041B7657C30FCA3290C`。
- `dex/ecarx.car.dex`：SHA256=`3172479983B57ED2C3E35EE55FB0BB0505F394C76AE21E74CDDAD674C2288C0F`。
- `dex-instruction-excerpts.md`：原始DEX反汇编中工厂选型和续航相加指令的定点摘录，保留完整输出的物理行号。
- `range-evidence-checks.json`：9项离线证据一致性检查，非产品单测、非实车验收。
- `dex-class-owners.json`：实际DEX class_defs中的相关类定义归属，避免把type引用当定义。
- `ecarx-car-only/{CarSignalManager,DstUnit,ECarXCarPropertyManagerBase}.java`：单输入解码结果；续航四个ID位于CarSignalManager第604～611行、getter第11418～11431行，DstUnit第7～9行，property-null回0第115～120行。
- `range-duplicate-getter-checks.json`：四个getter方法体定点比较一致，exit0，不是对整个重复类等价性或运行类加载的证明。

## 1. 当前框架实际选用SensorNew

`com/ecarx/xui/adaptapi/car/CarImpl.java`第91～102行：

```text
getSensorManager()
  → new SensorNew(context)
  → 车辆连接就绪时initCarSignalManager(...)
```

DEX反汇编`ecarx.adaptapi-disassembly.txt`物理第447014～447037行确认`new-instance SensorNew`及随后连接初始化。不能因为同包还保留旧`Sensor.java`，就把旧实现的所有分支算成工厂实际选用的能力。

`AbsSensorFunction.java`第338～348行在车辆信号manager初始化后调用`buildSensorFunction()`，即下述映射建立依赖服务连接，不是单纯class加载即可得到车辆数据。

服务入口进一步见`com/ecarx/xui/adaptapi/ECarXCarProxy.java`第59～84行：通过`ServiceManager.getService("ecarxcar_service")`取得`IECarXCar`，建立`ECarXCar`并取`ECarXCar.SIGNAL_SERVICE`的`CarSignalManager`，就绪后通知连接观察者。这是框架代码中的服务入口，不是本轮通过ADB／Binder实际发起的调用。

## 2. 续航属性到车辆信号的映射

来源`com/ecarx/xui/adaptapi/car/sensor/SensorNew.java`：

| SDK传感器 | 实现位置 | 下层输入及转换 |
| --- | --- | --- |
| `0x101800`燃油续航 | 第192～202行 | `SignalId_DstToEmptyIndcdDstToEmpty`；取出的int直接转float。 |
| `0x101900`电续航 | 第203～218行 | `SignalId_DstEstimdToEmptyForDrvgElecIndcdDstToEmpty`；int直接转float；支持状态另依赖`carconfig13`。 |
| `0x100800`通用续航 | 第94～104、1122～1131行 | 两个下层getter相加，`val = signalValueDTE + signalValueBat`。 |

电续航支持状态函数见第1162～1172行：该实现按`carconfig13 == 3`返回active，否则notavailable；这是样本实现的条件，不把数字3擅自命名为用户车辆的确定配置。

总续航相加经DEX指令核对：

```text
invoke-virtual ... CarSignalManager.getDstToEmptyIndcdDstToEmpty:()I
invoke-virtual ... CarSignalManager.getDstEstimdToEmptyForDrvgElecIndcdDstToEmpty:()I
add-int v3, v1, v2
int-to-float v0, v3
```

完整反汇编物理第809719～809734行，方法`SensorNew.lambda$buildSensorFunction$5`，并非JADX自动猜出的求和表达式。

**不能未经核验就照抄总续航求和作为CarPlay Range：**这段函数没有读取两条距离单位，亦未在相加前检查车型、不支持端和具体样本有效性。异常时保留`Float.MIN_VALUE`，不是“真实0公里”。记录厂商现有实现不等于推荐复制其全部处理。

## 3. 下层getter及距离单位已明确

`ecarx/car/hardware/signal/CarSignalManager.java`：

| 信息 | 下层Signal ID（十进制） | getter | 物理行 |
| --- | ---: | --- | --- |
| 电续航显示值 | 31060 | `getDstEstimdToEmptyForDrvgElecIndcdDstToEmpty()` | 11424～11425 |
| 电续航单位 | 31061 | `getDstEstimdToEmptyForDrvgElecIndcdDstUnit()` | 11428～11429 |
| 燃油续航显示值 | 31062 | `getDstToEmptyIndcdDstToEmpty()` | 11432～11433 |
| 燃油续航单位 | 31063 | `getDstToEmptyIndcdDstUnit()` | 11436～11437 |

ID定义见第607～614行。这四个getter实际调用`mMgr.getIntProperty(signalId, 1)`；此处`1`为区域参数，不是续航数值或单位。SDK属性ID、Signal ID和iAP2参数ID是三层命名空间，不可互换。

`ecarx/car/hardware/annotation/DstUnit.java`第10～12、24～32行明确：

```text
km = 0
miles = 1
其它值 → Invalid
```

因此，不能宣称SDK续航天然统一公里；这份`SensorNew`的单路续航转换是原样取值，未见在上述分支读取单位并换算。若将来实现用户表中的Range u16/km，需先读同路单位并验证样本；单位未知时不能默认km，两路单位不同不能直接相加。此轮只确认转换需求，不实现或替用户决定取整／溢出策略。

下层`ecarx/car/hardware/property/ECarXCarPropertyManagerBase.java`第124～148行进一步确认：

```text
getIntProperty → getProperty(Integer.class, prop, area)
               → IECarXCarProperty.getProperty(prop, area)
```

这已经是车辆服务Binder取值路径，不是地图界面文字或导航剩余路程。

## 4. 原厂测试应用也消费这些接口

`adapt-test/sources/ecarx/adaptapi/platform/SensorFragment.java`：

- 第492～494行，将燃油续航1054720、电续航1054976、总续航1050624映射到`MileageFuel`／`MileageEV`／`MileageTotal`。
- 第310～329行，可查询支持性、事件和当前浮点值；第344～349行接收连续值回调并更新显示。
- 第550～560行存在监听注册流程，但测试应用还有其它逻辑和反编译限制；不建议运行它的“全部传感器注册”来替代定向只读核验。
- AAPT实际解出`res/xml/sensor.xml`第267～278行中相应Preference键／标题，避免把仅存在的成员名当作完整UI。

`signal-test/sources/ecarx/geea/platform/api/signal/DIM_Fragment.java`第739～742行在更新路径分别调用上述四个续航／单位getter，说明这里指向的是仪表车辆数据，而不是路线剩余距离。

这些是原厂测试应用的静态消费代码，不是本轮执行记录，更不证明所有车型都支持。

## 5. 油量关系的进一步更正

本轮新增的实现证据弥补上次`vehicle-status-map-sources-audit-20261120.md`的候选边界：

- `IVirtualSensor.java`第23行定义`TYPE_FUEL_PERCENTAGE=4211968 (0x404500)`。
- `SensorNew.java`第323～333行确实通过`SignalId_PercOfFuLvlIndcn`读取该虚拟传感器，输入int直接转float。
- `CarSignalManager.java`第1359、11308～11309行定义／读取该信号，Signal ID为31031。
- `SENSOR_TYPE_FUEL_LEVEL (0x100600)`则在`SensorNew.java`第72～82行走`FuLvlIndcdFuLvlValFromFuTbl`，执行`raw * 0.2 * 1000`，显然不能把它与百分比量直接混用；尚未从本轮单位文档证明最终单位，记录公式而不凭公式替接口补写单位。

所以，**0x404500不只是地图私有常量：本份eCarX SDK的`ISensor`实现也接受这一虚拟传感器**。但“百分比”和“油量”仍是不同属性，不能互相当单位换算后的同值。

低油警告另有实际映射：`SensorNew.java`第566～567行将`FuLvlLoWarn`原始0／1映射为SDK`WARNING_OFF(0x300000)`／`WARNING_ON(0x300001)`；原始Signal ID为31021。它与地图自行按10%触发提醒是不同规则。

## 6. 运行前的明确限制

1. **有权限闸门。**`CarImpl.java`第63～70行先调用`Authority.verifyAuthority(context)`；`utils/Authority.java`第10～19行在鉴权失败时抛`SecurityException("Permission denied")`。`sign/SignVerify.java`使用native`signer_verify`。此轮没有验证`io.dushu.car`是否获准，也没有绕过鉴权、改系统属性或更换原证书。
2. **active不等于实测样本有效。**燃油／总续航映射使用`fixStatus(FunctionStatus.active)`，这不是每次读取都已验证信号质量。
3. **必须识别无效／兜底值。**`AbsSensorFunction.getSensorLatestValue`第429～443行找不到映射返回`Float.MAX_VALUE`；通用续航异常为`Float.MIN_VALUE`；下层`getIntProperty`在property为null时可能返回0；`AbsCarSignal.getSignalValue`异常回退可为`Integer.MIN_VALUE`。不能只按“非负即有效”转换成u16。
4. **回调并非只在变化时触发。**`AbsSensorFunction.java`第97～150行有周期调度，对缓存或函数当前值执行`onSensorValueChanged`。即使SDK回调重复，未来A101仍需独立变化去重和会话停止／断连清理。
5. **并非每个常量均已实现。**本轮实际选用的`SensorNew.buildSensorFunction`未找到`SENSOR_TYPE_WARN_EV_BATTERY_LOW`的映射，不能凭`ISensor`中有常量就声称低动力电警告与燃油警告一样已接通。此负面结果只限该映射类，不排除其它路径或车型实现。
6. **单位字段也需要新鲜度与有效性。**已经找到取值接口和枚举，不等于运行时一直为km；也未取得车机实测数据。
7. **这份目录不是当前固件运行证明。**JAR与工程保留副本相同只能绑定本地输入，下午车机日志和晚上平板仍不混用。本轮不新增任何实车读数或A101成功说法。

## 工具运行与失败如实记录

| 操作 | 实际结果 | 证据边界 |
| --- | --- | --- |
| 本机JADX1.5.3解三份SDK JAR，Android Studio JBR，2线程 | `INFO - done`，exit0，处理526项 | 有些旧／复杂方法带重构警告；关键工厂和求和另用DEX指令核对。 |
| 能源适配APK解码 | `finished with errors, count: 2`，exit1 | 保留部分输出，不称全包解码成功；该应用已见业务主要车速／道路预测，不据文件名冒认为续航源。 |
| AdaptApiTestApp解码 | `finished with errors, count: 4`，exit1 | 仅将已见相关方法和资源作为静态交叉证据。 |
| CarSignalTestApp解码 | `finished with errors, count: 2`，exit1 | 同上；未把解码错误藏成全绿。 |
| SDK DEX提取和Android build-tools36.1.0 dexdump | exit0 | 原件未改；反汇编是静态读取，不执行车服务。 |
| 单独ecarx.car.jar的三类定点解码与续航重复getter比较 | 各exit0；四个getter方法体一致 | 仅限定所核实接口；整个CarSignalManager去注释文本不全等，不谎报全类一致。 |
| `check-range-evidence.cjs` | exit0；9项PASS | 只检查输入摘要与所引静态内容一致，**不是产品编译／单测／实车验收**。 |
| `python --version` | exit1，未安装Python | 未下载安装，改用现有PowerShell ZIP／Node工具。 |
| 执行新建`inventory.ps1` | exit1，Windows脚本执行策略拒绝 | 未改执行策略；随后用正常交互shell中的只读ZIP／哈希命令生成清单，exit0。 |
| 普通Read读取PowerShell重定向的DEX反汇编文本 | 两处被识别为二进制 | 源为UTF-16LE文本，改由Node按实际编码读取并定点输出UTF-8摘录；未重复运行分析来掩盖读取失败。 |

REA用于能源适配APK的静态归档身份／条目清单：

- 主Evidence：`ev_073b54fcacd998938806fede744dfa76b8bb889a3c4ea26d0514ac18c3af7929`。
- inventory Evidence：`ev_a281f89c219167fff916a153a3c21d7e30fa0b032473a7136b73fee8374730e9`。
- 摘要视图：`ev_99dda44627ad76e0ff8daba03552c5bd335296bf5c9b6a46f1f02f8b3fc525a0`。
- 条目覆盖为container-entries complete，656项，未执行目标。限制含大小写折叠命名冲突和ZIP中央目录以外字节不属于条目；清单完整不等于代码语义完整。
- 完整记录已导出`T/rea-artifact-evidence.json`，3 records／1508329 bytes，随后已close_binary。Android REA提供器此前缺少`REA_JADX_MCP_JAR`，本轮没有重复同一失败或修改MCP；SDK／测试应用代码结论来自普通本地JADX和DEX工具，不冒称REA代码Evidence。

后续也为主要SDK输入`framework/framework/ecarx.adaptapi.jar`建立REA归档身份／清单：

- 主Evidence：`ev_3d478ec4aa1b6f872760416493eaa129d37d9938f39349ad7de50877b979c920`。
- inventory：`ev_b8117b61a3e96442d57a40870efe447aeccc330cf54d660a10bff51d173658c3`；摘要视图`ev_f45f729ac6c635f56bf2657a3af131c13f5c11c84e66aa4de8bb50a4ae445cb0`。
- 输入摘要与上述普通文件哈希一致，3个中央目录文件条目，container-entries complete；没有执行或语义解码。
- 两组归档证据完整导出为`T/rea-sdk-and-energy-evidence.json`，6 records／1525241 bytes，随后再次close_binary。REA归档清单不用于冒充方法反编译证据。
- 本范围结束前另保存`T/rea-final-checkpoint.json`并reset_investigation，实际清理6条已保存Evidence、0条Unknown，无保留活动目标。

产品编译／单测：本轮未运行，因为没有生产代码修改或交付请求。没有自动安装、提交或推送。
