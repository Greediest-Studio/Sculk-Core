package sculk.core.client;

import java.util.*;
import java.util.function.Predicate;
import net.minecraft.world.World;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.IRenderHandler;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/** Addon skies select by current biome; a Core-only world uses its dark vanilla sky. */
@SideOnly(Side.CLIENT)
public final class CoreSky {
    public static final IRenderHandler CLOUDS = new IRenderHandler() {
        @Override public void render(float ticks, net.minecraft.client.multiplayer.WorldClient world, net.minecraft.client.Minecraft client) { }
    };
    private static final SortedMap<String,Entry> SKIES = new TreeMap<>();
    private static final IRenderHandler DISPATCH = new IRenderHandler() {
        @Override public void render(float ticks, net.minecraft.client.multiplayer.WorldClient world, net.minecraft.client.Minecraft client) {
            for (Entry entry : SKIES.values()) if (entry.matches.test(world)) { entry.renderer.render(ticks,world,client); return; }
        }
    };
    public static void register(ResourceLocation id, Predicate<World> matches, IRenderHandler renderer) {
        if (SKIES.putIfAbsent(id.toString(),new Entry(matches,renderer)) != null) throw new IllegalArgumentException("Duplicate sky " + id);
    }
    public static IRenderHandler renderFor(World world) { return DISPATCH; }
    private static final class Entry {
        final Predicate<World> matches; final IRenderHandler renderer;
        Entry(Predicate<World> matches,IRenderHandler renderer) { this.matches=matches;this.renderer=renderer; }
    }
}
