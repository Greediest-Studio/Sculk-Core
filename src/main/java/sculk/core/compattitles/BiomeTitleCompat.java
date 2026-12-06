package sculk.core.compattitles;

import com.yungnickyoung.minecraft.travelerstitles.config.TTConfig;
import com.yungnickyoung.minecraft.travelerstitles.init.TTModSound;
import com.yungnickyoung.minecraft.travelerstitles.render.TitleRenderer;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;

/** Keeps vertical registry IDs out of TT's List<Biome>, since FFD caves aren't Forge biomes. */
public final class BiomeTitleCompat {
    private World world;
    private ResourceLocation last;
    private boolean underground;
    private final Deque<ResourceLocation> recent=new ArrayDeque<>();
    public void reset() { world=null; last=null; recent.clear(); }

    public boolean update(World world, EntityPlayer player, boolean underRoof,
                          TitleRenderer<Biome> renderer, List<String> blacklist) {
        if (!TitleRegionSettings.enabled || !BiomeTitleSample.supports(world)) { reset(); return false; }
        if (this.world!=world) {
            reset(); this.world=world;
            renderer.displayedTitle=null; renderer.displayedSubTitle=null;
            renderer.clearTimer(); renderer.cooldownTimer=0;
        }
        if (!renderer.enabled || !TTConfig.biomes.enabled.get()) return true;
        BlockPos pos=new BlockPos(player.posX,player.getEntityBoundingBox().minY,player.posZ);
        BiomeTitleSample sample=BiomeTitleSample.at(world,pos);
        if (sample==null) return true;
        // Actual cave biomes remain eligible below roofs, matching modern TT.
        if (underRoof && !sample.underground && TTConfig.biomes.onlyUpdateAtSurface.get()) return true;
        if (blacklist.contains(sample.id.toString()) || renderer.cooldownTimer>0) return true;
        boolean layerChanged=last!=null && underground!=sample.underground;
        if (layerChanged) recent.clear();
        while (recent.size()>Math.max(0,renderer.maxRecentListSize)) recent.removeFirst();
        if ((sample.id.equals(last) && !layerChanged) || recent.contains(sample.id)) return true;
        ITextComponent title=sample.text();
        renderer.setColor(sample.color(renderer.titleDefaultTextColor));
        renderer.displayedSubTitle=null;
        renderer.displayTitle(title,null);
        renderer.cooldownTimer=TTConfig.biomes.textCooldownTime.get();
        last=sample.id; underground=sample.underground;
        if (renderer.maxRecentListSize>0) {
            while (recent.size()>=renderer.maxRecentListSize) recent.removeFirst();
            recent.addLast(sample.id);
        }
        player.playSound(TTModSound.BIOME,(float)TTConfig.sound.biomeVolume.get(),(float)TTConfig.sound.biomePitch.get());
        return true;
    }
}
