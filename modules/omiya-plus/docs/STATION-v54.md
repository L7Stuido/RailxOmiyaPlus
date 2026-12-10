# .54 车站牌字库、导入和双面编辑

2026-12-10。包含 [.53 的世界内右栏、双面复制及调色盘](STATION-v53.md)。

## 用法

扳手右击设备。选中要修改的牌面文字或导向牌图块，点击右上「字库导入」。发车标可在「内容」页切换目标到标题、种别、时刻、行先、英文行先、番线／编组或停站／通知。「牌面」页可选机箱表头的静态文字。导向牌可分别选主文和英文。

拖入 TTF、OTF 或 TTC，或点选字库列表。TTC 中的各个字型都会进入列表，首次导入默认选择第一个。点击「应用」保存，或者切回「自动字库」。LED 继续使用点阵绘制。这些设置修改游戏世界中由模组绘制的站牌和电显文字。整张导入的 PNG 已经栅格化，其中的字属于图片内容。

自动中文优先查找 SF Pro SC、SF Pro Text SC、PingFang SC，缺少时使用内置思源黑体 CN。可编辑静态中文默认粗体，可切细体。日文静态文字优先 JNR_Font，缺少时使用内置 BIZ UDP Gothic。固定样张使用原有栅格图，编辑的字段才重新排字。电显默认使用屏幕字形，可逐类覆盖。

实例本地字库目录为 `railxomiyaplus/fonts/`。模组也能识别系统已安装的字体。导入文件保存于当前实例，服务端保存所选字型名称。朋友使用 JAR 内的字库可直接获得相同字体，使用额外字体时每台客户端需具有相同字型。

## 随包字体

- Source Han Sans CN Bold／Light，来自 Adobe Source Han Sans 的简体区域子集，保留原始 OTF。[发布源](https://github.com/adobe-fonts/source-han-sans/tree/release/SubsetOTF/CN)
- BIZ UDPGothic Regular 来自 Google Fonts 的 BIZ UDPGothic 发行目录，保留原始 TTF。[发布源](https://github.com/google/fonts/tree/main/ofl/bizudpgothic)
- 两套字体的 SIL Open Font License 文件随字体保存在 JAR 的 `assets/railxomiyaplus/sign_fonts/`。JNR 和 SF Pro SC 从客户端已提供的字库读取。[JNR 作者使用说明第（3）项](http://travelcecum.xsrv.jp/font.htm) · [Apple 字体许可](https://developer.apple.com/fonts/)

## 实机与安装

使用 Minecraft 1.21.1、NeoForge 21.1.248、RailX build.18。在游戏内通过拖入 TTF 修改静态牌并复制到另一面，通过 OTF 修改发车标行先，通过 TTC 修改导向牌英文并复制整面。演练缺少系统字体时的自动选择，核对内置 BIZ UDPGothic 和思源黑体粗／细。复查 1～5 格牌宽和方形点阵，普通画质重启进同一测试存档，并在启用 Revelation 的隔离 SS43 实例重复测试。单机集成服务端完成验证，独立多人服务器未测。

项目测试 224 项全部通过，零失败、零跳过。[字库选择实机图](station-fonts-v54.jpg)

最终产物 `RailxOmiyaPlus-1.0.16-astra0925.54.jar`。SHA-256 为 `8637830391a3874220d9a0be19d79c908c4a20409226a69f064a53b21e8cf3ec`。SS43 旧 .53 备份在 `omiya-update-backups/station-fonts-v54/`，更早的 .52 在 `omiya-update-backups/station-inspector-v53/`。
