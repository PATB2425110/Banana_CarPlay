# 地图／导航组件中的车辆状态数据来源核查

> 后续新增原件证据：用户又指定`E:\123pan\Downloads\OSN2.0`。直接分析其中eCarX框架后，续航已追到仪表Signal及独立单位字段；`0x404500`也已确认是本份SDK实现的`IVirtualSensor.TYPE_FUEL_PERCENTAGE`，不再是“只能在地图适配器中观察到”的候选。下文保留前一阶段的取证范围，涉及这两项的未决状态以后续`vehicle-range-osn2-framework-20261120.md`为准，不应继续声称eCarX不能接受0x404500。其它常量仍须区分声明和实际映射／运行支持。

## 结论与范围

用户要求检查以前保留的反编译文件，并指出地图软件应有剩余续航、油量、日夜状态接口。

**找到了对应的车辆SDK接口及读取／监听代码；地图本体还存在燃油百分比读取和低油提醒的业务路径。不能因为CarPlay尚未实现A101，就断言原车没有这些数据源。**

本轮为本地静态核查，只新增调查记录。没有修改生产源码、原地图APK、踏板或原DBPlay-dev；没有编译产品、运行单测、出包、安装或清理车机数据。当前交付仍为2244包。

区分以下证据层：

1. SDK定义了哪些属性、如何查询和监听：已查到。
2. 保留的地图代码是否有业务调用：燃油百分比有；其它属性的地图消费链尚未全部建立。
3. 用户CX11固件是否支持、Apple CarPlay身份是否有权限、值和变化是否正常：本轮没有实车验证。
4. iPhone是否收到／采用A101：本轮没有实现，也没有此项验收。

晚上小米平板测试不作为车辆传感器可用性依据。下午四批车机日志的A1链路结论仍见`vehicle-status-capability-audit-20261120.md`，不以其缺少A1消息否定车辆SDK。

## 样本身份与路径

下文`T`指`C:\Users\17900\AppData\Local\Temp\opencode`，所有行号为文件物理行号。

| 代号 | 样本 | 身份及限制 |
| --- | --- | --- |
| UI-J | `T\naviserviceui-audit-20261120\sources` | 既有JADX输出。原APK为`E:\123pan\Downloads\领克01.03.05专用_OSN2.0-地图卡片\oneOS_NaviServiceUI\oneOS_NaviServiceUI.apk`，本轮重新计算SHA256=`AAEACA3390970CE56BD8A24FE70746DB60D15563D93E2D6AAA17052D883FFF6E`。解码Manifest为`com.geely.naviserviceui`、1.0.20251121L(d5)/213。 |
| UI-S | `T\cx11-naviserviceui\smali` | 另一份保留的Smali。相关定义、getter和回调与UI-J对应逻辑相符，但本轮没有重新绑定此目录到某个完整原APK摘要，不能仅靠目录名称为当前固件完全同版。 |
| MAP-S | `T\cx11-factory-map\smali*` | 保留的6组DEX反汇编目录；此轮按实际指令定位燃油读取和提醒。完整原APK的身份／与当前安装包一致性本轮未重新建立。 |
| SERVICE-S | `T\OSN2-special-service-code\smali-classes` | 保留的领克导航服务反汇编；配套`manifest-decoded.txt`为`com.geely.naviService`、1.0.20251121L(d5)/213，并声明`android.uid.system`。不能把它的系统身份权限直接归给CarPlay。 |
| SDK | 本工程`car/platform-ecarx/libs/`三份既有JAR | 本轮用现有JADX1.5.3只读提取`com.ecarx.xui.adaptapi.car.sensor.ISensor`，和导航UI中的属性ID交叉核对；不修改JAR、不把厂商JAR新增打包。工程注释记录其来自ROM框架，但尚未以本轮实车文件摘要证明当前固件完全相同。 |

相关本地文件SHA256：

| 文件 | SHA256 |
| --- | --- |
| `car/platform-ecarx/libs/ecarx.jar` | `4802009FC6ADEEA7BE234575D3D3A864CBF72581F8FD7022CFE37FBDE88AA9B9` |
| `car/platform-ecarx/libs/ecarx.car.jar` | `D6285F64CF039A8C2484339ADB439369DBF51354F2D435EE339BEE9D5DEA4E14` |
| `car/platform-ecarx/libs/ecarx.adaptapi.jar` | `300A334133C6C44D2AD085C79BB4B44910401F4BAA455F54F6D496E2C2EAF814` |
| UI-J `com/geely/os/car/GlyCarImpl.java` | `6D67C049A0DE2A068BB79C5E8B1D3E007F1A413BDE59B421E4F2B8680394DFCD` |
| UI-S `com/geely/os/car/GlyCarImpl.smali` | `4075BF046C015E88AF52A173E03DD561065A2662724ADAC185DF1A9763BA357A` |
| MAP-S `smali_classes2/com/autosdk/adapter/factory/geely/base/GeelyDefaultInteractionImpl.smali` | `90140CC1DDBABFDF4A470466048F7B1D504973D041622A06519E1EC4AEFB8A1E` |
| MAP-S 同目录`GeelyDefaultInteractionImpl$SensorChangeListener.smali` | `484D635EFE82EBC364F5A53C98BACDE088D90C52AC48D85D030F2FC3E4F49A50` |

