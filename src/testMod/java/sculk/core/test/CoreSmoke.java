package sculk.core.test;

import com.google.gson.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.event.world.ChunkDataEvent;
import net.minecraftforge.fml.common.*;
import net.minecraftforge.fml.common.event.*;
import sculk.core.SculkCore;
import sculk.core.api.*;
import sculk.core.world.*;
import xy177.farmersfuturedelight.common.world.biome.FFDVerticalBiomeData;
import xy177.farmersfuturedelight.common.world.biome.FFDVerticalBiomeManager;
import xy177.farmersfuturedelight.core.FFDHeightHooks;

@Mod(modid="sculk_core_smoke",name="Sculk Core Regression",version="1test",dependencies="required-after:sculk_core;after:sculks_of_arda")
public final class CoreSmoke {
    private static int assertions;
    @Mod.EventHandler public void init(FMLInitializationEvent event) {
        SculkMaterials.register(new ResourceLocation("sculk_test:metal"),"ingotSculkTest",new ResourceLocation("z_test:provider"),new ItemStack(Items.IRON_INGOT));
        SculkMaterials.register(new ResourceLocation("sculk_test:metal"),"ingotSculkTest",new ResourceLocation("a_test:provider"),new ItemStack(Items.GOLD_INGOT));
        SculkMaterials.prefer(new ResourceLocation("sculk_test:metal"),new ResourceLocation("z_test:provider"));
    }
    @Mod.EventHandler public void started(FMLServerStartedEvent event) {
        if (Boolean.getBoolean("sculk.test.layers")) return;
        MinecraftServer server=FMLCommonHandler.instance().getMinecraftServerInstance();
        JsonObject report=new JsonObject();
        Path output=Paths.get(System.getProperty("sculk.test.output"));
        try {
            boolean coreOnly=Boolean.getBoolean("sculk.test.coreOnly"),legacy=Boolean.getBoolean("sculk.test.legacy");
            require(Loader.isModLoaded("sculks_of_arda") != coreOnly,"Actual AS presence matches test profile");
            require(SculkCore.TYPE.getName().equals("sculk_world"),"Shared dimension name");
            require(SculkCore.WORLD_ID.toString().equals("sculk_core:sculk_world"),"Namespaced API identity");
            int providers=0;
            for (int id:DimensionManager.getStaticDimensionIDs()) if (DimensionManager.createProviderFor(id) instanceof SculkWorldProvider) providers++;
            require(providers==1,"Exactly one shared dimension registered");
            DimensionManager.initDimension(SculkCore.DIMENSION_ID);
            WorldServer world=DimensionManager.getWorld(SculkCore.DIMENSION_ID);
            require(world!=null && world.provider instanceof SculkWorldProvider,"Core-owned provider");
            require(world.getBiomeProvider() instanceof SculkBiomeProvider,"Core-owned shared biome source");
            require(world.getChunkProvider().chunkGenerator instanceof SculkChunkGenerator,"Core-owned chunk generator");
            require(FFDHeightHooks.minY(world)==(legacy?0:-64),"Physical minimum Y");
            require(FFDHeightHooks.maxYExclusive(world)==(legacy?256:320),"Physical maximum Y");
            require(world.getSeaLevel()==(legacy?129:65),"Translated sea level");
            require(world.provider.getHorizon()==world.getSeaLevel(),"Rendering horizon follows sea level");
            require(SculkWorldgenRegistry.biomes().size()==(coreOnly?0:9),"AS climate entries contributed only by addon");
            SculkBiomeProvider biomes=(SculkBiomeProvider)world.getBiomeProvider();
            String caveId=coreOnly?"sculk_core:sculk_depths":"sculks_of_arda:sculk_caverns";
            BlockPos cave=new BlockPos(488,SculkHeight.toWorldY(-32),488);
            require(biomes.isUnderground(cave.getX(),-32,cave.getZ()),"Deep cave classified underground");
            require(biomes.undergroundBiome(488,-32,488).getRegistryName().toString().equals(caveId),"Underground climate registration");
            require(!biomes.isUnderground(488,65,488),"Sea level belongs to surface layer");
            require(biomes.getBiome(cave)==biomes.getBiome(new BlockPos(488,200,488)),"Vanilla biome map remains 2D");
            NBTTagCompound savedBiomes=new NBTTagCompound();
            FFDVerticalBiomeManager.saveChunkData(new ChunkDataEvent.Save(new Chunk(world,31,31),savedBiomes));
            FFDVerticalBiomeData savedPalette=FFDVerticalBiomeData.fromNBT(savedBiomes.getCompoundTag("FFDVerticalBiomes"));
            require(savedPalette!=null && savedPalette.toNBT().equals(SculkVerticalBiomes.generate(world,31,31).toNBT()),
                    "FFD saves the Core palette before the first biome query");
            xy177.farmersfuturedelight.common.world.biome.FFDVerticalBiome actual=xy177.farmersfuturedelight.common.world.biome.FFDVerticalBiomeManager.getBiome(world,cave);
            require(actual.registryName()!=null && actual.registryName().toString().equals(caveId),"FFD public 3D query uses Core cave sampler");
            require(SculkVerticalBiomes.biomeAt(world,cave).getRegistryName().toString().equals(caveId),"Gameplay query selects cave biome");
            xy177.farmersfuturedelight.common.world.biome.FFDVerticalBiomeData data=SculkVerticalBiomes.generate(world,30,30);
            xy177.farmersfuturedelight.common.world.biome.FFDVerticalBiomeData restored=xy177.farmersfuturedelight.common.world.biome.FFDVerticalBiomeData.fromNBT(data.toNBT());
            require(restored.get(488,cave.getY(),488)==actual,"FFD palette NBT roundtrip");
            require(restored.getZoomSeed().equals(data.getZoomSeed()),"Client zoom seed saved with palette");
            SculkChunkGenerator generator=(SculkChunkGenerator)world.getChunkProvider().chunkGenerator;
            require((generator.contribution(new ResourceLocation("sculks_of_arda:world"))==null)==coreOnly,"AS features loaded through registry");
            Set<String> biomeIds=new TreeSet<>();
            for (int x=-4096;x<=4096;x+=128) for (int z=-4096;z<=4096;z+=128)
                biomeIds.add(world.getBiomeProvider().getBiome(new BlockPos(x,world.getSeaLevel(),z)).getRegistryName().toString());
            require(coreOnly ? biomeIds.equals(Collections.singleton("sculk_core:sculk_depths")) : biomeIds.size()>1,"Actual climate sampling");
            int solids=0,air=0;long checksum=1,commonChecksum=1;
            for (int x=30;x<34;x++) for (int z=30;z<34;z++) {
                Chunk chunk=world.getChunk(x,z);
                require(chunk.getBlockStorageArray().length==(legacy?16:24),"Selected section count");
                for (int y=FFDHeightHooks.minY(world);y<FFDHeightHooks.maxYExclusive(world);y++) {
                    IBlockState state=chunk.getBlockState(new BlockPos(x*16+8,y,z*16+8));
                    if (state.getMaterial().blocksMovement()) solids++;else air++;
                    checksum=checksum*31+Block.getStateId(state);
                }
                for(int y=-64;y<192;y++) for(int lx=0;lx<16;lx++) for(int lz=0;lz<16;lz++) {
                    IBlockState state=chunk.getBlockState(new BlockPos(x*16+lx,SculkHeight.toWorldY(y),z*16+lz));
                    commonChecksum=commonChecksum*31+state.toString().hashCode();
                }
            }
            require(solids>0 && air>0,"Real density terrain has solids and cavities");
            report.add("terrainSemantics",TerrainSemanticsChecks.run(world));
            if(!coreOnly) {
                require(!generator.getPossibleCreatures(net.minecraft.entity.EnumCreatureType.MONSTER,cave).isEmpty(),"AS cavern spawns present");
                int caveBlocks=0,plants=0;
                for(int cx=30;cx<34;cx++) for(int cz=30;cz<34;cz++) {
                    Chunk chunk=world.getChunk(cx,cz);
                    for(int x=0;x<16;x++) for(int z=0;z<16;z++) for(int y=-59;y<50;y++) {
                        String id=chunk.getBlockState(new BlockPos(cx*16+x,SculkHeight.toWorldY(y),cz*16+z)).getBlock().getRegistryName().toString();
                        if(id.equals("sculks_of_arda:mycelium_sculk_grass")) caveBlocks++;
                        if(id.equals("sculks_of_arda:deep_mushroom")) plants++;
                    }
                }
                require(caveBlocks>0,"AS underground surface generated");
                require(plants>0,"AS underground vegetation generated before chunk publication");
                report.addProperty("caveFloors",caveBlocks);report.addProperty("cavePlants",plants);
            }
            require(!generator.isInsideStructure(world,"EldritchSpire",new BlockPos(0,64,0)),"Foreign structure identity stays false");
            report.add("populationPersistence",PopulationPersistenceChecks.run(world));
            if(!coreOnly) report.add("mountainCeilings",MountainCeilingChecks.run(world));
            BlockPos origin=new BlockPos(0,80,0);
            WorldServer surface=server.getWorld(0);
            IBlockState frame=CoreWorldData.state("minecraft:reinforced_deepslate");
            for(int x=0;x<4;x++) for(int y=0;y<5;y++) surface.setBlockState(origin.add(x,y,0),x==0||x==3||y==0||y==4?frame:net.minecraft.init.Blocks.AIR.getDefaultState(),2);
            require(SculkPortals.activate(surface,origin.add(1,1,0)),"Shared reinforced-deepslate portal activates");
            for(int x=1;x<3;x++)for(int y=1;y<4;y++) require(surface.getBlockState(origin.add(x,y,0)).getBlock()==SculkCore.PORTAL,"Core owns newly placed portal blocks");
            ResourceLocation material=new ResourceLocation("sculk_test:metal");
            require(SculkMaterials.ingredient(material).apply(new ItemStack(Items.GOLD_INGOT)),"Shared ingredient accepts second provider");
            require(SculkMaterials.ingredient(material).apply(new ItemStack(Items.IRON_INGOT)),"Shared ingredient accepts first provider");
            ItemStack shared=SculkMaterials.output(material,3);
            require(shared.getItem()==Items.IRON_INGOT && shared.getCount()==3,"Preferred canonical output");
            shared.setCount(1);require(SculkMaterials.output(material,3).getCount()==3,"Defensive output copy");
            boolean rejected=false;try { SculkWorldgenRegistry.register(new ResourceLocation("test:late"),(w,g)->new WorldgenContribution(){}); }catch(IllegalStateException expected){rejected=true;}
            require(rejected,"Late worldgen changes rejected");
            report.addProperty("coreOnly",coreOnly);report.addProperty("legacy",legacy);report.addProperty("sharedDimensionCount",providers);
            report.addProperty("solidSamples",solids);report.addProperty("airOrFluidSamples",air);report.addProperty("columnChecksum",checksum);
            report.addProperty("commonVolumeChecksum",commonChecksum);
            report.add("sampledBiomes",new Gson().toJsonTree(biomeIds));report.addProperty("assertions",assertions);report.addProperty("success",true);
        }catch(Throwable failure){report.addProperty("success",false);report.addProperty("error",failure.toString());failure.printStackTrace();}
        finally {
            try {Files.createDirectories(output.getParent());Files.write(output,new GsonBuilder().setPrettyPrinting().create().toJson(report).getBytes(StandardCharsets.UTF_8));}catch(Exception failure){failure.printStackTrace();}
            server.initiateShutdown();
        }
    }
    private static void require(boolean value,String message){assertions++;if(!value)throw new AssertionError(message);}
}
