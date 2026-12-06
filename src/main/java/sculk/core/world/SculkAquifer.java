package sculk.core.world;

import java.util.*;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import xy177.farmersfuturedelight.common.world.noise.FFDXoroshiroRandom;
import xy177.farmersfuturedelight.common.world.terrain.FFDModernWorldgenData;
import xy177.farmersfuturedelight.common.world.terrain.FFDNoiseRouter;

/** Local underground pressure aquifers, with no global ocean fill. */
public final class SculkAquifer {
    private static final int DRY = -4064;
    private static final int[][] SURFACE_CHECKS = {{0,0},{-2,-1},{-1,-1},{0,-1},{1,-1},{-3,0},{-2,0},{-1,0},{1,0},{-2,1},{-1,1},{0,1},{1,1}};
    private final SculkModernNoise noise;
    private final FFDNoiseRouter router;
    private final FFDXoroshiroRandom.PositionalFactory random;
    private final Status water, lava = new Status(-54, Blocks.LAVA.getDefaultState());
    private final int minX, minY, minZ, width, depth, skipAbove;
    private final int[] cellX, cellY, cellZ;
    private final boolean[] located;
    private final Status[] statuses;
    private final int[] terrainHeights = new int[256];
    private final int[] nearest = new int[4], distances = new int[4];
    private boolean schedule;
    private double barrier;

    SculkAquifer(SculkModernNoise noise, int chunkX, int chunkZ, IBlockState fluid) {
        this.noise = noise;
        Arrays.fill(terrainHeights, Integer.MIN_VALUE);
        FFDModernWorldgenData data = noise.data();
        router = data.router(); random = data.positionalFactory("minecraft:aquifer");
        // The world's 65/129 reference height divides biome layers. It is not
        // a water table: globally connected low terrain must remain dry.
        water = new Status(DRY, fluid);
        minX = Math.floorDiv((chunkX << 4) - 5, 16); minZ = Math.floorDiv((chunkZ << 4) - 5, 16);
        width = Math.floorDiv((chunkX << 4) + 10, 16) + 2 - minX;
        depth = Math.floorDiv((chunkZ << 4) + 10, 16) + 2 - minZ;
        minY = Math.floorDiv(SculkModernNoise.MIN_Y + 1, 12) - 1;
        int layers = Math.floorDiv(SculkModernNoise.MAX_Y + 1, 12) + 2 - minY;
        int count = width * depth * layers;
        cellX = new int[count]; cellY = new int[count]; cellZ = new int[count];
        located = new boolean[count]; statuses = new Status[count];
        int highest = SculkModernNoise.MIN_Y;
        for (int x = minX * 16; x <= (minX + width - 1) * 16 + 9; x += 4)
            for (int z = minZ * 16; z <= (minZ + depth - 1) * 16 + 9; z += 4) {
                int surface = noise.preliminaryHeight(x, z);
                if (surface != Integer.MAX_VALUE) highest = Math.max(highest, surface);
            }
        skipAbove = (Math.floorDiv(highest + 20, 12) + 1) * 12 + 10;
    }

