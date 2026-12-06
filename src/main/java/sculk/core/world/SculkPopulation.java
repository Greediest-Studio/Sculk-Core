package sculk.core.world;

import java.util.*;
import net.minecraft.block.BlockFalling;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.*;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;
import net.minecraft.world.storage.WorldSavedData;
import net.minecraftforge.event.world.BlockEvent;
import net.minecraftforge.event.world.ChunkEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fluids.FluidRegistry;
import xy177.farmersfuturedelight.api.WaterloggedBlockApi;

/**
 * Decoration must not ask the chunk provider to generate its own neighbours.
 * Keep whole source-chunk jobs until their support area has actually loaded,
 * including across a save/reload. No feature is clipped at an unloaded border.
 */
@Mod.EventBusSubscriber(modid = "sculk_core")
public final class SculkPopulation extends WorldSavedData {
    private static final long TICK_BUDGET_NANOS = 8_000_000L;
    private final Map<Long, Job> pending = new LinkedHashMap<>();
    private final ArrayDeque<Long> checks = new ArrayDeque<>();
    private final Set<Long> scheduled = new HashSet<>();
    private boolean initialized;
    private long deferredDeadline;
    private boolean deferredProgress;
    private static final ThreadLocal<Access> ACTIVE = new ThreadLocal<>();

    public SculkPopulation() { this("sculks_of_arda_population"); }
    public SculkPopulation(String name) { super(name); }

    private static SculkPopulation get(World world) {
        String key = "sculks_of_arda_population_" + world.provider.getDimension();
        SculkPopulation data = (SculkPopulation) world.getPerWorldStorage().getOrLoadData(SculkPopulation.class, key);
        if (data == null) {
            data = new SculkPopulation(key);
            world.getPerWorldStorage().setData(key, data);
        }
        return data;
    }

    public static void enqueue(World world, int chunkX, int chunkZ, long seed, boolean dimension) {
        if (!(world instanceof WorldServer)) return;
        SculkPopulation data = get(world);
        long key = ChunkPos.asLong(chunkX, chunkZ);
        if (!data.pending.containsKey(key)) {
            data.pending.put(key, new Job(seed, dimension));
            data.markDirty();
        }
        data.schedule(key);
        data.drain((WorldServer) world, true);
    }

    private void schedule(long key) {
        if (pending.containsKey(key) && scheduled.add(key)) checks.addLast(key);
    }

    private void nearby(int chunkX, int chunkZ) {
        // A newly loaded support chunk can unlock only these sixteen jobs.
        for (int x = chunkX - 2; x <= chunkX + 1; x++)
            for (int z = chunkZ - 2; z <= chunkZ + 1; z++) schedule(ChunkPos.asLong(x, z));
    }

