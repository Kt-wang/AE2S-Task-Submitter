# AE2S-Task-Submitter

贴在 ME 网络上的方块：自动检测网络库存能否全额支付 FTB 任务书里的物品任务，满足就替放置者所在的队伍完成它，可选是否消耗物品。

## 环境

- Minecraft 1.12.2 + Cleanroom
- Applied Energistics 2: Supergiant 1.1.2
- FTB Quests（NovaEng 分支）+ FTB Library / FTB Utilities + ItemFilters
- 需要同时装在客户端与服务端

## 工作方式

方块本身是 ME 网络节点，需要频道。每隔 `scanIntervalTicks` 巡检一次：读取网络的缓存库存，逐个核对物品任务能否被全额支付，够就一次性完成，不够就一直等，**不会先抽一部分**——需要 64 个而网络只有 2 个时，一个都不抽，也不推进度。

是否需要真正抽走物品，以任务自身的设置和机器开关共同决定：

- **消费型任务**：开关开启时抽走所需物品并完成；开关关闭时整条跳过。
- **检测型任务**：无论开关状态都只推进度，从不抽取网络里的任何物品。

任务归属跟随放置者：第一次打开 GUI 会把这台机器绑定到该玩家，之后它只为该玩家所属的任务队伍工作。

同一 ME 网络上只会有一台提交器工作，其余自动停用。占用名额的是坐标最小的那一台，不靠先到先得，因此不会来回抢；占着名额但自己不能工作的机器会在两个巡检周期内让位。

## GUI 状态

- 已连接，正在巡检任务
- 已接入，等待频道或电力
- 未连接到 ME 网络
- 放置者没有所属任务队伍
- 同一网络只能有一台提交器

## 配置

配置文件在 `config/ae2s-task-submitter.cfg`。

| 键 | 默认 | 说明 |
| --- | --- | --- |
| `scanIntervalTicks` | 20 | 两次巡检之间隔多少 tick |
| `defaultAutoConsume` | true | 新放置的机器「自动消耗」开关的初始状态 |
| `repeatCooldownTicks` | 600 | 关闭自动消耗时，可重复任务的冷却 |
| `inventoryIndexTicks` | 200 | 网络物品索引的有效期 |
| `tasksPerScan` | 256 | 一次巡检最多核对多少个任务，列表轮转 |

## 性能

扫描成本跟磁盘容量、槽位数量无关，只跟「不同物品的数量」和「存储单元个数」有关：

- 网络缓存库存被摊平成「物品 → 该物品所有堆」的索引，查一个物品是常数时间；索引只在库存实例变化、物品种数变化或超过 `inventoryIndexTicks` 时重建。
- 任务分组缓存了它能被什么物品支付（含 ItemFilters 过滤器展开），每轮巡检只做几次查表。
- 任务按 `tasksPerScan` 轮转，任务书上万个也只是把一轮摊到几次扫描里。

## 已知限制

- 抽取与写进度之间没有事务：如果缓存库存过时导致只能抽出一部分，已抽出的物品不会退回，任务也不会完成。
- 标记为「仅合成获得」的任务会被跳过。
- 忽略 NBT / 耐久差异的宽松匹配，新出现的变体最多延迟 `inventoryIndexTicks` 才被发现；指定具体物品的任务不受影响。

## 构建

需要 JDK 25

```
.\gradlew.bat build
```

产物在 `build/libs/ae2s_task_submitter-<版本>.jar`。离线也能构建（依赖都已在 Gradle 缓存里）：

```
.\gradlew.bat build --offline
```

格式化走 FormatJ（google-java-format），`build` 会先跑 `formatJavaCheck`；格式不合规时执行：

```
.\gradlew.bat formatJavaApply
```