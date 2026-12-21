/*
 * Adapted from HypixelDev/ForgeModAPI (MIT); see META-INF/licenses/Hypixel-ForgeModAPI-MIT.txt.
 * Mellow modifications: private bundle resource, three-component versions, local-copy coordination.
 */
package com.roxiun.mellow.launch;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.MalformedURLException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import net.minecraft.launchwrapper.ITweaker;
import net.minecraft.launchwrapper.Launch;
import net.minecraft.launchwrapper.LaunchClassLoader;
import org.apache.commons.io.IOUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Loads the bundled Hypixel Mod API while resolving version conflicts across mods and standalone jars.
 */
public class HypixelModAPITweaker implements ITweaker {

    private static final Logger LOGGER = LogManager.getLogger();
    public static final String VERSION_NAME = "1.0.2";
    public static final long VERSION = ApiVersion.parse(VERSION_NAME);
    public static final String BUNDLED_JAR_NAME = "HypixelModAPI-" + VERSION_NAME + ".jar";
    public static final String VERSION_KEY = "net.hypixel.mod-api.version:1";
    private static final String BUNDLED_RESOURCE = "/META-INF/mellow/HypixelModAPI-1.0.2.bin";

    private boolean hasOfferedVersion;
    private LocalApiCopies localCopies;
    private File gameDirectory;

    public static long getBlackboardVersion() {
        Object blackboardVersion = Launch.blackboard.get(VERSION_KEY);
        if (blackboardVersion == null) return Long.MIN_VALUE;
        if (!(blackboardVersion instanceof Long)) return Long.MAX_VALUE;
        return (Long) blackboardVersion;
    }

    private void tryInjectAPI() {
        if (getBlackboardVersion() != VERSION) {
            LOGGER.info("Blackboard version newer than our version {}. Skipping injecting API.", VERSION);
            return;
        }
        if (!hasOfferedVersion) {
            LOGGER.info("Another provider with version {} offered first. Skipping injecting API.", VERSION);
            return;
        }
        injectAPI();
    }

    private File unpackAPI() {
        File extractedFile = new File(gameDirectory, "hypixel-mod-api/mellow/" + BUNDLED_JAR_NAME).getAbsoluteFile();
        Path target = extractedFile.toPath();
        byte[] bundledBytes;
        try (InputStream stream = Objects.requireNonNull(
            getClass().getResourceAsStream(BUNDLED_RESOURCE),
            "Could not find bundled hypixel mod api"
        )) {
            bundledBytes = IOUtils.toByteArray(stream);
        } catch (IOException e) {
            LOGGER.error("Could not read bundled mod API resource", e);
            throw new RuntimeException(e);
        }

        // Reuse existing extracted JAR if identical (avoids file-lock errors across concurrent launches).
        if (extractedFile.isFile() && extractedFile.length() == bundledBytes.length) {
            try {
                if (Arrays.equals(Files.readAllBytes(target), bundledBytes)) {
                    return extractedFile;
                }
            } catch (IOException ignored) {}
        }

        LOGGER.info("Unpacking mod API to {}", extractedFile);
        Path parent = target.getParent();
        Path temp = null;
        try {
            if (parent != null) {
                Files.createDirectories(parent);
            }
            temp = Files.createTempFile(parent, BUNDLED_JAR_NAME, ".tmp");
            Files.write(temp, bundledBytes);
            try {
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
            LOGGER.info("Successfully extracted mod API file");
            return extractedFile;
        } catch (IOException e) {
            if (temp != null) {
                try {
                    Files.deleteIfExists(temp);
                } catch (IOException ignored) {}
            }
            LOGGER.error("Could not extract mod API file", e);
            throw new RuntimeException(e);
        }
    }

    private void injectAPI() {
        LOGGER.info("Injecting mod API of version {}", VERSION_NAME);
        try {
            Launch.classLoader.addURL(unpackAPI().toURI().toURL());
            LOGGER.info("Added mod API to classpath");
        } catch (MalformedURLException e) {
            throw new IllegalStateException("Could not add Hypixel API to classpath", e);
        }
    }

    private void offerVersionToBlackboard() {
        if (getBlackboardVersion() < VERSION) {
            LOGGER.info("Offering newer version {} > {}", VERSION, getBlackboardVersion());
            hasOfferedVersion = true;
            Launch.blackboard.put(VERSION_KEY, VERSION);
        }
    }

    @Override
    public void acceptOptions(List<String> args, File gameDir, File assetsDir, String profile) {
        gameDirectory = gameDir;
        localCopies = new LocalApiCopies(gameDir);
        localCopies.offerVersion();
        offerVersionToBlackboard();
    }

    @Override
    public void injectIntoClassLoader(LaunchClassLoader classLoader) {}

    @Override
    public String getLaunchTarget() {
        return null;
    }

    @Override
    public String[] getLaunchArguments() {
        localCopies.resolve();
        tryInjectAPI();
        return new String[0];
    }
}
