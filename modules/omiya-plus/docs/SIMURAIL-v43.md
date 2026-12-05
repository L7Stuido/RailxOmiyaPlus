# RailxOmiyaPlus .43 · Simurail 0.1.6 联调记录

## 版本与改动

基线为 SS43 实装的 `1.0.16-astra0925.42`（Git 提交 `d54728b`）。对照 12 月 5 日上游源码与正式发布 JAR，以 JAR 的字节码作为兼容依据。Simurail 为可选依赖，.43 声明支持 `0.1.6+mc1.21.1`。使用 Simurail 0.1.0 的实例可继续使用 .42。

- 曲线图边重取迁至 `api.track.TrackSegment.graphConnection()`。保留正反向图边、端点区块卸载后的重取和斜向渡线曲线缓存的两处端点采样。
- 在方块搜索与图边换段两条路径中，0.1.6 都按图边端点高度减节点实际高度计算直轨偏移。移除旧六参构造注入，让新版八参构造直接接收高度和两个传送门标志。移除直轨重复写 NBT 的注入。
- 保留柔性轨道水平偏移的中心修正、X/Z 搜索边界和子世界范围补偿。逐项校验 `floor/ceil` 的 ordinal 0、2 对应 X、Z。上游搜索已检查候选区块是否加载。
- 在四轴斜向渡线实测中发现，0.1.6 的 `PhysicsBogeyAxle.navigate` 可接受仅有一端相同的候选边。同一岔尖的多条边共用端点，候选顺序会影响结果。对于已有明确路径的 ROP 复式交分，从上游提供的候选中优先选择两端均相符的图边，支持反向。其余情况沿用 Simurail 自身的选择器。

## 测试环境

Windows、Java 21、Minecraft 1.21.1、NeoForge 21.1.248、Create 6.0.10、RailX 0.2.0-build.18、Sable 2.0.6、Simulated 1.3.2、Steam 'n' Rails 0.3.0-beta.2。独立服务端装入 OSP `OmiyaSimurailPlus-vAstra1.0.33-1205.jar` 与新 ROP，站场来自 .42 的测试存档副本。另一个隔离服务端用于验证不装 Simurail 和 OSP 的启动路径。

| 测试输入 | SHA-256 |
| --- | --- |
| Simurail 0.1.6 正式版 | `8ba9f30489645bd6960760b22e4185ada457029ceb0fa78b400bda2b870087ec` |
| OSP 1.0.33-1205 | `6c6d757f4cdc2b3057629097bee3709b48d5cb26f130a6580920e7b57373b1c7` |
| .43 测试版 ROP | `1f38781c8ee96007340f7b54453da2d40e1bc95a83dcc2bec8b3571dd268ce88` |

## 可复核的测试

在仓库根目录运行以下命令，将三个路径换成测试实例中的绝对路径。SS43 联调运行使用本机的 PH 模型资源包和运行时模组。

```powershell
.\gradlew.bat '-Dorg.gradle.jvmargs=-Dfile.encoding=GBK' `
  '-PomiyaSimurailJar=D:/test/mods/simurail-0.1.6+mc1.21.1.jar' `
  '-PomiyaRuntimeMods=D:/test/mods' '-PomiyaPhPack=D:/test/resourcepacks/modeltest_Neo_PH.zip' `
  :omiya-plus:test :omiya-plus:jar
