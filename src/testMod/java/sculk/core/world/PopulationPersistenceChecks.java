package sculk.core.world;

import com.google.gson.JsonObject;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.WorldServer;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.Side;

/** Reload pending work, then drain it without requesting extra terrain. */
public final class PopulationPersistenceChecks {
    public static JsonObject run(WorldServer world) {
        String key = "sculks_of_arda_population_" + world.provider.getDimension();
        SculkPopulation original = (SculkPopulation) world.getPerWorldStorage().getOrLoadData(SculkPopulation.class,key);
        NBTTagCompound saved = original.writeToNBT(new NBTTagCompound());
        if (!contains(saved,31,31)) throw new AssertionError("Ready fixture job missing before reload");
        if (!contains(saved,30,30)) throw new AssertionError("Unready border missing before reload");
        SculkPopulation restored = new SculkPopulation(key);
        restored.readFromNBT(saved);
        if (!saved.equals(restored.writeToNBT(new NBTTagCompound()))) throw new AssertionError("Pending work changed on NBT roundtrip");
        world.getPerWorldStorage().setData(key,restored);
        int loaded = world.getChunkProvider().getLoadedChunkCount();
        if (SculkPopulation.readyToSend(world.getChunk(30,30))) throw new AssertionError("Unready exploration border allowed to send");
        for (int tick = 0; tick < 32; tick++) SculkPopulation.tick(new TickEvent.WorldTickEvent(Side.SERVER,TickEvent.Phase.START,world));
        NBTTagCompound after = restored.writeToNBT(new NBTTagCompound());
        if (contains(after,31,31)) throw new AssertionError("Ready work did not resume after reload");
        if (!contains(after,30,30)) throw new AssertionError("Unready border decoration discarded");
        if (world.getChunkProvider().getLoadedChunkCount() != loaded) throw new AssertionError("Unwatched decoration forced new terrain");
        JsonObject report = new JsonObject();
        report.addProperty("nbtRoundtrip",true);report.addProperty("resumedReadyJob",true);
        report.addProperty("preservedUnreadyJob",true);report.addProperty("forcedChunks",0);
        return report;
    }
    private static boolean contains(NBTTagCompound data,int x,int z) {
        NBTTagList list = data.getTagList("Pending",10);
        for (int i=0;i<list.tagCount();i++) if(list.getCompoundTagAt(i).getLong("Chunk")==ChunkPos.asLong(x,z)) return true;
        return false;
    }
}
