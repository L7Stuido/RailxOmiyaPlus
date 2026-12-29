# RailxOmiyaPlus

本页源码对应 [SS43 1.0.16-astra0925.71 测试版](https://github.com/L7Stuido/RailxOmiyaPlus/releases/tag/v1.0.16-astra0925.71)。车辆字段、示例和跨模组调用可在[旺宫车辆接口索引](https://github.com/L7Stuido/OmiyaVehicle)查阅。自有代码采用 [GPL-3.0-only](LICENSE)，[许可范围与第三方声明](LICENSING.md)。

[English](README.md) · [下载发布包](https://github.com/L7Stuido/RailxOmiyaPlus/releases/latest)

RailxOmiyaPlus 是 Minecraft Java 版机械动力（Create）与 RailX 的铁路附属模组。它提供柔性轨道精调、可转辙的道岔，以及能沿曲线布置的站台和屏蔽门。

## 游戏内功能

- 使用机械动力扳手调整轨道坡度、超高、高度及 X/Z 偏移。
- 道岔与复式交分支持活动尖轨、辙叉、护轨和转辙机。手持扳手，按住 Ctrl 右击道岔端点即可打开北向平面图，调整护轨两端或转辙机的位置。
- 屏蔽门支持红石控制、独立门扇动画、防夹和 Blockbench 模型导入。
- .44 测试版支持在原站台边内侧添加自定义站台面，并独立铺设曲线雨棚、多角度直楼梯及扶梯。雨棚中命名为 `灯管_01` 的部件会发光并照亮站台。扳手可打开 3D 模型预览，服务器向其他玩家同步模型。[下载 .44](https://github.com/L7Stuido/RailxOmiyaPlus/releases/tag/1.0.16-astra0925.44) · [操作、建模与实测](modules/omiya-plus/docs/STATION-v44.md)
- 普通轨道和道岔可分别设置细节显示距离。道岔使用 VBO 缓存停稳的几何，并按分块进行视锥剔除。在道岔客户端设置里，立体扣件默认显示到 40 格，轨座表面默认显示到 80 格。站台支持与 Distant Horizons 联动。

[.47 玻璃扶梯、车站材质及 SS43 屏蔽门](modules/omiya-plus/docs/STATION-v47.md)

[.46 设施节点、立体物品及 Revelation 阴影实机对照](modules/omiya-plus/docs/STATION-v46.md)

[.45 设施铺设、扶梯输送与雨棚挡雨](modules/omiya-plus/docs/STATION-v45.md)

## 安装

使用 Minecraft **1.21.1**、Java **21**、NeoForge **21.1**、Create **6.0.10** 和官方 **RailX 0.2.0 build18**。客户端和服务端安装相同版本的附属 JAR，并安装 RailX 与 Create 对应的依赖。

Simurail 是可选依赖。[.43 测试版](https://github.com/L7Stuido/RailxOmiyaPlus/releases/tag/1.0.16-astra0925.43) 支持 **Simurail 0.1.6+mc1.21.1**，已与 OmiyaSimurailPlus 1.0.33-1205 联调。使用 Simurail 0.1.0 的实例请使用 [.42](https://github.com/L7Stuido/RailxOmiyaPlus/releases/tag/1.0.16-astra0925.42)。[测试记录](modules/omiya-plus/docs/SIMURAIL-v43.md)

## 从源码构建

将官方 RailX JAR 放到仓库的 `libs/railx-0.2.0-build.18.jar`。在 Windows 上从仓库根目录运行：

```powershell
.\gradlew.bat :omiya-plus:test :omiya-plus:jar
```

Linux 或 macOS 使用 `./gradlew`。生成的 JAR 位于 `modules/omiya-plus/build/libs/`。也可以通过 `-PrailxOfficialJar=路径` 指向已有的官方 JAR。部分集成检查需要本地的可选模组或 PH 资源包。

在本次测试的中文 Windows 环境下，如果仓库位于中文路径且 Gradle 提示找不到已编译的测试类，可在上述 PowerShell 命令末尾加上 `'-Dorg.gradle.jvmargs=-Dfile.encoding=GBK'`。已用该参数验证中文路径构建。

[道岔渲染性能实测（.42）](modules/omiya-plus/docs/RENDER-v42.md) · [屏蔽门采光（.41）](modules/omiya-plus/docs/RENDER-v41.md)
