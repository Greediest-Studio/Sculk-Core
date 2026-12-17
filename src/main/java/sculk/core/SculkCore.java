package sculk.core;

import java.io.File;
import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.DimensionType;
import net.minecraft.world.biome.Biome;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.config.Configuration;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.*;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import sculk.core.api.SculkWorldgenRegistry;
import sculk.core.compatheight.SculkHeightSettings;
import sculk.core.world.*;

@Mod(modid=SculkCore.MODID,name="Sculk Core",version=BuildInfo.VERSION,acceptedMinecraftVersions="[1.12.2]",
        dependencies="required-after:forge@[14.23.5.2859,);required-after:farmers_future_delight@[1.7.2,)")
@Mod.EventBusSubscriber(modid=SculkCore.MODID)
public final class SculkCore {
    public static final String MODID="sculk_core";
    public static final ResourceLocation WORLD_ID=new ResourceLocation(MODID,"sculk_world");
    public static int DIMENSION_ID=737;
    public static DimensionType TYPE;
    public static final Block PORTAL=new SculkPortalBlock().setRegistryName(MODID,"sculk_world_portal").setTranslationKey("sculk_core.portal");
    public static final Biome FALLBACK=new BaseBiome();
    @Mod.EventHandler public void preInit(FMLPreInitializationEvent event) {
        File path=new File(event.getModConfigurationDirectory(),"sculk_core.cfg");
        boolean first=!path.exists();
        Configuration config=new Configuration(path); config.load();
        sculk.core.compatmap.MapBiomeSettings.enabled=config.getBoolean("verticalBiomeMapIntegration","client",true,
                "Show surface and underground biome lines in Xaero's Minimap and World Map when biome text is enabled. Client only; restart after changes. Requires MixinBooter 9.1+ or Cleanroom. Includes FFD Deep Caves and modern vertical biomes.");
        sculk.core.compattitles.TitleRegionSettings.enabled=config.getBoolean("verticalBiomeTitleIntegration","client",true,
                "Query actual 3D biomes for Traveler's Titles biome notifications, including FFD caves. Dimension titles do not change with height. Client only; restart after changes. Requires MixinBooter 9.1+ or Cleanroom. Cave biome titles bypass Only Update At Surface; enable switches, cooldown, colors and blacklist remain effective.");
        if ((sculk.core.compatmap.MapBiomeSettings.enabled || sculk.core.compattitles.TitleRegionSettings.enabled)
                && !net.minecraftforge.fml.common.Loader.isModLoaded("mixinbooter")
                && !net.minecraftforge.fml.common.Loader.isModLoaded("cleanroom"))
            event.getModLog().warn("Vertical biome UI integration requires MixinBooter 9.1+ or Cleanroom; the current loader may not load its mixins.");
        // Import only on first creation. Core becomes the sole authority thereafter.
        int previousId=737; boolean previousHeight=false;
        File previous=new File(event.getModConfigurationDirectory(),"sculks_of_arda.cfg");
        if (first && previous.isFile()) {
            Configuration old=new Configuration(previous);old.load();
            if (old.hasKey("world","sculkDimensionId")) previousId=old.get("world","sculkDimensionId",737).getInt();
            if (old.hasKey("world","legacyHeightMode")) previousHeight=old.get("world","legacyHeightMode",false).getBoolean();
            event.getModLog().info("Imported existing AS dimension ID and height mode into sculk_core.cfg");
        }
        DIMENSION_ID=config.getInt("sculkDimensionId","world",previousId,-100000,100000,"Numeric ID for sculk_core:sculk_world. Keep this value for existing saves.");
        SculkHeightSettings.LEGACY_HEIGHT_MODE=config.getBoolean("legacyHeightMode","world",previousHeight,
                "Use Y=0..255; translate modern terrain upward by 64 without scaling, clip above 255. Sea level=129. Otherwise Y=-64..319, sea level=65. Match on server and client. Existing chunks are not moved.");
        SculkCavernNoise.ENABLED=config.getBoolean("largeUndergroundCaverns","world",false,
                "Use dry Nether-style cavern noise for underground regions without their own terrain generator. Addons such as DADL retain their native density noise. New chunks only; restart required.");
        sculk.core.api.SculkPortalActivators.configure(config.getStringList("activatorItems", "portal",
                new String[]{"default"}, "Item registry IDs allowed to activate the ancient city portal. "
                        + "default adds the Heart of the Deep and ASL portal igniter when their mods are installed. "
                        + "An empty list disables item activation. Restart required."));
        sculk.core.api.SculkMaterials.configure(config);
        if (config.hasChanged()) config.save();
        if (DIMENSION_ID==0 || DIMENSION_ID==-1 || DIMENSION_ID==1 || DimensionManager.isDimensionRegistered(DIMENSION_ID))
            throw new IllegalStateException("Sculk Core dimension ID "+DIMENSION_ID+" is occupied. Set world.sculkDimensionId in sculk_core.cfg before creating a world.");
        TYPE=DimensionType.register("sculk_world","_sculk_world",DIMENSION_ID,SculkWorldProvider.class,false);
        DimensionManager.registerDimension(DIMENSION_ID,TYPE);
    }
    @SubscribeEvent public static void blocks(RegistryEvent.Register<Block> event) { event.getRegistry().register(PORTAL); }
    @SubscribeEvent public static void biomes(RegistryEvent.Register<Biome> event) { event.getRegistry().register(FALLBACK); }
    @Mod.EventHandler public void loadComplete(FMLLoadCompleteEvent event) {
        CoreWorldData.state("minecraft:deepslate");
        CoreWorldData.state("minecraft:reinforced_deepslate");
        FALLBACK.topBlock=CoreWorldData.state("minecraft:sculk");
        FALLBACK.fillerBlock=CoreWorldData.state("minecraft:deepslate");
        SculkWorldgenRegistry.freeze();
        sculk.core.api.SculkMaterials.freeze();
        sculk.core.api.SculkPortalActivators.freeze();
    }
    @Mod.EventHandler public void commands(FMLServerStartingEvent event) {
        event.registerServerCommand(new net.minecraft.command.CommandBase() {
            public String getName() { return "sculk_world"; }
            public String getUsage(net.minecraft.command.ICommandSender sender) { return "/sculk_world"; }
            public int getRequiredPermissionLevel() { return 2; }
            public void execute(net.minecraft.server.MinecraftServer server,net.minecraft.command.ICommandSender sender,String[] args) throws net.minecraft.command.CommandException {
                SculkPortals.transfer(getCommandSenderAsPlayer(sender),DIMENSION_ID);
            }
        });
    }
    private static final class BaseBiome extends Biome {
        BaseBiome() {
            super(new BiomeProperties("Sculk Depths").setTemperature(.5F).setRainfall(0F).setRainDisabled());
            setRegistryName(MODID,"sculk_depths");
            spawnableMonsterList.clear();spawnableCreatureList.clear();spawnableWaterCreatureList.clear();spawnableCaveCreatureList.clear();
            topBlock=Blocks.STONE.getDefaultState();fillerBlock=topBlock;
        }
        @Override public void decorate(net.minecraft.world.World world,java.util.Random random,net.minecraft.util.math.BlockPos pos) { }
    }
}