REA Android提供器此前因`REA_JADX_MCP_JAR`未配置不可用；本轮沿用已有普通反编译文件和本地JADX CLI，不把这些结果伪称为新的REA Evidence。

## 一、续航／油量／温度／日夜／警告的具体属性

来源：UI-J `com/geely/os/car/GlyCarPropertyIds.java`第750～889行；UI-S同名Smali第1743～2069行交叉印证。SDK提取文件`T\vehicle-source-sdk-20261120\ISensor.java`第54、62～64、82、91、185、205～206行定义相同ID。

| 信息 | SDK属性名 | 十六进制ID | 十进制ID | 已确认的证据边界 |
| --- | --- | --- | --- | --- |
| 通用剩余续航 | `SENSOR_TYPE_ENDURANCE_MILEAGE` | `0x100800` | 1050624 | 有属性和连续值读取路径；未确认本车支持及原始单位。 |
| 燃油剩余续航 | `SENSOR_TYPE_ENDURANCE_MILEAGE_FUEL` | `0x101800` | 1054720 | 同上；不能未经核实与EV续航相加。 |
| 纯电剩余续航 | `SENSOR_TYPE_ENDURANCE_MILEAGE_EV` | `0x101900` | 1054976 | 同上；须按动力类型与支持情况选择。 |
| 燃油量 | `SENSOR_TYPE_FUEL_LEVEL` | `0x100600` | 1050112 | 有属性和连续值读取路径；不能仅凭名称决定是升、百分比或另一标度。 |
| 车外环境温度 | `SENSOR_TYPE_TEMPERATURE_AMBIENT` | `0x100b00` | 1051392 | 有属性和连续值读取路径；须核实单位、无效值和精度。 |
| 日夜状态 | `SENSOR_TYPE_DAY_NIGHT` | `0x201000` | 2101248 | 有事件读取路径及明确日／夜／未知枚举。 |
| 光线日夜状态 | `SENSOR_TYPE_LIGHT` | `0x200f00` | 2100992 | 对应`LightSensorState_DAY/NIGHT/UNKNOWN`，不是已证明的物理大灯开关。 |
| 低燃油警告 | `SENSOR_TYPE_WARN_FUEL_RED` | `0x300100` | 3145984 | 有事件读取路径；具体警告状态编码须核实。 |
| 低动力电量警告 | `SENSOR_TYPE_WARN_EV_BATTERY_LOW` | `0x300200` | 3146240 | 同上；不使用iPhone或Android主机电量替代。 |

燃油量不同于`SENSOR_TYPE_ENGINE_OIL_LEVEL/PERC`，后两者为发动机机油相关属性，不能混用。

### 已知枚举不是0／1

UI-J `GlyCarPropertyValue.java`：

- 第293～295行：`DAY_NIGHT_MODE_DAY=2101249 (0x201001)`、`NIGHT=2101250 (0x201002)`、`UNKNOWN=-1`。
- 第496～498行：`LightSensorState_DAY=2100993 (0x200f01)`、`NIGHT=2100994 (0x200f02)`、`UNKNOWN=-1`。
- 第877～880行：通用`WARNING_OFF=0x300000`、`WARNING_ON=0x300001`、`WARNING_LEVEL_1=0x300002`、`WARNING_LEVEL_2=0x300003`。存在这些常量，不等于已证明两种能量警告在本车均使用完全相同编码。

UI-S `GlyCarPropertyValue.smali`第583～587、989～993、1751～1757行可交叉核对。不能把上述大整数直接截成iAP2的u8，或把任意非0值一律解释为夜间／低油。

## 二、不是只有常量：有取值与回调实现

UI-J `GlyCarImpl.java`第105～124行可见：

```text
Car.create(context)
  ├─ getSensorManager() → ISensor
  ├─ getICarFunction()
  └─ getCarInfoManager()
```

对于标注`type=3`的传感器属性，UI-S `GlyCarImpl.smali`：

