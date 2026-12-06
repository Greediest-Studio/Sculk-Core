package sculk.core.world;

import com.google.gson.*;
import java.lang.reflect.*;
import java.util.*;
import xy177.farmersfuturedelight.common.world.terrain.FFDDensityFunction;
import xy177.farmersfuturedelight.common.world.terrain.FFDModernWorldgenData;

/** Executes the source density graph with FFD's modern noise implementation. */
public final class SculkModernNoise {
    static final int MIN_Y = -64, MAX_Y = 320, CELL_XZ = 4, CELL_Y = 8;
    private static final int GRID_SIDE = 5, GRID_HEIGHT = 49, GRID_VOLUME = GRID_SIDE * GRID_SIDE * GRID_HEIGHT;
    private static final Method PARSE, COMPONENTS;
    static {
        try {
            PARSE = FFDModernWorldgenData.class.getDeclaredMethod("parse", JsonElement.class);
            COMPONENTS = FFDModernWorldgenData.class.getDeclaredMethod("parseFinalDensityComponents", JsonElement.class);
            PARSE.setAccessible(true); COMPONENTS.setAccessible(true);
        } catch (ReflectiveOperationException exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }
    private final ThreadLocal<Context> contexts;
    public SculkModernNoise(long seed) { contexts = ThreadLocal.withInitial(() -> new Context(seed)); }

    public double climate(String field, int x, int y, int z) {
        FFDDensityFunction function = contexts.get().climate.get(field);
        if (function == null) throw new IllegalArgumentException("Unknown Sculk climate field " + field);
        return function.sample(x, y, z);
    }
    public int surfaceDepth(int x, int z) {
        FFDModernWorldgenData data = contexts.get().data;
        return (int) (data.sampleNoise("minecraft:surface", x, 0, z) * 2.75D + 3D
                + data.positionalRandomAt(x, 0, z).nextDouble() * .25D);
    }
    public float surfaceRandom(String id, int x, int y, int z) {
        return contexts.get().data.positionalFactory(id).at(x, y, z).nextFloat();
    }
    public FFDModernWorldgenData data() { return contexts.get().data; }
    public int preliminaryHeight(int x, int z) { return contexts.get().preliminary(x, z); }
    public ChunkNoise chunk(int chunkX, int chunkZ) {
        Context context = contexts.get();
        long key = ((long) chunkX << 32) ^ (chunkZ & 0xffffffffL);
        ChunkNoise result = context.chunks.get(key);
        if (result == null) {
            result = new ChunkNoise(context, chunkX, chunkZ);
            context.chunks.put(key, result);
        }
        return result;
    }
    public int height(int x, int z) {
        Context context = contexts.get();
        long key = ((long) x << 32) ^ (z & 0xffffffffL);
        Integer result = context.heights.get(key);
        if (result == null) {
            result = chunk(x >> 4, z >> 4).height(x & 15, z & 15);
            context.heights.put(key, result);
        }
        return result;
    }
    /** Highest retained solid noise block; removed islands cannot become a false ceiling. */
    public int heightBelow(int x, int z, int sourceMaxYExclusive) {
        return chunk(x >> 4, z >> 4).heightBelow(x & 15, z & 15, sourceMaxYExclusive);
    }

    private static FFDDensityFunction parse(FFDModernWorldgenData data, JsonElement json) {
        try { return (FFDDensityFunction) PARSE.invoke(data, json); }
        catch (ReflectiveOperationException exception) { throw failure("density function", exception); }
    }
    private static IllegalStateException failure(String kind, ReflectiveOperationException exception) {
        Throwable cause = exception instanceof InvocationTargetException ? ((InvocationTargetException) exception).getCause() : exception;
        return new IllegalStateException("FFD cannot execute the Sculk " + kind, cause);
    }
    private static <T> Map<Long, T> bounded(int limit) {
        return new LinkedHashMap<Long, T>(limit, .75F, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<Long, T> eldest) { return size() > limit; }
        };
    }
    private static final class Context {
        final FFDModernWorldgenData data;
        final FFDDensityFunction[] density;
        final Map<String, FFDDensityFunction> climate = new HashMap<>();
        final FFDDensityFunction initial;
        final Map<Long, double[]> nodes = bounded(32768);
        final Map<Long, Integer> preliminary = bounded(32768);
        final Map<Long, ChunkNoise> chunks = bounded(64);
        // Biome/ore queries need only the final column height. Keep these small
        // results after structure planning evicts the much larger density grids.
        final Map<Long, Integer> heights = bounded(32768);
        Context(long seed) {
            data = new FFDModernWorldgenData(seed, 32768);
            JsonObject settings = CoreWorldData.settings();
            JsonObject router = settings.getAsJsonObject("noise_router");
            for (String field : Arrays.asList("temperature", "vegetation", "continents", "erosion", "depth", "ridges"))
                climate.put(field, parse(data, router.get(field)));
            initial = parse(data, router.get("initial_density_without_jaggedness"));
            // 1.21.1 puts the constant multiplier outside interpolation; FFD's
            // newer schema puts it inside. Constant scaling commutes with
            // trilinear interpolation, so preserve it while normalizing shape.
            JsonObject finalJson = new JsonParser().parse(router.getAsJsonObject("final_density").toString()).getAsJsonObject();
            JsonObject squeezed = finalJson.getAsJsonObject("argument1");
            JsonObject scale = squeezed.getAsJsonObject("argument");
            if (CoreWorldData.text(scale, "type", "").endsWith(":mul")) {
                JsonObject interpolated = scale.getAsJsonObject("argument2");
                if (!CoreWorldData.text(interpolated, "type", "").endsWith(":interpolated"))
                    throw new IllegalArgumentException("Unexpected source final density interpolation");
                JsonObject scaled = new JsonParser().parse(scale.toString()).getAsJsonObject();
                scaled.add("argument2", interpolated.get("argument"));
                JsonObject normalized = new JsonObject();
                normalized.addProperty("type", "minecraft:interpolated"); normalized.add("argument", scaled);
                squeezed.add("argument", normalized);
            }
            try {
                FFDModernWorldgenData.FinalDensityComponents components =
                        (FFDModernWorldgenData.FinalDensityComponents) COMPONENTS.invoke(data, finalJson);
                density = new FFDDensityFunction[]{components.main(), components.noodleToggle(), components.noodleThickness(),
                        components.noodleRidgeA(), components.noodleRidgeB()};
            } catch (ReflectiveOperationException exception) { throw failure("final density", exception); }
        }
        int preliminary(int x, int z) {
            x = Math.floorDiv(x, CELL_XZ) * CELL_XZ; z = Math.floorDiv(z, CELL_XZ) * CELL_XZ;
            long key = ((long) x << 32) ^ (z & 0xffffffffL);
            Integer result = preliminary.get(key);
            if (result == null) {
                result = Integer.MAX_VALUE;
                for (int y = MAX_Y; y >= MIN_Y; y -= CELL_Y) if (initial.sample(x, y, z) > .390625D) { result = y; break; }
                preliminary.put(key, result);
            }
            return result;
        }
        double[] node(int x, int y, int z) {
            long key = ((x >> 2) & 0x3ffffffL) << 32 | ((z >> 2) & 0x3ffffffL) << 6 | ((y - MIN_Y) >> 3);
            double[] values = nodes.get(key);
            if (values == null) {
                values = new double[density.length];
                for (int field = 0; field < values.length; field++) values[field] = density[field].sample(x, y, z);
                nodes.put(key, values);
            }
            return values;
        }
    }
    static final class ChunkNoise {
        private final double[][] values = new double[5][GRID_VOLUME];
        private final int[] heights = new int[256];
        private final int[] retainedHeights = new int[256];
        private int retainedMaxY = Integer.MIN_VALUE;
        ChunkNoise(Context context, int chunkX, int chunkZ) {
            Arrays.fill(heights, Integer.MIN_VALUE);
            for (int x = 0; x < GRID_SIDE; x++) for (int z = 0; z < GRID_SIDE; z++) for (int y = 0; y < GRID_HEIGHT; y++) {
                double[] node = context.node((chunkX << 4) + x * CELL_XZ, MIN_Y + y * CELL_Y, (chunkZ << 4) + z * CELL_XZ);
                for (int field = 0; field < values.length; field++) values[field][index(x, y, z)] = node[field];
            }
        }
        private static int index(int x, int y, int z) { return (y * GRID_SIDE + z) * GRID_SIDE + x; }
        public int height(int x, int z) {
            int index = x + z * 16;
            if (heights[index] != Integer.MIN_VALUE) return heights[index];
            Column column = column(x, z);
            int result = MIN_Y;
            for (int y = MAX_Y - 1; y >= MIN_Y; y--) if (column.density(y) > 0D) { result = y; break; }
            return heights[index] = result;
        }
        public int heightBelow(int x, int z, int sourceMaxYExclusive) {
            if (sourceMaxYExclusive >= MAX_Y) return height(x, z);
            if (sourceMaxYExclusive <= MIN_Y) return MIN_Y;
            if (retainedMaxY != sourceMaxYExclusive) {
                retainedMaxY = sourceMaxYExclusive;
                Arrays.fill(retainedHeights, Integer.MIN_VALUE);
            }
            int index = x + z * 16;
            if (retainedHeights[index] != Integer.MIN_VALUE) return retainedHeights[index];
            Column column = column(x, z);
            int result = MIN_Y;
            for (int y = sourceMaxYExclusive - 1; y >= MIN_Y; y--)
                if (column.density(y) > 0D) { result = y; break; }
            return retainedHeights[index] = result;
        }
        double density(int x, int y, int z) { return column(x, z).density(y); }
        Column column(int x, int z) { return new Column(x, z); }
        final class Column {
            private final int xCell, zCell;
            private final double xFraction, zFraction;
            private final double[] lower = new double[5], upper = new double[5];
            private int cachedY = Integer.MIN_VALUE;
            Column(int x, int z) {
                xCell = x / CELL_XZ; zCell = z / CELL_XZ;
                xFraction = (x % CELL_XZ) / (double) CELL_XZ; zFraction = (z % CELL_XZ) / (double) CELL_XZ;
            }
            double density(int y) {
                int cell = Math.max(0, Math.min(GRID_HEIGHT - 2, Math.floorDiv(y - MIN_Y, CELL_Y)));
                if (cell != cachedY) {
                    cachedY = cell;
                    for (int field = 0; field < values.length; field++) {
                        lower[field] = plane(values[field], cell);
                        upper[field] = plane(values[field], cell + 1);
                    }
                }
                double fraction = (y - MIN_Y - cell * CELL_Y) / (double) CELL_Y;
                return FFDModernWorldgenData.FinalDensityComponents.combine(lerp(fraction, lower[0], upper[0]),
                        lerp(fraction, lower[1], upper[1]), lerp(fraction, lower[2], upper[2]),
                        lerp(fraction, lower[3], upper[3]), lerp(fraction, lower[4], upper[4]));
            }
            private double plane(double[] field, int y) {
                double north = lerp(xFraction, field[index(xCell, y, zCell)], field[index(xCell + 1, y, zCell)]);
                double south = lerp(xFraction, field[index(xCell, y, zCell + 1)], field[index(xCell + 1, y, zCell + 1)]);
                return lerp(zFraction, north, south);
            }
        }
        private static double lerp(double t, double a, double b) { return a + t * (b - a); }
    }
}
