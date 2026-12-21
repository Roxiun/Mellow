package com.roxiun.mellow.stats;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.roxiun.mellow.api.FetchFailureReason;
import com.roxiun.mellow.api.ProviderResult;
import com.roxiun.mellow.api.hypixel.HypixelPlayerData;
import com.roxiun.mellow.api.hypixel.ProviderId;
import com.roxiun.mellow.api.tags.TagReport;
import com.roxiun.mellow.cache.PlayerProfile;
import com.roxiun.mellow.cache.TabStats;
import com.roxiun.mellow.util.ChatUtils;
import org.junit.Test;
import static org.junit.Assert.*;

public class GameStatsTest {

    private static JsonObject json(String text) {
        return new JsonParser().parse(text).getAsJsonObject();
    }

    private static ProviderResult<PlayerProfile> parse(String text, GameDefinition<?> game, String mode) {
        return PlayerStatsService.parse("uuid", "Player", json(text), ProviderId.BORDIC, new StatsSelection(game, mode));
    }

    private static ProviderResult<?> decodeAndParse(String text, ProviderId provider, StatScope scope) {
        ProviderResult<HypixelPlayerData> decoded = HypixelPlayerData.decode(text, provider);
        return decoded.isSuccess() ? GameRegistry.find(scope).parse(decoded.getValue(), "overall") : decoded;
    }

    @Test
    public void providerDecodingClassifiesMissingInvalidAndAllProviderShapes() {
        assertEquals(FetchFailureReason.NO_PLAYER_DATA,
            decodeAndParse("{}", ProviderId.HYPIXEL_PUBLIC, StatScope.BEDWARS).getFailureReason());
        assertEquals(FetchFailureReason.PARSE_ERROR,
            decodeAndParse("{not-json}", ProviderId.ABYSS, StatScope.BEDWARS).getFailureReason());
        assertTrue(decodeAndParse(
            "{\"success\":true,\"player\":{\"displayname\":\"BordicPlayer\",\"stats\":{\"Bedwars\":{}},\"achievements\":{}}}",
            ProviderId.BORDIC, StatScope.BEDWARS).isSuccess());

        String bedlify = "{\"success\":true,\"lastUpdated\":1700000000000,\"player\":{\"displayname\":\"CachePlayer\","
            + "\"stats\":{\"Bedwars\":{},\"SkyWars\":{},\"Duels\":{},\"BuildBattle\":{},\"TNTGames\":{}},\"achievements\":{}}}";
        for (StatScope scope : new StatScope[] { StatScope.BEDWARS, StatScope.SKYWARS, StatScope.DUELS, StatScope.BUILD_BATTLE, StatScope.TNT_RUN }) {
            assertTrue(decodeAndParse(bedlify, ProviderId.BEDLIFY, scope).isSuccess());
        }
        for (String bad : new String[] { "{\"success\":false,\"player\":{\"displayname\":\"Ignored\"}}", "{\"success\":true,\"player\":null}" }) {
            assertEquals(FetchFailureReason.NO_PLAYER_DATA, decodeAndParse(bad, ProviderId.BEDLIFY, StatScope.BEDWARS).getFailureReason());
        }
    }

