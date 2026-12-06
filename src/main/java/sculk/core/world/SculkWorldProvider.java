package sculk.core.world;

import net.minecraft.entity.Entity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.*;
import net.minecraft.world.gen.IChunkGenerator;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

public final class SculkWorldProvider extends WorldProvider {
    @Override protected void init() {
        hasSkyLight = false;
        biomeProvider = new SculkBiomeProvider(world.getSeed());
        world.setSeaLevel(SculkHeight.seaLevel());
    }
    @Override public DimensionType getDimensionType() { return sculk.core.SculkCore.TYPE; }
    @Override public IChunkGenerator createChunkGenerator() { return new SculkChunkGenerator(world); }
    @Override public boolean isSurfaceWorld() { return true; }
    @Override public boolean canRespawnHere() { return true; }
    @Override public int getRespawnDimension(net.minecraft.entity.player.EntityPlayerMP player) { return getDimension(); }
    @Override public float calculateCelestialAngle(long time, float partialTicks) { return 0.5F; }
    @Override public boolean canCoordinateBeSpawn(int x, int z) {
        return world.getTopSolidOrLiquidBlock(new BlockPos(x, SculkHeight.minY(), z)).getY() > SculkHeight.toWorldY(2);
    }
    @Override public int getAverageGroundLevel() { return SculkHeight.seaLevel()+1; }
    @Override public int getHeight() { return SculkHeight.maxYExclusive(); }
    @Override public int getActualHeight() { return SculkHeight.maxYExclusive(); }
    @Override public double getHorizon() { return SculkHeight.seaLevel(); }
    @Override public double getMovementFactor() { return 1.0D; }
    @Override @SideOnly(Side.CLIENT) public Vec3d getFogColor(float angle, float partialTicks) { return Vec3d.ZERO; }
    @Override @SideOnly(Side.CLIENT) public Vec3d getSkyColor(Entity entity, float partialTicks) { return Vec3d.ZERO; }
    @Override @SideOnly(Side.CLIENT) public boolean isSkyColored() { return false; }
    @Override @SideOnly(Side.CLIENT) public float[] calcSunriseSunsetColors(float angle, float partialTicks) { return null; }
    @Override @SideOnly(Side.CLIENT) public float getCloudHeight() { return Float.NaN; }
    @Override @SideOnly(Side.CLIENT) public net.minecraftforge.client.IRenderHandler getSkyRenderer() {
        return sculk.core.client.CoreSky.renderFor(world);
    }
    @Override @SideOnly(Side.CLIENT) public net.minecraftforge.client.IRenderHandler getCloudRenderer() { return sculk.core.client.CoreSky.CLOUDS; }
}
