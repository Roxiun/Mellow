package com.roxiun.mellow.lists;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.roxiun.mellow.util.UUIDUtils;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Collections;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Thread-safe, atomically persisted store for local player lists (blacklist, annoylist, tag ignore).
 * Preserves the legacy config/mellow/<base>.json and <base>.txt formats.
 */
public final class PlayerListStore {

    private static final Logger LOGGER = LogManager.getLogger("Mellow");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Type MAP_TYPE = new TypeToken<ConcurrentHashMap<UUID, PlayerListEntry>>() {}.getType();

    private final Object ioLock = new Object();
    private final String label;
    private final File jsonFile;
    private final File txtFile;
    private final ConcurrentHashMap<UUID, PlayerListEntry> entries = new ConcurrentHashMap<>();

    public static PlayerListStore blacklist() {
        return new PlayerListStore(defaultConfigDir(), "blacklist", "blacklist");
    }

    public static PlayerListStore annoylist() {
        return new PlayerListStore(defaultConfigDir(), "annoylist", "annoy list");
    }

    public static PlayerListStore tagIgnore() {
        return new PlayerListStore(defaultConfigDir(), "tagignore", "tag ignore list");
    }

    public PlayerListStore(File configDir, String fileBaseName, String label) {
        if (!configDir.exists()) {
            configDir.mkdirs();
        }
        this.label = label;
        this.jsonFile = new File(configDir, fileBaseName + ".json");
        this.txtFile = new File(configDir, fileBaseName + ".txt");
        loadFromDisk();
    }

    private static File defaultConfigDir() {
        return new File(Minecraft.getMinecraft().mcDataDir, "config/mellow");
    }

    private void loadFromDisk() {
        synchronized (ioLock) {
            if (jsonFile.isFile()) {
                try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(new FileInputStream(jsonFile), StandardCharsets.UTF_8)
                )) {
                    Map<UUID, PlayerListEntry> loaded = GSON.fromJson(reader, MAP_TYPE);
                    if (loaded != null) {
                        entries.putAll(loaded);
                    }
                } catch (IOException | RuntimeException e) {
                    LOGGER.error("Failed to read {}: {}", jsonFile.getName(), e.getMessage());
                }
            }
            if (txtFile.isFile()) {
                int imported = importUuidFileLocked(txtFile, PlayerListEntry.TXT_IMPORT_REASON);
                if (imported > 0) {
                    saveLocked();
                }
            }
        }
    }

    public boolean add(UUID uuid, String name, String reason) {
        if (uuid == null) {
            return false;
        }
        String safeName = name == null || name.trim().isEmpty() ? uuid.toString() : name.trim();
        String safeReason = reason == null || reason.trim().isEmpty() ? "(none)" : reason.trim();
        synchronized (ioLock) {
            if (entries.putIfAbsent(uuid, new PlayerListEntry(safeName, safeReason)) != null) {
                return false;
            }
            saveLocked();
            return true;
        }
    }

    public boolean remove(UUID uuid) {
        if (uuid == null) {
            return false;
        }
        synchronized (ioLock) {
            if (entries.remove(uuid) == null) {
                return false;
            }
            saveLocked();
            return true;
        }
    }

    /** Imports one UUID per line from an external text file; preserves existing entries. */
    public int importExternalFile(File externalFile) {
        if (externalFile == null || !externalFile.isFile()) {
            return 0;
        }
        synchronized (ioLock) {
            int added = importUuidFileLocked(externalFile, PlayerListEntry.EXTERNAL_IMPORT_REASON);
            if (added > 0) {
                saveLocked();
            }
            return added;
        }
    }

    /** Finds a uniquely matching saved name without depending on an online profile. */
    public UUID findByName(String name) {
        if (name == null || name.trim().isEmpty()) {
            return null;
        }
        UUID match = null;
        for (Map.Entry<UUID, PlayerListEntry> entry : entries.entrySet()) {
            PlayerListEntry value = entry.getValue();
            if (value != null && name.equalsIgnoreCase(value.getName())) {
                if (match != null) {
                    throw new IllegalArgumentException(
                        "Multiple " + label + " entries match " + name + ". Use the remove button in the list."
                    );
                }
                match = entry.getKey();
            }
        }
        return match;
    }

    public boolean contains(UUID uuid) {
        return uuid != null && entries.containsKey(uuid);
    }

    public PlayerListEntry get(UUID uuid) {
        return uuid == null ? null : entries.get(uuid);
    }

    public Map<UUID, PlayerListEntry> entries() {
        return Collections.unmodifiableMap(entries);
    }

    public String getLabel() {
        return label;
    }

    private int importUuidFileLocked(File file, String defaultReason) {
        int added = 0;
        try (BufferedReader reader = new BufferedReader(
            new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8)
        )) {
            String line;
            while ((line = reader.readLine()) != null) {
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                    continue;
                }
                UUID uuid = UUIDUtils.tryFromString(trimmed);
                if (uuid == null) {
                    LOGGER.warn("Skipping invalid UUID in {}: {}", file.getName(), trimmed);
                    continue;
                }
                if (entries.putIfAbsent(uuid, new PlayerListEntry(uuid.toString(), defaultReason)) == null) {
                    added++;
                }
            }
        } catch (IOException e) {
            LOGGER.error("Failed to read UUID file {}: {}", file.getName(), e.getMessage());
        }
        return added;
    }

    private void saveLocked() {
        writeAtomically(jsonFile, writer -> GSON.toJson(entries, writer));
        writeAtomically(txtFile, writer -> {
            for (UUID uuid : entries.keySet()) {
                writer.write(uuid.toString());
                writer.newLine();
            }
        });
    }

    @FunctionalInterface
    private interface WriterAction {
        void write(BufferedWriter writer) throws IOException;
    }

    private static void writeAtomically(File target, WriterAction action) {
        File parent = target.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        File temp = new File(parent, target.getName() + ".tmp");
        try {
            try (BufferedWriter writer = new BufferedWriter(
                new OutputStreamWriter(new FileOutputStream(temp), StandardCharsets.UTF_8)
            )) {
                action.write(writer);
            }
            try {
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicUnsupported) {
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            LOGGER.error("Failed to save {}: {}", target.getName(), e.getMessage());
            temp.delete();
        }
    }
}
