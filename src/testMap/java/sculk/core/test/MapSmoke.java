package sculk.core.test;

import com.google.gson.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.lang.reflect.Method;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.init.Biomes;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.world.*;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import sculk.core.SculkCore;
import sculk.core.compatheight.SculkHeightSettings;
import sculk.core.compatmap.*;
import sculk.core.world.SculkHeight;
import xy177.farmersfuturedelight.common.FFDConfig;
import xy177.farmersfuturedelight.common.world.biome.*;
import xy177.farmersfuturedelight.common.world.deep.DeepCaves;
import xaero.hud.minimap.info.BuiltInInfoDisplays;
import xaero.hud.minimap.info.render.compile.InfoDisplayCompiler;

@Mod(modid="sculk_map_test", name="Sculk Map Test", version="1", dependencies="required-after:sculk_core;required-after:xaerominimap;required-after:xaeroworldmap")
public final class MapSmoke {
    private boolean done;
    private final List<String> assertions = new ArrayList<>();
    @Mod.EventHandler public void init(FMLInitializationEvent event) { MinecraftForge.EVENT_BUS.register(this); }
    private void check(boolean result, String name) {
        if (!result) throw new AssertionError(name);
        assertions.add(name);
    }
    @SubscribeEvent public void tick(TickEvent.ClientTickEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (done || event.phase != TickEvent.Phase.END || !(mc.currentScreen instanceof GuiMainMenu)) return;
        done=true;
        JsonObject report=new JsonObject();
        WorldClient original=mc.world;
        try {
            check(MapBiomeSettings.enabled, "Config enabled before client test");
            check(injected(InfoDisplayCompiler.class), "Real Minimap compiler transformed by Mixin");
            check(injected(Class.forName("xaero.map.gui.GuiMap")), "Real World Map GuiMap transformed by Mixin");
            check(BiomeNames.readable("sculk_plains").equals("Sculk Plains"), "Snake case normalized");
            check(BiomeNames.readable("Extreme Hills").equals("Extreme Hills"), "Existing display name preserved");
            check(BiomeNames.readable("幽匿平原").equals("幽匿平原"), "Localized name preserved");
            for (boolean legacy : new boolean[]{false,true}) {
                SculkHeightSettings.LEGACY_HEIGHT_MODE=legacy;
                WorldClient world=world(SculkCore.DIMENSION_ID);
                mc.world=world;
                fill(world, FFDVerticalBiome.byRegistryName(SculkCore.FALLBACK.getRegistryName()));
                BlockPos surface=new BlockPos(8,SculkHeight.seaLevel()+20,8);
                String[] text=VerticalBiomeText.lines(world,surface,"sculk_plains");
                check(text.length==2 && text[0].contains("Sculk Plains") && text[1].contains("Sculk Depths"), "Core surface/cave lines legacy="+legacy+" "+Arrays.toString(text));
                InfoDisplayCompiler compiler=new InfoDisplayCompiler() { };
                BuiltInInfoDisplays.BIOME.setState(true);
                List<ITextComponent> compiled=compiler.compile(BuiltInInfoDisplays.BIOME,null,1000,surface);
                check(compiled.size()==2, "Actual Xaero compiler returns two separate lines legacy="+legacy);
                BuiltInInfoDisplays.BIOME.setState(false);
                check(compiler.compile(BuiltInInfoDisplays.BIOME,null,1000,surface).isEmpty(), "Xaero biome toggle respected legacy="+legacy);
                BuiltInInfoDisplays.BIOME.setState(true);
                MapBiomeSettings.enabled=false;
                check(compiler.compile(BuiltInInfoDisplays.BIOME,null,1000,surface).size()==1, "Core disabled leaves Xaero single line legacy="+legacy);
                MapBiomeSettings.enabled=true;
                check(VerticalBiomeText.lines(world,new BlockPos(100000,30,100000),"sculk_plains").length==1,
                        "Unloaded columns never get fabricated vertical data legacy="+legacy);
            }
            WorldClient deep=world(FFDConfig.deepCavesDimensionId);
            mc.world=deep;
            fill(deep,FFDVerticalBiome.LUSH_CAVES);
            // Split in source coordinates: physical y=32 corresponds to -32.
            for(int cx=-1;cx<=1;cx++) for(int cz=-1;cz<=1;cz++) {
                int[] cells=new int[FFDVerticalBiomeData.ENTRY_COUNT];
                for(int y=0;y<FFDVerticalBiomeData.CELLS_Y;y++) for(int i=0;i<16;i++)
                    cells[y*16+i]=(y*4-64 < -24 ? FFDVerticalBiome.LUSH_CAVES : FFDVerticalBiome.DRIPSTONE_CAVES).id();
                FFDVerticalBiomeManager.put(deep,cx,cz,new FFDVerticalBiomeData(cells));
            }
            check(DeepCaves.isDeepCaves(deep), "FFD deep dimension recognized");
            check(VerticalBiomeText.lines(deep,new BlockPos(8,DeepCaves.OFFSET-40,8),"Plains")[1].contains("Lush Caves"), "FFD Deep Caves applies source height offset once");
            check(VerticalBiomeText.lines(deep,new BlockPos(8,DeepCaves.OFFSET-8,8),"Plains")[1].contains("Dripstone Caves"), "FFD underground name changes with actual height");
            mc.getLanguageManager().setCurrentLanguage(new net.minecraft.client.resources.Language("zh_cn", "CN", "简体中文", false));
            mc.gameSettings.language="zh_cn";
            mc.refreshResources();
            String chineseUi = VerticalBiomeText.lines(deep,new BlockPos(8,DeepCaves.OFFSET-40,8),"Plains")[1];
            check(chineseUi.equals("Lush Caves（地下）"), "Chinese UI keeps English underground name and localized suffix");
            fill(deep,FFDVerticalBiome.NONE);
            check(VerticalBiomeText.lines(deep,new BlockPos(9,20,8),"Plains")[1].equals("None（地下）"), "Missing underground biome displays None");
            WorldClient ordinary=world(0);
            mc.world=ordinary;
            check(VerticalBiomeText.lines(ordinary,new BlockPos(8,70,8),"Plains").length==1, "Ordinary unsupported world retains one line");
            report.addProperty("success",true);
        } catch(Throwable failure) {
            failure.printStackTrace();report.addProperty("success",false);report.addProperty("error",failure.toString());
        } finally {
            mc.world=original;
            report.add("assertions",new Gson().toJsonTree(assertions));
            try {
                Path output=Paths.get(System.getProperty("sculk.mapTest.output"));
                Files.createDirectories(output.getParent());
                Files.write(output,new GsonBuilder().setPrettyPrinting().create().toJson(report).getBytes(StandardCharsets.UTF_8));
            } catch(Exception e) { throw new RuntimeException(e); }
            mc.shutdown();
        }
    }
    private static boolean injected(Class<?> type) {
        for(Method method:type.getDeclaredMethods()) if(method.getName().contains("sculk$biomeLines")) return true;
        return false;
    }
    private static WorldClient world(int id) {
        return new WorldClient(null,new WorldSettings(123,GameType.CREATIVE,false,false,WorldType.DEFAULT),
                id,EnumDifficulty.NORMAL,Minecraft.getMinecraft().profiler);
    }
    private static void fill(WorldClient world,FFDVerticalBiome biome) {
        for(int x=-1;x<=1;x++) for(int z=-1;z<=1;z++) {
            world.getChunkProvider().loadChunk(x,z);
            Arrays.fill(world.getChunk(x,z).getBiomeArray(),(byte)net.minecraft.world.biome.Biome.getIdForBiome(Biomes.PLAINS));
            int[] cells=new int[FFDVerticalBiomeData.ENTRY_COUNT];Arrays.fill(cells,biome.id());
            FFDVerticalBiomeManager.put(world,x,z,new FFDVerticalBiomeData(cells));
        }
    }
}
