package com.roxiun.mellow.feature.profileviewer;

import static org.junit.Assert.*;

import com.roxiun.mellow.api.hypixel.ProviderId;
import com.roxiun.mellow.stats.BedwarsMode;
import org.junit.Test;

public class PvDataParserTest {

    @Test
    public void parsesBedwarsStatsSocialsAndComputesModeMetricsAndXp() {
        String raw = "{\"success\":true,\"player\":{"
            + "\"networkExp\":200000,"
            + "\"karma\":12345,"
            + "\"achievementPoints\":4560,"
            + "\"giftingMeta\":{\"ranksGiven\":3},"
            + "\"achievements\":{\"bedwars_level\":102},"
            + "\"socialMedia\":{\"links\":{\"DISCORD\":\"player#0001\",\"YOUTUBE\":\"0\",\"TWITTER\":\"https://x.com/p\"}},"
            + "\"stats\":{\"Bedwars\":{"
            + "\"coins\":9999,\"Experience\":488500,"
            + "\"slumber\":{\"total_tickets_earned\":77},"
            + "\"eight_one_wins_bedwars\":10,\"eight_one_losses_bedwars\":5,"
            + "\"eight_one_final_kills_bedwars\":30,\"eight_one_final_deaths_bedwars\":5,"
            + "\"eight_one_beds_broken_bedwars\":12,\"eight_one_beds_lost_bedwars\":6,"
            + "\"non_numeric_field\":\"ignored\""
            + "}}}}";

        PvSourceData data = PvDataParser.parse(raw, ProviderId.HYPIXEL_PUBLIC);
        assertEquals(102, data.getBedwarsLevel());
        assertEquals(12345, data.getKarma());
        assertEquals(3, data.getGifted());
        assertEquals(9999, data.getTokens());
        assertEquals(77, data.getSlumberTickets());
        assertEquals("player#0001", data.social("DISCORD"));
        assertEquals("", data.social("YOUTUBE"));
        assertEquals("https://x.com/p", data.social("TWITTER"));

        PvComputedStats solos = PvComputedStats.from(data, null, BedwarsMode.EIGHT_ONE);
        assertEquals(15, solos.gamesPlayed);
        assertEquals(6.0, solos.fkdr, 0.001);
        assertEquals(2.0, solos.wlr, 0.001);
        assertEquals(2.0, solos.bblr, 0.001);
        assertEquals(66.7, solos.winRatePercent, 0.01);

        // 488500 % 487000 = 1500 -> star 0 takes 500, star 1 takes 1000 -> exact start of star 2 (0/2000)
        assertEquals(0, PvComputedStats.currentExpInLevel(488_500));
        assertEquals(2000, PvComputedStats.requiredExpForLevel(488_500));
        assertTrue(PvComputedStats.progressBar(489_500).contains("§b■"));
    }
}
