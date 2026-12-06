package sculk.core.mixin.map;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentString;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sculk.core.compatmap.MapBiomeSettings;
import sculk.core.compatmap.VerticalBiomeText;
import xaero.hud.minimap.info.InfoDisplay;
import xaero.hud.minimap.module.MinimapSession;

@Pseudo
@Mixin(targets="xaero.hud.minimap.info.render.compile.InfoDisplayCompiler", remap=false)
public abstract class MinimapBiomeMixin {
    @Inject(method="compile", at=@At("RETURN"), cancellable=true, require=1)
    private void sculk$biomeLines(InfoDisplay<?> display, MinimapSession session, int width, BlockPos pos,
                                 CallbackInfoReturnable<List<ITextComponent>> callback) {
        if (!MapBiomeSettings.enabled || !"biome".equals(display.getId())
                || callback.getReturnValue().isEmpty()) return; // Xaero's own toggle wins.
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.world == null || mc.world.getChunkProvider().getLoadedChunk(pos.getX() >> 4, pos.getZ() >> 4) == null) return;
        String[] lines = VerticalBiomeText.lines(mc.world, pos, mc.world.getBiome(pos).getBiomeName());
        List<ITextComponent> result = new ArrayList<>();
        for (String line : lines) result.add(new TextComponentString(line));
        callback.setReturnValue(result);
    }
}
