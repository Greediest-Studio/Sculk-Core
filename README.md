# Sculk Core 1.0.0

Minecraft 1.12.2 / Forge，依赖 Farmer's Future Delight **1.7.2+**。
Core 不依赖 ASL 或 GeckoLib；ASL 依赖 Core，并继续依赖 GeckoLib。

## 维度与高度

Core 是唯一注册者，Forge 维度名称为 **`sculk_world`**，API 标识为
`sculk_core:sculk_world`。1.12.2 的存档和网络仍使用数值维度 ID，默认 `737`。
ASL 不再注册另一套维度或生成器，而是向 Core 注册群系和内容贡献。

`config/sculk_core.cfg`：

```text
world {
    B:legacyHeightMode=false
    I:sculkDimensionId=737
}
```

| legacyHeightMode | 实际方块 Y | 海平面 / 渲染地平线 | 地形坐标 |
| --- | --- | --- | --- |
| false | -64～319 | 65 | 原始噪声坐标 |
| true | 0～255 | 129 | 原始坐标整体 +64 |

兼容模式不压缩地形；源坐标 192～319 的部分超出容积限制，被裁去。
服务端与客户端应使用相同高度配置。首次生成 Core 配置时，会只读导入旧
`sculks_of_arda.cfg` 的维度 ID 与高度模式；之后以 Core 配置为准。
旧 AS 传送门方块、维度目录 `DIM737` 和待生成队列名称保留，避免丢失引用。
新海平面与新增地下铺层只影响新生成地形，已有区块不会搬移或重建。
旧区块中原来由 FFD 写入的主世界地下群系元数据会单独迁移，不修改其方块。

## 地表与地下的两个群系层

* `SURFACE`：标准二维群系图，保存在原版 Chunk 的 biome array 中。
  `World.getBiome` 和普通群系地图查询仍指向该层。
* `UNDERGROUND`：使用 FFD 的 4×4×4 群系单元、调色板、NBT、客户端同步
  与现代群系缩放查询。地下选择同时采样水平与垂直气候参数，多个附属可各自注册。
* 地下层上界为 `min(源海平面 - 8, 原始地表高度 - 12)`；低于此界才进入地下层。
  源海平面固定 65，兼容模式所有位置加 64。此规则避免把露天低谷直接当成地下。
  FFD 的群系缩放会使群系边界有自然变化。
* 刷怪使用立体群系查询；AS 氛围粒子也使用客户端收到的立体群系。
  没有附属时 Core 提供中性幽匿群系，仍可用 `/sculk_world` 进入。

ASL 原有八种群系全部注册在地表层，新增
`sculks_of_arda:sculk_caverns`（幽匿洞窟）注册在地下层。
洞窟使用深层麻粒岩、幽匿菌土、幽匿晶体及深层蘑菇，并有 AS 生物刷怪表。
洞穴铺层、晶体与蘑菇在区块发布前生成，不依赖延迟植被队列。
它只处理属于 AS 地下群系的位置，为其他地下附属保留自己的铺层空间。

## 附属接入

在 Forge 注册事件中注册自己的 `Biome`，在 `preInit/init` 注册贡献和气候条目。
必须在 FFD 的 `loadComplete` / `VerticalBiomeRegistrationEvent` 前完成群系注册；
Core 会为所有地下条目注册对应的 FFD 立体群系定义，附属不需要重复注册。

```java
ResourceLocation owner = new ResourceLocation("my_addon", "world");
SculkWorldgenRegistry.register(owner, MyContribution::new);
JsonObject climate = new JsonObject();
for (String axis : new String[] {
    "temperature", "humidity", "continentalness", "erosion", "depth", "weirdness", "offset"
}) climate.addProperty(axis, 0);
SculkWorldgenRegistry.registerBiome(owner, MY_CAVE_BIOME, climate,
    SculkWorldgenRegistry.Layer.UNDERGROUND);
```

气候轴可以用一个数字或 `[最小值, 最大值]`，offset 为标量。
两层分别选择距离最近的候选，避免地下模组与地表模组争抢同一张群系图。
同层不同附属应合理分配气候区间；Core 不会自动猜测它们之间的权重。

`WorldgenContribution` 提供密度调整、地表铺层、洞穴铺层、结构、装饰、刷怪等钩子。
`surface` 在洞穴雕刻前运行；`underground` 在雕刻后、区块安装和发布前运行。
`SculkTerrainBuffer` 的 Y 始终是源坐标；World/BlockPos 的 Y 是实际世界坐标，
使用 `SculkHeight.toWorldY/toSourceY` 换算。
钩子应检查对应位置的群系归属，不应无条件铺满整个维度。
生成阶段可用 `SculkBiomeProvider.biomeAtSource`；运行时使用
`SculkVerticalBiomes.biomeAt(world, pos)`，兼容客户端已同步数据。
Core 复用 FFD 存储和同步，仅在自己的世界中替换其群系采样边界，不修改 FFD 源码。

