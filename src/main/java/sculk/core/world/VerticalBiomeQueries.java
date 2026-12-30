package sculk.core.world;

import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import xy177.farmersfuturedelight.api.biome.VerticalBiomeDefinition;
import xy177.farmersfuturedelight.api.biome.VerticalBiomeRegistry;
import xy177.farmersfuturedelight.common.world.biome.FFDVerticalBiomeManager;
import xy177.farmersfuturedelight.common.world.nether.NetherApiCompat;

/** Shared query rules for the client integrations. Coordinates are physical block positions. */
public final class VerticalBiomeQueries {
    private VerticalBiomeQueries() { }

    public static boolean supported(World world) {
        return FFDVerticalBiomeManager.supported(world) || NetherApiCompat.isWorld(world);
    }

    public static VerticalBiomeDefinition at(World world,BlockPos pos) {
        return VerticalBiomeRegistry.getBiome(world,pos);
    }

    public static boolean isCave(VerticalBiomeDefinition biome) {
        return biome!=null && biome.getCategory()==VerticalBiomeDefinition.Category.CAVE;
    }

    public static boolean isNether(VerticalBiomeDefinition biome) {
        return biome!=null && biome.getCategory()==VerticalBiomeDefinition.Category.NETHER;
    }
}
