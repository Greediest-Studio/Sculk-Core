package sculk.core.world;

import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;
import xy177.farmersfuturedelight.core.FFDHeightHooks;

/** Full source-height terrain, with storage already based at its eventual world Y. */
public final class SculkTerrainBuffer {
    private final java.util.Map<net.minecraft.util.math.BlockPos,net.minecraft.nbt.NBTTagCompound> tileData=new java.util.LinkedHashMap<>();
    private final java.util.List<net.minecraft.entity.Entity> entities=new java.util.ArrayList<>();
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

    public SculkBiomeProvider biomeProvider() {
        return (SculkBiomeProvider) chunk.getWorld().getBiomeProvider();
    }

    public IBlockState get(int x, int sourceY, int z) {
        if (sourceY < SculkModernNoise.MIN_Y || sourceY >= SculkModernNoise.MAX_Y)
            return Blocks.AIR.getDefaultState();
        ExtendedBlockStorage section = sections[(sourceY - SculkModernNoise.MIN_Y) >> 4];
        return section == Chunk.NULL_BLOCK_STORAGE ? Blocks.AIR.getDefaultState() : section.get(x, sourceY & 15, z);
    }

    public void set(int x, int sourceY, int z, IBlockState state) {
        if (sourceY < SculkModernNoise.MIN_Y || sourceY >= SculkModernNoise.MAX_Y) return;
        if (state.getBlock().hasTileEntity(state)) {
            tileData.put(new net.minecraft.util.math.BlockPos((chunkX << 4) + x, sourceY + offset, (chunkZ << 4) + z),new net.minecraft.nbt.NBTTagCompound());
        } else if (!tileData.isEmpty()) tileData.remove(new net.minecraft.util.math.BlockPos((chunkX << 4) + x, sourceY + offset, (chunkZ << 4) + z));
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
        // Attach data only after block storage is installed. This never looks up a
        // neighboring chunk and never queues a later world-generation tick.
        for (java.util.Map.Entry<net.minecraft.util.math.BlockPos,net.minecraft.nbt.NBTTagCompound> entry:tileData.entrySet()) {
            net.minecraft.util.math.BlockPos pos=entry.getKey();
            IBlockState state=chunk.getBlockState(pos);
            if (!state.getBlock().hasTileEntity(state)) continue;
            net.minecraft.tileentity.TileEntity tile=state.getBlock().createTileEntity(chunk.getWorld(),state);
            if (tile==null) continue;
            net.minecraft.nbt.NBTTagCompound data=entry.getValue().copy();
            data.setInteger("x",pos.getX());data.setInteger("y",pos.getY());data.setInteger("z",pos.getZ());
            tile.setWorld(chunk.getWorld());tile.readFromNBT(data);chunk.addTileEntity(pos,tile);
        }
        for (net.minecraft.entity.Entity entity:entities) chunk.addEntity(entity);
        tileData.clear();entities.clear();
    }

    /** Source-height coordinates; data is attached to this unpublished chunk. */
    public void blockEntity(int localX,int sourceY,int localZ,net.minecraft.nbt.NBTTagCompound data) {
        int worldY=sourceY+offset;
        if (localX<0||localX>15||localZ<0||localZ>15||worldY<SculkHeight.minY()||worldY>=SculkHeight.maxYExclusive()) return;
        tileData.put(new net.minecraft.util.math.BlockPos((chunkX<<4)+localX,worldY,(chunkZ<<4)+localZ),data.copy());
    }

    /** Entity coordinates are physical world coordinates, unlike terrain sampling. */
    public void entity(net.minecraft.entity.Entity entity) {
        if (entity.world!=chunk.getWorld()||(net.minecraft.util.math.MathHelper.floor(entity.posX)>>4)!=chunkX
                ||(net.minecraft.util.math.MathHelper.floor(entity.posZ)>>4)!=chunkZ)
            throw new IllegalArgumentException("Structure entity must belong to this chunk");
        entities.add(entity);
    }
}
