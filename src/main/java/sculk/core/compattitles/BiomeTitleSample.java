package sculk.core.compattitles;

import net.minecraft.client.resources.I18n;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import sculk.core.compatmap.BiomeNames;
import sculk.core.world.SculkVerticalBiomes;
import sculk.core.world.VerticalBiomeQueries;
import xy177.farmersfuturedelight.api.biome.VerticalBiomeDefinition;
import xy177.farmersfuturedelight.common.world.deep.DeepCaves;

/** Queries the player's actual position, never scans for caves below the player. */
public final class BiomeTitleSample {
    public final ResourceLocation id;
    public final boolean underground;
    private final String normalKey, fallback;
    private BiomeTitleSample(ResourceLocation id, boolean underground, String normalKey, String fallback) {
        this.id=id; this.underground=underground; this.normalKey=normalKey; this.fallback=fallback;
    }
    public static boolean supports(World world) {
        return world != null && world.isRemote && VerticalBiomeQueries.supported(world);
    }
    public static BiomeTitleSample at(World world, BlockPos pos) {
        if (world.getChunkProvider().getLoadedChunk(pos.getX() >> 4, pos.getZ() >> 4) == null) return null;
        // Keep low surface valleys on their surface title until the player is
        // fifteen blocks below the real biome boundary. Never shift the query
        // position: below the threshold still query the player's actual biome.
        boolean surfaceTitle=SculkVerticalBiomes.owns(world)
                && pos.getY()>=sculk.core.world.SculkHeight.caveTitleBoundary();
        VerticalBiomeDefinition vertical=surfaceTitle?null:VerticalBiomeQueries.at(world,pos);
        if (vertical!=null) {
            ResourceLocation id=vertical.getRegistryName();
            return new BiomeTitleSample(id,VerticalBiomeQueries.isCave(vertical) || VerticalBiomeQueries.isNether(vertical)
                    || DeepCaves.isDeepCaves(world),vertical.getTranslationKey(),BiomeNames.readable(id.getPath()));
        }
        // NONE in Core's cave layer means its palette has not arrived yet.
        if (SculkVerticalBiomes.owns(world) && !surfaceTitle) return null;
        Biome biome=world.getBiome(pos);
        ResourceLocation id=biome.getRegistryName();
        return id==null ? null : new BiomeTitleSample(id,false,"biome."+id.getNamespace()+"."+id.getPath(),
                BiomeNames.readable(biome.getBiomeName()));
    }
    public String overrideKey() { return "travelerstitles.biome."+id.getNamespace()+"."+id.getPath(); }
    public ITextComponent text() {
        if (I18n.hasKey(overrideKey())) return new TextComponentTranslation(overrideKey());
        if (I18n.hasKey(normalKey)) return new TextComponentTranslation(normalKey);
        return new TextComponentString(fallback);
    }
    public String color(String defaultColor) {
        if (I18n.hasKey(overrideKey()+".color")) return I18n.format(overrideKey()+".color");
        if (I18n.hasKey(normalKey+".color")) return I18n.format(normalKey+".color");
        return defaultColor;
    }
}
