# .49 导向牌与发车标修改记录

基线为 .48。2026-12-10 核对 RailX FineHeading 半圈 128 档、OmiyaSignals 0.1.3 的 DispatchSavedData、StationZone、StationTrack、ActiveStationRoute 及 TimetableEntry。ROP 负责牌面和只读适配，OS 管理调度。使用独立 SS43 测试世界验证。

SS43 实际加载的 ShanhaiiOmiyaDashpanels 1.1.156 内嵌 OS 和 RailwayOperations。通过与 OS 网页相同的 snapshot() 取得已发布路径、旧发布版本、运行实例、班次和运营时钟。第一次隔离客户端测试在游戏内发布 1542M 班次，站台及检票口均读到 08:12、東京、2番線，实机扳手改角和服务端回传均通过。另一个实例在无 OS、启用 Revelation 的情况下完成手动模式测试。首轮截图发现原版菜单背景模糊覆盖预览，按用户要求重做为 Axiom 风格的停靠面板。在 Q 盘映射下通过项目测试，避免 Windows Gradle 测试工作进程读取中文类路径异常。

## 使用

在建筑方块栏取出「组合式车站导向牌」「站台发车标」或「检票口发车总览屏」，面向安装位置放置，用机械动力扳手右键牌体中心进入编辑器。放置及扳手微调均为整圈 256 档，每档 1.40625°。支持 1 至 5 格宽、吊挂、壁挂、立柱。大窗口可同时看到模型、条目和属性，小窗口用「牌面」「属性」切换。

导向牌可点选图块，在类型菜单选择箭头、线路、番线、出口、换乘、设施、文字、留白或图案。图块可以跨格，正背面独立。选中图块后把透明 PNG 拖入窗口即可导入。PNG 单边至多 128 像素、文件至多 24 KiB。资源包图案也可输入完整纹理标识。拖入的素材按 SHA-256 随世界保存，由服务端供客户端按需取回。模板保存在游戏目录的 railxomiyaplus/signs/templates。

站台屏选择 OS 车站和股道，检票口总览屏选择车站。分别显示最近两条和六条发车记录。当前版本从车次读取时刻，取终到站为行先，并在下行列出之后至多六个停靠站。营业日按 OS 运营时钟计算，跨午夜保留 24 小时制的延长时刻，下一营业日班次加「翌」。时刻表缺少种别时显示车次号。手动班次可填种别、英文行先和编组数。运动阶段及进路归属用来显示接近、通过、番线变更。实体屏共享车站视图及绘制过的牌面纹理，远处固定语言页。

![导向牌编辑器](guide-editor-v49.png)

![绑定 OS 的站台发车标](departure-editor-v49.png)

## 验证与安装

- 224 项项目测试全部通过，跳过 0 项。使用实际 SS43 模组目录、Simurail 0.1.6 及 modeltest_Neo_PH.zip。
- SS43 隔离客户端采用 Minecraft 1.21.1、NeoForge 21.1.248、Create 6.0.10、RailX build.18。普通画质装 SOD 1.1.156，验证物品放置、扳手打开、图块选择、PNG 导入、角度修改、编辑包校验和存档恢复。无 OS 的实例开启 Revelation-dev-AW-train.zip，验证手动班次与同一套编辑流程。两种画质均从没有 PNG 缓存的游戏目录打开测试世界，从服务端取回同哈希图片。
- 在真实 OS 数据存储中发布 1542M，读取东京行、2 番线，停站栏显示上野和东京，排除通过站浦和。另用两趟真实 OS 运行记录和测试设置的进路阶段验证同时发生的通过与换番线，两屏返回预期结果。该场景覆盖从 OS 到 ROP 的数据读取，实体司机驾驶、联机双人同屏仍需单独验收。
- 1280×720，视距 8 区块，同机位预热 100 tick 后各采 384 帧。12 列 × 10 行牌体，导向牌、站台屏和检票口屏各 40 块，使用重复牌面与手动班次。普通画质空场 P50/P95 为 0.621/0.821 ms，120 块为 0.862/1.289 ms。Revelation 空场为 1.567/3.168 ms，120 块为 2.263/3.638 ms。此次测得的是渲染帧时间，多车站大运行图的服务端耗时尚未压测。
- 构建产物为 build/libs/RailxOmiyaPlus-1.0.16-astra0925.49.jar，已装入 SS43 的 mods。SHA-256 为 `91503592d3c572ae80ec5f7cfc7097339a23ca06f54256a94d61a8a9d3f79492`。原 .48 存放在 SS43 的 omiya-update-backups/passenger-boards-v49。

## 可交给 OS 项目的可选接口提示词

SS43 的时刻、车次、行先和各站停车信息已经接通。若要维护独立的客运种别、英文行先和辆数，请扩展既有 OS 发布流程，沿用同一份班次、运行实例、营业日、股道及运营时钟。在服务端提供 `jp.omiyalab.omiyasignals.api.PassengerDisplays.snapshotV1(MinecraftServer, UUID stationId)`，返回 JSON 字符串。原有仅运行图及已有发布路径应可继续使用。空运行表返回 version=1 和空 calls；没有这项能力时返回 null。

calls 每条记录提供 runId（运行与停靠点的稳定组合标识）、track（当前股道 UUID）、scheduledTrack（计划股道 UUID）、state、order（可排序的绝对计划发车时间）、time、service、destination、english、platform、cars、delayMinutes、via 和 nextDay。未填的文字返回空字符串，未知编组返回 0。通过列车用 pass 或已确认接近时的 passing，停车车次用 scheduled、approaching、boarding、cleared、cancelled，终到用 terminal 或 terminalApproach。每个运行日和循环应有独立记录，列车停稳保留到实际驶离。API 从已发布班次与实际运行快照生成，按车站缓存，以便服务端多个显示屏共享结果。
