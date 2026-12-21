package com.roxiun.mellow.launch;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.io.InputStreamReader;
import java.net.MalformedURLException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import net.minecraft.launchwrapper.Launch;
import net.minecraftforge.fml.relauncher.CoreModManager;
import org.apache.logging.log4j.LogManager;

/**
 * Includes standalone API installations in the official loader's version election.
 * Inspired by Yedelo/YedelMod's LocalCopyCompatibilityTweaker (LGPLv3).
 * Independently implemented; shares its blackboard key to coexist with YedelMod.
 */
final class LocalApiCopies {

    private static final String LOCAL_VERSION_KEY = "lcc.local-copy-loading-version";
    private final List<Entry> entries = new ArrayList<>();
    private Entry selected;

    LocalApiCopies(File gameDir) {
        scan(new File(gameDir, "mods"));
        scan(new File(gameDir, "mods/1.8.9"));
    }

    private void scan(File directory) {
        File[] jars = directory.listFiles((dir, name) -> name.endsWith(".jar"));
        if (jars == null) return;
        for (File file : jars) {
            try (JarFile jar = new JarFile(file)) {
                JarEntry entry = jar.getJarEntry("mcmod.info");
                if (entry == null) continue;
                try (InputStreamReader reader = new InputStreamReader(jar.getInputStream(entry), StandardCharsets.UTF_8)) {
                    JsonElement root = new JsonParser().parse(reader);
                    if (!root.isJsonArray() || root.getAsJsonArray().size() != 1) continue;
                    // Only suppress standalone API jars, never a multi-mod container.
                    JsonObject mod = root.getAsJsonArray().get(0).getAsJsonObject();
                    if (mod.has("modid") && "hypixel_mod_api".equals(mod.get("modid").getAsString())) {
                        long version = ApiVersion.parse(mod.get("version").getAsString());
                        entries.add(new Entry(file, version));
                    }
                }
            } catch (Exception e) {
                LogManager.getLogger("Mellow API loader").warn("Could not inspect mod metadata: " + file, e);
            }
        }
    }

    void offerVersion() {
        long highest = HypixelModAPITweaker.getBlackboardVersion();
        Object local = Launch.blackboard.get(LOCAL_VERSION_KEY);
        for (Entry entry : entries) {
            if (entry.version > highest
                || (selected == null && Long.valueOf(entry.version).equals(local) && entry.version == highest)) {
                highest = entry.version;
                selected = entry;
                Launch.blackboard.put(HypixelModAPITweaker.VERSION_KEY, entry.version);
                Launch.blackboard.put(LOCAL_VERSION_KEY, entry.version);
            }
        }
    }

    void resolve() {
        long winner = HypixelModAPITweaker.getBlackboardVersion();
        for (Entry entry : entries) {
            if (entry == selected && entry.version == winner) continue;
            CoreModManager.getReparseableCoremods().remove(entry.file.getName());
            CoreModManager.getReparseableCoremods().remove(entry.file.getPath());
            if (!CoreModManager.getIgnoredMods().contains(entry.file.getName())) {
                CoreModManager.getIgnoredMods().add(entry.file.getName());
            }
        }
        if (selected != null && selected.version == winner) {
            try {
                // Make the selected API available before any API-dependent mod classes load.
                Launch.classLoader.addURL(selected.file.toURI().toURL());
            } catch (MalformedURLException e) {
                throw new IllegalStateException("Cannot load Hypixel API " + selected.file, e);
            }
        } else {
            Launch.blackboard.remove(LOCAL_VERSION_KEY);
        }
    }

    private static final class Entry {
        final File file;
        final long version;

        Entry(File file, long version) {
            this.file = file;
            this.version = version;
        }
    }
}
