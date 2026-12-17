package sculk.core.api;

import java.util.*;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.Ingredient;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.oredict.OreDictionary;
import net.minecraftforge.oredict.OreIngredient;
import net.minecraftforge.common.config.Configuration;
import net.minecraftforge.fml.common.Loader;

/** Explicit equivalence only: similar names never imply interchangeable materials. */
public final class SculkMaterials {
    private static final SortedMap<String,SortedMap<String,ItemStack>> MATERIALS=new TreeMap<>();
    private static final Map<String,String> ORES=new HashMap<>();
    private static final Map<String,String> PREFERRED=new HashMap<>();
    private static boolean frozen;
    public static final ResourceLocation WARDEN_CLAWS=new ResourceLocation("sculks_of_arda","warden_claws");
    private static boolean mergeWardenBone;
    private SculkMaterials() { }
    public static void configure(Configuration config) {
        if (Loader.isModLoaded("sculks_of_arda") && Loader.isModLoaded("deeperdarker")) {
            mergeWardenBone=config.getBoolean("mergeWardenClawsAndSculkBone","compatibility",false,
                    "Use ASL Warden Claws for DADL Sculk Bone when both addons are installed. Restart required.");
        }
    }
    public static boolean mergesWardenBone() { return mergeWardenBone; }
    public static synchronized void register(ResourceLocation semanticId,String oreName,ResourceLocation owner,ItemStack stack) {
        mutable();
        if (stack.isEmpty() || oreName==null || oreName.isEmpty()) throw new IllegalArgumentException("Empty Sculk material");
        String id=semanticId.toString();
        String old=ORES.putIfAbsent(id,oreName);
        if (old!=null && !old.equals(oreName)) throw new IllegalArgumentException("Conflicting ore name for "+id);
        ItemStack copy=stack.copy();copy.setCount(1);
        if (MATERIALS.computeIfAbsent(id,key->new TreeMap<>()).putIfAbsent(owner.toString(),copy)!=null)
            throw new IllegalArgumentException("Duplicate material provider "+owner+" for "+id);
        OreDictionary.registerOre(oreName,copy.copy());
    }
    public static synchronized void prefer(ResourceLocation material,ResourceLocation owner) { mutable();PREFERRED.put(material.toString(),owner.toString()); }
    public static synchronized Ingredient ingredient(ResourceLocation material) {
        String ore=ORES.get(material.toString());
        return ore==null ? Ingredient.EMPTY : new OreIngredient(ore);
    }
    public static synchronized ItemStack output(ResourceLocation material,int count) {
        if (count<1) throw new IllegalArgumentException("Nonpositive output count");
        SortedMap<String,ItemStack> providers=MATERIALS.get(material.toString());
        if (providers==null || providers.isEmpty()) return ItemStack.EMPTY;
        String preferred=PREFERRED.get(material.toString());
        ItemStack value=preferred==null ? null : providers.get(preferred);
        if (value==null) value=providers.get(providers.firstKey());
        ItemStack copy=value.copy();copy.setCount(count);return copy;
    }
    public static synchronized void freeze() {
        for (Map.Entry<String,String> choice:PREFERRED.entrySet())
            if (!MATERIALS.containsKey(choice.getKey()) || !MATERIALS.get(choice.getKey()).containsKey(choice.getValue()))
                throw new IllegalStateException("Missing preferred Sculk material provider "+choice);
        frozen=true;
    }
    private static void mutable() { if (frozen) throw new IllegalStateException("Register shared materials before loadComplete"); }
}
