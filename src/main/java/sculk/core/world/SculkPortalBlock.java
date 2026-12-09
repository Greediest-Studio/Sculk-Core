package sculk.core.world;

import java.util.Random;
import net.minecraft.block.Block;
import net.minecraft.block.BlockPortal;
import net.minecraft.block.SoundType;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumParticleTypes;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import sculk.core.SculkCore;

public class SculkPortalBlock extends BlockPortal {
    public SculkPortalBlock() {
        setHardness(-1.0F);
        setResistance(6000000F);
        setLightLevel(4F / 15F);
        setSoundType(SoundType.GLASS);
    }
    static Block portal() { return SculkCore.PORTAL; }
    static Block frame() { return CoreWorldData.state("minecraft:reinforced_deepslate").getBlock(); }
    @Override public boolean trySpawnPortal(World world, BlockPos position) { return activate(world, position); }
    public static boolean activate(World world, BlockPos position) {
        for (EnumFacing.Axis axis : new EnumFacing.Axis[]{ EnumFacing.Axis.X, EnumFacing.Axis.Z }) {
            Shape shape = new Shape(world, position, axis);
            if (shape.valid() && shape.portalCount < shape.width * shape.height) {
                if (!world.isRemote) {
                    shape.fill();
                    PortalLocations.get(world).add(shape.bottom);
                }
                return true;
            }
        }
        return false;
    }
    @Override public void neighborChanged(IBlockState state, World world, BlockPos position, Block neighbor, BlockPos from) {
        if (!world.isRemote) {
            Shape shape = new Shape(world, position, state.getValue(AXIS));
            if (!shape.complete()) world.setBlockToAir(position);
            else PortalLocations.get(world).add(shape.bottom);
        }
    }
    @Override public void onBlockAdded(World world, BlockPos position, IBlockState state) { if (!world.isRemote) world.scheduleUpdate(position, this, 1); }
    @Override public void onEntityCollision(World world, BlockPos position, IBlockState state, Entity entity) {
        SculkPortals.collidePortal(world, position, entity);
    }
    @Override public void updateTick(World world, BlockPos position, IBlockState state, Random random) {
        if (!world.isRemote) {
            Shape shape = new Shape(world, position, state.getValue(AXIS));
            if (shape.complete()) PortalLocations.get(world).add(shape.bottom);
        }
    }
    @Override public void randomDisplayTick(IBlockState state, World world, BlockPos position, Random random) {
        for (int index = 0; index < 4; index++) world.spawnParticle(EnumParticleTypes.SPELL_MOB_AMBIENT,
                position.getX() + random.nextDouble(), position.getY() + random.nextDouble(), position.getZ() + random.nextDouble(),
                0.0D, 0.32D, 0.38D);
    }
    static final class Shape {
        final World world;
        final EnumFacing.Axis axis;
        final EnumFacing across;
        BlockPos bottom;
        int width, height, portalCount;
        Shape(World world, BlockPos position, EnumFacing.Axis axis) {
            this.world = world; this.axis = axis;
            across = axis == EnumFacing.Axis.X ? EnumFacing.EAST : EnumFacing.SOUTH;
            BlockPos base = position;
            int down = 0;
            while (base.getY() > CoreWorldData.minY(world) + 1 && down++ < 21 && interior(base.down())) base = base.down();
            int left = 0;
            while (left < 21 && interior(base.offset(across.getOpposite(), left + 1))) left++;
            bottom = base.offset(across.getOpposite(), left);
            if (world.getBlockState(bottom.offset(across.getOpposite())).getBlock() != frame()) return;
            while (width < 21 && interior(bottom.offset(across, width))) {
                if (world.getBlockState(bottom.offset(across, width).down()).getBlock() != frame()) { width = 0; return; }
                width++;
            }
            if (width < 2 || world.getBlockState(bottom.offset(across, width)).getBlock() != frame()) { width = 0; return; }
            for (int y = 0; y <= 21; y++) {
                boolean top = true;
                for (int x = 0; x < width; x++) if (world.getBlockState(bottom.offset(across, x).up(y)).getBlock() != frame()) top = false;
                if (top) { height = y; return; }
                if (world.getBlockState(bottom.offset(across.getOpposite()).up(y)).getBlock() != frame()
                        || world.getBlockState(bottom.offset(across, width).up(y)).getBlock() != frame()) return;
                for (int x = 0; x < width; x++) {
                    BlockPos current = bottom.offset(across, x).up(y);
                    if (!interior(current)) return;
                    if (world.getBlockState(current).getBlock() instanceof SculkPortalBlock) portalCount++;
                }
            }
        }
        boolean interior(BlockPos position) {
            IBlockState state = world.getBlockState(position);
            Block block = state.getBlock();
            return block.isAir(state, world, position) || block instanceof SculkPortalBlock
                    || "farmers_future_delight:sculk_vein".equals(String.valueOf(block.getRegistryName()))
                    || block == net.minecraft.init.Blocks.FIRE;
        }
        boolean valid() { return width >= 2 && height >= 3 && height <= 21; }
        boolean complete() { return valid() && portalCount == width * height; }
        void fill() {
            IBlockState state = portal().getDefaultState().withProperty(AXIS, axis);
            for (int x = 0; x < width; x++) for (int y = 0; y < height; y++) world.setBlockState(bottom.offset(across, x).up(y), state, 2);
        }
    }
}
