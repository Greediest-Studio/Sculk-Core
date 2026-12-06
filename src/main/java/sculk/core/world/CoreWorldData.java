package sculk.core.world;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.block.Block;
import net.minecraft.block.properties.IProperty;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.registry.ForgeRegistries;
import xy177.farmersfuturedelight.core.FFDHeightHooks;
import xy177.farmersfuturedelight.common.worldgen.FFDJigsawPlacement;

/** Core-owned terrain settings and modern-state resolution, independent of addons. */
public final class CoreWorldData {
    private static final JsonObject SETTINGS = load();
    private CoreWorldData() { }
    private static JsonObject load() {
        try (InputStream input = CoreWorldData.class.getResourceAsStream("/assets/sculk_core/worldgen/terrain.json")) {
            if (input == null) throw new IllegalStateException("Missing Sculk Core terrain definition");
            return new JsonParser().parse(new InputStreamReader(input, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException error) { throw new IllegalStateException(error); }
    }
    public static JsonObject settings() { return new JsonParser().parse(SETTINGS.toString()).getAsJsonObject(); }
    public static String text(JsonObject object,String key,String fallback) { return object.has(key) ? object.get(key).getAsString() : fallback; }
    public static int integer(JsonObject object,String key,int fallback) { return object.has(key) ? object.get(key).getAsInt() : fallback; }
    public static float number(JsonObject object,String key,float fallback) { return object.has(key) ? object.get(key).getAsFloat() : fallback; }
    public static int minY(World world) { return FFDHeightHooks.minY(world); }
    public static int maxY(World world) { return FFDHeightHooks.maxYExclusive(world); }
    public static boolean validHeight(World world,int y) { return y > minY(world) && y < maxY(world)-1; }
    public static IBlockState state(JsonObject object) {
        StringBuilder text = new StringBuilder(object.get("Name").getAsString());
        JsonObject properties = object.getAsJsonObject("Properties");
        if (properties != null && !properties.entrySet().isEmpty()) {
            StringJoiner joined = new StringJoiner(",", "[", "]");
            properties.entrySet().forEach(entry -> joined.add(entry.getKey()+"="+entry.getValue().getAsString()));
            text.append(joined);
        }
        return state(text.toString());
    }
    public static IBlockState state(String name) {
        IBlockState state = FFDJigsawPlacement.parseFinalState(name);
        if (state == null || state.getBlock() == Blocks.AIR && !name.equals("minecraft:air"))
            throw new IllegalStateException("Sculk Core requires an enabled FFD provider for " + name);
        return state;
    }
}
