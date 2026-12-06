package sculk.core.world;
import sculk.core.world.SculkPopulation;
import sculk.core.world.SculkHeight;
import sculk.core.world.SculkTerrainBuffer;
import sculk.core.world.SculkAquifer;
import sculk.core.world.SculkModernNoise;

import java.util.*;
import javax.annotation.Nullable;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.EnumCreatureType;
import net.minecraft.init.Blocks;
import net.minecraft.util.math.*;
import net.minecraft.world.*;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.chunk.*;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;
import net.minecraft.world.gen.*;
import xy177.farmersfuturedelight.common.worldgen.WorldGenModernCarvers;
import xy177.farmersfuturedelight.common.worldgen.WorldGenModernOreVeins;
import xy177.farmersfuturedelight.common.worldgen.FFDModernStoneProvider;

/** The original three-dimensional density graph, executed by FFD modern noise. */
public final class SculkChunkGenerator implements IChunkGenerator {
    private final World world;
    private final SculkModernNoise noise;
    private final WorldGenModernCarvers carvers;
    private final WorldGenModernOreVeins oreVeins;
    private final Map<net.minecraft.util.ResourceLocation,sculk.core.api.WorldgenContribution> contributions;
    private final ThreadLocal<Map<Long, SculkAquifer>> surfaceAquifers = ThreadLocal.withInitial(() ->
            new LinkedHashMap<Long, SculkAquifer>(64, .75F, true) {
                @Override protected boolean removeEldestEntry(Map.Entry<Long, SculkAquifer> eldest) { return size() > 64; }
            });
    public SculkChunkGenerator(World world) {
        this.world = world;
        noise = ((SculkBiomeProvider)world.getBiomeProvider()).terrainNoise();
        carvers = new WorldGenModernCarvers(world.getSeed());
        oreVeins = new WorldGenModernOreVeins(noise.data(), new FFDModernStoneProvider());
        contributions = sculk.core.api.SculkWorldgenRegistry.create(world,this);
    }
    public int height(int x, int z) {
        return SculkHeight.toWorldY(noise.heightBelow(x, z, SculkHeight.toSourceY(SculkHeight.maxYExclusive())));
    }
    /** Structure planning runs before chunks exist; query source density/fluids only. */
    public boolean isDrySurface(int x, int z) {
        int ground = height(x, z), y = ground + 1;
        if (ground < world.getSeaLevel() - 1 || y >= SculkHeight.maxYExclusive()) return false;
        int cx = x >> 4, cz = z >> 4;
        long key = ChunkPos.asLong(cx, cz);
        Map<Long, SculkAquifer> cache = surfaceAquifers.get();
        SculkAquifer aquifer = cache.get(key);
        if (aquifer == null) {
            com.google.gson.JsonObject settings = CoreWorldData.settings();
            aquifer = new SculkAquifer(noise, cx, cz, CoreWorldData.integer(settings, "sea_level", 0),
                    CoreWorldData.state(settings.getAsJsonObject("default_fluid")));
            cache.put(key, aquifer);
        }
        int sourceY = SculkHeight.toSourceY(y);
        IBlockState state = aquifer.substance(x, sourceY, z, noise.chunk(cx, cz).density(x & 15, sourceY, z & 15));
        return state != null && !state.getMaterial().isLiquid()
                && !(state.getBlock() instanceof net.minecraftforge.fluids.IFluidBlock);
    }
    @Override public Chunk generateChunk(int chunkX, int chunkZ) {
        if (!SculkHeight.legacyMode()
                && (CoreWorldData.minY(world) != SculkModernNoise.MIN_Y || CoreWorldData.maxY(world) != SculkModernNoise.MAX_Y))
            throw new IllegalStateException("The Sculk World requires FFD extended-height compatibility");
        for (sculk.core.api.WorldgenContribution contribution : contributions.values()) contribution.prepare(chunkX,chunkZ);
        Chunk chunk = new Chunk(world, chunkX, chunkZ);
        SculkTerrainBuffer terrain = new SculkTerrainBuffer(chunk);
        Biome[] biomes = world.getBiomeProvider().getBiomes(null, chunkX * 16, chunkZ * 16, 16, 16);
        com.google.gson.JsonObject settings = CoreWorldData.settings();
        IBlockState substrate = CoreWorldData.state(settings.getAsJsonObject("default_block"));
        IBlockState fluid = CoreWorldData.state(settings.getAsJsonObject("default_fluid"));
        SculkAquifer aquifer = new SculkAquifer(noise, chunkX, chunkZ, CoreWorldData.integer(settings, "sea_level", 0), fluid);
        SculkModernNoise.ChunkNoise densities = noise.chunk(chunkX, chunkZ);
        WorldGenModernOreVeins.Sampler veins = oreVeins.sampler(chunkX << 4, chunkZ << 4);
        int[] surfaces = new int[256];
        Arrays.fill(surfaces, SculkModernNoise.MIN_Y);
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
            int globalX = (chunkX << 4) + x, globalZ = (chunkZ << 4) + z;
            SculkModernNoise.ChunkNoise.Column column = densities.column(x, z);
            for (int y = SculkModernNoise.MIN_Y; y < SculkModernNoise.MAX_Y; y++) {
                IBlockState state = aquifer.substance(globalX, y, globalZ, column.density(y) + adjustment(x, SculkHeight.toWorldY(y), z));
                if (state == null) {
                    state = settings.get("ore_veins_enabled").getAsBoolean() ? veins.stateAt(globalX, y, globalZ) : null;
                    if (state == null) state = substrate;
                } else if (aquifer.shouldSchedule()) state = flowing(state);
                if (state.getMaterial().blocksMovement()) surfaces[x + z * 16] = y;
                terrain.set(x, y, z, state);
            }
        }
        baseSurface(terrain,biomes);
        for (sculk.core.api.WorldgenContribution contribution : contributions.values()) contribution.surface(terrain,biomes,noise);
        carvers.generate(chunkX, chunkZ, new WorldGenModernCarvers.Access() {
            @Override public IBlockState getState(int x, int y, int z) { return terrain.get(x, y, z); }
            @Override public void setState(int x, int y, int z, IBlockState state) { terrain.set(x, y, z, state); }
            @Override public IBlockState carveState(int x, int y, int z) { return aquifer.substance((chunkX << 4) + x, y, (chunkZ << 4) + z, 0D); }
            @Override public boolean shouldScheduleFluidUpdate() { return aquifer.shouldSchedule(); }
            @Override public void scheduleFluidUpdate(int x, int y, int z) { terrain.set(x, y, z, flowing(terrain.get(x, y, z))); }
            @Override public int surfaceY(int x, int z) { return surfaces[x + z * 16]; }
        });
        for (sculk.core.api.WorldgenContribution contribution : contributions.values()) contribution.underground(terrain,noise);
        terrain.install();
        for (sculk.core.api.WorldgenContribution contribution : contributions.values()) contribution.generated(chunkX,chunkZ);
        byte[] array = chunk.getBiomeArray();
        for (int index = 0; index < array.length; index++) array[index] = (byte) Biome.getIdForBiome(biomes[index]);
        chunk.generateSkylightMap();
        return chunk;
    }
    private static IBlockState flowing(IBlockState state) {
        if (state.getBlock() == Blocks.WATER) return Blocks.FLOWING_WATER.getStateFromMeta(state.getBlock().getMetaFromState(state));
        if (state.getBlock() == Blocks.LAVA) return Blocks.FLOWING_LAVA.getStateFromMeta(state.getBlock().getMetaFromState(state));
        return state;
    }
    @Override public void populate(int chunkX, int chunkZ) {
        SculkPopulation.enqueue(world, chunkX, chunkZ, populationSeed(chunkX, chunkZ), true);
    }
    public void decorate(int chunkX,int chunkZ,Random random) {
        long independentSeed = contributions.size()>1 ? populationSeed(chunkX,chunkZ) : 0L;
        for (Map.Entry<net.minecraft.util.ResourceLocation,sculk.core.api.WorldgenContribution> entry:contributions.entrySet())
            entry.getValue().decorate(chunkX,chunkZ, contributions.size()==1 ? random : new Random(independentSeed ^ entry.getKey().toString().hashCode()));
        scheduleFluids(chunkX,chunkZ);
        int biomeY=Math.min(SculkHeight.maxYExclusive()-1,Math.max(SculkHeight.minY(),SculkHeight.toWorldY(120)));
        WorldEntitySpawner.performWorldGenSpawning(world,world.getBiome(new BlockPos(chunkX*16+16,biomeY,chunkZ*16+16)),chunkX*16+8,chunkZ*16+8,16,16,random);
    }
    public sculk.core.api.WorldgenContribution contribution(net.minecraft.util.ResourceLocation id) { return contributions.get(id); }
    private double adjustment(int x,int y,int z) {
        double result=0;
        for (sculk.core.api.WorldgenContribution contribution:contributions.values()) result+=contribution.densityAdjustment(x,y,z);
        return result;
    }
    private void baseSurface(SculkTerrainBuffer terrain,Biome[] biomes) {
        SculkBiomeProvider provider=(SculkBiomeProvider)world.getBiomeProvider();
        for (int x=0;x<16;x++) for (int z=0;z<16;z++) {
            // Addon biomes supply their own surface graph. The neutral fallback
            // provides a usable Core-only world without taking their palette.
            terrain.set(x,-64,z,Blocks.BEDROCK.getDefaultState());
            int globalX=terrain.chunkX*16+x,globalZ=terrain.chunkZ*16+z;
            int ceiling=provider.undergroundCeiling(globalX,globalZ);
            boolean floor=false;
            for (int y=319;y>-64;y--) {
                IBlockState old=terrain.get(x,y,z);
                if (!old.getMaterial().blocksMovement()) { floor=true;continue; }
                if (floor) {
                    Biome selected=y<ceiling ? provider.undergroundBiome(globalX,y,globalZ) : biomes[x+z*16];
                    if(selected==sculk.core.SculkCore.FALLBACK) terrain.set(x,y,z,selected.topBlock);
                }
                floor=false;
            }
        }
    }
    private void scheduleFluids(int chunkX, int chunkZ) {
        Chunk chunk = world.getChunkProvider().getLoadedChunk(chunkX, chunkZ);
        if (chunk == null) throw new IllegalStateException("Sculk fluid initialization lost its source chunk");
        for (ExtendedBlockStorage section : chunk.getBlockStorageArray()) {
            if (section == null || section.isEmpty()) continue;
            for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) for (int y = 0; y < 16; y++) {
                net.minecraft.block.Block block = section.get(x, y, z).getBlock();
                if (block == Blocks.FLOWING_WATER || block == Blocks.FLOWING_LAVA)
                    world.scheduleUpdate(new BlockPos((chunkX << 4) + x, section.getYLocation() + y, (chunkZ << 4) + z), block, block.tickRate(world));
            }
        }
    }
    private long populationSeed(int chunkX, int chunkZ) {
        Random random = new Random(world.getSeed());
        long a = random.nextLong() / 2L * 2L + 1L, b = random.nextLong() / 2L * 2L + 1L;
        return (chunkX * a + chunkZ * b) ^ world.getSeed();
    }
    @Override public boolean generateStructures(Chunk chunk,int x,int z) { return false; }
    @Override public List<Biome.SpawnListEntry> getPossibleCreatures(EnumCreatureType type,BlockPos pos) {
        List<Biome.SpawnListEntry> result=new ArrayList<>();boolean override=false;
        for (sculk.core.api.WorldgenContribution contribution:contributions.values()) {
            List<Biome.SpawnListEntry> entries=contribution.creatures(type,pos);
            if (entries!=null) { override=true;result.addAll(entries); }
        }
        return override ? result : SculkVerticalBiomes.biomeAt(world,pos).getSpawnableList(type);
    }
    @Override @Nullable public BlockPos getNearestStructurePos(World world,String name,BlockPos pos,boolean unexplored) {
        BlockPos nearest=null;
        for (sculk.core.api.WorldgenContribution contribution:contributions.values()) {
            BlockPos candidate=contribution.nearest(world,name,pos,unexplored);
            if (candidate!=null && (nearest==null || candidate.distanceSq(pos)<nearest.distanceSq(pos))) nearest=candidate;
        }
        return nearest;
    }
    @Override public void recreateStructures(Chunk chunk,int x,int z) {
        for (sculk.core.api.WorldgenContribution contribution:contributions.values()) contribution.recreate(chunk,x,z);
    }
    @Override public boolean isInsideStructure(World world,String name,BlockPos pos) {
        if (name==null) return false;
        for (sculk.core.api.WorldgenContribution contribution:contributions.values()) if (contribution.inside(world,name,pos)) return true;
        return false;
    }
}