`SculkPortals.activate(world, pos)` 提供共同的强化深板岩框架入口。
`SculkPortals.transfer` 保存返回维度，因此支持从 FFD 深洞进入再返回。
客户端的 `CoreSky.register` 可注册按群系选择的天空渲染器。

## 材料和配方共用

`SculkMaterials.register(semanticId, oreName, providerId, stack)` 显式登记等价材料；
`ingredient` 返回矿物词典原料，`output` 返回选定提供方的副本，
`prefer` 可在注册冻结前指定输出提供方。
ASL 已登记 `sculk_core:sculkerite_ingot`、`sculk_core:sculk_crystal`、
`sculk_core:sculked_emerald`，对应既有矿物词典组。
附属可以用这些统一原料和输出编写共享配方。
Core 不会仅凭类似名称合并物品，不会擅自删除 AS 物品或强制改写其他模组的配方。
AS 的机器、机器配方和 JEI 分类仍由 ASL 负责。

## 拆分范围与参考

Core 拥有：维度注册、公共高度策略与 FFD 桥接、密度噪声、含水层、群系源、
基础区块生成、装饰调度、传送门框架与传送、天空分发及公共材料 API。
ASL 保留：方块和物品、生物与动画、原有群系内容、特色地表规则、植被、矿石、
建筑模板和结构、生物群系氛围、天空美术以及机器配方。

对照的 [DeeperAndDarker](https://github.com/KyaniteMods/DeeperAndDarker) 参考为 `fabric-1.20.x-2.0.0s`，提交
`4a7ed88290f02dec11a98867b1f1ef7ef7924e1e`：Otherside 使用自己的多噪声群系、
地下空间、顶底边界、结构与传送门规则。这里借鉴其“共用入口与不同地下内容”
的架构需求，并没有移植 D&D 本体，也没有复制其 AGPL 源码或美术资源。
Core 的生成器代码从本项目现有 ASL 实现拆出，沿用本项目许可证。

## 构建和验证

本仓库是独立 Git 仓库和 Gradle 工程，源码、资源与测试均由本仓库维护。
构建使用 Java 25 运行 Gradle，自动获取 Java 8 编译工具链，发布 Java 8 字节码。

```powershell
.\gradlew.bat '-PffdJar=D:/path/to/farmers-future-delight-1.7.2.jar' build
```

发布文件为 `build/libs/sculk_core-1.0.0.jar`，另有开发 JAR 与源码 JAR。
Core 编译和运行只依赖 Forge/FFD，不需要 ASL 源码、ASL 仓库或 GeckoLib。
实际游戏安装发布 JAR，不安装 `-dev`、`-sources`。

ASL 在自己的仓库中通过 `-PsculkCoreJar=/path/to/sculk_core-1.0.0.jar` 引用本产物，
不包含 Core 源码，也不会触发 Core 构建。修改 Core 后，先重新构建 Core，再构建 ASL。
保持两个仓库为同级的 `Sculk-Core` 与 `Arda-s-Sculks-Legacy` 时，ASL 会默认读取上述发布路径。

隔离服务端回归（所有命令仍需 `-PffdJar=...`）：

```powershell
# Core 单独运行
.\gradlew.bat '-PffdJar=...' -PcoreSmoke runServer
# 兼容高度、模拟独立地表/地下附属和旧配置迁移
.\gradlew.bat '-PffdJar=...' -PcoreSmoke -PcoreLayerSmoke -PlegacyHeightMode=true runServer
# 可选：使用 ASL 发布 JAR 做跨仓库集成测试，此时才加载 GeckoLib
.\gradlew.bat '-PffdJar=...' -PcoreSmoke '-PaslJar=../Arda-s-Sculks-Legacy/build/libs/sculks_of_arda-1.0.0.jar' runServer
```

测试源码在 `src/testMod`，不会打包进发布文件。测试世界和报告位于
`build/integration`，不读取玩家存档。`-PlegacyHeightMode=true` 选择兼容高度，
省略则测试现代高度。分层测试验证同一 X/Z 随 Y 改变的两个地下群系。
真实客户端的 ASL 进出维度回归仍在 ASL 仓库运行：
`-PdimensionClientSmoke -PlegacyHeightMode=true runClient`。
