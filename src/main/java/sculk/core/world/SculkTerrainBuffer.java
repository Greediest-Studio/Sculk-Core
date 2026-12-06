package sculk.core.world;

import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;
import xy177.farmersfuturedelight.core.FFDHeightHooks;

/** Full source-height terrain, with storage already based at its eventual world Y. */
public final class SculkTerrainBuffer {
    private static final int SECTION_COUNT = (SculkModernNoise.MAX_Y - SculkModernNoise.MIN_Y) >> 4;
    public final int chunkX, chunkZ;
    private final Chunk chunk;
    private final boolean legacy;
    private final int offset;
    private final ExtendedBlockStorage[] sections = new ExtendedBlockStorage[SECTION_COUNT];
    private final int[] storageIndices = new int[SECTION_COUNT];

    public SculkTerrainBuffer(Chunk chunk) {
        this.chunk = chunk;
        chunkX = chunk.x;
        chunkZ = chunk.z;
        legacy = SculkHeight.legacyMode();
        offset = SculkHeight.yOffset();
        ExtendedBlockStorage[] storage = chunk.getBlockStorageArray();
        for (int section = 0; section < sections.length; section++) {
            int worldY = SculkModernNoise.MIN_Y + (section << 4) + offset;
            if (legacy && worldY >= SculkHeight.maxYExclusive()) {
                storageIndices[section] = -1;
                continue;
            }
            int index = FFDHeightHooks.storageIndexForChunk(worldY, chunk);
            if (index < 0 || index >= storage.length)
                throw new IllegalStateException("AS chunk does not expose its selected terrain height");
            storageIndices[section] = index;
            sections[section] = storage[index];
        }
    }

    public IBlockState get(int x, int sourceY, int z) {
        if (sourceY < SculkModernNoise.MIN_Y || sourceY >= SculkModernNoise.MAX_Y)
            return Blocks.AIR.getDefaultState();
        ExtendedBlockStorage section = sections[(sourceY - SculkModernNoise.MIN_Y) >> 4];
        return section == Chunk.NULL_BLOCK_STORAGE ? Blocks.AIR.getDefaultState() : section.get(x, sourceY & 15, z);
    }

    public void set(int x, int sourceY, int z, IBlockState state) {
        if (sourceY < SculkModernNoise.MIN_Y || sourceY >= SculkModernNoise.MAX_Y) return;
        int index = (sourceY - SculkModernNoise.MIN_Y) >> 4;
        ExtendedBlockStorage section = sections[index];
        if (section == Chunk.NULL_BLOCK_STORAGE) {
            if (state.getBlock() == Blocks.AIR) return;
            sections[index] = section = new ExtendedBlockStorage((sourceY >> 4 << 4) + offset,
                    chunk.getWorld().provider.hasSkyLight());
            if (!legacy) chunk.getBlockStorageArray()[storageIndices[index]] = section;
        }
        section.set(x, sourceY & 15, z, state);
    }

    public void install() {
        // Surface depth and cave carving see all 24 source sections first. The
        // retained sections already have physical Y locations 0, 16, ... 240.
        if (legacy) {
            ExtendedBlockStorage[] storage = chunk.getBlockStorageArray();
            for (int section = 0; section < 16; section++) storage[storageIndices[section]] = sections[section];
        }
    }
}
