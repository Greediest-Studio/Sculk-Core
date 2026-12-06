package sculk.core.test;

import com.google.gson.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldServer;
import net.minecraft.world.biome.Biome;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fml.common.*;
import net.minecraftforge.fml.common.event.*;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import sculk.core.SculkCore;
import sculk.core.api.SculkWorldgenRegistry;
import sculk.core.world.*;
import xy177.farmersfuturedelight.common.world.biome.FFDVerticalBiomeManager;

/** Simulates independent surface and underground addons, with no AS installation. */
@Mod(modid="sculk_layer_smoke",version="1test",dependencies="required-after:sculk_core")
@Mod.EventBusSubscriber(modid="sculk_layer_smoke")
public final class LayerSmoke {
    private static final boolean ENABLED=Boolean.getBoolean("sculk.test.layers");
    private static Biome surface,shallow,deep;
    private byte[] oldConfig;
    @SubscribeEvent public static void biomes(RegistryEvent.Register<Biome> event) {
        if(!ENABLED)return;
        surface=biome("surface_addon:plains");shallow=biome("cave_addon:shallow");deep=biome("cave_addon:deep");
        event.getRegistry().registerAll(surface,shallow,deep);
    }
    private static Biome biome(String id) { return new Biome(new Biome.BiomeProperties(id)){}.setRegistryName(id); }
    @Mod.EventHandler public void init(FMLInitializationEvent event) throws Exception {
        if(!ENABLED)return;
        oldConfig=Files.readAllBytes(Paths.get("config/sculks_of_arda.cfg"));
        SculkWorldgenRegistry.registerBiome(new ResourceLocation("surface_addon:world"),surface,climate(0),SculkWorldgenRegistry.Layer.SURFACE);
        SculkWorldgenRegistry.registerBiome(new ResourceLocation("cave_addon:world"),shallow,climate(.25),SculkWorldgenRegistry.Layer.UNDERGROUND);
        SculkWorldgenRegistry.registerBiome(new ResourceLocation("cave_addon:world"),deep,climate(1.5),SculkWorldgenRegistry.Layer.UNDERGROUND);
    }
    private static JsonObject climate(double depth) {
        JsonObject value=new JsonObject();
        for(String axis:new String[]{"temperature","humidity","continentalness","erosion","weirdness"}) {
            JsonArray range=new JsonArray();range.add(-1000);range.add(1000);value.add(axis,range);
        }
        value.addProperty("depth",depth);value.addProperty("offset",0);return value;
    }
    @Mod.EventHandler public void started(FMLServerStartedEvent event) {
        if(!ENABLED)return;
        JsonObject report=new JsonObject();
        try {
            check(!Loader.isModLoaded("sculks_of_arda"),"No AS present");
            check(SculkCore.DIMENSION_ID==739,"Old numeric ID imported");
            check(SculkHeight.legacyMode()==Boolean.getBoolean("sculk.test.legacy"),"Old height mode imported");
            check(Arrays.equals(oldConfig,Files.readAllBytes(Paths.get("config/sculks_of_arda.cfg"))),"Old config unchanged");
            DimensionManager.initDimension(739);WorldServer world=DimensionManager.getWorld(739);
            SculkBiomeProvider provider=(SculkBiomeProvider)world.getBiomeProvider();
            Set<String> seen=new TreeSet<>();boolean verticalTransition=false;
            for(int x=-128;x<=128;x+=32) for(int z=-128;z<=128;z+=32) {
                Biome first=null;
                for(int y=-56;y<provider.undergroundCeiling(x,z)-4;y+=8) {
                    Biome cave=provider.undergroundBiome(x,y,z);
                    check(cave==shallow||cave==deep,"Underground chooses only cave addon");
                    check(provider.getBiome(new BlockPos(x,SculkHeight.toWorldY(y),z))==surface,"Surface map remains independent of depth");
                    seen.add(cave.getRegistryName().toString());
                    if(first!=null&&first!=cave)verticalTransition=true;
                    first=cave;
                }
            }
            check(seen.size()==2&&verticalTransition,"Different cave biomes at different Y in the same column");
            Set<String> queried=new TreeSet<>();
            for(int y=-52;y<48;y+=4) {
                ResourceLocation id=FFDVerticalBiomeManager.getBiome(world,new BlockPos(8,SculkHeight.toWorldY(y),8)).registryName();
                if(id!=null)queried.add(id.toString());
            }
            check(queried.contains(shallow.getRegistryName().toString())&&queried.contains(deep.getRegistryName().toString()),"FFD query preserves both vertical layers");
            report.add("caveBiomes",new Gson().toJsonTree(seen));report.add("ffdBiomes",new Gson().toJsonTree(queried));
            report.addProperty("verticalTransition",verticalTransition);report.addProperty("configurationMigration",true);report.addProperty("success",true);
        }catch(Throwable failure){report.addProperty("success",false);report.addProperty("error",failure.toString());failure.printStackTrace();}
        finally {
            try{Files.write(Paths.get(System.getProperty("sculk.test.output")),new GsonBuilder().setPrettyPrinting().create().toJson(report).getBytes(StandardCharsets.UTF_8));}catch(Exception failure){failure.printStackTrace();}
            FMLCommonHandler.instance().getMinecraftServerInstance().initiateShutdown();
        }
    }
    private static void check(boolean condition,String message){if(!condition)throw new AssertionError(message);}
}
