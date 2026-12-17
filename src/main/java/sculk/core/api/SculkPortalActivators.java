package sculk.core.api;

import java.util.*;
import java.util.function.Predicate;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Item;
import net.minecraft.util.*;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.registry.ForgeRegistries;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import sculk.core.world.SculkPortals;

/** Many activation items, one portal block. Register during addon init. */
@Mod.EventBusSubscriber(modid="sculk_core")
public final class SculkPortalActivators {
    private static final Map<ResourceLocation,Entry> ENTRIES=new TreeMap<>(Comparator.comparing(ResourceLocation::toString));
    private static boolean frozen;
    private static String[] configured={"default"};
    private static Set<ResourceLocation> allowed=Collections.emptySet();
    private SculkPortalActivators() { }
    @FunctionalInterface public interface Cost {
        void apply(EntityPlayer player, ItemStack stack);
    }
    public static synchronized void register(ResourceLocation id,Predicate<ItemStack> matches,Cost cost) {
        if(frozen) throw new IllegalStateException("Register portal activators before loadComplete");
        if(ENTRIES.putIfAbsent(Objects.requireNonNull(id),new Entry(Objects.requireNonNull(matches),Objects.requireNonNull(cost)))!=null)
            throw new IllegalArgumentException("Duplicate portal activator "+id);
    }
    public static synchronized void configure(String[] items) {
        if(frozen) throw new IllegalStateException("Configure portal activators before loadComplete");
        configured=items.clone();
    }
    public static synchronized void freeze() {
        Set<ResourceLocation> items=new HashSet<>();
        for(String value:configured) {
            String name=value.trim();
            if(name.equals("default")) {
                addItem(items,"deeperdarker:heart_of_the_deep",false);
                addItem(items,"sculks_of_arda:sculk_world",false);
                continue;
            }
            if(!name.isEmpty()) addItem(items,name,true);
        }
        allowed=Collections.unmodifiableSet(items);
        frozen=true;
    }
    private static void addItem(Set<ResourceLocation> items,String name,boolean warn) {
        if(name.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) {
            ResourceLocation id=new ResourceLocation(name);
            if(!id.equals(new ResourceLocation("minecraft","air")) && ForgeRegistries.ITEMS.containsKey(id)) {
                items.add(id);
                return;
            }
        }
        if(warn) org.apache.logging.log4j.LogManager.getLogger("Sculk Core").warn("Ignoring unavailable portal activator {}",name);
    }
    public static boolean isAllowed(Item item) { return allowed.contains(item.getRegistryName()); }
    /** Public for an item's use handler. Only a successful activation applies its cost. */
    public static boolean activate(World world,BlockPos inside,EntityPlayer player,ItemStack stack) {
        if(stack.isEmpty() || !isAllowed(stack.getItem())) return false;
        // Registered addons retain their durability or consumption rule.
        Cost cost=(user,held)-> {
            if(held.isItemStackDamageable()) held.damageItem(1,user);
            else held.shrink(1);
        };
        for(Entry entry:ENTRIES.values()) if(entry.matches.test(stack)) {
            cost=entry.cost;
            break;
        }
        if(!SculkPortals.activate(world,inside)) return false;
        if(!world.isRemote && !player.capabilities.isCreativeMode) cost.apply(player,stack);
        return true;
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
