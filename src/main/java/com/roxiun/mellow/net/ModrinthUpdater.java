package com.roxiun.mellow.net;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.roxiun.mellow.Mellow;
import com.roxiun.mellow.config.MellowOneConfig;
import com.roxiun.mellow.stats.JsonStats;
import com.roxiun.mellow.util.ChatUtils;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.client.Minecraft;
import net.minecraft.event.ClickEvent;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.IChatComponent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
//? if ornithe {
import org.polyfrost.oneconfig.api.event.v1.EventManager;
import org.polyfrost.oneconfig.api.event.v1.events.TickEvent;
import org.polyfrost.oneconfig.api.event.v1.invoke.impl.Subscribe;
//?} else {
/*import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
*///?}

public final class ModrinthUpdater {

    private static final Logger LOGGER = LogManager.getLogger("Mellow");
    private static final String MODRINTH_API_URL =
        "https://api.modrinth.com/v2/project/statsify/version";
    private static final String MODRINTH_PROJECT_URL =
        "https://modrinth.com/mod/statsify";
    private static final String TARGET_GAME_VERSION = "1.8.9";
    //? if ornithe {
    private static final String TARGET_LOADER = "ornithe";
    //?} else {
    /*private static final String TARGET_LOADER = "forge";
    *///?}
    private static final String RELEASE_TYPE = "release";
    private static final int CHANGELOG_PREVIEW_MAX = 180;

    private static final AtomicBoolean INITIALIZED = new AtomicBoolean(false);
    private static final ModrinthUpdater INSTANCE = new ModrinthUpdater();

    private static volatile boolean isOutdated;
    private static volatile boolean hasPromptedThisLaunch;
    private static volatile String latestVersion = "";
    private static volatile String downloadUrl = MODRINTH_PROJECT_URL;
    private static volatile String changelog = "";

    private ModrinthUpdater() {}

    public static void init(MellowOneConfig config) {
        if (config == null || !config.autoUpdateCheck) {
            return;
        }
        if (!INITIALIZED.compareAndSet(false, true)) {
            return;
        }
        AsyncExecutor.getInstance().supplementalIo(ModrinthUpdater::checkForUpdates);
    }

    private static void checkForUpdates() {
        try {
            MellowHttp.HttpResponse response = MellowHttp.shared().get(MODRINTH_API_URL);
            if (!response.isSuccessful() || response.body().isEmpty()) {
                return;
            }
            JsonElement parsed = MellowHttp.parseJson(response.body());
            if (!parsed.isJsonArray()) {
                return;
            }
            JsonObject compatibleVersion = findLatestCompatibleVersion(parsed.getAsJsonArray());
            if (compatibleVersion == null) {
                return;
            }
            String remoteVersion = JsonStats.getString(compatibleVersion, "version_number", "");
            if (remoteVersion.isEmpty() || !isRemoteVersionNewer(Mellow.VERSION, remoteVersion)) {
                return;
            }
            latestVersion = remoteVersion;
            changelog = JsonStats.getString(compatibleVersion, "changelog", "");
            String versionId = JsonStats.getString(compatibleVersion, "id", "");
            downloadUrl = versionId.isEmpty()
                ? MODRINTH_PROJECT_URL
                : MODRINTH_PROJECT_URL + "/version/" + versionId;
            hasPromptedThisLaunch = false;
            isOutdated = true;
            // Only register tick listener when an update actually needs to be announced.
            MainThreadDispatcher.run(() -> {
                //? if ornithe {
                EventManager.INSTANCE.register(INSTANCE);
                //?} else {
                /*MinecraftForge.EVENT_BUS.register(INSTANCE);
                *///?}
            });
        } catch (Exception e) {
            LOGGER.debug("Modrinth update check failed: {}", e.getMessage());
        }
    }

    static JsonObject findLatestCompatibleVersion(JsonArray versions) {
        for (JsonElement element : versions) {
            if (element == null || !element.isJsonObject()) {
                continue;
            }
            JsonObject version = element.getAsJsonObject();
            if (!RELEASE_TYPE.equalsIgnoreCase(JsonStats.getString(version, "version_type", ""))) {
                continue;
            }
            if (!containsValue(version, "game_versions", TARGET_GAME_VERSION)) {
                continue;
            }
            if (!containsValue(version, "loaders", TARGET_LOADER)) {
                continue;
            }
            return version;
        }
        return null;
    }

    private static boolean containsValue(JsonObject object, String key, String expected) {
        if (object == null || !object.has(key) || !object.get(key).isJsonArray()) {
            return false;
        }
        for (JsonElement element : object.getAsJsonArray(key)) {
            if (element != null && !element.isJsonNull() && expected.equalsIgnoreCase(element.getAsString())) {
                return true;
            }
        }
        return false;
    }

    static boolean isRemoteVersionNewer(String currentVersion, String remoteVersion) {
        if (currentVersion == null || remoteVersion == null) {
            return false;
        }
        String current = currentVersion.trim();
        String remote = remoteVersion.trim();
        if (current.isEmpty() || remote.isEmpty() || current.equals(remote)) {
            return false;
        }
        int[] currentParts = parseNumericVersion(current);
        int[] remoteParts = parseNumericVersion(remote);
        if (currentParts == null || remoteParts == null) {
            return true;
        }
        int maxLength = Math.max(currentParts.length, remoteParts.length);
        for (int i = 0; i < maxLength; i++) {
            int currentPart = i < currentParts.length ? currentParts[i] : 0;
            int remotePart = i < remoteParts.length ? remoteParts[i] : 0;
            if (remotePart != currentPart) {
                return remotePart > currentPart;
            }
        }
        return false;
    }

    private static int[] parseNumericVersion(String version) {
        if (version == null || !version.matches("\\d+(\\.\\d+)*")) {
            return null;
        }
        String[] tokens = version.split("\\.");
        int[] parts = new int[tokens.length];
        for (int i = 0; i < tokens.length; i++) {
            try {
                parts[i] = Integer.parseInt(tokens[i]);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return parts;
    }

    //? if ornithe {
    @Subscribe
    public void onClientTick(TickEvent.End event) {
    //?} else {
    /*@SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
    *///?}
        if (!isOutdated || hasPromptedThisLaunch) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.thePlayer == null) {
            return;
        }
        hasPromptedThisLaunch = true;

        ChatUtils.sendMessage(
            "§7A new version of §dMellow§7 is available: §c" + Mellow.VERSION + " §7-> §a" + latestVersion
        );
        IChatComponent downloadMessage = new ChatComponentText("§7Click §b§nhere§r§7 to open the download page.");
        downloadMessage.getChatStyle().setChatClickEvent(
            new ClickEvent(ClickEvent.Action.OPEN_URL, downloadUrl)
        );
        ChatUtils.sendMessage(downloadMessage);

        String preview = formatChangelogPreview(changelog);
        if (!preview.isEmpty()) {
            ChatUtils.sendMessage("§aChangelog: §7" + preview);
        }
        //? if forge {
        /*MinecraftForge.EVENT_BUS.unregister(INSTANCE);
        *///?}
    }

    static String formatChangelogPreview(String rawChangelog) {
        if (rawChangelog == null) {
            return "";
        }
        String normalized = rawChangelog.replace("\r", "").replace("\n", " ").trim();
        if (normalized.length() <= CHANGELOG_PREVIEW_MAX) {
            return normalized;
        }
        return normalized.substring(0, CHANGELOG_PREVIEW_MAX - 3) + "...";
    }
}
