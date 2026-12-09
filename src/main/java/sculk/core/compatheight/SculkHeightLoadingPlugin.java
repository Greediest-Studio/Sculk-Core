package sculk.core.compatheight;

import java.io.IOException;
import java.lang.reflect.Field;
import java.net.JarURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Stream;
import net.minecraft.launchwrapper.Launch;
import net.minecraft.launchwrapper.LaunchClassLoader;
import net.minecraftforge.fml.relauncher.IFMLLoadingPlugin;
import org.apache.logging.log4j.LogManager;

/** Registers before FFD, whose transformer resolves its height hook during construction. */
@IFMLLoadingPlugin.Name("Sculk Core Dimension Height Compatibility")
@IFMLLoadingPlugin.MCVersion("1.12.2")
@IFMLLoadingPlugin.SortingIndex(1000)
@IFMLLoadingPlugin.TransformerExclusions("sculk.core.compatheight.")
public final class SculkHeightLoadingPlugin implements IFMLLoadingPlugin {
    private static final String CORE_PACKAGE = "xy177.farmersfuturedelight.core";
    private static final String CORE_PATH = "xy177/farmersfuturedelight/core/";
    private static final String HEIGHT_HOOK = CORE_PACKAGE + ".FFDHeightHooks";
    private static boolean prepared;

    @Override public String[] getASMTransformerClass() {
        prepareHeightHookTransformation();
        return new String[]{"sculk.core.compatheight.SculkHeightTransformer",
                "sculk.core.compatheight.SculkVerticalBiomeTransformer",
                "sculk.core.compatheight.SculkPopulationTransformer",
                "sculk.core.compatheight.SculkUndergroundTransformer"};
    }

    /**
     * FFD excludes its entire core package from LaunchWrapper transformations.
     * Replace only that broad exclusion with its individual classes, leaving
     * FFDHeightHooks as the sole newly transformable class. This handles both
     * a packaged FFD jar and development class directories without loading it.
     */
    @SuppressWarnings("unchecked")
    private static synchronized void prepareHeightHookTransformation() {
        if (prepared) return;
        try {
            LaunchClassLoader loader = Launch.classLoader;
            Field cachedField = LaunchClassLoader.class.getDeclaredField("cachedClasses");
            cachedField.setAccessible(true);
            Map<String, Class<?>> cached = (Map<String, Class<?>>) cachedField.get(loader);
            if (cached.containsKey(HEIGHT_HOOK))
                throw new IllegalStateException("FFDHeightHooks loaded before Arda's height transformer; coremod must sort before FFD (1001)");

            Field exclusionsField = LaunchClassLoader.class.getDeclaredField("transformerExceptions");
            exclusionsField.setAccessible(true);
            Set<String> exclusions = (Set<String>) exclusionsField.get(loader);
            ArrayList<String> broadExclusions = new ArrayList<>();
            for (String prefix : exclusions) if (HEIGHT_HOOK.startsWith(prefix)) {
                if (!prefix.startsWith(CORE_PACKAGE))
                    throw new IllegalStateException("Another coremod excludes FFDHeightHooks through the broader package " + prefix);
                broadExclusions.add(prefix);
            }
            if (!broadExclusions.isEmpty()) {
                Set<String> classes = coreClasses(loader);
                if (!classes.contains(HEIGHT_HOOK))
                    throw new IllegalStateException("Cannot locate FFDHeightHooks while preserving its core-package exclusions");
                // Add narrower exclusions before removing the old one.
                for (String name : classes) if (!HEIGHT_HOOK.equals(name)) loader.addTransformerExclusion(name);
                exclusions.removeAll(broadExclusions);
                for (String prefix : exclusions) if (HEIGHT_HOOK.startsWith(prefix))
                    throw new IllegalStateException("FFDHeightHooks is still excluded by " + prefix);
                LogManager.getLogger("Sculk Core Height Core").info(
                        "Enabled transformation of FFDHeightHooks; retained exclusions for {} other FFD core classes", classes.size() - 1);
            }
            prepared = true;
        } catch (ReflectiveOperationException | IOException exception) {
            throw new IllegalStateException("Cannot prepare AS dimension height compatibility with FFD", exception);
        }
    }

    private static Set<String> coreClasses(LaunchClassLoader loader) throws IOException {
        Set<String> classes = new HashSet<>();
        Enumeration<URL> resources = loader.getResources(HEIGHT_HOOK.replace('.', '/') + ".class");
        while (resources.hasMoreElements()) {
            URL resource = resources.nextElement();
            if ("jar".equals(resource.getProtocol())) {
                JarURLConnection connection = (JarURLConnection) resource.openConnection();
                connection.setUseCaches(false);
                try (JarFile jar = connection.getJarFile()) {
                    Enumeration<JarEntry> entries = jar.entries();
                    while (entries.hasMoreElements()) {
                        String name = entries.nextElement().getName();
                        if (name.startsWith(CORE_PATH) && name.endsWith(".class"))
                            classes.add(name.substring(0, name.length() - 6).replace('/', '.'));
                    }
                }
            } else if ("file".equals(resource.getProtocol())) {
                final Path directory;
                try { directory = Paths.get(resource.toURI()).getParent(); }
                catch (java.net.URISyntaxException exception) { throw new IOException("Invalid FFD development resource URL", exception); }
                try (Stream<Path> paths = Files.walk(directory)) {
                    Iterator<Path> iterator = paths.iterator();
                    while (iterator.hasNext()) {
                        Path path = iterator.next();
                        String relative = directory.relativize(path).toString().replace('\\', '/');
                        if (relative.endsWith(".class"))
                            classes.add(CORE_PACKAGE + "." + relative.substring(0, relative.length() - 6).replace('/', '.'));
                    }
                }
            } else throw new IOException("Unsupported FFD hook resource URL: " + resource);
        }
        return classes;
    }

    @Override public String getModContainerClass() { return null; }
    @Override public String getSetupClass() { return null; }
    @Override public void injectData(Map<String, Object> data) { }
    @Override public String getAccessTransformerClass() { return null; }
}
