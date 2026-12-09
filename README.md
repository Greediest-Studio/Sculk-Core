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

| legacyHeightMode | 实际方块 Y | 群系分界线 / 渲染参考高度 | 地形坐标 |
| --- | --- | --- | --- |
| false | -64～319 | 65 | 原始噪声坐标 |
| true | 0～255 | 129 | 原始坐标整体 +64 |

兼容模式的基础坐标仍整体 +64；附属可通过 `WorldgenContribution.terrainCeiling(x,z)`
提供局部山顶上界，Core 在上界前 32 格平滑收低密度，并同步建筑高度查询。
默认返回源 Y=320，不改变原密度；未提供适配的源 Y=192～319 仍超出兼容容积。
ASL 仅在兼容模式对辐光轻木森林启用此接口：森林内部上界为源 Y=152（实际 Y=216），
附近最多约 36 格平滑过渡，给高树和树冠预留空间。低于收低区的密度与地下层保持原样。
服务端与客户端应使用相同高度配置。首次生成 Core 配置时，会只读导入旧
`sculks_of_arda.cfg` 的维度 ID 与高度模式；之后以 Core 配置为准。
旧 AS 传送门方块、维度目录 `DIM737` 和待生成队列名称保留，避免丢失引用。
65/129 是群系分界线，不是填水高度。维度不生成全局海洋，低洼露天地形保持干燥，
局部地下含水层仍可生成。地形修改只影响新区块，已有区块不会搬移、抽水或重建。
旧区块中原来由 FFD 写入的主世界地下群系元数据会单独迁移，不修改其方块。

## 地表与地下的两个群系层

* `SURFACE`：标准二维群系图，保存在原版 Chunk 的 biome array 中。
  `World.getBiome` 和普通群系地图查询仍指向该层。
* `UNDERGROUND`：使用 FFD 的 4×4×4 群系单元、调色板、NBT、客户端同步
  与现代群系缩放查询。地下选择同时采样水平与垂直气候参数，多个附属可各自注册。
* 地下层上界固定为源坐标 65，兼容模式为实际 Y=129；低于分界线属于地下层，
  等于或高于分界线属于地表层，与当地地形高度无关。FFD 的群系缩放在各层内部生效，
  不跨越这一固定分界线。旧区块的群系元数据会迁移到新分层规则。
* 地下群系铺层和植被的上限为兼容高度 Y=110（现代高度 Y=46），防止覆盖低洼地表。
  该限制不移动群系元数据分界线；已有区块的方块不会重新生成。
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

