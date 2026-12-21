package com.roxiun.mellow.feature.stats;

import com.roxiun.mellow.stats.BedwarsPlayer;
import com.roxiun.mellow.stats.StatScope;
import com.roxiun.mellow.api.tags.*;
import com.roxiun.mellow.cache.PlayerProfile;
import com.roxiun.mellow.cache.TabStats;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class StatsCheckerTest {
    @Test public void replayLookupUsesRecordedNameAndExcludesTheViewer() {
        UUID recorded = UUID.fromString("00000000-0000-2000-8000-000000000000");
        assertEquals("Player_1", StatsChecker.replayPlayerName("Player_1§r", recorded));
        assertNull(StatsChecker.replayPlayerName("Player_1", UUID.randomUUID()));
        assertNull(StatsChecker.replayPlayerName("[Viewer] Player_1", recorded));
    }

    private final TagReport tags = new TagReport(Collections.singletonList(
        new PlayerTag("Coral", "sniper", "Sniper", "S", true)), Collections.emptyMap());

    private PlayerProfile profile(double fkdr, TagReport report) {
        return new PlayerProfile("uuid", "Player",
            Collections.singletonMap(com.roxiun.mellow.stats.GameRegistry.BEDWARS, new BedwarsPlayer("Player", "Player", "100", fkdr, 0, true, 0, 0, 0, 0, 0, 0)), report);
    }

    @Test public void belowThresholdStatsRemoveAnEarlyTagRowAndRejectLaterTags() {
        TabStats earlyTags = StatsChecker.mergeTabRow(null,
            PlayerProfile.identity("uuid", "Player").withTags(tags), StatScope.BEDWARS, 5, true);
        assertNotNull(earlyTags);
        assertNull(StatsChecker.mergeTabRow(earlyTags, profile(1, tags), StatScope.BEDWARS, 5, true));
        assertNull(StatsChecker.mergeTabRow(null, profile(1, TagReport.empty()), StatScope.BEDWARS, 5, true));
        assertNull(StatsChecker.mergeTabRow(null, profile(1, tags), StatScope.BEDWARS, 5, true));
    }

    @Test public void qualifyingStatsKeepTagsAndMissingStatsKeepTheExistingRow() {
        TabStats stats = StatsChecker.mergeTabRow(null, profile(5, tags), StatScope.BEDWARS, 5, true);
        assertNotNull(stats);
        assertTrue(stats.getTags().has("Coral"));
        TabStats refreshedTags = StatsChecker.mergeTabRow(stats,
            PlayerProfile.identity("uuid", "Player").withTags(tags), StatScope.BEDWARS, 5, true);
        assertEquals(stats.value("fkdr"), refreshedTags.value("fkdr"));
        assertTrue(refreshedTags.getTags().has("Coral"));
        assertNull(StatsChecker.mergeTabRow(null, PlayerProfile.identity("uuid", "Player"),
            StatScope.BEDWARS, 5, false));
    }

}
