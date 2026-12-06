package sculk.core.mixin.titles;

import com.yungnickyoung.minecraft.travelerstitles.render.TitleRenderer;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sculk.core.compattitles.BiomeTitleCompat;

@Pseudo
@Mixin(targets="com.yungnickyoung.minecraft.travelerstitles.render.TitleRenderManager", remap=false)
public abstract class TitleRenderManagerMixin {
    @Shadow @Final public TitleRenderer<Biome> biomeTitleRenderer;
    @Shadow public List<String> blacklistedBiomes;
    @Unique private final BiomeTitleCompat sculk$biomes = new BiomeTitleCompat();

    // Dimension and waystone update paths remain owned by TT.
    @Inject(method="updateBiomeTitle", at=@At("HEAD"), cancellable=true, require=1)
    private void sculk$updateBiome(World world, BlockPos pos, EntityPlayer player, boolean underRoof, CallbackInfo callback) {
        if (sculk$biomes.update(world, player, underRoof, biomeTitleRenderer, blacklistedBiomes)) callback.cancel();
    }

    @Inject(method="clientTick", at=@At("HEAD"), require=1)
    private void sculk$resetOnDisconnect(TickEvent.ClientTickEvent event, CallbackInfo callback) {
        if (Minecraft.getMinecraft().world == null) sculk$biomes.reset();
    }
}