- 第1386～1492行：`getFloatProperty(II)`调用`ISensor.getSensorLatestValue(I)F`，没有在包装层进行单位转换。
- 第1515～1621行：`getIntProperty(II)`调用`ISensor.getSensorEvent(I)I`。
- 第1644～1702行：支持性查询调用`ISensor.isSensorSupported(I)`，包装层将`FunctionStatus.ordinal()`返回；不是一个可以任意硬编码为true的布尔值。
- 第1056～1140、1831～1899行：全属性及指定属性注册路径调用`ISensor.registerListener(...)`。
- `GlyCarImpl$5.smali`第46～125行：`onSensorEventChanged`／`onSensorValueChanged`将事件／浮点值送往包装层回调。

SDK `ISensor.java`第221～253行也直接声明：

```text
float getSensorLatestValue(int)
int getSensorEvent(int)
FunctionStatus isSensorSupported(int)
boolean registerListener(ISensorListener, int)
boolean registerListener(ISensorListener, int, int)
void unregisterListener(ISensorListener)
```

因此已有“当前值读取＋变化回调”的SDK级候选链路，不需要从地图截图识别数值。不过本轮没有证明某次导航运行已经对上述每个属性发起了读取或监听。UI自身业务代码中已见`Utils.carTypeIsOil()`读取车型，不能据此扩大为UI已读取全部续航／温度。

## 三、地图本体确有燃油读取和低油提醒业务

MAP-S以下路径均相对`smali_classes2/com/autosdk/adapter/`：

1. `factory/geely/base/GeelyDefaultInteractionImpl.smali`第2398～2453行：
   `AdaptApiInteraction.getCar(context)`取得`ICarAdapter`，再取`ISensorAdapter`，并设置就绪监听。
2. 同文件第1526～1762行`getIntValue(I)`中的`0x3b0a`分支：
   检查传感器`0x404500`支持性，再调用`getSensorLatestValue(0x404500)`。日志名明确为`TYPE_FUEL_PERCENTAGE`；当`0 < value <= 10`时返回提醒类型`7`，不可用时返回`-1`。
3. 同文件第3445～3476行：
   为`0x404500`注册变化监听。旁边的日志文字写`SENSOR_TYPE_WARN_FUEL_RED`，但实际参数和浮点回调是燃油百分比，不应只照日志名解释成原始低油警告事件。
4. `GeelyDefaultInteractionImpl$SensorChangeListener.smali`第131～184行：
   `onSensorValueChanged`匹配`0x404500`，同样按`0 < value <= 10`调用`notifyOilRemind(7)`。
5. `external/DefaultInteractionImpl.smali`第1774～1800行及`DefaultInteractionImpl$2.smali`第52～118行：
   提醒进入任务队列后分发给`ICarStatusChangeCallBack.onFuelStatusChange(int)`。这条路径不只是资源名或空getter。

**两套接口ID不可混用：**

- 导航UI／eCarX `ISensor`的燃油量是`0x100600`。
- 地图`ISensorAdapter`消费的是`0x404500`燃油百分比。

本轮未建立这两个量的底层映射／换算关系，也未展开地图适配器在当前ROM上的完整实现。不能把`0x404500`直接传给eCarX `ISensor`，或把地图自己的10%提醒门槛未经确认当成车辆仪表警告规则。静态调用存在亦不证明本车当时执行成功。

## 四、日夜接口与“大灯”名称陷阱

MAP-S `GeelyDefaultInteractionImpl.smali`第1555～1658行，`getIntValue(0x4a38)`日志标记`GET_HEAD_LAMPS_ON`，实际取得：

```text
context.getResources().getConfiguration().uiMode
  → isLightMode(uiMode)
  → 日间0／非日间1
```

`isLightMode`见第368～437行。这个地图接口返回的是系统配置派生结果，不是此处代码直接查询了大灯硬件；系统配置是否由原车灯光驱动，仍需另证。地图发送`EXTRA_DAY_NIGHT_MODE`或调用`setDayNightMode`也只能证明主题相关流程，不能单独证明车辆输入来源。

相比之下，SDK中的`SENSOR_TYPE_DAY_NIGHT`、`SENSOR_TYPE_LIGHT`具备明确的车辆传感接口候选；应先核实支持状态、实际返回枚举和与大灯／环境的关系，不能用CarPlay自己的深色设置伪造车辆夜间状态。`SETTING_FUNC_LAMP_EXTERIOR_LIGHT_CONTROL`描述灯光控制模式，自动模式本身也不等于实际灯已点亮。

## 五、地图服务声明和占位值不能直接当数据源

SERVICE-S `com/baidu/naviauto/imaplbs/system/ISystemDataAPI.smali`第39、62、84、95、106、139行定义`getDriveDistance()`、`getLightStatus()`、`getRechargeDistance()`、`getRemainCharge()`、`getRemainOil()`和`onSystemDataChange(...)`。

但：

