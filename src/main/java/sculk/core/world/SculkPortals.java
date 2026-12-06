package sculk.core.world;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import sculk.core.SculkCore;

/** Shared transport used by every portal alias and addon activation item. */
public final class SculkPortals {
    private static final String RETURN_DIMENSION = "SculkCoreReturnDimension";
    public static boolean activate(World world, BlockPos pos) { return SculkPortalBlock.activate(world,pos); }
    public static void collidePortal(World world,BlockPos pos,Entity entity) {
        if (world.isRemote || entity.isDead || entity.isRiding() || entity.isBeingRidden()) return;
        if (entity.timeUntilPortal > 0) { entity.timeUntilPortal=20; return; }
        boolean leaving = entity.dimension == SculkCore.DIMENSION_ID;
        int target = leaving && entity.getEntityData().hasKey(RETURN_DIMENSION) ? entity.getEntityData().getInteger(RETURN_DIMENSION) : 0;
        if (!leaving) { entity.getEntityData().setInteger(RETURN_DIMENSION,entity.dimension); target=SculkCore.DIMENSION_ID; }
        if (leaving && (target == SculkCore.DIMENSION_ID || !net.minecraftforge.common.DimensionManager.isDimensionRegistered(target))) target=0;
        transfer(entity,target);
    }
    public static void transfer(Entity entity,int target) {
        if (entity.world.isRemote || entity.getServer()==null) return;
        WorldServer destination=entity.getServer().getWorld(target);
        if (destination==null) return;
        entity.timeUntilPortal=100;
        SculkTeleporter teleporter=new SculkTeleporter(destination,entity);
        if (entity instanceof EntityPlayerMP) entity.getServer().getPlayerList().transferPlayerToDimension((EntityPlayerMP)entity,target,teleporter);
        else entity.changeDimension(target,teleporter);
    }
}
