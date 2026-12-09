package sculk.core.world;

import net.minecraft.world.World;

/** The shared dimension owns its structures regardless of the selected terrain noise. */
public final class SculkUndergroundPolicy {
    private SculkUndergroundPolicy() { }
    public static boolean suppressNativeStructures(World world) {
        return world!=null && world.provider instanceof SculkWorldProvider;
    }
    public static boolean suppressNativeGenerator(World world,Object generator){
        return suppressNativeStructures(world)&&(generator instanceof net.minecraft.world.gen.structure.MapGenMineshaft
                ||generator instanceof net.minecraft.world.gen.structure.MapGenStronghold
                ||generator instanceof net.minecraft.world.gen.structure.MapGenVillage
                ||generator instanceof net.minecraft.world.gen.structure.MapGenScatteredFeature
                ||generator instanceof net.minecraft.world.gen.structure.StructureOceanMonument
                ||generator instanceof net.minecraft.world.gen.structure.MapGenNetherBridge
                ||generator instanceof net.minecraft.world.gen.structure.MapGenEndCity);
    }
}
