package sculk.core.world;

import com.google.gson.*;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;

/** Real climate-selected high mountains, including their surface rules and neighbour columns. */
public final class MountainCeilingChecks {
    public static JsonObject run(WorldServer world) {
        SculkBiomeProvider biomes=(SculkBiomeProvider)world.getBiomeProvider();
        SculkChunkGenerator generator=(SculkChunkGenerator)world.getChunkProvider().chunkGenerator;
        JsonArray samples=new JsonArray();int maxAfter=-64,checked=0,maxRaw=-64,forests=0;
        for(int x=-32768;x<=32768 && samples.size()<4;x+=128)for(int z=-32768;z<=32768 && samples.size()<4;z+=128){
            if(!biomes.surfaceBiome(x,z).getRegistryName().toString().equals("sculks_of_arda:radioactive_balsa_forest"))continue;
            int raw=biomes.terrainNoise().height(x,z);
            maxRaw=Math.max(maxRaw,raw);forests++;
            if(raw<192)continue;
            int actual=generator.height(x,z);
            if(SculkHeight.legacyMode()) {
                if(generator.terrainCeiling(x,z)!=152D || actual>=216)throw new AssertionError("Balsa mountain not lowered");
                if(actual+30>=256)throw new AssertionError("Insufficient space for tallest balsa tree");
            } else if(generator.terrainCeiling(x,z)!=320D || actual!=raw)throw new AssertionError("Modern terrain changed");
            Chunk chunk=world.getChunk(x>>4,z>>4);
            for(int lx=0;lx<16;lx++)for(int lz=0;lz<16;lz++){
                int gx=chunk.x*16+lx,gz=chunk.z*16+lz;
                if(!biomes.surfaceBiome(gx,gz).getRegistryName().toString().equals("sculks_of_arda:radioactive_balsa_forest"))continue;
                int top=SculkHeight.minY();String block="";
                for(int y=SculkHeight.maxYExclusive()-1;y>=SculkHeight.minY();y--) {
                    net.minecraft.block.state.IBlockState state=chunk.getBlockState(new BlockPos(gx,y,gz));
                    if(state.getMaterial().blocksMovement()){top=y;block=state.getBlock().getRegistryName().toString();break;}
                }
                if(SculkHeight.legacyMode() && top>=216)throw new AssertionError("Generated mountain still touches ceiling at "+gx+","+gz);
                if(!block.equals("sculks_of_arda:radioactive_sculk") && !block.equals("sculks_of_arda:radioactive_sculk_grass_block"))
                    throw new AssertionError("Lowered surface missing radioactive cover: "+block);
                maxAfter=Math.max(maxAfter,top);checked++;
            }
            JsonObject s=new JsonObject();s.addProperty("x",x);s.addProperty("z",z);s.addProperty("rawSourceTop",raw);s.addProperty("newWorldTop",actual);samples.add(s);
        }
        if(samples.size()<4)throw new AssertionError("Not enough tall balsa fixtures: count="+samples.size()+", forests="+forests+", maxRaw="+maxRaw);
        // Density caps must transition continuously across both chunk and biome boundaries.
        double maxStep=0;int boundary=0,unchanged=0;
        for(int x=-2048;x<=2048;x+=64)for(int z=-2048;z<=2048;z+=64){
            double c=generator.terrainCeiling(x,z),next=generator.terrainCeiling(x+1,z);
            maxStep=Math.max(maxStep,Math.abs(c-next));
            if(c>152D && c<320D)boundary++;
            if(c==320D)unchanged++;
        }
        if(SculkHeight.legacyMode() && (boundary==0 || unchanged==0 || maxStep>16D))throw new AssertionError("Missing smooth local boundary: "+maxStep);
        JsonObject report=new JsonObject();report.add("peaks",samples);report.addProperty("checkedColumns",checked);
        report.addProperty("maximumWorldTop",maxAfter);report.addProperty("maxCeilingStep",maxStep);report.addProperty("transitionSamples",boundary);
        return report;
    }
}