    @Test
    public void providerNormalizationPreservesNativeNamesRankFormattingAndFirstLogin() {
        HypixelPlayerData nativeData = HypixelPlayerData.decode(
            "{\"name\":\"OldName\",\"profile\":{\"hypixel_displayname\":\"Player\",\"tagged_name\":\"§b[MVP+] Player\",\"first_login\":\"1700000000000\"},\"stats\":{\"Bedwars\":{\"wins_bedwars\":7}}}",
            ProviderId.NADESHIKO).getValue();
        assertEquals("Player", nativeData.name());
        assertEquals("§b[MVP+] Player", nativeData.formattedName());
        assertEquals(1700000000000L, nativeData.firstLogin());
        assertEquals(7, GameRegistry.BEDWARS.parse(nativeData, "overall").getValue().getWins());

        HypixelPlayerData standard = HypixelPlayerData.decode(
            "{\"success\":true,\"player\":{\"displayname\":\"Player\",\"newPackageRank\":\"MVP_PLUS\",\"rankPlusColor\":\"RED\",\"firstLogin\":1700000000000,\"stats\":{\"Bedwars\":{}}}}",
            ProviderId.HYPIXEL_PUBLIC).getValue();
        assertEquals("§b[MVP§c+§b] Player", standard.formattedName());

        PlayerProfile profile = parse(
            "{\"success\":true,\"player\":{\"displayname\":\"Player\",\"firstLogin\":1700000000000,\"stats\":{\"Bedwars\":{}}}}",
            GameRegistry.BEDWARS, "overall").getValue();
        assertEquals(1700000000000L, profile.getFirstLogin());
        assertEquals(1700000000000L, profile.withTags(TagReport.empty()).getFirstLogin());
        assertEquals(0L, PlayerProfile.identity("uuid", "Player").getFirstLogin());

        for (String badFirstLogin : new String[] { "null", "\"invalid\"", "{}" }) {
            assertEquals(0L, HypixelPlayerData.decode(
                "{\"success\":true,\"player\":{\"displayname\":\"Player\",\"firstLogin\":" + badFirstLogin + "}}",
                ProviderId.HYPIXEL_PUBLIC).getValue().firstLogin());
        }
    }

    @Test
    public void explicitDuelsSelectionDoesNotDependOnCurrentClientAndDoesNotParseOtherGames() {
        String response = "{\"success\":true,\"player\":{\"displayname\":\"Player\",\"stats\":{\"Duels\":{\"wins\":900,\"classic_duel_wins\":12,\"classic_duel_losses\":3,\"sumo_duel_wins\":8},\"Bedwars\":{\"wins_bedwars\":45}}}}";
        PlayerProfile classic = parse(response, GameRegistry.DUELS, "classic").getValue();
        PlayerProfile sumo = parse(response, GameRegistry.DUELS, "sumo").getValue();
        assertEquals(12, classic.getStats(GameRegistry.DUELS).getWins());
        assertEquals(8, sumo.getStats(GameRegistry.DUELS).getWins());
        assertFalse(classic.hasStats(StatScope.BEDWARS));
        assertEquals(900, parse(response, GameRegistry.DUELS, "overall").getValue().getStats(GameRegistry.DUELS).getWins());
        assertFalse(parse(response, GameRegistry.DUELS, "boxing").isSuccess());
    }

    @Test
    public void missingGameDoesNotBecomeZeroStatsOrFallBackToBedwars() {
        String response = "{\"success\":true,\"player\":{\"displayname\":\"Player\",\"stats\":{\"Bedwars\":{}}}}";
        assertEquals(FetchFailureReason.NO_PLAYER_DATA, parse(response, GameRegistry.SKYWARS, "overall").getFailureReason());
        PlayerProfile bedwars = parse(response, GameRegistry.BEDWARS, "overall").getValue();
        assertEquals(0, bedwars.getStats(GameRegistry.BEDWARS).getWins());
        assertNull(bedwars.getTabStats(StatScope.SKYWARS).value("wins"));
        assertEquals("", bedwars.chatStats(StatScope.SKYWARS));
        assertNull(GameRegistry.find((StatScope) null));
    }

