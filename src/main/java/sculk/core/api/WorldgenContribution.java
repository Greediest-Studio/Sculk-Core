package sculk.core.api;

import java.util.List;
import java.util.Random;
import javax.annotation.Nullable;
import net.minecraft.entity.EnumCreatureType;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.chunk.Chunk;
import sculk.core.world.SculkModernNoise;
import sculk.core.world.SculkTerrainBuffer;

/** One addon instance per world generator. Never register another dimension/provider. */
public interface WorldgenContribution {
    default void prepare(int chunkX, int chunkZ) { }
    default double densityAdjustment(int localX, int worldY, int localZ) { return 0D; }
    /** Replace density only in owned underground regions. Global X/Z, unshifted source Y.
     * Pure noise query: must not load chunks or depend on prepare()/mutable world blocks.
     * Preserve the incoming density outside the contribution, blend at region boundaries.
     */
    default double undergroundDensity(int blockX,int sourceY,int blockZ,double incoming) { return incoming; }
    /** Optional fast path for a region fully owned by this addon; NaN means use the shared/blended path. */
    default double nativeUndergroundDensity(int blockX,int sourceY,int blockZ) { return Double.NaN; }
    /** Optional smooth upper terrain slide, in source Y; 320 leaves the original density unchanged.
     * Must be deterministic from global X/Z, independent of prepare/current chunk and world blocks.
     */
    default double terrainCeiling(int blockX, int blockZ) { return 320D; }
    default void surface(SculkTerrainBuffer terrain, Biome[] biomes, SculkModernNoise noise) { }
    /** Cave surfaces and local decorations, after carving and before chunk publication. Source Y coordinates. */
    default void underground(SculkTerrainBuffer terrain, SculkModernNoise noise) { }
    default void generated(int chunkX, int chunkZ) { }
    default void decorate(int chunkX, int chunkZ, Random random) { }
    default void recreate(Chunk chunk, int x, int z) { }
    @Nullable default List<Biome.SpawnListEntry> creatures(EnumCreatureType type, BlockPos pos) { return null; }
    @Nullable default BlockPos nearest(World world, String name, BlockPos pos, boolean unexplored) { return null; }
    default boolean inside(World world, String name, BlockPos pos) { return false; }
}
