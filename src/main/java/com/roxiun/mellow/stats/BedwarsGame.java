package com.roxiun.mellow.stats;

import com.google.gson.JsonObject;
import com.roxiun.mellow.api.FetchFailureReason;
import com.roxiun.mellow.api.ProviderResult;
import com.roxiun.mellow.api.hypixel.HypixelPlayerData;
import com.roxiun.mellow.cache.TabStats;
import com.roxiun.mellow.gamestate.GameSnapshot;
import com.roxiun.mellow.stats.StatDefinition.Style;
import com.roxiun.mellow.util.BedwarsStarFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.hypixel.data.type.GameType;

import static com.roxiun.mellow.stats.JsonStats.*;
import static com.roxiun.mellow.stats.StatFormatting.*;

public final class BedwarsGame extends GameDefinition<BedwarsPlayer> {

    private static final List<String> MODE_NAMES = buildModeNames();

    public BedwarsGame() {
        super(
            StatScope.BEDWARS,
            "bedwars",
            "Bed Wars",
            BedwarsPlayer.class,
            new int[] { 0, 1, 2, 3, 4, 11 },
            StatDefinition.team(),
            new StatDefinition("stars", "STARS", "Stars", 56, 70, Style.BEDWARS_STARS),
            StatDefinition.name(),
            new StatDefinition("fkdr", "FKDR", "FKDR", 40, 72, Style.VALUE),
            new StatDefinition("winstreak", "WS", "Winstreak", 42, 72, Style.BEDWARS_WINSTREAK),
            new StatDefinition("wlr", "WLR", "WLR", 40, 72, Style.VALUE),
            new StatDefinition("bblr", "BBLR", "BBLR", 44, 72, Style.VALUE),
            new StatDefinition("wins", "WINS", "Wins", 42, 72, Style.VALUE),
            new StatDefinition("beds", "BEDS", "Beds", 42, 72, Style.VALUE),
            new StatDefinition("finals", "FINALS", "Finals", 46, 72, Style.VALUE),
            StatDefinition.none(),
            StatDefinition.health(),
            StatDefinition.tags(),
            StatDefinition.ping()
        );
    }

    @Override
    public GameType scoreboardType(String heading) {
        return heading.contains("bed wars") ? GameType.BEDWARS : null;
    }

    @Override
    public boolean matches(GameSnapshot snapshot) {
        return snapshot.getGameType() == GameType.BEDWARS;
    }

    @Override
    public String modeLabel(String mode) {
        return BedwarsMode.valueOf(mode.toUpperCase(Locale.ROOT)).getFullName();
    }

    @Override
    public List<String> modes() {
        return MODE_NAMES;
    }

    @Override
    public ProviderResult<BedwarsPlayer> parse(HypixelPlayerData data, String modeName) {
        try {
            BedwarsMode mode = BedwarsMode.valueOf(modeName.toUpperCase(Locale.ROOT));
            JsonObject playerObject = data.player();
            JsonObject stats = getObject(playerObject, "stats");
            if (!hasObject(stats, "Bedwars")) {
                return ProviderResult.failure(FetchFailureReason.NO_PLAYER_DATA, "No Bedwars stats supplied");
            }
            JsonObject bw = getObject(stats, "Bedwars");
            if (mode != BedwarsMode.OVERALL && !hasModeStats(bw, mode)) {
                return ProviderResult.failure(
                    FetchFailureReason.NO_PLAYER_DATA,
                    "No stats supplied for " + mode.getFullName()
                );
            }

            int stars = getInt(getObject(playerObject, "achievements"), "bedwars_level", 0);
            int finalKills = sumStat(bw, mode, "final_kills_bedwars");
            int finalDeaths = sumStat(bw, mode, "final_deaths_bedwars");
            Integer wsValue = mode == BedwarsMode.OVERALL
                ? getNullableInt(bw, "winstreak")
                : modeWinstreak(bw, mode);

            return ProviderResult.success(
                new BedwarsPlayer(
                    data.name(),
                    data.formattedName(),
                    BedwarsStarFormatter.format(stars),
                    ratio(finalKills, finalDeaths),
                    wsValue == null ? 0 : wsValue,
                    wsValue != null,
                    finalKills,
                    finalDeaths,
                    sumStat(bw, mode, "wins_bedwars"),
                    sumStat(bw, mode, "losses_bedwars"),
                    sumStat(bw, mode, "beds_broken_bedwars"),
                    sumStat(bw, mode, "beds_lost_bedwars")
                )
            );
        } catch (Exception e) {
            return ProviderResult.failure(FetchFailureReason.PARSE_ERROR, e.getMessage());
        }
    }

    @Override
    public TabStats tabStats(BedwarsPlayer player) {
        Map<String, String> values = new LinkedHashMap<>();
        values.put("stars", player.getStars());
        values.put("fkdr", player.getFormattedFkdrWithColor());
        values.put("winstreak", formatTabCountForDisplay(player.getFormattedWinstreakWithColor()));
        values.put("wlr", player.getFormattedWLRWithColor());
        values.put("bblr", player.getFormattedBBLRWithColor());
        values.put("wins", formatTabCountForDisplay(player.getFormattedWinsWithColor()));
        values.put("beds", formatTabCountForDisplay(player.getFormattedBedsWithColor()));
        values.put("finals", formatTabCountForDisplay(player.getFormattedFinalsWithColor()));
        return new TabStats(null, player.getFormattedNameWithRank(), values);
    }

    @Override
    public String chatStats(BedwarsPlayer player) {
        return player == null
            ? ""
            : player.getStars() + " §r" + player.getFormattedNameWithRank()
                + " §7|§r FKDR: " + player.getFormattedFkdrWithColor();
    }

    private static boolean hasModeStats(JsonObject bw, BedwarsMode mode) {
        for (String prefix : mode.getStatPrefixes()) {
            if (hasKey(
                bw,
                prefix + "wins_bedwars",
                prefix + "losses_bedwars",
                prefix + "final_kills_bedwars",
                prefix + "final_deaths_bedwars",
                prefix + "beds_broken_bedwars"
            )) {
                return true;
            }
        }
        return false;
    }

    private static int sumStat(JsonObject stats, BedwarsMode mode, String key) {
        int total = 0;
        for (String prefix : mode.getStatPrefixes()) {
            total += getInt(stats, prefix + key, 0);
        }
        return total;
    }

    private static Integer modeWinstreak(JsonObject stats, BedwarsMode mode) {
        return mode.getStatPrefixes().size() == 1
            ? getNullableInt(stats, mode.getStatPrefixes().get(0) + "winstreak")
            : null;
    }

    private static List<String> buildModeNames() {
        List<String> names = new ArrayList<>();
        for (BedwarsMode mode : BedwarsMode.values()) {
            names.add(mode.name().toLowerCase(Locale.ROOT));
        }
        return Collections.unmodifiableList(names);
    }
}