```

`SimurailCompatibilityTest` 从真实 Simurail JAR、Create 类和 ROP 的 Mixin 配置读取 9 个目标，检查实际方法与字段、构造器、指定调用和调用次数。隔离服另用旧存档几何样本验证 7 档高度、正负水平偏移、实际方块搜索、连接区块卸载和离轨边界。旧直轨 NBT 覆盖缺少偏移、已有偏移但无 portal 键两种情况。新版 NBT 覆盖 portal 正反向互换。运行时测试代码只打入测试模组。

| 实车项目 | 验证 |
| --- | --- |
| 高差直轨接曲线 | 两个相连的转向架、四轴，通过两端相差 2 格的竖曲线，上下坡往返 455 tick，经过 6 条图边。逐 tick 检查四轴接触，同时检查坡顶和返回位置的高度。 |
| 直向过岔 | 四轴车在 .42 密集站场副本中驶出道岔并折返，582 tick、4 条图边。 |
| 斜向交叉渡线 | 设置两端 S&R 转辙控制器和计划路径。四轴均进入同一斜向图边，整车驶过另一端道岔，在 Z=51.74 折返并返回 Z=−46.18，全程 662 tick、6 条图边。 |
| 保存与区块重载 | 斜向测试后保存退出。独立 JVM 重启后重新找到同一车体的四根车轴及其图边。移除区块票，第 96 tick 确认区块与 Sable 车体均已卸载，再加载后连续 30 tick 保持接触。 |
| 站台屏蔽门 | 独立服务端通过 76 项运行时检查，覆盖实际放置、服务端编辑、红石、门扇防夹、碰撞和 NBT。 |
| 客户端、可选依赖 | 装入 ROP 与 OSP 的隔离客户端进入世界，转向架、车钩和贯通道编辑器通过 OSP 客户端检查。另一个独立服务端移除 Simurail 和 OSP 后正常启动和保存退出。 |

Gradle 全量测试共 219 项，通过 219 项，跳过 0 项。其中 4 项为 Simurail 兼容测试。四轴试验车由两个原生转向架组成，通过 Simurail 连接接口编组，并在同一 Sable 子世界上安装车架。试验沿轨道切向施加速度，逐 tick 检查原生物理接触。转向架未编组的早期试车曾在岔中分走两路；正式验收使用相连编组。仍待玩家在 SS43 存档副本中手动驾驶常用的多车厢编组，复核司机选路、实际跨维传送门通行和光影下的屏蔽门外观。

## 产物与复现

仓库根目录下的本地产物为 `modules/omiya-plus/build/libs/RailxOmiyaPlus-1.0.16-astra0925.43.jar`。本次服务端、客户端与日志位于 `modules/omiya-plus/build/`。

| 路径 | 内容 |
| --- | --- |
| `v43-checks.log`、`test-results/test/` | Gradle 结果与逐项 XML |
| `v43-with/final-contact.log` | 旧曲线样本、搜索范围、端点缓存、直轨 NBT |
| `v43-with/grade-final.log`、`v43-with/straight-final.log` | 高差与直向道岔 |
| `v43-with/branch-group02.log`、`v43-with/branch-group03.log` | 同一站场测试的修复前后斜向选路 |
| `v43-with/branch-order-final.log` | 交换候选顺序及计划边方向的四种组合，随后用四轴车实际往返 |
| `v43-with/group-final-chunks.log` | 车体 UUID、区块卸载和四轴恢复 |
| `v43-without/final.log`、`v43-client/client/osp-client.log`、`v43-doors/doors.log` | 可选依赖启动、客户端联调和屏蔽门测试 |

在隔离服复测轨道时，用 `-I modules/omiya-plus/tools/simurail-016.init.gradle`、`:omiya-plus:simurailChecksJar` 和三个 Gradle 属性 `omiyaSimurailJar`、`omiyaSableJar`、`omiyaSableCompanionJar` 构建测试模组。第三个属性指向 Sable JAR 内嵌的 companion JAR。将生成的 `build/simurail-checks/rop-simurail-checks.jar` 放进隔离服，使用 JVM 参数 `-Domiya.contactFixture=<contact-fixture.json 绝对路径>` 运行保存样本检查。

实车测试使用专用站场副本。用 `-Domiya.car=true` 启用四轴车，`-Domiya.drive=slope` 创建坡道。直向使用 `-Domiya.drive=drive -DtestLength=87`，斜向使用 `-Domiya.drive=branch -Domiya.place=true`。后两组使用 .42 测试站场原有的复式交分和控制器坐标。测试结束会保存世界和车体 UUID，使用同一工作目录和世界以 `-Domiya.drive=chunks -Domiya.car=true` 启动验证区块重载。