幽匿维度的区块装饰与邻区准备共用每刻 4～20 毫秒的自适应预算，依据上一刻
其他服务端工作的耗时调整，以 40 毫秒为目标留出余量；首次默认 8 毫秒。
这不是严格的 tick 上限，单个完整任务可能超出预算。外部维度装饰仍使用 8 毫秒预算。
玩家移动后按当前距离优先处理最近的可见区块，避免旧的远处边界占住处理顺序。
首次发送前会等待所有能写入该区块的源任务完成；缺少的邻区按每刻至多两个补齐，
补邻区与装饰共用预算，补出的区块不递归扩展生成范围。装饰不主动加载邻区，
未完成任务继续写入存档。玩家尚未收到的区块不逐方块发送更新，仍保留光照和方块实体初始化。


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
.\gradlew.bat '-PffdJar=D:/path/to/farmers-future-delight-1.7.2.jar' '-PxaeroMinimapJar=D:/path/to/Xaeros_Minimap_25.2.10_Forge_1.12.jar' '-PxaeroWorldMapJar=D:/path/to/XaerosWorldMap_1.39.12_Forge_1.12.jar' '-PtravelersTitlesJar=D:/path/to/TravelersTitles-1.12.2-1.1.0.jar' build
```

发布文件为 `build/libs/sculk_core-1.0.0.jar`，另有开发 JAR 与源码 JAR。
Core 运行依赖 Forge/FFD，不需要 ASL 源码、ASL 仓库或 GeckoLib。
编译时还需要上面的两个 Xaero JAR 和 Traveler's Titles JAR（仅用于可选集成的接口，不打包，也不是运行前置）。
实际游戏安装发布 JAR，不安装 `-dev`、`-sources`。

ASL 在自己的仓库中通过 `-PsculkCoreJar=/path/to/sculk_core-1.0.0.jar` 引用本产物，
不包含 Core 源码，也不会触发 Core 构建。修改 Core 后，先重新构建 Core，再构建 ASL。
保持两个仓库为同级的 `Sculk-Core` 与 `Arda-s-Sculks-Legacy` 时，ASL 会默认读取上述发布路径。

隔离服务端回归（所有命令仍需 `-PffdJar=...`、`-PxaeroMinimapJar=...`、`-PxaeroWorldMapJar=...` 和 `-PtravelersTitlesJar=...`）：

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

## 可选：Xaero 立体群系文字

在 `config/sculk_core.cfg` 中设置，修改后重启客户端：

```text
client {
    B:verticalBiomeMapIntegration=true
}
```

默认开启，关闭时不加载地图 Mixins。开启需 MixinBooter 9.1+ 或 Cleanroom（自带支持），
以及 Xaero 自身的群系文字显示开关。支持本次验证的 Minimap 25.2.10 / World Map 1.39.12。
两个地图独立检测，均为可选安装；服务端不加载地图代码。

启用时显示两行：普通二维群系加“（地表）”，立体群系加“（地下）”。
包括 Core 的现代/兼容高度、FFD 现代高度世界、Deep Caves 及现代下界的立体群系。
Core 地表时查询分界线下方；FFD 地表时向下寻找最近的地下群系；
地下时按玩家当前高度查询。深洞物理高度偏移由 FFD API 处理，不重复平移。
大地图使用鼠标所在 X/Z 和玩家当前 Y；查看其他维度、其他地图或未加载区块时保留单行。
只读取已同步的客户端数据；没有独立地下群系或数据尚未到达时显示 `None`，不猜测群系。
查询缓存最多 64 个位置，半秒过期，不请求区块生成。

英文注册路径如 `sculk_plains` 显示为 `Sculk Plains`；已有显示名和本地化文字保留。
地下群系固定使用英文注册路径转成的显示名称，不随客户端语言切换。
例如 `lush_caves` 显示为 `Lush Caves`。资源包仍可覆盖地表／地下后缀。

真实 Xaero JAR 的隔离客户端测试：上述构建参数加 `-PmapSmoke runClient`。
报告为 `build/integration/maps/report.json`，测试代码不打包进发布文件。

## 可选：Traveler's Titles 立体群系提示

`sculk_core.cfg` 的 `client` 分类增加 `B:verticalBiomeTitleIntegration=true`，
默认开启，独立于小地图选项，修改后重启。启用需要 Traveler's Titles 1.12.2-1.1.0
和 MixinBooter 9.1+ / Cleanroom；没有安装标题模组时不会加载此 Mixin。

注入参考了 [Traveler's Titles](https://github.com/astryxion/Travelers-Titles)
提交 `15c373c323406247b418e2fdf5d60678d63d2d9e` 的标题缓存、渲染与更新逻辑，
实际入口针对 1.12.2 JAR 的 `TitleRenderManager.updateBiomeTitle`，不打包该模组代码。

* Core：提示切换线位于实际群系分界线下方 15 格。现代高度模式脚底 `Y >= 50` 显示地表群系，低于 50 查询实际地下群系；兼容高度模式对应为 114。
* FFD 现代主世界、深洞、现代下界：按脚下实际 X/Y/Z 查询已同步的 FFD 立体群系。
  深洞高度偏移由 FFD 处理；高于海平面的洞穴也按其实际群系显示。
* 没有立体群系的维度保持 Traveler's Titles 原有行为。

群系变化时按 TT 冷却时间触发提示。地表／地下切换会清除群系历史，以允许返程提示；
同层仍遵守最近群系缓存大小。断线或切换世界清除本次查询的群系状态。
只查询玩家实际位置，不向下搜索尚未进入的洞穴，不加载或生成新区块。
Core 地下数据尚未到达时等待同步；FFD 没有独立立体群系时回退到二维群系。

维度标题不随高度改变，幽匿维度始终沿用原键；群系使用标准 TT 键：

```properties
travelerstitles.dimension.sculk_world=幽匿之境
travelerstitles.dimension.sculk_world.color=a6ffff
travelerstitles.biome.farmers_future_delight.lush_caves=繁茂洞穴
travelerstitles.biome.farmers_future_delight.lush_caves.color=647233
travelerstitles.biome.sculks_of_arda.sculk_caverns=幽匿洞窟
travelerstitles.biome.sculks_of_arda.sculk_caverns.color=066a6d
```

此前的 `sculk_core.dimension_title.*` 分层维度键已停用。
群系名称和颜色优先读取 TT 覆盖，其次读取群系自身翻译和颜色，
最后回退到英文显示名和 TT 默认颜色。FFD 立体群系使用独立注册 ID 缓存，
不会将它们混入原模组的 `List<Biome>`，避免未注册为 Forge Biome 的洞穴造成类型错误。

保留 Traveler's Titles 的群系标题开关、冷却、动画、字体、音效和注册 ID 黑名单。
实际洞穴群系可在屋顶下弹出；地表群系仍遵守 `Only Update At Surface`。
维度标题、维度黑名单及路标覆盖群系标题的优先级沿用 TT 原逻辑。

隔离客户端回归：上述构建参数加 `-PtitleSmoke runClient`。
发布映射测试模组：`-PtitleSmoke reobfTitleSmokeJar`（测试产物不随 Core 发布）。
报告位于 `build/integration/titles/report.json`。

## Underground-only addons and shared activation

When at least one underground biome is registered and no surface biome is registered,
Core uses the vanilla `minecraft:void` surface biome. Newly generated chunks are sealed
with continuous bedrock at **Y=128** in legacy-height mode or **Y=65** in modern-height mode.
All blocks above that roof are air. These explicit roof positions do not change the
existing 129/65 biome boundary. With a surface addon such as ASL, the regular surface
terrain and two biome layers remain active. Core alone retains its neutral fallback.

Core owns the only portal block: `sculk_core:sculk_world_portal`. ASL's old
`sculks_of_arda:sculk_world_portal` saves remap to that block; addons must not register aliases
as additional blocks. Register any number of distinct activation items during init:

```java
SculkPortalActivators.register(new ResourceLocation("my_addon", "igniter"),
    stack -> stack.getItem() == MY_IGNITER,
    (player, stack) -> stack.damageItem(1, player));
