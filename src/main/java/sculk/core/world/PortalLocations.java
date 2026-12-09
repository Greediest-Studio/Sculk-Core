package sculk.core.world;

import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.storage.WorldSavedData;

public final class PortalLocations extends WorldSavedData {
    private final Set<BlockPos> locations = new HashSet<>();
    public PortalLocations() { this("sculks_of_arda_portals"); }
    public PortalLocations(String name) { super(name); }
    static PortalLocations get(World world) {
        String key = "sculks_of_arda_portals_" + world.provider.getDimension();
        PortalLocations data = (PortalLocations) world.getPerWorldStorage().getOrLoadData(PortalLocations.class, key);
        if (data == null) { data = new PortalLocations(key); world.getPerWorldStorage().setData(key, data); }
        return data;
    }
    void add(BlockPos position) { if (locations.add(position.toImmutable())) markDirty(); }
    BlockPos nearest(World world, BlockPos origin, int radius) {
        BlockPos selected = null;
        double distance = Double.MAX_VALUE;
        Iterator<BlockPos> iterator = locations.iterator();
        while (iterator.hasNext()) {
            BlockPos position = iterator.next();
            if (world.provider instanceof SculkWorldProvider && sculk.core.api.SculkWorldgenRegistry.undergroundOnly()
                    && position.getY()+3 >= SculkHeight.undergroundRoofY()) continue;
            if (Math.abs(position.getX() - origin.getX()) > radius || Math.abs(position.getZ() - origin.getZ()) > radius) continue;
            if (!(world.getBlockState(position).getBlock() instanceof SculkPortalBlock)) { iterator.remove(); markDirty(); continue; }
            double candidate = position.distanceSq(origin);
            if (candidate < distance) { distance = candidate; selected = position; }
        }
        return selected;
    }
    @Override public void readFromNBT(NBTTagCompound data) {
        locations.clear();
        NBTTagList list = data.getTagList("Portals", 10);
        for (int index = 0; index < list.tagCount(); index++) locations.add(BlockPos.fromLong(list.getCompoundTagAt(index).getLong("Position")));
    }
    @Override public NBTTagCompound writeToNBT(NBTTagCompound data) {
        NBTTagList list = new NBTTagList();
        for (BlockPos position : locations) { NBTTagCompound entry = new NBTTagCompound(); entry.setLong("Position", position.toLong()); list.appendTag(entry); }
        data.setTag("Portals", list);
        return data;
    }
}
