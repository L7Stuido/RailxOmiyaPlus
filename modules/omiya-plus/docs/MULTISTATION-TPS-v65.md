# 多站 TPS 优化首轮（.65）

## 范围

本轮只修改 RailxOmiyaPlus 的服务端路径，基线为 `1.0.16-astra0925.64`，运行目标为 SS43 的 Minecraft 1.21.1、NeoForge 21.1.248、Create 6.0.10 和 RailX 0.2.0-build.18。仓库当前 Gradle 映射仍是 NeoForge 21.1.233，产物的 NeoForge 版本范围从 21.1.233 起，未在本轮改动构建基线。没有修改 Sable、列车模型或正式 SS43 实例。

## 修改

- `TurnoutServer`
  - OmiyaSignals 的 `DispatchManager.switches()` 快照最多每 10 tick 读取一次，并复制为不可变快照。
  - 控制器观察仍每 tick 更新过期时间，但只有节点选择、阻挡边、实际过岔路线或 OS 快照变化时才提升状态 generation。
  - 将相同 generation 下的有效道岔状态预构建一次，玩家只进行距离筛选。玩家位置和 generation 都未变化时跳过重复筛选与包比较。
  - 物理过岔记录、控制器过期清理、256 格状态包范围和样式同步语义保留。
- `BoardEntity.senseGate`
  - 先用门中心 3 格包围盒查询玩家，再执行原有矩阵变换、距离和防夹判定。5 tick 触发周期、红石和开门音效行为保留。
- `DoorServer`
  - 关门防夹仍按每个移动门每 tick查询实体。
  - 复用本次服务器 tick 的 AABB 列表，移除 `stream().map().toList()` 临时对象链。

## 验收

- `./gradlew :modules:omiya-plus:test --no-daemon`
- `./gradlew :modules:omiya-plus:jar --no-daemon`
- 需要在隔离实例中用多站、多人、移动列车场景观察 TPS 和门防夹。当前构建验证不能替代真实客户端与专用服务器的长时间压力测试。
