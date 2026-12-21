package com.roxiun.mellow.net;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class ModrinthUpdaterTest {

    @Test
    public void comparesSemanticAndMultiDigitVersions() {
        assertTrue(ModrinthUpdater.isRemoteVersionNewer("6.1.3", "6.1.4"));
        assertTrue(ModrinthUpdater.isRemoteVersionNewer("6.1.9", "6.1.10"));
        assertTrue(ModrinthUpdater.isRemoteVersionNewer("6.1", "6.1.1"));
        assertFalse(ModrinthUpdater.isRemoteVersionNewer("6.1.4", "6.1.4"));
        assertFalse(ModrinthUpdater.isRemoteVersionNewer("6.1.10", "6.1.2"));
        assertFalse(ModrinthUpdater.isRemoteVersionNewer(null, "6.1.4"));
        assertFalse(ModrinthUpdater.isRemoteVersionNewer("6.1.4", " "));
    }

    @Test
    public void selectsFirstMatchingReleaseForLoaderAndMcVersion() {
        JsonArray versions = MellowHttp.parseJson(
            "["
            + "{\"id\":\"beta\",\"version_type\":\"beta\",\"game_versions\":[\"1.8.9\"],\"loaders\":[\"ornithe\",\"forge\"]},"
            + "{\"id\":\"wrong-mc\",\"version_type\":\"release\",\"game_versions\":[\"1.20.1\"],\"loaders\":[\"ornithe\",\"forge\"]},"
            + "{\"id\":\"ok\",\"version_type\":\"release\",\"game_versions\":[\"1.8.9\"],\"loaders\":[\"ornithe\",\"forge\"],\"version_number\":\"8.0.0\"}"
            + "]"
        ).getAsJsonArray();
        JsonObject match = ModrinthUpdater.findLatestCompatibleVersion(versions);
        assertNotNull(match);
        assertEquals("ok", match.get("id").getAsString());
    }
}