- `api/MapAutoService.smali`第2474～2480行的`provideSystemData(ISystemDataAPI)`只保存外部provider。
- `SystemDataMapService$1.smali`第1178～1303行的`getRemainOil()`仅委派provider；provider缺失或结果为null时返回`SystemResult.unUse("")`。
- 在SERVICE-S已保留Smali中搜索`provideSystemData`调用和`ISystemDataAPI`的直接实现，未找到接入者；此为目录内有界负面结果，不排除其它包、系统实现、继承或动态提供方。
- `com/geely/map/mapsdk/model/GuidingInfoModel30407Impl.smali`第757～763行的`getRemainOil()D`直接返回`-1.0`，不是燃油传感器。
- `ILightInfo.getLightStatus()`在导航路口灯信息转换中出现，不得不加区分地当成车头灯。

所以，优先线索是有实际SDK getter／callback的车辆适配层，和地图已有的燃油读取链，而不是任意叫`RemainOil`或`LightStatus`的方法。

## 六、接入前必须保留的坑和未决项

- **未知不能填0：**UI-S getter在manager为空／属性类型未识别时可返回0（第1478～1479、1607～1608行）。必须把连接、支持状态和样本有效性与数值分开；0可能是真实温度／空油箱，也可能是包装层兜底。
- **单位仍未定案：**本轮所见`ISensor`接口未携带单位说明。续航km／mi、温度℃／℉、燃油升／百分比以及SDK无效哨兵不能仅靠名称推定。UI另有温度单位设置定义，也不能证明传感器自动跟随显示单位。
- **不要整体照搬包装类：**`registerCarEventCallback`会注册全部属性。`registerSingleCarEventCallback`在UI-J第418～429行和UI-S第1889～1899行实际使用`sensorListener`，却将callback加入`mSingleCallbacks`；注销则操作`singleSensorListener`。静态上可见监听器／回调集合不匹配风险，不能声称指定属性订阅已经可靠。SDK可直接按需注册少量属性，生命周期仍需独立验证。
- **注册参数5不是5Hz：**新提取SDK第13～19行明确`RATE_SLOWEST=5`，不要把枚举值当更新频率。
- **不要复制可疑注解：**例如UI包装层把`SENSOR_TYPE_EV_BATTERY_LEVEL`标为`type=2`；不能因字段名相似就盲用其路由类型。应与SDK和实际设备行为核对。
- **身份与权限不同：**原导航服务有系统身份声明，CarPlay仍需保持原`io.dushu.car`与证书；不得为获取车况擅自修改原应用、系统配置或签名。
- **两层订阅不同：**车辆SDK监听并不等于iPhone A100订阅；本轮没有实现A100字段选择、首次A101、变化去重或A102／断连清理。

## 核查结果清单

| 问题 | 状态 |
| --- | --- |
| 原地图／导航组件是否有续航、燃油量、温度、日夜、能量警告SDK接口？ | 已回答：有具体ID、getter和listener接口。 |
| 地图是否有实际燃油数据消费代码？ | 已回答：有百分比读取、监听、低油提醒调用路径；运行成功未验证。 |
| “大灯开启”地图API是否可直接等同车辆大灯？ | 已回答：所查基类读取uiMode，不能直接等同。 |
| 所有相关属性在地图中的完整业务消费链？ | 部分回答：未逐项建立，续航／温度尤其不能宣称已见实际消费。 |
| 用户CX11可否读到，值、单位、更新及权限是否可靠？ | 未解决：需要真实车机只读核验，不能用晚上平板代替。 |
| 当前CarPlay是否已向iPhone上报这些值？ | 已回答：没有，本轮未实施。 |

## 工具输出与失败记录

普通本地JADX1.5.3，使用Android Studio自带JBR，本轮对三份既有JAR选取`com.ecarx.xui.adaptapi.car.sensor.ISensor`：

```text
INFO  - loading ...
INFO  - Saving class 'com.ecarx.xui.adaptapi.car.sensor.ISensor' to file 'C:\Users\17900\AppData\Local\Temp\opencode\vehicle-source-sdk-20261120\ISensor.java'
INFO  - done
Exit code: 0
```

输出文件SHA256=`AEB3F525FBF4CDEC0E336C5E927FE493C2BF2643097B39C2FD2422A06971EAFD`。这是解码成功，不是实车读数／编译／单测成功。

初始`javap`不在PATH退出1；改绝对JBR路径后`javap`仍找不到普通JVM class，不能当成SDK类不存在（JAR包含DEX）。另一次未显式选择JBR的JADX帮助调用落到旧Java8，报class55／runtime52不兼容并退出1。随后仅在该shell进程设置`JAVA_HOME`为既有JBR，帮助和上述定点解码退出0；没有安装Java或改系统环境。上述工具失败不计产品测试失败，也不掩盖为一次全绿。
