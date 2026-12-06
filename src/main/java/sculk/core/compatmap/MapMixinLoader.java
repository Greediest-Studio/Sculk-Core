package sculk.core.compatmap;

import java.util.Arrays;
import java.util.List;
import java.io.File;
import net.minecraftforge.common.config.Configuration;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.Loader;
import zone.rong.mixinbooter.ILateMixinLoader;

/** Both MixinBooter and Cleanroom discover this late loader through ASM metadata. */
public final class MapMixinLoader implements ILateMixinLoader {
    @Override public List<String> getMixinConfigs() {
        return Arrays.asList("mixins.sculk_core.minimap.json", "mixins.sculk_core.worldmap.json",
                "mixins.sculk_core.titles.json");
    }
    @Override public boolean shouldMixinConfigQueue(String config) {
        boolean titles = config.equals("mixins.sculk_core.titles.json");
        String mod = titles ? "travelerstitles" : config.contains(".minimap.") ? "xaerominimap" : "xaeroworldmap";
        if (!FMLCommonHandler.instance().getSide().isClient() || !Loader.isModLoaded(mod)) return false;
        // Late mixins are queued before @Mod preInit. Read without saving here;
        // the normal config owner creates the documented default later.
        Configuration settings = new Configuration(new File(Loader.instance().getConfigDir(), "sculk_core.cfg"));
        settings.load();
        return settings.getBoolean(titles ? "verticalBiomeTitleIntegration" : "verticalBiomeMapIntegration", "client", true, "");
    }
}
