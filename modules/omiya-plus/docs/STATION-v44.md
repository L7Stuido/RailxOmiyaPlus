# .44 车站设施、模型和雨棚照明

`1.0.16-astra0925.44` 基于 .43，沿用 RailX build18 和可选的 Simurail 0.1.6 适配。新增的三种设施各有铺设器。客户端和服务端安装同一版测试 JAR。

## 在游戏里铺设

- **雨棚**可以独立于站台铺设。用雨棚铺设器依次右击起点和终点的地面或站台上表面。点击时的朝向决定两端切线。选定起点后，绿色中心线和蓝色边线随指向更新。潜行右击取消起点。
- **楼梯和扶梯**连接两个不同标高的楼面。两点间铺设直段，使用与站台相同的 128 条水平轴线，档距 1.40625°。支持先点高处或低处。两者都有玩家碰撞，扶梯默认上行。用机械动力扳手右击起点控制器切换上下行并应用。控制器收到红石信号时停机，断电后恢复。
- **站台面**沿原有站台连接向站内扩展。按住 Alt 用扳手右击站台节点，选中要编辑的连接并导入模型。端点、临轨站台边和屏蔽门继续使用原有的站台几何。面板宽度取模型 X 方向尺寸，支持 0.25 至 8 格。
- **选模**时用扳手右击设施起点控制器，可以拖入 `.bbmodel` 或用文件选择器导入。在 3D 预览区拖动旋转、滚轮缩放，点击“应用”保存。模型随存档保存在服务器端，其他玩家首次需要时按内容哈希下载并缓存。

## 制作模型与标记雨棚灯

[日铁风格雨棚](../models/station/jp_station_canopy.bbmodel) · [楼梯](../models/station/jp_station_stairs.bbmodel) · [扶梯](../models/station/jp_station_escalator.bbmodel)

三份 Blockbench 模板以局部 +Z 为前进或上楼方向，贴图是内嵌 PNG，标准面使用每格 16 像素的 UV。雨棚以 4 格柱跨为一个重复单元。标准梯段水平投影 4 格、上升 2 格，组名 `lower_landing` 和 `upper_landing` 分别对应首尾平台，`steps` 用于近距离扶梯踏步动画。楼梯和扶梯模型根节点可设置数字字段 `omiya_walk_width`，单位为格，范围为 0.4 至 12，表示可行走面的总宽。

将雨棚中需要发光的元素命名为 `灯管_01`、`ライト_01` 或 `tube_light_01`。在父组命名也会作用到该组的子元素。中文匹配“灯”“燈”“照明”，英文识别独立词 `lamp`、`light`、`lights`、`lighting`、`emissive`、`fluorescent`。模板把发光的扩散罩和金属外壳拆成独立元素，外壳放在无灯标记的组内。

标记部件以自发光材质绘制。每个重复单元沿曲线变形后，服务端在发光元素中心对应的空格放置不可见的 15 级方块光，普通画面和光影都能照亮周围。多个雨棚照到同一格时共同持有该光源。换模或拆除会更新光源，已占据灯位的实心方块会保留。

![Revelation 夜间同机位实测，左侧移除灯管关键词，右侧使用带灯模板](station-canopy-light-v44.jpg)

## 实机验收与修改记录

- 在隔离实例使用 Minecraft 1.21.1、NeoForge 21.1.248、Create 6.0.10、RailX 0.2.0-build.18、Sable 2.0.6、Simurail 0.1.6、OSP 1.0.33-1205。Gradle 共执行 219 项测试，全部通过。
- 游戏实测覆盖两端铺设、128 轴线、曲线站台内侧碰撞、斜向楼梯承托、扶梯上下行及红石停机、设施几何保存。两个渲染模式下测得灯位方块光 15 级，正下方两格为 13 级。拆除重叠雨棚中的一组后同格继续亮，更换最后一组为无灯模型后回到 0 级。夜间对照图使用 Revelation-dev-AW-train，两张原图使用相同的模型几何、时间和机位。
- 在独立专服上，第一客户端打开扳手编辑器、拖入模型并应用。服务器保存并重启后，第二个空缓存客户端取得相同模型。两端记录的 SHA-256 均为 `15e56fcce77f1213822ef24cefc61578b35261596d253a7efebbc2eed24f9168`。

### 密集站场帧时间

RTX 5070 Ti，1280 × 720，8 区块视距。隔离场景共 96 组设施，雨棚、楼梯和扶梯各 32 组。每个机位在预热后采样 240 帧，记录相邻渲染帧结束的时间间隔，单位为毫秒。首次进入另外记录最初 240 帧。数值包含场景内其他渲染开销。

| 场景 | 普通 P50 / P95 | Revelation P50 / P95 |
| --- | ---: | ---: |
| 面向站场 | 0.769 / 0.920 | 2.083 / 2.581 |
| 转身背向站场 | 0.417 / 0.707 | 1.151 / 1.999 |
| 再次转回站场 | 0.746 / 0.900 | 1.930 / 2.833 |
| 拆除设施后 | 0.335 / 0.484 | 1.099 / 2.001 |

分区 VBO、视锥剔除和后台几何生成用于静态模型。近处扶梯单独绘制运动踏步。客户端配置 `railxomiyaplus-platforms-client.toml` 中的 `rendering.station_facility_lod` 默认 48 格，可调 8 至 256 格。转身再转回时，两个模式均未重复上传设施 VBO。首次进入仍有长帧，普通模式 P95 为 5.882 ms、最长 74.261 ms，Revelation P95 为 10.671 ms、最长 89.494 ms。

本地构建产物为 `build/libs/RailxOmiyaPlus-1.0.16-astra0925.44.jar`，SHA-256 为 `4ba4e32c1a831d038572b57cc9e32b7c922527211764f07de227b10c706f027e`。测试模组和 Gradle 入口见 [station-bench](../tools/station-bench) 和 [station-bench.init.gradle](../tools/station-bench.init.gradle)。本地构建目录保留了以下验收记录。

| 项目 | 相对模块目录的路径 |
| --- | --- |
| 构建、测试 | `build/v44-checks.log`、`build/test-results/test/` |
| 普通与光影性能及光照生命周期 | `build/v44-plain/client/station-client.log`、`build/v44-revelation/client/station-client.log` |
| 夜间对照原图 | `build/v44-revelation/client/screenshots/canopy-off.png`、`canopy-on.png` |
| 专服模型上传与下载 | `build/v44-final-writer/client/station-client.log`、`build/v44-final-reader/client/station-client.log` |
