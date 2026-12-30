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
    private final boolean undergroundOnly;
    private final boolean mixedLayers;
    private final SculkModernNoise noise;
    private final SculkCavernNoise caverns;
    private final WorldGenModernCarvers carvers;
    private final WorldGenModernOreVeins oreVeins;
    private final Map<net.minecraft.util.ResourceLocation,sculk.core.api.WorldgenContribution> contributions;
    private final sculk.core.api.WorldgenContribution[] contributionArray;
    private final ThreadLocal<DensityCache> undergroundDensities=ThreadLocal.withInitial(DensityCache::new);
    private final ThreadLocal<Map<Long, SculkAquifer>> surfaceAquifers = ThreadLocal.withInitial(() ->
            new LinkedHashMap<Long, SculkAquifer>(64, .75F, true) {
                @Override protected boolean removeEldestEntry(Map.Entry<Long, SculkAquifer> eldest) { return size() > 64; }
            });
    public SculkChunkGenerator(World world) {
        this.world = world;
        undergroundOnly=sculk.core.api.SculkWorldgenRegistry.undergroundOnly();
        mixedLayers=sculk.core.api.SculkWorldgenRegistry.hasMixedLayers();
        noise = ((SculkBiomeProvider)world.getBiomeProvider()).terrainNoise();
        caverns = SculkCavernNoise.ENABLED ? new SculkCavernNoise(world.getSeed()) : null;
        carvers = new WorldGenModernCarvers(world.getSeed());
        oreVeins = new WorldGenModernOreVeins(noise.data(), new FFDModernStoneProvider());
        contributions = sculk.core.api.SculkWorldgenRegistry.create(world,this);
        contributionArray=contributions.values().toArray(new sculk.core.api.WorldgenContribution[0]);
    }
    public int height(int x, int z) {
        if (undergroundOnly) return SculkHeight.undergroundRoofY();
        double ceiling = terrainCeiling(x,z);
        int searchTop=Math.min(SculkHeight.toSourceY(SculkHeight.maxYExclusive())-1,(int)Math.ceil(ceiling));
        if(ceiling>=SculkModernNoise.MAX_Y){
            int originalTop=noise.heightBelow(x,z,SculkHeight.toSourceY(SculkHeight.maxYExclusive()));
            if(originalTop>=SculkHeight.SOURCE_SEA_LEVEL)return SculkHeight.toWorldY(originalTop);
            searchTop=Math.min(searchTop,SculkHeight.SOURCE_SEA_LEVEL-1);
        }
        if (ceiling < SculkModernNoise.MAX_Y || caverns!=null || searchTop<SculkHeight.SOURCE_SEA_LEVEL) {
            SculkModernNoise.ChunkNoise.Column column = noise.chunk(x>>4,z>>4).column(x&15,z&15);
            SculkCavernNoise.Chunk grid=null;
            for (int y=searchTop; y>=-64; y--){
                double density;
                if(y<SculkHeight.SOURCE_SEA_LEVEL){
                    density=undergroundDensity(x,y,z);
                }else density=column.density(y);
                if (upperDensity(density,y,ceiling)>0D) return SculkHeight.toWorldY(y);
            }
            return SculkHeight.toWorldY(-64);
        }
        return SculkHeight.toWorldY(noise.heightBelow(x, z, SculkHeight.toSourceY(SculkHeight.maxYExclusive())));
    }
    /** Null selects the previous terrain template. Addons reuse this grid for their cave palette. */
    public SculkCavernNoise.Chunk cavernChunk(int x,int z) { return caverns==null?null:caverns.chunk(x,z); }
    public double cavernDensity(SculkCavernNoise.Chunk grid,int x,int sourceY,int z) {
        return undergroundDensity(grid.chunkX*16+x,sourceY,grid.chunkZ*16+z);
    }
    /** Shared query used by terrain, addon palettes and neighbour feature planning. */
    public double undergroundDensity(int blockX,int sourceY,int blockZ) {
        if(sourceY< -64||sourceY>64)return computeUndergroundDensity(blockX,sourceY,blockZ);
        DensityCache cache=undergroundDensities.get();
        long key=ChunkPos.asLong(blockX>>4,blockZ>>4);
        if(cache.last==null||cache.lastKey!=key){
            cache.last=cache.chunks.get(key);
            if(cache.last==null){cache.last=new double[256][];cache.chunks.put(key,cache.last);}
            cache.lastKey=key;
        }
        int column=(blockX&15)*16+(blockZ&15);
        double[] values=cache.last[column];
        if(values==null){values=new double[129];Arrays.fill(values,Double.NaN);cache.last[column]=values;}
        int index=sourceY+64;
        double value=values[index];
        if(Double.isNaN(value))values[index]=value=computeUndergroundDensity(blockX,sourceY,blockZ);
        return value;
    }
    /** Pure addon density hooks may be shared by terrain, palette and planning.
     * Lazy columns avoid building a whole chunk for a single structure probe. */
    private static final class DensityCache {
        long lastKey;double[][] last;
        final Map<Long,double[][]> chunks=new LinkedHashMap<Long,double[][]>(64,.75F,true){
            @Override protected boolean removeEldestEntry(Map.Entry<Long,double[][]> e){return size()>64;}
        };
    }
    private double computeUndergroundDensity(int blockX,int sourceY,int blockZ) {
        double value=Double.NaN;
        for(sculk.core.api.WorldgenContribution contribution:contributionArray){
            value=contribution.nativeUndergroundDensity(blockX,sourceY,blockZ);if(!Double.isNaN(value))break;
        }
        if(Double.isNaN(value)){
            value=caverns==null?noise.chunk(blockX>>4,blockZ>>4).density(blockX&15,sourceY,blockZ&15)
                    :caverns.chunk(blockX>>4,blockZ>>4).density(blockX&15,sourceY,blockZ&15);
            for(sculk.core.api.WorldgenContribution contribution:contributionArray)
                value=contribution.undergroundDensity(blockX,sourceY,blockZ,value);
        }
        // Start the density transition beneath the highest cave finishes.
        // Both ends have zero slope, so the surface graph joins without a step.
        int blendStart=mixedLayers?24:48;
        if(!undergroundOnly&&sourceY>blendStart){
            double t=(sourceY-blendStart)/(64D-blendStart);
            t=Math.min(1D,t);t=t*t*(3-2*t);
            double original=noise.chunk(blockX>>4,blockZ>>4).density(blockX&15,sourceY,blockZ&15);
            value+=(original-value)*t;
        }
        return value;
    }
    public double terrainCeiling(int x,int z) {
        double ceiling=SculkModernNoise.MAX_Y;
        for (sculk.core.api.WorldgenContribution contribution:contributions.values())
            ceiling=Math.min(ceiling,contribution.terrainCeiling(x,z));
        return ceiling;
    }
    private static double upperDensity(double density,int y,double ceiling) {
        if (ceiling>=SculkModernNoise.MAX_Y || y<=ceiling-32D) return density;
        double t=Math.min(1D,(y-ceiling+32D)/32D);
        double blend=t*t*(3D-2D*t);
        return density*(1D-blend)-blend;
    }
    /** Structure planning runs before chunks exist; query source density/fluids only. */
    public boolean isDrySurface(int x, int z) {
        if (undergroundOnly) return false;
        int ground = height(x, z), y = ground + 1;
        if (ground <= SculkHeight.minY() || y >= SculkHeight.maxYExclusive()) return false;
        if(caverns!=null&&SculkHeight.toSourceY(y)<SculkHeight.SOURCE_SEA_LEVEL) return true;
        if (terrainCeiling(x,z)<SculkModernNoise.MAX_Y) return true;
        int cx = x >> 4, cz = z >> 4;
        long key = ChunkPos.asLong(cx, cz);
        Map<Long, SculkAquifer> cache = surfaceAquifers.get();
        SculkAquifer aquifer = cache.get(key);
        if (aquifer == null) {
            com.google.gson.JsonObject settings = CoreWorldData.settings();
            aquifer = new SculkAquifer(noise, cx, cz,
                    CoreWorldData.state(settings.getAsJsonObject("default_fluid")));
            cache.put(key, aquifer);
        }
        int sourceY = SculkHeight.toSourceY(y);
        double ceiling=terrainCeiling(x,z);
        double raw=noise.chunk(cx,cz).density(x&15,sourceY,z&15);
        double density=upperDensity(raw,sourceY,ceiling);
        if (sourceY>=ceiling || raw>0D && density<=0D) return true;
        IBlockState state = aquifer.substance(x, sourceY, z, density);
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
        boolean cavernOnly=undergroundOnly&&caverns!=null;
        SculkCavernNoise.Chunk cavernGrid=cavernChunk(chunkX,chunkZ);
        SculkAquifer aquifer = cavernOnly?null:new SculkAquifer(noise, chunkX, chunkZ, fluid);
        SculkModernNoise.ChunkNoise densities = cavernOnly?null:noise.chunk(chunkX, chunkZ);
        WorldGenModernOreVeins.Sampler veins = oreVeins.sampler(chunkX << 4, chunkZ << 4);
        int[] surfaces = new int[256];
        int[] shapedSurfaces = new int[256];
        Arrays.fill(shapedSurfaces,SculkModernNoise.MAX_Y);
        Arrays.fill(surfaces, SculkModernNoise.MIN_Y);
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
            int globalX = (chunkX << 4) + x, globalZ = (chunkZ << 4) + z;
            SculkModernNoise.ChunkNoise.Column column = densities==null?null:densities.column(x, z);
            double ceiling=terrainCeiling(globalX,globalZ);
            int shapedTop=ceiling<SculkModernNoise.MAX_Y ? SculkHeight.toSourceY(height(globalX,globalZ)) : SculkModernNoise.MAX_Y;
            shapedSurfaces[x+z*16]=shapedTop;
            int limit=undergroundOnly ? SculkHeight.undergroundRoofSourceY() : SculkModernNoise.MAX_Y;
            for (int y = SculkModernNoise.MIN_Y; y < limit; y++) {
                boolean cavern=cavernGrid!=null&&y<SculkHeight.SOURCE_SEA_LEVEL;
                double raw=(y<SculkHeight.SOURCE_SEA_LEVEL?undergroundDensity(globalX,y,globalZ):column.density(y))+adjustment(x,SculkHeight.toWorldY(y),z);
                double density=upperDensity(raw,y,ceiling);
                boolean removed=density<=0D && (raw>0D || y>shapedTop);
                IBlockState state = removed || y>=ceiling ? Blocks.AIR.getDefaultState()
                        : cavern ? (density>0D?null:Blocks.AIR.getDefaultState()) : aquifer.substance(globalX, y, globalZ, density);
                if (state == null) {
                    state = settings.get("ore_veins_enabled").getAsBoolean() ? veins.stateAt(globalX, y, globalZ) : null;
                    if (state == null) state = substrate;
                } else if (!cavern && !removed && y<ceiling && aquifer.shouldSchedule()) state = flowing(state);
                if (state.getMaterial().blocksMovement()) surfaces[x + z * 16] = y;
                terrain.set(x, y, z, state);
            }
        }
        baseSurface(terrain,biomes);
        for (sculk.core.api.WorldgenContribution contribution : contributions.values()) contribution.surface(terrain,biomes,noise);
        if(!cavernOnly) carvers.generate(chunkX, chunkZ, new WorldGenModernCarvers.Access() {
            @Override public IBlockState getState(int x, int y, int z) { return terrain.get(x, y, z); }
            @Override public void setState(int x, int y, int z, IBlockState state) {
                if(cavernGrid==null||y>=SculkHeight.SOURCE_SEA_LEVEL) terrain.set(x, y, z, state);
            }
            @Override public IBlockState carveState(int x, int y, int z) {
                return cavernGrid!=null&&y<SculkHeight.SOURCE_SEA_LEVEL ? terrain.get(x,y,z) : y>shapedSurfaces[x+z*16] ? Blocks.AIR.getDefaultState()
                        : aquifer.substance((chunkX << 4) + x, y, (chunkZ << 4) + z, 0D);
            }
            @Override public boolean shouldScheduleFluidUpdate() { return aquifer.shouldSchedule(); }
            @Override public void scheduleFluidUpdate(int x, int y, int z) {
                if(cavernGrid==null||y>=SculkHeight.SOURCE_SEA_LEVEL) terrain.set(x, y, z, flowing(terrain.get(x, y, z)));
            }
            @Override public int surfaceY(int x, int z) { return surfaces[x + z * 16]; }
        });
        for (sculk.core.api.WorldgenContribution contribution : contributions.values()) contribution.underground(terrain,noise);
        // Enforce the shared envelope after carving and all addon terrain hooks.
        // Upper sections remain empty; no hidden ocean or surface terrain survives.
        if (undergroundOnly) {
            int roof=SculkHeight.undergroundRoofSourceY();
            for (int x=0;x<16;x++) for (int z=0;z<16;z++) {
                terrain.set(x,roof,z,Blocks.BEDROCK.getDefaultState());
                for (int y=roof+1;y<SculkModernNoise.MAX_Y;y++) terrain.set(x,y,z,Blocks.AIR.getDefaultState());
            }
        }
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
            int caveLimit=provider.caveSurfaceLimit(globalX,globalZ);
            boolean floor=false;
            for (int y=319;y>-64;y--) {
                IBlockState old=terrain.get(x,y,z);
                if (!old.getMaterial().blocksMovement()) { floor=true;continue; }
                if (floor) {
                    Biome selected=y<ceiling && y<=caveLimit ? provider.undergroundBiome(globalX,y,globalZ) : biomes[x+z*16];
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
