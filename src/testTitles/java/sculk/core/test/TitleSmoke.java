package sculk.core.test;

import com.google.gson.*;
import com.mojang.authlib.GameProfile;
import com.yungnickyoung.minecraft.travelerstitles.render.TitleRenderManager;
import com.yungnickyoung.minecraft.travelerstitles.init.TTModSound;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.init.Biomes;
import net.minecraft.network.EnumPacketDirection;
import net.minecraft.network.NetworkManager;
import net.minecraft.stats.RecipeBook;
import net.minecraft.stats.StatisticsManager;
import net.minecraft.util.SoundEvent;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.*;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import sculk.core.SculkCore;
import sculk.core.compatheight.SculkHeightSettings;
import sculk.core.compattitles.*;
import sculk.core.world.SculkHeight;
import xy177.farmersfuturedelight.common.FFDConfig;
import xy177.farmersfuturedelight.common.world.biome.*;
import xy177.farmersfuturedelight.core.FFDHeightHooks;

@Mod(modid="sculk_title_test", name="Sculk Title Test", version="1", dependencies="required-after:sculk_core;required-after:travelerstitles")
public final class TitleSmoke {
    private boolean done;
    private final List<String> checks = new ArrayList<>();
    @Mod.EventHandler public void init(FMLInitializationEvent event) { MinecraftForge.EVENT_BUS.register(this); }
    private void check(boolean result, String name) { if (!result) throw new AssertionError(name); checks.add(name); }
    @SubscribeEvent public void tick(TickEvent.ClientTickEvent event) {
        Minecraft mc=Minecraft.getMinecraft();
        if (done || event.phase!=TickEvent.Phase.END || !(mc.currentScreen instanceof GuiMainMenu)) return;
        done=true;JsonObject report=new JsonObject();WorldClient original=mc.world;EntityPlayerSP previous=mc.player;
        try {
            check(TitleRegionSettings.enabled,"Title configuration enabled");
            check(Arrays.stream(TitleRenderManager.class.getDeclaredMethods()).anyMatch(m->m.getName().contains("sculk$updateBiome")),"Real biome method transformed");
            check(Arrays.stream(TitleRenderManager.class.getDeclaredMethods()).noneMatch(m->m.getName().contains("sculk$updateRegion")),"Dimension region hook removed");
            for(boolean legacy:new boolean[]{false,true}) {
                SculkHeightSettings.LEGACY_HEIGHT_MODE=legacy;
                WorldClient world=world(SculkCore.DIMENSION_ID,WorldType.DEFAULT);mc.world=world;
                Player player=new Player(world);mc.player=player;
                TitleRenderManager titles=new TitleRenderManager();
                int boundary=SculkHeight.caveTitleBoundary();
                check(boundary==(legacy?114:50),"Title threshold is actual biome boundary minus fifteen legacy="+legacy);
                player.setPosition(8,boundary,8);run(titles,player,0);
                String dim=key(titles);
                check(dim.equals("travelerstitles.dimension.sculk_world"),"Original dimension translation key legacy="+legacy);
                check(player.sounds==1,"Dimension shown once legacy="+legacy);
                check(titles.biomeTitleRenderer.displayedTitle!=null,"Surface biome shown legacy="+legacy);
                Object surface=titles.biomeTitleRenderer.displayedTitle;
                int played=player.biomeSounds;
                player.setPosition(8,boundary-.01,8);titles.biomeTitleRenderer.cooldownTimer=0;run(titles,player,1);
                check(player.biomeSounds==played,"Wait for missing Core cave palette legacy="+legacy);
                fill(world,FFDVerticalBiome.byRegistryName(SculkCore.FALLBACK.getRegistryName()));
                check(!BiomeTitleSample.at(world,new BlockPos(8,SculkHeight.seaLevel()-1,8)).underground,"Low valley retains surface title with cave palette present legacy="+legacy);
                check(!BiomeTitleSample.at(world,new BlockPos(8,boundary,8)).underground,"Exact title boundary remains surface legacy="+legacy);
                check(BiomeTitleSample.at(world,new BlockPos(8,boundary-1,8)).underground,"Below title boundary uses actual cave legacy="+legacy);
                run(titles,player,2);
                check(titles.biomeTitleRenderer.displayedTitle.getUnformattedText().equals("Sculk Depths"),"Actual cave biome displayed below boundary legacy="+legacy);
                check(player.biomeSounds==played+1,"One cave sound across both PlayerTick phases legacy="+legacy);
                check(key(titles).equals(dim) && player.sounds==1,"Descent does not change or replay dimension title legacy="+legacy);
                titles.biomeTitleRenderer.cooldownTimer=0;run(titles,player,3);
                check(player.biomeSounds==played+1,"Stationary biome does not repeat legacy="+legacy);
                player.setPosition(8,boundary,8);titles.biomeTitleRenderer.cooldownTimer=10;run(titles,player,4);
                check(player.biomeSounds==played+1,"Return respects biome cooldown legacy="+legacy);
                titles.biomeTitleRenderer.cooldownTimer=0;run(titles,player,14);
                check(player.biomeSounds==played+2 && titles.biomeTitleRenderer.displayedTitle.getUnformattedText().equals(((net.minecraft.util.text.ITextComponent)surface).getUnformattedText()),"Return to surface triggers surface biome legacy="+legacy);
                check(key(titles).equals(dim) && player.sounds==1,"Ascent does not change or replay dimension title legacy="+legacy);
                titles.blacklistedBiomes.add("sculk_core:sculk_depths");
                player.setPosition(8,boundary-5,8);titles.biomeTitleRenderer.cooldownTimer=0;run(titles,player,15);
                check(player.biomeSounds==played+2,"Cave registry ID blacklist respected legacy="+legacy);
                titles.blacklistedBiomes.clear();titles.biomeTitleRenderer.enabled=false;run(titles,player,16);
                check(player.biomeSounds==played+2,"Biome title enable toggle respected legacy="+legacy);
                titles.biomeTitleRenderer.enabled=true;run(titles,player,17);
                check(player.biomeSounds==played+3,"Enabled cave title resumes legacy="+legacy);
                mc.world=null;titles.clientTick(new TickEvent.ClientTickEvent(TickEvent.Phase.END));mc.world=world;
                run(titles,player,18);
                check(player.biomeSounds==played+4,"Reconnect resets biome history legacy="+legacy);
                TitleRegionSettings.enabled=false;
                TitleRenderManager vanilla=new TitleRenderManager();run(vanilla,player,19);
                check(vanilla.biomeTitleRenderer.displayedTitle==null || !vanilla.biomeTitleRenderer.displayedTitle.getUnformattedText().equals("Sculk Depths"),"Disabled integration restores two-dimensional biome query legacy="+legacy);
                TitleRegionSettings.enabled=true;
            }
            WorldClient deep=world(FFDConfig.deepCavesDimensionId,WorldType.DEFAULT);mc.world=deep;
            Player player=new Player(deep);mc.player=player;player.setPosition(8,20,8);
            TitleRenderManager titles=new TitleRenderManager();
            split(deep);run(titles,player,0);
            check(titles.biomeTitleRenderer.displayedTitle.getUnformattedText().equals("Test Lush Title"),"FFD cave uses Traveler's Titles name override");
            check(titles.biomeTitleRenderer.titleTextcolor==0x647233,"FFD cave uses Traveler's Titles color override");
            int played=player.biomeSounds;
            player.setPosition(8,55,8);titles.biomeTitleRenderer.cooldownTimer=10;run(titles,player,1);
            check(player.biomeSounds==played,"FFD cave transition waits for cooldown");
            titles.biomeTitleRenderer.cooldownTimer=0;run(titles,player,11);
            check(titles.biomeTitleRenderer.displayedTitle.getUnformattedText().equals("Dripstone Caves"),"Vertical-only movement selects different FFD cave using physical height offset");
            check(player.biomeSounds==played+1,"FFD changed biome triggers sound once");
            fill(deep,FFDVerticalBiome.NONE);titles.biomeTitleRenderer.cooldownTimer=0;run(titles,player,12);
            check(!titles.biomeTitleRenderer.displayedTitle.getUnformattedText().equals("Dripstone Caves"),"No cave biome falls back to base biome");
            WorldClient normal=world(0,WorldType.DEFAULT);mc.world=normal;
            check(!BiomeTitleSample.supports(normal),"Ordinary Overworld stays on original TT path");
            WorldType modern=Arrays.stream(WorldType.WORLD_TYPES).filter(t->t!=null && FFDHeightHooks.isExtended(t)).findFirst().get();
            WorldClient extended=world(0,modern);mc.world=extended;fill(extended,FFDVerticalBiome.LUSH_CAVES);
            check(BiomeTitleSample.at(extended,new BlockPos(8,180,8)).id.equals(FFDVerticalBiome.LUSH_CAVES.registryName()),"FFD cave above sea level follows actual palette, not arbitrary height boundary");
            check(BiomeTitleSample.at(extended,new BlockPos(100000,20,100000))==null,"Unloaded columns do not generate or fabricate biomes");
            mc.getLanguageManager().setCurrentLanguage(new net.minecraft.client.resources.Language("zh_cn","CN","简体中文",false));
            mc.gameSettings.language="zh_cn";mc.refreshResources();
            check(net.minecraft.client.resources.I18n.format("travelerstitles.dimension.sculk_world").equals("幽匿之境"),"Chinese dimension title remains unchanged");
            report.addProperty("success",true);
        } catch(Throwable failure) { failure.printStackTrace();report.addProperty("success",false);report.addProperty("error",failure.toString()); }
        finally {
            mc.world=original;mc.player=previous;report.add("assertions",new Gson().toJsonTree(checks));
            try {Path out=Paths.get(System.getProperty("sculk.titleTest.output"));Files.createDirectories(out.getParent());Files.write(out,new GsonBuilder().setPrettyPrinting().create().toJson(report).getBytes(StandardCharsets.UTF_8));}
            catch(Exception e){throw new RuntimeException(e);}mc.shutdown();
        }
    }
    private static String key(TitleRenderManager manager) {
        return ((TextComponentTranslation)manager.dimensionTitleRenderer.displayedTitle).getKey();
    }
    private static void run(TitleRenderManager titles,Player player,int tick) {
        player.ticksExisted=tick;
        titles.playerTick(new TickEvent.PlayerTickEvent(TickEvent.Phase.START,player));
        titles.playerTick(new TickEvent.PlayerTickEvent(TickEvent.Phase.END,player));
    }
    private static WorldClient world(int id,WorldType type) {
        WorldClient world=new WorldClient(null,new WorldSettings(123,GameType.CREATIVE,false,false,type),id,EnumDifficulty.NORMAL,Minecraft.getMinecraft().profiler);
        for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++) {
            world.getChunkProvider().loadChunk(x,z);
            Arrays.fill(world.getChunk(x,z).getBiomeArray(),(byte)net.minecraft.world.biome.Biome.getIdForBiome(Biomes.PLAINS));
        }
        return world;
    }
    private static void fill(WorldClient world,FFDVerticalBiome biome) {
        int[] cells=new int[FFDVerticalBiomeData.ENTRY_COUNT];Arrays.fill(cells,biome.id());
        for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)FFDVerticalBiomeManager.put(world,x,z,new FFDVerticalBiomeData(cells));
    }
    private static void split(WorldClient world) {
        int[] cells=new int[FFDVerticalBiomeData.ENTRY_COUNT];
        for(int y=0;y<FFDVerticalBiomeData.CELLS_Y;y++) for(int i=0;i<16;i++)
            cells[y*16+i]=(y*4-64 < -24 ? FFDVerticalBiome.LUSH_CAVES : FFDVerticalBiome.DRIPSTONE_CAVES).id();
        for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)FFDVerticalBiomeManager.put(world,x,z,new FFDVerticalBiomeData(cells));
    }
    private static final class Player extends EntityPlayerSP {
        int sounds,biomeSounds;
        Player(WorldClient world) {
            super(Minecraft.getMinecraft(),world,new NetHandlerPlayClient(Minecraft.getMinecraft(),null,
                    new NetworkManager(EnumPacketDirection.CLIENTBOUND),new GameProfile(UUID.randomUUID(),"TitleTest")),new StatisticsManager(),new RecipeBook());
        }
        @Override public void playSound(SoundEvent sound,float volume,float pitch) {if(sound==TTModSound.DIMENSION)sounds++;if(sound==TTModSound.BIOME)biomeSounds++;}
    }
}
