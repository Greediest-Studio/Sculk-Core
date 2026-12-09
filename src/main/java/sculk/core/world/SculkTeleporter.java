package sculk.core.world;

import net.minecraft.block.BlockPortal;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.init.Blocks;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Teleporter;
import net.minecraft.world.WorldServer;

final class SculkTeleporter extends Teleporter {
    private final WorldServer destination;
    private final EnumFacing.Axis incomingAxis;
    private final Vec3d velocity;
    SculkTeleporter(WorldServer world, Entity entity) {
        super(world); destination = world;
        IBlockState entrance = entity.world.getBlockState(new BlockPos(entity));
        incomingAxis = entrance.getPropertyKeys().contains(BlockPortal.AXIS) ? entrance.getValue(BlockPortal.AXIS) : EnumFacing.Axis.X;
        velocity = new Vec3d(entity.motionX, entity.motionY, entity.motionZ);
    }
    @Override public void placeInPortal(Entity entity, float yaw) {
        if (!placeInExistingPortal(entity, yaw)) { makePortal(entity); placeInExistingPortal(entity, yaw); }
    }
    @Override public boolean placeInExistingPortal(Entity entity, float yaw) {
        BlockPos portal = PortalLocations.get(destination).nearest(destination, new BlockPos(entity),
                destination.provider.getDimension() == sculk.core.SculkCore.DIMENSION_ID ? 16 : 128);
        if (portal == null || !CoreWorldData.validHeight(destination, portal.getY())
                || !CoreWorldData.validHeight(destination, portal.getY() + 2)) return false;
        EnumFacing.Axis axis = destination.getBlockState(portal).getValue(BlockPortal.AXIS);
        boolean rotated = axis != incomingAxis;
        entity.setLocationAndAngles(portal.getX() + (axis == EnumFacing.Axis.X ? 1.0D : 0.5D), portal.getY() + 0.05D,
                portal.getZ() + (axis == EnumFacing.Axis.Z ? 1.0D : 0.5D), yaw + (rotated ? 90F : 0F), entity.rotationPitch);
        entity.motionX = rotated ? velocity.z : velocity.x;
        entity.motionY = velocity.y;
        entity.motionZ = rotated ? -velocity.x : velocity.z;
        entity.fallDistance = 0;
        entity.timeUntilPortal = 100;
        return true;
    }
    @Override public boolean makePortal(Entity entity) {
        int x = MathHelper.floor(MathHelper.clamp(entity.posX, destination.getWorldBorder().minX() + 4, destination.getWorldBorder().maxX() - 4));
        int z = MathHelper.floor(MathHelper.clamp(entity.posZ, destination.getWorldBorder().minZ() + 4, destination.getWorldBorder().maxZ() - 4));
        int surface = destination.getTopSolidOrLiquidBlock(new BlockPos(x, 0, z)).getY();
        if (destination.provider instanceof SculkWorldProvider && sculk.core.api.SculkWorldgenRegistry.undergroundOnly()) {
            // Keep both the exit and its frame below the sealed roof. Prefer an
            // existing cave floor; excavate a bounded landing pocket if none exists.
            int maximum=SculkHeight.undergroundRoofY()-4;
            surface=Math.min(maximum,Math.max(SculkHeight.minY()+8,MathHelper.floor(entity.posY)));
            for (int y=maximum;y>SculkHeight.minY()+8;y--) {
                BlockPos feet=new BlockPos(x,y,z);
                if (destination.getBlockState(feet.down()).getMaterial().blocksMovement()
                        && destination.isAirBlock(feet) && destination.isAirBlock(feet.up())
                        && destination.isAirBlock(feet.up(2))) { surface=y;break; }
            }
        }
        BlockPos bottom = new BlockPos(x, MathHelper.clamp(surface, CoreWorldData.minY(destination) + 8, CoreWorldData.maxY(destination) - 9), z);
        IBlockState frame = SculkPortalBlock.frame().getDefaultState();
        for (int dx = -1; dx <= 2; dx++) for (int dz = -1; dz <= 1; dz++) {
            destination.setBlockState(bottom.add(dx, -1, dz), frame, 2);
            for (int y = 0; y <= 3; y++) destination.setBlockState(bottom.add(dx, y, dz), Blocks.AIR.getDefaultState(), 2);
        }
        for (int dx = -1; dx <= 2; dx++) for (int y = -1; y <= 3; y++)
            if (dx == -1 || dx == 2 || y == -1 || y == 3) destination.setBlockState(bottom.add(dx, y, 0), frame, 2);
        IBlockState portal = SculkPortalBlock.portal().getDefaultState().withProperty(BlockPortal.AXIS, EnumFacing.Axis.X);
        for (int dx = 0; dx < 2; dx++) for (int y = 0; y < 3; y++) destination.setBlockState(bottom.add(dx, y, 0), portal, 2);
        PortalLocations.get(destination).add(bottom);
        return true;
    }
    @Override public void removeStalePortalLocations(long worldTime) { }
}
