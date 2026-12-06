package sculk.core.mixin.map;

import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import sculk.core.compatmap.BiomeNames;
import sculk.core.compatmap.MapBiomeSettings;
import sculk.core.compatmap.VerticalBiomeText;
import xaero.map.MapProcessor;
import xaero.map.graphics.MapRenderHelper;
import xaero.map.world.MapConnectionNode;

@Pseudo
@Mixin(targets="xaero.map.gui.GuiMap", remap=false)
public abstract class WorldMapBiomeMixin {
    @Shadow private int mouseBlockPosX;
    @Shadow private int mouseBlockPosZ;
    @Shadow private Integer mouseBlockDim;
    @Shadow private MapProcessor mapProcessor;

    // The second String overload draws only hoveredBiome, after coordinates at
    // the top. Remaining status text is bottom-aligned; an extra top row is safe.
    @Redirect(method={"drawScreen", "func_73863_a"}, at=@At(value="INVOKE",
            target="Lxaero/map/graphics/MapRenderHelper;drawCenteredStringWithBackground(Lnet/minecraft/client/gui/FontRenderer;Ljava/lang/String;IIIFFFF)V",
            ordinal=1), require=1)
    private void sculk$biomeLines(FontRenderer font, String text, int x, int y, int color,
                                  float red, float green, float blue, float alpha) {
        String[] lines = new String[]{text};
        Minecraft mc = Minecraft.getMinecraft();
        if (MapBiomeSettings.enabled) {
            lines[0] = BiomeNames.readable(text);
            if (mc.world != null && mc.player != null && mouseBlockDim != null
                    && mouseBlockDim == mc.world.provider.getDimension()
                    && mapProcessor.getWorld() == mc.world) {
                MapConnectionNode playerMap = mapProcessor.getMapWorld().getCurrentDimension().getPlayerMapKey();
                if (playerMap != null && playerMap.getDimId() == mouseBlockDim
                        && Objects.equals(playerMap.getMw(), mapProcessor.getMapWorld().getCurrentMultiworld()))
                    lines = VerticalBiomeText.lines(mc.world,
                            new BlockPos(mouseBlockPosX, mc.player.posY, mouseBlockPosZ), text);
            }
        }
        for (int line = 0; line < lines.length; line++)
            MapRenderHelper.drawCenteredStringWithBackground(font, lines[line], x, y + line * 10,
                    color, red, green, blue, alpha);
    }
}
