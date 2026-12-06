package sculk.core.compatmap;

import net.minecraft.client.resources.I18n;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.WeakHashMap;
import sculk.core.world.SculkHeight;
import sculk.core.world.SculkVerticalBiomes;
import xy177.farmersfuturedelight.common.world.biome.FFDVerticalBiome;
import xy177.farmersfuturedelight.common.world.biome.FFDVerticalBiomeManager;
import xy177.farmersfuturedelight.common.world.deep.DeepCaves;
import xy177.farmersfuturedelight.common.world.nether.NetherApiCompat;
import xy177.farmersfuturedelight.common.world.nether.NetherGeneration;
import xy177.farmersfuturedelight.core.FFDHeightHooks;

/** Read-only client queries. FFD owns height translation and synced biome palettes. */
public final class VerticalBiomeText {
    private static final Map<World, Map<BlockPos, Cached>> CACHE = new WeakHashMap<>();
    private VerticalBiomeText() { }

    public static String[] lines(World world, BlockPos pos, String surfaceName) {
        String surface = BiomeNames.readable(surfaceName);
        if (!MapBiomeSettings.enabled || world == null || !world.isRemote || !supported(world)
                || world.getChunkProvider().getLoadedChunk(pos.getX() >> 4, pos.getZ() >> 4) == null)
            return new String[]{surface};

        // A map can render hundreds of times per second. Limit column scans to
        // twice a second; use wall time so a paused map can still receive palettes.
        Map<BlockPos, Cached> entries = CACHE.computeIfAbsent(world, ignored -> new LinkedHashMap<BlockPos, Cached>() {
            @Override protected boolean removeEldestEntry(Map.Entry<BlockPos, Cached> eldest) { return size() > 64; }
        });
        String language = net.minecraft.client.Minecraft.getMinecraft().getLanguageManager().getCurrentLanguage().getLanguageCode();
        long now = System.nanoTime();
        Cached cached = entries.get(pos);
        if (cached != null && now - cached.time < 500_000_000L && cached.surface.equals(surface)
                && cached.language.equals(language) && cached.legacy == SculkHeight.legacyMode()) return cached.lines.clone();

        boolean core = SculkVerticalBiomes.owns(world);
        boolean deep = DeepCaves.isDeepCaves(world);
        int min = core ? SculkHeight.minY() : deep ? 0 : FFDHeightHooks.minY(world);
        int ceiling = core ? SculkHeight.seaLevel() : deep ? DeepCaves.ROOF : world.getSeaLevel();
        boolean nether = NetherGeneration.isModern(world) || NetherApiCompat.isWorld(world);
        int y = Math.max(min + 2, nether ? pos.getY() : Math.min(pos.getY(), ceiling - 3));
        FFDVerticalBiome biome = FFDVerticalBiomeManager.getBiome(world, new BlockPos(pos.getX(), y, pos.getZ()));
        // Above the cave layer, find the closest cave below this column. Inside it,
        // preserve the biome at the viewer's height rather than guessing a deeper one.
        if (!nether && pos.getY() >= ceiling && !biome.isCave()) {
            for (int sampleY = y - 4; sampleY >= min + 2; sampleY -= 4) {
                biome = FFDVerticalBiomeManager.getBiome(world, new BlockPos(pos.getX(), sampleY, pos.getZ()));
                if (biome.isCave()) break;
            }
        }
        String underground = "None";
        if (biome != FFDVerticalBiome.NONE && (biome.isCave() || nether)) {
            // Match legacy map names regardless of the client's language. Title
            // translations remain independent of this map-only presentation.
            underground = BiomeNames.readable(biome.registryPath());
        }
        String[] result = {I18n.format("sculk_core.map.surface", surface),
                I18n.format("sculk_core.map.underground", underground)};
        entries.put(pos.toImmutable(), new Cached(now, surface, language, result));
        return result.clone();
    }

    private static final class Cached {
        final long time;
        final String surface, language;
        final String[] lines;
        final boolean legacy = SculkHeight.legacyMode();
        Cached(long time, String surface, String language, String[] lines) {
            this.time=time; this.surface=surface; this.language=language; this.lines=lines;
        }
    }

    private static boolean supported(World world) {
        return SculkVerticalBiomes.owns(world) || DeepCaves.isDeepCaves(world)
                || FFDHeightHooks.isExtended(world) || NetherGeneration.isModern(world)
                || NetherApiCompat.isWorld(world);
    }
}