    /** null means rock; air and fluids are explicit states. */
    IBlockState substance(int x, int y, int z, double density) {
        schedule = false;
        if (density > 0D) return null;
        int column = (x & 15) + (z & 15) * 16;
        if (terrainHeights[column] == Integer.MIN_VALUE) terrainHeights[column] = noise.height(x, z);
        // Aquifers may fill sealed cavities, never open space above the terrain.
        if (y > terrainHeights[column]) return Blocks.AIR.getDefaultState();
        Status global = global(y);
        if (y > skipAbove || global.type.getBlock() == Blocks.LAVA) return global.at(y);
        Arrays.fill(distances, Integer.MAX_VALUE);
        int gx = Math.floorDiv(x - 5, 16), gy = Math.floorDiv(y + 1, 12), gz = Math.floorDiv(z - 5, 16);
        for (int dx = 0; dx < 2; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = 0; dz < 2; dz++) {
            int index = index(gx + dx, gy + dy, gz + dz);
            locate(index, gx + dx, gy + dy, gz + dz);
            int ox = x - cellX[index], oy = y - cellY[index], oz = z - cellZ[index];
            int distance = ox * ox + oy * oy + oz * oz;
            for (int rank = 0; rank < 4; rank++) if (distance <= distances[rank]) {
                for (int move = 3; move > rank; move--) { distances[move] = distances[move - 1]; nearest[move] = nearest[move - 1]; }
                distances[rank] = distance; nearest[rank] = index; break;
            }
        }
        Status first = status(nearest[0]);
        IBlockState fluid = first.at(y);
        double a = similarity(distances[0], distances[1]);
        if (a <= 0D) { schedule = a >= -.76D && !first.same(status(nearest[1])); return fluid; }
        if (fluid.getBlock() == Blocks.WATER && global(y - 1).at(y - 1).getBlock() == Blocks.LAVA) {
            schedule = true; return fluid;
        }
        barrier = Double.NaN;
        Status second = status(nearest[1]), third = status(nearest[2]);
        if (density + a * pressure(x, y, z, first, second) > 0D) return null;
        double b = similarity(distances[0], distances[2]), c = similarity(distances[1], distances[2]);
        if (b > 0D && density + a * b * pressure(x, y, z, first, third) > 0D) return null;
        if (c > 0D && density + a * c * pressure(x, y, z, second, third) > 0D) return null;
        schedule = !first.same(second) || c >= -.76D && !second.same(third) || b >= -.76D && !first.same(third)
                || b >= -.76D && similarity(distances[0], distances[3]) >= -.76D && !first.same(status(nearest[3]));
        return fluid;
    }
    boolean shouldSchedule() { return schedule; }
    private static double similarity(int a, int b) { return 1D - (b - a) / 25D; }
    private int index(int x, int y, int z) { return ((y - minY) * depth + z - minZ) * width + x - minX; }
    private void locate(int index, int x, int y, int z) {
        if (located[index]) return;
        FFDXoroshiroRandom value = random.at(x, y, z);
        cellX[index] = x * 16 + value.nextInt(10); cellY[index] = y * 12 + value.nextInt(9); cellZ[index] = z * 16 + value.nextInt(10);
        located[index] = true;
    }
    private Status global(int y) { return y < -54 ? lava : water; }
    private Status status(int index) {
        Status result = statuses[index];
        if (result == null) statuses[index] = result = fluidStatus(cellX[index], cellY[index], cellZ[index]);
        return result;
    }
    private Status fluidStatus(int x, int y, int z) {
        Status global = global(y);
        int floor = Integer.MAX_VALUE;
        boolean covered = false;
        for (int[] check : SURFACE_CHECKS) {
            int surface = noise.preliminaryHeight(x + check[0] * 16, z + check[1] * 16);
            if (surface == Integer.MAX_VALUE) continue;
            int padded = surface + 8;
            boolean center = check[0] == 0 && check[1] == 0;
            if (center && y - 12 > padded) return global;
            boolean above = y + 12 > padded;
            if ((above || center) && global(padded).at(padded).getBlock() != Blocks.AIR) {
                covered |= center;
                if (above) return global(padded);
            }
            floor = Math.min(floor, surface);
        }
        if (floor == Integer.MAX_VALUE) return new Status(DRY, global.type);
        int level = DRY;
        if (!(router.erosion.sample(x, y, z) < -.225F && router.depth.sample(x, y, z) > .9F)) {
            double influence = covered ? 1D - clamp((floor + 8 - y) / 64D, 0D, 1D) : 0D;
            double flood = clamp(router.fluidLevelFloodedness.sample(x, y, z), -1D, 1D);
            if (flood > .8D - influence * 1.1D) level = global.level;
            else if (flood > .4D - influence * 1.2D) {
                int cy = Math.floorDiv(y, 40);
                double spread = router.fluidLevelSpread.sample(Math.floorDiv(x, 16), cy, Math.floorDiv(z, 16)) * 10D;
                level = Math.min(floor, cy * 40 + 20 + (int) Math.floor(spread / 3D) * 3);
            }
        }
        IBlockState type = global.type;
        if (level <= -10 && level != DRY && type.getBlock() != Blocks.LAVA
                && Math.abs(router.lava.sample(Math.floorDiv(x, 64), Math.floorDiv(y, 40), Math.floorDiv(z, 64))) > .3D)
            type = Blocks.LAVA.getDefaultState();
        return new Status(level, type);
    }
    private double pressure(int x, int y, int z, Status first, Status second) {
        IBlockState a = first.at(y), b = second.at(y);
        if (a.getBlock() == Blocks.LAVA && b.getBlock() == Blocks.WATER || a.getBlock() == Blocks.WATER && b.getBlock() == Blocks.LAVA) return 2D;
        int difference = Math.abs(first.level - second.level);
        if (difference == 0) return 0D;
        double above = y + .5D - (first.level + second.level) * .5D;
        double edge = difference * .5D - Math.abs(above);
        double gradient = above > 0D ? edge / (edge > 0D ? 1.5D : 2.5D) : (edge + 3D) / (edge + 3D > 0D ? 3D : 10D);
        if (gradient < -2D || gradient > 2D) return gradient * 2D;
        if (Double.isNaN(barrier)) barrier = router.barrier.sample(x, y, z);
        return (gradient + barrier) * 2D;
    }
    private static double clamp(double value, double minimum, double maximum) { return Math.max(minimum, Math.min(maximum, value)); }
    private static final class Status {
        final int level;
        final IBlockState type;
        Status(int level, IBlockState type) { this.level = level; this.type = type; }
        IBlockState at(int y) { return y < level ? type : Blocks.AIR.getDefaultState(); }
        boolean same(Status other) { return level == other.level && type == other.type; }
    }
}
