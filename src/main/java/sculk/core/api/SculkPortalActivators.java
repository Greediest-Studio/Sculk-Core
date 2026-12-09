package sculk.core.api;

import java.util.*;
import java.util.function.Predicate;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.*;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import sculk.core.world.SculkPortals;

/** Many activation items, one portal block. Register during addon init. */
@Mod.EventBusSubscriber(modid="sculk_core")
public final class SculkPortalActivators {
    private static final Map<ResourceLocation,Entry> ENTRIES=new TreeMap<>(Comparator.comparing(ResourceLocation::toString));
    private static boolean frozen;
    private SculkPortalActivators() { }
    @FunctionalInterface public interface Cost {
        void apply(EntityPlayer player, ItemStack stack);
    }
    public static synchronized void register(ResourceLocation id,Predicate<ItemStack> matches,Cost cost) {
        if(frozen) throw new IllegalStateException("Register portal activators before loadComplete");
        if(ENTRIES.putIfAbsent(Objects.requireNonNull(id),new Entry(Objects.requireNonNull(matches),Objects.requireNonNull(cost)))!=null)
            throw new IllegalArgumentException("Duplicate portal activator "+id);
    }
    public static synchronized void freeze() { frozen=true; }
    /** Public for an item's use handler. Only a successful activation applies its cost. */
    public static boolean activate(World world,BlockPos inside,EntityPlayer player,ItemStack stack) {
        if(stack.isEmpty()) return false;
        for(Entry entry:ENTRIES.values()) if(entry.matches.test(stack)) {
            if(!SculkPortals.activate(world,inside)) return false;
            if(!world.isRemote && !player.capabilities.isCreativeMode) entry.cost.apply(player,stack);
            return true;
        }
        return false;
    }
    @SubscribeEvent public static void use(PlayerInteractEvent.RightClickBlock event) {
        BlockPos target=event.getPos().offset(event.getFace()==null ? EnumFacing.UP : event.getFace());
        if(!event.getEntityPlayer().canPlayerEdit(target,event.getFace()==null ? EnumFacing.UP : event.getFace(),event.getItemStack())) return;
        if(activate(event.getWorld(),target,event.getEntityPlayer(),event.getItemStack())) {
            event.setCancellationResult(EnumActionResult.SUCCESS);
            event.setCanceled(true);
        }
    }
    private static final class Entry {
        final Predicate<ItemStack> matches; final Cost cost;
        Entry(Predicate<ItemStack> matches,Cost cost) { this.matches=matches;this.cost=cost; }
    }
}
