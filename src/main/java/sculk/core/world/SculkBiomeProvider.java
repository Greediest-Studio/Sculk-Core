package sculk.core.world;
import sculk.core.world.SculkModernNoise;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.BiomeProvider;

/** Selects the source multi-noise biomes using quantized climate interval distances. */
public final class SculkBiomeProvider extends BiomeProvider {
    private static final String[] PARAMETERS = {"temperature", "humidity", "continentalness", "erosion", "depth", "weirdness"};
    private static final String[] NOISE_FIELDS = {"temperature", "vegetation", "continents", "erosion", "depth", "ridges"};
    private final SculkModernNoise noise;
    private final SculkCaveRegions caveRegions;
    private final boolean mixedLayers;
    private final List<Entry> entries = new ArrayList<>();
    private final List<Entry> underground = new ArrayList<>();
    private final List<Biome> biomes;
    private final boolean horizontal;
    private final ThreadLocal<Map<String,Map<Long,Double>>> coverage=ThreadLocal.withInitial(java.util.HashMap::new);
    private final ThreadLocal<Map<String,Integer>> uniformCoverage=ThreadLocal.withInitial(java.util.HashMap::new);
    private final ThreadLocal<Map<String,CoverageTiles>> coverageTiles=ThreadLocal.withInitial(java.util.HashMap::new);
    private final ThreadLocal<Map<Long,Biome>> caveCells=ThreadLocal.withInitial(()->new LinkedHashMap<Long,Biome>(512,.75F,true){
        @Override protected boolean removeEldestEntry(Map.Entry<Long,Biome> e){return size()>4096;}
    });
    private final ThreadLocal<Map<Long, Biome>> columns = ThreadLocal.withInitial(() -> new LinkedHashMap<Long, Biome>(256, .75F, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Long, Biome> eldest) { return size() > 2048; }
    });

    public SculkBiomeProvider(long seed) {
        noise = new SculkModernNoise(seed);
        caveRegions = new SculkCaveRegions(seed);
        mixedLayers = sculk.core.api.SculkWorldgenRegistry.hasMixedLayers();
        List<Biome> unique = new ArrayList<>();
        for (sculk.core.api.SculkWorldgenRegistry.ClimateBiome definition : sculk.core.api.SculkWorldgenRegistry.biomes()) {
            Biome biome = definition.biome;
            if (definition.layer == sculk.core.api.SculkWorldgenRegistry.Layer.UNDERGROUND) {
                boolean present=false;
                for(Entry entry:underground)if(entry.biome==biome){present=true;break;}
                if(!present)underground.add(new Entry(biome, definition.parameters()));
                continue;
            }
            entries.add(new Entry(biome, definition.parameters()));
            if (!unique.contains(biome)) unique.add(biome);
        }
        if (entries.isEmpty()) {
            JsonObject parameters = new JsonObject();
            for (String axis : PARAMETERS) parameters.addProperty(axis, 0);
            parameters.addProperty("offset", 0);
            Biome fallback=underground.isEmpty() ? sculk.core.SculkCore.FALLBACK : net.minecraft.init.Biomes.VOID;
            entries.add(new Entry(fallback, parameters));
            unique.add(fallback);
        }
        underground.sort(java.util.Comparator.comparing(entry->entry.biome.getRegistryName().toString()));
        biomes = Collections.unmodifiableList(unique);
        Entry first = entries.get(0);
        boolean sameDepth = true;
        for (Entry entry : entries) sameDepth &= entry.minimum[4] == first.minimum[4] && entry.maximum[4] == first.maximum[4];
        horizontal = sameDepth;
    }

    private Biome sample(int x, int y, int z) {
        // Modern climate sampling runs at quart coordinates; shifts also floor negatives.
        int blockX = x >> 2 << 2, blockY = y >> 2 << 2, blockZ = z >> 2 << 2;
        if (horizontal) {
            // The source's common depth interval adds the same fitness term to
            // every biome. Cache each quart column, including repeated map queries.
            long key = (blockX & 0xFFFFFFFFL) | (long) blockZ << 32;
            Map<Long, Biome> cache = columns.get();
            Biome cached = cache.get(key);
            if (cached != null) return cached;
            Biome biome = climateBiome(blockX, 0, blockZ);
            cache.put(key, biome);
            return biome;
        }
        return climateBiome(blockX, blockY, blockZ);
    }

    private Biome climateBiome(int blockX, int blockY, int blockZ) {
        return climateBiome(entries,blockX,blockY,blockZ);
    }
    private Biome climateBiome(List<Entry> candidates,int blockX,int blockY,int blockZ) {
        if (candidates.size()==1) return candidates.get(0).biome;
        long[] target = new long[PARAMETERS.length];
        for (int axis = 0; axis < target.length; axis++)
            target[axis] = quantize((float) noise.climate(NOISE_FIELDS[axis], blockX, blockY, blockZ));
        Entry selected = candidates.get(0);
        long best = Long.MAX_VALUE;
        for (Entry entry : candidates) {
            long distance = entry.fitness(target);
            if (distance < best) { best = distance; selected = entry; }
        }
        return selected.biome;
    }

    private static long quantize(float value) { return (long) (value * 10000.0F); }

    private static final class Entry {
        final Biome biome;
        final long[] minimum = new long[PARAMETERS.length], maximum = new long[PARAMETERS.length];
        final long offset;
        Entry(Biome biome, JsonObject parameters) {
            this.biome = biome;
            for (int axis = 0; axis < PARAMETERS.length; axis++) {
                JsonElement parameter = parameters.get(PARAMETERS[axis]);
                if (parameter.isJsonArray()) {
                    JsonArray interval = parameter.getAsJsonArray();
                    minimum[axis] = quantize(interval.get(0).getAsFloat());
                    maximum[axis] = quantize(interval.get(1).getAsFloat());
                } else minimum[axis] = maximum[axis] = quantize(parameter.getAsFloat());
                if (minimum[axis] > maximum[axis]) throw new IllegalStateException("Reversed climate interval " + parameter);
            }
            offset = quantize(CoreWorldData.number(parameters, "offset", 0));
        }
        long fitness(long[] target) {
            long result = offset * offset;
            for (int axis = 0; axis < target.length; axis++) {
                long distance = Math.max(minimum[axis] - target[axis], target[axis] - maximum[axis]);
                if (distance > 0) result += distance * distance;
            }
            return result;
        }
    }

    /** Standard 2D biome queries always describe the surface column. */
    @Override public Biome getBiome(BlockPos position) { return surfaceBiome(position.getX(),position.getZ()); }
    public Biome surfaceBiome(int x,int z) { return sample(x,0,z); }
    /** Shared per-thread density caches for terrain and biome coverage queries. */
    public SculkModernNoise terrainNoise() { return noise; }
    /** Source coordinates keep vertical cells identical between the two height modes. */
    public Biome undergroundBiome(int x,int sourceY,int z) {
        if (underground.isEmpty()) return sculk.core.SculkCore.FALLBACK;
        int qx=x>>2,qy=sourceY>>2,qz=z>>2;
        long key=new BlockPos(qx,qy,qz).toLong();
        Map<Long,Biome> cache=caveCells.get();Biome biome=cache.get(key);
        if(biome==null){biome=underground.get(caveRegions.index(qx<<2,qy<<2,qz<<2,underground.size())).biome;cache.put(key,biome);}
        return biome;
    }
    /** Material-only ecotone, shared by all underground contributors. Column
     * offsets keep the top and its supporting layers in the same palette.
     */
    public Biome undergroundMaterialBiome(int x,int sourceY,int z) {
        return undergroundBiome(x+caveRegions.materialOffset(x,z,0),sourceY+caveRegions.materialOffset(x,z,2)/3,z+caveRegions.materialOffset(x,z,1));
    }
    /** Narrow, continuous density transition; region interiors retain addon noise exactly. */
    public double undergroundCoverage(int x,int y,int z,String namespace) {
        int uniform=uniformCoverage.get().computeIfAbsent(namespace,key->{int count=0;for(Entry e:underground)if(e.biome.getRegistryName().getNamespace().equals(key))count++;return count==0?0:count==underground.size()?1:-1;});
        if(uniform>=0)return uniform;
        int qx=x>>2,qy=y>>2,qz=z>>2;
        double fx=(x&3)/4D,fy=(y&3)/4D,fz=(z&3)/4D,result=0;
        Map<Long,Double> cache=coverage.get().computeIfAbsent(namespace,key->new LinkedHashMap<Long,Double>(512,.75F,true){
            @Override protected boolean removeEldestEntry(Map.Entry<Long,Double> e){return size()>8192;}
        });
        // Reuse the 5x5x5 quart corners of each 16-cubed tile. The interpolation
        // and sampling weights below are unchanged, but block reads need no
        // eight boxed keys or eight access-order list mutations.
        CoverageTiles tiles=coverageTiles.get().computeIfAbsent(namespace,key->new CoverageTiles());
        long tileKey=new BlockPos(x>>4,y>>4,z>>4).toLong();
        if(tiles.last==null||tiles.lastKey!=tileKey){
            tiles.last=tiles.tiles.get(tileKey);
            if(tiles.last==null){tiles.last=new double[125];java.util.Arrays.fill(tiles.last,Double.NaN);tiles.tiles.put(tileKey,tiles.last);}
            tiles.lastKey=tileKey;
        }
        double[] corners=tiles.last;
        for(int dx=0;dx<2;dx++)for(int dy=0;dy<2;dy++)for(int dz=0;dz<2;dz++){
            int index=(((qx&3)+dx)*5+((qy&3)+dy))*5+(qz&3)+dz;
            double value=corners[index];
            if(Double.isNaN(value)){
                long key=new BlockPos(qx+dx,qy+dy,qz+dz).toLong();Double saved=cache.get(key);
                if(saved!=null)value=saved;else{
                int count=0;
                for(int ox=-1;ox<=1;ox++)for(int oy=-1;oy<=1;oy++)for(int oz=-1;oz<=1;oz++)
                    if(undergroundBiome((qx+dx)*4+ox*8,(qy+dy)*4+oy*8,(qz+dz)*4+oz*8).getRegistryName().getNamespace().equals(namespace))
                        count+=(ox==0?2:1)*(oy==0?2:1)*(oz==0?2:1);
                value=count/64D;cache.put(key,value);
                }
                corners[index]=value;
            }
            result+=value*(dx==0?1-fx:fx)*(dy==0?1-fy:fy)*(dz==0?1-fz:fz);
        }
        return result;
    }
    private static final class CoverageTiles {
        long lastKey;double[] last;
        final Map<Long,double[]> tiles=new LinkedHashMap<Long,double[]>(256,.75F,true){
            @Override protected boolean removeEldestEntry(Map.Entry<Long,double[]> e){return size()>256;}
        };
    }
    public int undergroundCeiling(int x,int z) {
        return SculkHeight.SOURCE_SEA_LEVEL;
    }
    /** Highest source Y for cave finishes. The shared biome boundary stays fixed. */
    public int caveSurfaceLimit(int x,int z) {
        int limit = SculkHeight.SOURCE_CAVE_SURFACE_MAX_Y;
        if (!mixedLayers) return limit;
        return limit - (12 + caveRegions.materialOffset(x,z,2)) / 2;
    }
    public boolean isUnderground(int x,int sourceY,int z) {
        return sourceY<SculkHeight.SOURCE_SEA_LEVEL;
    }
    public Biome biomeAtSource(int x,int sourceY,int z) {
        return isUnderground(x,sourceY,z) ? undergroundBiome(x,sourceY,z) : surfaceBiome(x,z);
    }
    @Override public Biome getBiome(BlockPos position, Biome fallback) { return getBiome(position); }
    @Override public List<Biome> getBiomesToSpawnIn() { return biomes; }
    @Override public Biome[] getBiomesForGeneration(Biome[] reuse, int x, int z, int width, int height) {
        if (reuse == null || reuse.length < width * height) reuse = new Biome[width * height];
        for (int dz = 0; dz < height; dz++) for (int dx = 0; dx < width; dx++)
            reuse[dx + dz * width] = sample((x + dx) * 4, 0, (z + dz) * 4);
        return reuse;
    }
    @Override public Biome[] getBiomes(Biome[] reuse, int x, int z, int width, int height) {
        return getBiomes(reuse, x, z, width, height, false);
    }
    @Override public Biome[] getBiomes(Biome[] reuse, int x, int z, int width, int height, boolean cached) {
        if (reuse == null || reuse.length < width * height) reuse = new Biome[width * height];
        // All source depth intervals are zero: depth contributes the same distance
        // to every candidate, so a legacy 2D biome array remains unambiguous.
        for (int dz = 0; dz < height; dz++) for (int dx = 0; dx < width; dx++)
            reuse[dx + dz * width] = sample(x + dx, 0, z + dz);
        return reuse;
    }
    @Override public boolean areBiomesViable(int x, int z, int radius, List<Biome> allowed) {
        for (int dz = z - radius; dz <= z + radius; dz += 4)
            for (int dx = x - radius; dx <= x + radius; dx += 4)
                if (!allowed.contains(sample(dx, 0, dz))) return false;
        return true;
    }
    @Override public BlockPos findBiomePosition(int x, int z, int radius, List<Biome> allowed, Random random) {
        BlockPos selected = null;
        int count = 0;
        for (int dz = z - radius; dz <= z + radius; dz += 4)
            for (int dx = x - radius; dx <= x + radius; dx += 4)
                if (allowed.contains(sample(dx, 0, dz)) && random.nextInt(++count) == 0)
                    selected = new BlockPos(dx, 0, dz);
        return selected;
    }
}
