package sculk.core.world;

import com.google.gson.JsonObject;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldServer;
import xy177.farmersfuturedelight.common.world.biome.FFDVerticalBiome;
import xy177.farmersfuturedelight.common.world.biome.FFDVerticalBiomeManager;

/** Checks behaviour at dry low valleys and the exact block-level layer boundary. */
public final class TerrainSemanticsChecks {
    public static JsonObject run(WorldServer world) {
        SculkBiomeProvider provider = (SculkBiomeProvider) world.getBiomeProvider();
        SculkModernNoise noise = provider.terrainNoise();
        int lowValleys = 0, queries = 0;
        for (int cx = -8; cx < 8; cx++) for (int cz = -8; cz < 8; cz++) {
            int x = cx * 16 + 8, z = cz * 16 + 8;
            int top = noise.height(x, z);
            if (top < SculkHeight.SOURCE_SEA_LEVEL - 1) {
                SculkAquifer aquifer = new SculkAquifer(noise, cx, cz, Blocks.WATER.getDefaultState());
                for (int y = top + 1; y < SculkHeight.SOURCE_SEA_LEVEL; y++) {
                    IBlockState state = aquifer.substance(x, y, z, -1D);
                    if (state != Blocks.AIR.getDefaultState()) throw new AssertionError("Low valley filled at " + x + "," + y + "," + z);
                }
                lowValleys++;
            }
            for (int y = SculkHeight.SOURCE_SEA_LEVEL - 2; y <= SculkHeight.SOURCE_SEA_LEVEL + 1; y++) {
                boolean below = y < SculkHeight.SOURCE_SEA_LEVEL;
                if (provider.isUnderground(x,y,z) != below) throw new AssertionError("Terrain-dependent layer boundary");
                BlockPos pos = new BlockPos(x,SculkHeight.toWorldY(y),z);
                if ((FFDVerticalBiomeManager.getBiome(world,pos) != FFDVerticalBiome.NONE) != below)
                    throw new AssertionError("FFD zoom crosses layer boundary at " + pos);
                queries++;
            }
        }
        if (lowValleys == 0) throw new AssertionError("Fixture did not cover any low valleys");
        JsonObject result = new JsonObject();
        result.addProperty("dryLowValleys",lowValleys);result.addProperty("exactBoundaryQueries",queries);
        return result;
    }
}
