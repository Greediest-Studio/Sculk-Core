package sculk.core.api;

import com.google.gson.JsonObject;
import java.util.*;
import java.util.function.BiFunction;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import sculk.core.world.SculkChunkGenerator;

/** Registration during preInit/init; frozen before worlds can be constructed. */
public final class SculkWorldgenRegistry {
    public enum Layer { SURFACE, UNDERGROUND }
    private static final SortedMap<ResourceLocation, List<ClimateBiome>> BIOMES = new TreeMap<>(Comparator.comparing(ResourceLocation::toString));
    private static final SortedMap<ResourceLocation, BiFunction<World,SculkChunkGenerator,WorldgenContribution>> FACTORIES = new TreeMap<>(Comparator.comparing(ResourceLocation::toString));
    private static final SortedMap<ResourceLocation, ExternalDecorator> EXTERNAL = new TreeMap<>(Comparator.comparing(ResourceLocation::toString));
    private static boolean frozen;
    private static boolean biomesFrozen;
    private SculkWorldgenRegistry() { }
    public static final class ClimateBiome {
        public final Biome biome;
        public final Layer layer;
        private final JsonObject parameters;
        private ClimateBiome(Biome biome, JsonObject parameters, Layer layer) {
            this.biome = Objects.requireNonNull(biome);
            this.layer = Objects.requireNonNull(layer);
            this.parameters = new com.google.gson.JsonParser().parse(parameters.toString()).getAsJsonObject();
        }
        public JsonObject parameters() { return new com.google.gson.JsonParser().parse(parameters.toString()).getAsJsonObject(); }
    }
    @FunctionalInterface public interface ExternalDecorator { void decorate(World world, Random random, int x, int z); }
    public static synchronized void registerBiome(ResourceLocation owner, Biome biome, JsonObject climate) {
        registerBiome(owner,biome,climate,Layer.SURFACE);
    }
    public static synchronized void registerBiome(ResourceLocation owner, Biome biome, JsonObject climate,Layer layer) {
        mutable();
        if (biomesFrozen) throw new IllegalStateException("Register Sculk biomes during preInit/init, before FFD's VerticalBiomeRegistrationEvent");
        BIOMES.computeIfAbsent(owner, key -> new ArrayList<>()).add(new ClimateBiome(biome, climate,layer));
    }
    public static synchronized void register(ResourceLocation owner, BiFunction<World,SculkChunkGenerator,WorldgenContribution> factory) {
        mutable();
        if (FACTORIES.putIfAbsent(owner, Objects.requireNonNull(factory)) != null) throw new IllegalArgumentException("Duplicate Sculk worldgen contributor " + owner);
    }
    public static synchronized void registerExternal(ResourceLocation owner, ExternalDecorator decorator) {
        mutable();
        if (EXTERNAL.putIfAbsent(owner, Objects.requireNonNull(decorator)) != null) throw new IllegalArgumentException("Duplicate external decorator " + owner);
    }
    public static synchronized void freeze() { frozen = true; }
    public static synchronized void freezeBiomes() { biomesFrozen=true; }
    /** No addons is the Core-only fallback world; cave-only addons opt into a sealed world. */
    public static synchronized boolean undergroundOnly() {
        boolean caves=false;
        for (List<ClimateBiome> entries:BIOMES.values()) for (ClimateBiome entry:entries) {
            if (entry.layer==Layer.SURFACE) return false;
            caves=true;
        }
        return caves;
    }
    public static synchronized List<ClimateBiome> biomes() {
        List<ClimateBiome> result = new ArrayList<>();
        for (List<ClimateBiome> list : BIOMES.values()) result.addAll(list);
        return Collections.unmodifiableList(result);
    }
    public static synchronized boolean hasMixedLayers() {
        boolean surface=false, underground=false;
        for (List<ClimateBiome> entries:BIOMES.values()) for (ClimateBiome entry:entries) {
            surface |= entry.layer==Layer.SURFACE;
            underground |= entry.layer==Layer.UNDERGROUND;
        }
        return surface && underground;
    }
    public static Map<ResourceLocation,WorldgenContribution> create(World world, SculkChunkGenerator terrain) {
        if (!frozen) throw new IllegalStateException("Sculk worldgen registration is not frozen");
        Map<ResourceLocation,WorldgenContribution> result = new LinkedHashMap<>();
        FACTORIES.forEach((id, factory) -> result.put(id, Objects.requireNonNull(factory.apply(world,terrain))));
        return Collections.unmodifiableMap(result);
    }
    public static void decorateExternal(World world, Random random, int x, int z) {
        // Preserve the established AS stream with one contributor; other modules
        // get independent deterministic streams so adding one cannot consume another's RNG.
        long seed = EXTERNAL.size() == 1 ? 0L : random.nextLong();
        for (Map.Entry<ResourceLocation,ExternalDecorator> entry : EXTERNAL.entrySet())
            entry.getValue().decorate(world, EXTERNAL.size() == 1 ? random : new Random(seed ^ entry.getKey().toString().hashCode()), x,z);
    }
    private static void mutable() { if (frozen) throw new IllegalStateException("Register Sculk contributions before loadComplete"); }
}