    @SubscribeEvent
    public static void loaded(ChunkEvent.Load event) {
        if (!event.getWorld().isRemote && event.getWorld() instanceof WorldServer) {
            SculkPopulation data = get(event.getWorld());
            data.nearby(event.getChunk().x, event.getChunk().z);
            // Finish newly unlocked work while the chunk is still in the
            // provider's loading path, before PlayerChunkMap can send it.
            data.drain((WorldServer) event.getWorld(), true);
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.WorldTickEvent event) {
        if (event.phase == TickEvent.Phase.START && !event.world.isRemote && event.world instanceof WorldServer) {
            SculkPopulation data = get(event.world);
            data.deferredDeadline = System.nanoTime() + TICK_BUDGET_NANOS;
            data.deferredProgress = false;
            data.drain((WorldServer) event.world, false);
        }
    }

    private void drain(WorldServer world, boolean inline) {
        if (ACTIVE.get() != null) return;
        if (deferredDeadline == 0L) deferredDeadline = System.nanoTime() + TICK_BUDGET_NANOS;
        if (!initialized) {
            initialized = true;
            // Rebuild the transient wake-up queue after a restart using only
            // live chunks, never a scan of all historically pending borders.
            for (Chunk chunk : world.getChunkProvider().getLoadedChunks()) nearby(chunk.x, chunk.z);
        }
        int completed = 0;
        // Inline work belongs to the provider's existing chunk-generation
        // budget: finish at most one whole job per load/enqueue callback.
        // All background and first-packet attempts share ONE deferred budget
        // and ONE guaranteed-progress allowance for this world tick.
        for (int examined = 0; examined < 128 && (!inline || completed == 0) && !checks.isEmpty()
                && (inline || !deferredProgress || System.nanoTime() < deferredDeadline); examined++) {
            long key = checks.removeFirst();
            scheduled.remove(key);
            Job job = pending.get(key);
            if (job == null) continue;
            int x = (int) key, z = (int) (key >>> 32);
            Access access = ready(world, x, z);
            if (access == null) continue;
            boolean falling = BlockFalling.fallInstantly;
            BlockFalling.fallInstantly = true;
            ACTIVE.set(access);
            try {
                Random random = new Random(job.seed);
                if (job.dimension) {
                    if (!(world.getChunkProvider().chunkGenerator instanceof SculkChunkGenerator))
                        throw new IllegalStateException("Sculk decoration queued for another chunk generator");
                    ((SculkChunkGenerator) world.getChunkProvider().chunkGenerator).decorate(x, z, random);
                } else sculk.core.api.SculkWorldgenRegistry.decorateExternal(world, random, x, z);
                pending.remove(key);
                markDirty();
                completed++;
                if (!inline) deferredProgress = true;
            } finally {
                ACTIVE.remove();
                BlockFalling.fallInstantly = falling;
            }
        }
    }

    /** Called from the first vanilla chunk send, never from block-update sends. */
    public static boolean populatedForSend(Chunk chunk) {
        return chunk.isPopulated() && readyToSend(chunk);
    }

    public static boolean readyToSend(Chunk chunk) {
        if (chunk == null) return true; // The sender retains its original null/loading check.
        World world = chunk.getWorld();
        if (!(world instanceof WorldServer) || !(world.provider instanceof SculkWorldProvider)) return true;
        SculkPopulation data = get(world);
        if (ACTIVE.get() != null) return false;
        // Neighbouring source jobs can write into this target. Finish all
        // ready ones, not just the target's own job. Never generate a missing
        // halo here: unloaded exploration borders retain their saved jobs.
        for (int x = chunk.x - 2; x <= chunk.x + 1; x++) for (int z = chunk.z - 2; z <= chunk.z + 1; z++) {
            long key = ChunkPos.asLong(x, z);
            Job job = data.pending.get(key);
            if (job == null || ready((WorldServer) world, x, z) == null) continue;
            data.schedule(key);
            data.drain((WorldServer) world, false);
            if (data.pending.containsKey(key)) return false;
        }
        return true;
    }

    private static Access ready(WorldServer world, int chunkX, int chunkZ) {
        // The largest source ore size is 64: its centreline plus radius extends
        // <13 blocks from an anchor in [8,23]. Trees/geodes/patches fit as well.
        Chunk[] chunks = new Chunk[16];
        for (int x = 0; x < 4; x++) for (int z = 0; z < 4; z++) {
            chunks[x * 4 + z] = world.getChunkProvider().loadedChunks.get(ChunkPos.asLong(chunkX + x - 1, chunkZ + z - 1));
            if (chunks[x * 4 + z] == null) return null;
        }
        return new Access(world, chunkX - 1, chunkZ - 1, chunks);
    }

    public static Access access(World world) {
        Access access = ACTIVE.get();
        return access != null && access.world == world ? access : new Access(world, 0, 0, null);
    }

    public static boolean validHeight(World world, int y) {
        Access access = ACTIVE.get();
        return access != null && access.world == world ? access.validHeight(y) : CoreWorldData.validHeight(world, y);
    }

    public static IBlockState state(World world, BlockPos position) {
        return access(world).state(position);
    }

    public static boolean air(World world, BlockPos position) {
        IBlockState state = state(world, position);
        return state.getBlock().isAir(state, world, position);
    }

    public static boolean fluid(World world, BlockPos position) {
        Access access = access(world);
        if (!access.validHeight(position.getY())) return false;
        IBlockState state = access.state(position); // Validate the loaded support area first.
        return fluid(world, position, state);
    }

    private static boolean fluid(World world, BlockPos position, IBlockState state) {
        return state.getMaterial().isLiquid() || state.getBlock() instanceof net.minecraftforge.fluids.IFluidBlock
                || WaterloggedBlockApi.isWaterlogged(world, position);
    }

    public static boolean water(World world, BlockPos position) {
        Access access = access(world);
        if (!access.validHeight(position.getY())) return false;
        IBlockState state = access.state(position);
        return state.getMaterial() == net.minecraft.block.material.Material.WATER
                || WaterloggedBlockApi.containsFluid(world, position, FluidRegistry.WATER);
    }

    public static int height(World world, int x, int z, String heightmap) {
        Access access = access(world);
        Chunk chunk = access.chunk(x, z);
        int minimum = access.minimumY, maximum = access.maximumY;
        // The 1.12 height map finds light-blocking blocks, which is not the
        // modern OCEAN_FLOOR/MOTION_BLOCKING predicate. Several source surface
        // blocks are solid but transparent: using that map buries every tree
        // in its own filler layer. Inspect the loaded column's actual states.
        boolean surface = heightmap.startsWith("WORLD_SURFACE");
        boolean oceanFloor = heightmap.startsWith("OCEAN_FLOOR");
        BlockPos.MutableBlockPos position = new BlockPos.MutableBlockPos(x, 0, z);
        for (int y = Math.min(maximum - 1, chunk.getTopFilledSegment() + 15); y >= minimum; y--) {
            position.setY(y);
            IBlockState state = chunk.getBlockState(position);
            boolean matches = surface ? !state.getBlock().isAir(state, world, position)
                    : state.getMaterial().blocksMovement() || !oceanFloor && fluid(world, position, state);
            if (matches) return y + 1;
        }
        return minimum;
    }

    public static void set(World world, BlockPos position, IBlockState state) {
        access(world).set(position, state);
    }

    /** Valid only during one job: no chunk can unload while its server thread runs. */
    public static final class Access {
        public final World world;
        public final int minimumY, maximumY;
        private final int chunkX, chunkZ;
        private final Chunk[] chunks;
        private final int[] storageIndices;
        Access(World world, int chunkX, int chunkZ, Chunk[] chunks) {
            this.world = world; this.chunkX = chunkX; this.chunkZ = chunkZ; this.chunks = chunks;
            minimumY = CoreWorldData.minY(world); maximumY = CoreWorldData.maxY(world);
            storageIndices = new int[(maximumY - minimumY + 15) >> 4];
            for (int section = 0; section < storageIndices.length; section++)
                storageIndices[section] = xy177.farmersfuturedelight.core.FFDHeightHooks.storageIndex(minimumY + (section << 4), world);
        }
        public boolean validHeight(int y) { return y > minimumY && y < maximumY - 1; }
        private Chunk chunk(int x, int z) {
            int cx = (x >> 4) - chunkX, cz = (z >> 4) - chunkZ;
            if (chunks != null && cx >= 0 && cx < 4 && cz >= 0 && cz < 4) return chunks[cx * 4 + cz];
            Chunk result = world.getChunkProvider().getLoadedChunk(x >> 4, z >> 4);
            if (result == null) throw new IllegalStateException("Sculk decoration escaped loaded support area at " + x + "," + z);
            return result;
        }
        public IBlockState state(BlockPos position) {
            return state(position.getX(), position.getY(), position.getZ());
        }
        public IBlockState state(int x, int y, int z) {
            if (!validHeight(y)) return Blocks.AIR.getDefaultState();
            // Read live sections so a newly created section is immediately
            // visible. This avoids per-voxel mutable positions and repeatedly
            // traversing the world's extended-height getBlockState hooks.
            ExtendedBlockStorage[] storage = chunk(x, z).getBlockStorageArray();
            // FFD retains vanilla section slots 0..15 and appends signed
            // sections; its storage is deliberately not ordered from minY.
            int index = storageIndices[(y - minimumY) >> 4];
            if (index < 0 || index >= storage.length)
                throw new IllegalStateException("Sculk population section is outside the configured height");
            ExtendedBlockStorage section = storage[index];
            return section == Chunk.NULL_BLOCK_STORAGE ? Blocks.AIR.getDefaultState() : section.get(x & 15, y & 15, z & 15);
        }
        public void set(BlockPos position, IBlockState state) {
            if (!validHeight(position.getY())) return;
            chunk(position.getX(), position.getZ());
            // Keep ordinary lighting and tile initialization. Bit 16 suppresses observers.
            world.setBlockState(position, state, 2 | 16);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void neighbors(BlockEvent.NeighborNotifyEvent event) {
        // Templates notify neighbours explicitly regardless of their flags.
        // Preserve onBlockAdded (fluid/sensor initialization) while avoiding
        // neighbour physics during assembly of the structure's chunks.
        // Template/native writes are clipped to [8,23] in X/Z: their remaining
        // observer reads are well inside the already loaded 4x4 support area.
        Access access = ACTIVE.get();
        if (access != null && access.world == event.getWorld()) event.setCanceled(true);
    }

    @Override public void readFromNBT(NBTTagCompound data) {
        pending.clear(); checks.clear(); scheduled.clear(); initialized = false;
        deferredDeadline = 0L; deferredProgress = false;
        NBTTagList list = data.getTagList("Pending", 10);
        for (int index = 0; index < list.tagCount(); index++) {
            NBTTagCompound entry = list.getCompoundTagAt(index);
            pending.put(entry.getLong("Chunk"), new Job(entry.getLong("Seed"), entry.getBoolean("Dimension")));
        }
    }

    @Override public NBTTagCompound writeToNBT(NBTTagCompound data) {
        NBTTagList list = new NBTTagList();
        for (Map.Entry<Long, Job> value : pending.entrySet()) {
            NBTTagCompound entry = new NBTTagCompound();
            entry.setLong("Chunk", value.getKey()); entry.setLong("Seed", value.getValue().seed);
            entry.setBoolean("Dimension", value.getValue().dimension); list.appendTag(entry);
        }
        data.setTag("Pending", list);
        return data;
    }

    private static final class Job {
        final long seed;
        final boolean dimension;
        Job(long seed, boolean dimension) { this.seed = seed; this.dimension = dimension; }
    }
}