```

Core handles right-click activation against reinforced-deepslate frames. Cost is applied
only after successful activation, server-side, and never in creative mode. Invalid frames
and already active portals do not charge the item. Registrations freeze at loadComplete.
Portal creation and reuse in underground-only worlds keep the destination below the roof.
Existing terrain is not regenerated when the addon set or height mode changes.

## Shared cavern template

`world.largeUndergroundCaverns=true` (default: **false**) enables broad, dry Nether-style
caves below source Y=65. Blended 3D noise and cheese noise produce halls, shelves
and pillars with solid floor/ceiling slides. Horizontal features are 1.6 times
wider than the reference frequency; the bottom slide leaves more vertical space.
The template does not add an ocean. Biome climate selection is unchanged.

Addons can supply native terrain via `WorldgenContribution.undergroundDensity`.
`nativeUndergroundDensity` skips the generic graph in fully owned regions.
DADL uses its upstream Otherside noise in either configuration; Core blends it
with neighbouring addon terrain only at region edges. No FFD cave biomes are
automatically registered in Sculk World.
Mixed surface/cave worlds blend back into surface density at source Y=48..64;
underground-only worlds skip the redundant surface density/aquifer/carver pass.
Grids use 4x8x4 interpolation and a bounded per-thread cache.

Legacy height mode translates source coordinates by +64 without stretching the
noise. The existing cave-only bedrock roofs remain Y=128 / Y=65. Only newly
generated chunks change; borders with old terrain can be visible. Restart after
changing this option. Set it to false to keep the previous generation templates.

Native structure generation is always suppressed in the Sculk dimension,
independently of this setting: vanilla mineshafts, strongholds, villages,
scattered structures, monuments, fortresses and end cities, plus dungeons,
fossils and FFD legacy amethyst geodes. Updated ASL also disables its native
structure wrappers. Addon buildings remain available, with support checks and
bounded foundations to avoid floating placements. Other dimensions are unaffected.

Underground biomes use equal-weight seeded 3D regions. Each distinct biome has
one entry, regardless of the number/width of climate intervals contributed by an
addon. Surface climate selection is unchanged. Equal probability is statistical,
not a guarantee of identical areas near a particular spawn. Materials blend over
a narrow border using a shared deterministic sampler; addons should use
`undergroundMaterialBiome` for palettes and local decoration and
`undergroundBiome` for actual biome identity. Existing chunks are not repainted.
