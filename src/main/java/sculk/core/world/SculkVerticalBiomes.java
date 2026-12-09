package sculk.core.world;

import java.util.TreeSet;
import java.util.Set;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import sculk.core.SculkCore;
import sculk.core.api.SculkWorldgenRegistry;
import xy177.farmersfuturedelight.api.biome.*;
import xy177.farmersfuturedelight.common.world.biome.*;

/** Uses FFD's persisted palette and network protocol, including in vanilla-height worlds. */
@Mod.EventBusSubscriber(modid=SculkCore.MODID)
public final class SculkVerticalBiomes {
    private SculkVerticalBiomes() { }
    public static boolean owns(World world) { return world != null && world.provider instanceof SculkWorldProvider; }
    public static boolean surfaceLayer(World world, BlockPos pos) {
        return owns(world) && pos.getY() >= SculkHeight.seaLevel();
    }
    /** Keep FFD's biome zoom inside the chosen layer at its fixed boundary. */
    public static BlockPos samplePosition(World world, BlockPos pos) {
        if (!owns(world)) return pos;
        int y = Math.max(SculkHeight.minY() + 2, Math.min(SculkHeight.seaLevel() - 3, pos.getY()));
        return y == pos.getY() ? pos : new BlockPos(pos.getX(), y, pos.getZ());
    }

    @SubscribeEvent public static void register(VerticalBiomeRegistrationEvent event) {
        SculkWorldgenRegistry.freezeBiomes();
        Set<ResourceLocation> ids=new TreeSet<>(java.util.Comparator.comparing(ResourceLocation::toString));
        ids.add(SculkCore.FALLBACK.getRegistryName());
        for (SculkWorldgenRegistry.ClimateBiome entry:SculkWorldgenRegistry.biomes())
            if (entry.layer==SculkWorldgenRegistry.Layer.UNDERGROUND) ids.add(entry.biome.getRegistryName());
        for (ResourceLocation id:ids) if(FFDVerticalBiome.byRegistryName(id)==FFDVerticalBiome.NONE)event.register(VerticalBiomeDefinition.builder(id)
                .category(VerticalBiomeDefinition.Category.CAVE).build());
    }

    /** Old AS chunks may contain FFD's Overworld cave palettes; rebuild only that metadata once. */
    @SubscribeEvent(priority=net.minecraftforge.fml.common.eventhandler.EventPriority.HIGHEST)
    public static void migrate(net.minecraftforge.event.world.ChunkDataEvent.Load event) {
        if(owns(event.getWorld()) && event.getData().getInteger("SculkCoreBiomeLayout")!=2) {
            event.getData().removeTag("FFDVerticalBiomes");
            event.getData().removeTag("FFDVerticalBiomeVersion");
        }
    }
    @SubscribeEvent public static void saved(net.minecraftforge.event.world.ChunkDataEvent.Save event) {
        if(owns(event.getWorld())) event.getData().setInteger("SculkCoreBiomeLayout",2);
    }

    /** Called at FFD's sampler boundary; its cache, NBT loading and client sync remain authoritative. */
    public static FFDVerticalBiomeData sample(FFDVerticalBiomeSampler original,int chunkX,int chunkZ,World world) {
        if (!owns(world)) return original.sampleChunk(chunkX,chunkZ);
        FFDVerticalBiomeData data=generate(world,chunkX,chunkZ);
        FFDVerticalBiomeManager.put(world,chunkX,chunkZ,data);
        return data;
    }
    public static FFDVerticalBiomeData generate(World world,int chunkX,int chunkZ) {
        SculkBiomeProvider provider=(SculkBiomeProvider)world.getBiomeProvider();
        int[] cells=new int[FFDVerticalBiomeData.ENTRY_COUNT];
        for(int z=0;z<4;z++) for(int x=0;x<4;x++) {
            int blockX=chunkX*16+x*4,blockZ=chunkZ*16+z*4;
            int ceiling=provider.undergroundCeiling(blockX,blockZ);
            for(int y=0;y<FFDVerticalBiomeData.CELLS_Y;y++) {
                int physicalY=-64+y*4,sourceY=SculkHeight.toSourceY(physicalY);
                if(physicalY<SculkHeight.minY() || physicalY>=SculkHeight.maxYExclusive() || sourceY>=ceiling) continue;
                ResourceLocation id=provider.undergroundBiome(blockX,sourceY,blockZ).getRegistryName();
                FFDVerticalBiome biome=FFDVerticalBiome.byRegistryName(id);
                if(biome==null || biome==FFDVerticalBiome.NONE) throw new IllegalStateException("Unregistered underground biome "+id);
                cells[(y*4+z)*4+x]=biome.id();
            }
        }
        FFDVerticalBiomeData data=new FFDVerticalBiomeData(cells);
        data.setZoomSeed(FFDVerticalBiomeZoomer.obfuscateSeed(world.getSeed()));
        return data;
    }
    /** World.getBiome remains the vanilla 2D map. Use this query for cave-aware gameplay. */
    public static Biome biomeAt(World world,BlockPos pos) {
        if(owns(world)) {
            FFDVerticalBiome vertical=FFDVerticalBiomeManager.getBiome(world,pos);
            if(vertical!=FFDVerticalBiome.NONE && vertical.definition()!=null) {
                Biome biome=Biome.REGISTRY.getObject(vertical.definition().getRegistryName());
                if(biome!=null) return biome;
            }
        }
        return world.getBiome(pos);
    }
}