    @Test
    public void bedwarsBblrUsesBedsLostNotLossesAndSkywarsBuildBattleParseCleanly() {
        String bwJson = "{\"success\":true,\"player\":{\"displayname\":\"Alex\",\"achievements\":{\"bedwars_level\":150},"
            + "\"stats\":{\"Bedwars\":{\"wins_bedwars\":10,\"losses_bedwars\":20,\"beds_broken_bedwars\":30,\"beds_lost_bedwars\":5}}}}";
        BedwarsPlayer bw = parse(bwJson, GameRegistry.BEDWARS, "overall").getValue().getStats(GameRegistry.BEDWARS);
        assertEquals(6.0, bw.getBBLR(), 0.001);
        assertEquals(0.5, bw.getWLR(), 0.001);

        String swBbJson = "{\"success\":true,\"player\":{\"displayname\":\"Alex\",\"achievements\":{\"skywars_level\":12},"
            + "\"stats\":{\"SkyWars\":{\"kills\":15,\"deaths\":5,\"wins\":4,\"losses\":2,\"levelFormatted\":\"§612\"},"
            + "\"BuildBattle\":{\"score\":2000,\"wins_solo_normal\":7,\"wins_teams_normal\":3}}}}";
        SkywarsPlayer sw = parse(swBbJson, GameRegistry.SKYWARS, "overall").getValue().getStats(GameRegistry.SKYWARS);
        assertEquals(3.0, sw.getKdr(), 0.001);
        assertEquals("§6[§612✯§6]", sw.getLevelFormattedWithBrackets());

        BuildBattleGame.BuildBattlePlayer bb = parse(swBbJson, GameRegistry.BUILD_BATTLE, "overall")
            .getValue().getStats(GameRegistry.BUILD_BATTLE);
        assertEquals(10, bb.getWins());
        assertEquals("§bExperienced", bb.getFormattedTitle());
    }

    @Test
    public void bedwarsSubmodeAggregatesOnlyItsQueues() {
        String response = "{\"success\":true,\"player\":{\"displayname\":\"Player\",\"stats\":{\"Bedwars\":{\"wins_bedwars\":900,\"eight_two_lucky_wins_bedwars\":12,\"four_four_lucky_wins_bedwars\":8,\"eight_two_lucky_final_kills_bedwars\":30,\"eight_two_lucky_final_deaths_bedwars\":3,\"winstreak\":99}}}}";
        assertEquals(20, parse(response, GameRegistry.BEDWARS, "overall_lucky").getValue().getStats(GameRegistry.BEDWARS).getWins());
        assertEquals(12, parse(response, GameRegistry.BEDWARS, "eight_two_lucky").getValue().getStats(GameRegistry.BEDWARS).getWins());
        assertFalse(parse(response, GameRegistry.BEDWARS, "overall_lucky").getValue().getStats(GameRegistry.BEDWARS).hasWinstreakData());
    }

    @Test
    public void genericTabDefinitionsKeepGameSpecificValuesAndLegacyColumnPositions() {
        String response = "{\"success\":true,\"player\":{\"displayname\":\"Player\",\"stats\":{\"Duels\":{\"wins\":12345,\"losses\":31,\"kills\":24,\"deaths\":6},\"TNTGames\":{\"wins_tntrun\":75,\"deaths_tntrun\":25},\"BuildBattle\":{\"score\":100,\"wins\":8}}}}";
        TabStats duels = parse(response, GameRegistry.DUELS, "overall").getValue().getTabStats(StatScope.DUELS);
        assertEquals("12,345", ChatUtils.stripFormatting(GameRegistry.DUELS.column(5).value(duels)));
        assertEquals("31", ChatUtils.stripFormatting(GameRegistry.DUELS.column(6).value(duels)));
        assertEquals("24", ChatUtils.stripFormatting(GameRegistry.DUELS.column(7).value(duels)));
        assertEquals("6", ChatUtils.stripFormatting(GameRegistry.DUELS.column(8).value(duels)));
        assertEquals("4", ChatUtils.stripFormatting(GameRegistry.DUELS.column(3).value(duels)));
        TabStats tnt = parse(response, GameRegistry.TNT_RUN, "overall").getValue().getTabStats(StatScope.TNT_RUN);
        assertEquals("75", ChatUtils.stripFormatting(GameRegistry.TNT_RUN.column(1).value(tnt)));
        assertEquals("3", ChatUtils.stripFormatting(GameRegistry.TNT_RUN.column(3).value(tnt)));
        assertEquals("health", GameRegistry.BEDWARS.column(11).id());
        assertEquals("health", GameRegistry.SKYWARS.column(8).id());
        assertArrayEquals(
            new String[] { "Team", "Level", "Name", "KDR", "WLR", "Wins", "Kills", "None", "HP", "Tags", "Ping" },
            GameRegistry.SKYWARS.columnOptions()
        );
    }
}
