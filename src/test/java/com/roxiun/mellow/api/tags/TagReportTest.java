package com.roxiun.mellow.api.tags;

import com.roxiun.mellow.cache.PlayerProfile;
import com.roxiun.mellow.feature.tags.TagPolicy;
import com.roxiun.mellow.stats.StatScope;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;
import static org.junit.Assert.*;

public class TagReportTest {

    @Test
    public void commandsCanPreservePerTagOrGroupedLayouts() {
        TagReport report = new TagReport(
            Arrays.asList(
                new PlayerTag("Coral", "sniper", "Sniper", "S", true),
                new PlayerTag("Coral", "cheater", "Cheater", "C", true)
            ),
            Collections.emptyMap()
        );
        assertEquals(Arrays.asList("§5§lCoral§r§5: Sniper", "Cheater"), report.messages());
        assertEquals(Collections.singletonList("§5§lCoral§r§5: Sniper, Cheater"), report.messages(true));
    }

    @Test
    public void partialFailureRetainsSuccessfulTagsAndRespectsWarningPolicy() {
        TagReport report = new TagReport(
            Collections.singletonList(new PlayerTag("Coral", "cheater", "Cheater", "C", true)),
            Collections.singletonMap("Xadia", "HTTP 429")
        );
        assertEquals(1, TagPolicy.warnings(report, true, false).size());
        assertTrue(TagPolicy.warnings(report, true, true).isEmpty());
        assertTrue(TagPolicy.warnings(report, false, false).isEmpty());
        assertEquals(2, report.messages().size());
        assertTrue(report.messages().get(1).contains("unavailable"));
    }

    @Test
    public void refreshRetainsOnlyFailedSourcesAndIdentityProfileKeepsTags() {
        TagReport old = new TagReport(
            Arrays.asList(
                new PlayerTag("Coral", "risk", "Risk", "R", true),
                new PlayerTag("Xadia", "sniper", "Sniper", "S", true)
            ),
            Collections.emptyMap()
        );
        TagReport update = new TagReport(Collections.emptyList(), Collections.singletonMap("Coral", "timeout"));
        TagReport merged = update.retainFailedSources(old);
        assertTrue(merged.has("Coral"));
        assertFalse(merged.has("Xadia"));
        assertTrue(merged.getFailures().containsKey("Coral"));

        PlayerProfile identity = PlayerProfile.identity("uuid", "Player");
        PlayerProfile tagged = identity.withTags(merged);
        assertFalse(identity.getTags().has("Coral"));
        assertTrue(tagged.getTabStats(StatScope.BEDWARS).getTags().has("Coral"));
    }
}
