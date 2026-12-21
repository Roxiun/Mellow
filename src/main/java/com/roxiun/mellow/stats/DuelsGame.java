package com.roxiun.mellow.stats;

import com.google.gson.JsonObject;
import com.roxiun.mellow.api.FetchFailureReason;
import com.roxiun.mellow.api.ProviderResult;
import com.roxiun.mellow.api.hypixel.HypixelPlayerData;
import com.roxiun.mellow.cache.TabStats;
import com.roxiun.mellow.gamestate.GameSnapshot;
import com.roxiun.mellow.stats.StatDefinition.Style;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.hypixel.data.type.GameType;

import static com.roxiun.mellow.stats.JsonStats.*;
import static com.roxiun.mellow.stats.StatFormatting.formatTabCountForDisplay;

public final class DuelsGame extends GameDefinition<DuelsPlayer> {

    private static final List<String> MODE_NAMES = buildModeNames();
    private static final int[] DIV_REQ = { 50, 100, 250, 500, 1000, 2000, 5000, 10000, 25000, 50000, 100000 };
    private static final int[] DIV_STEPS = { 10, 30, 50, 100, 200, 600, 1000, 3000, 5000, 10000, 10000 };
    private static final String[] DIV_NAMES = {
        "Rookie", "Iron", "Gold", "Diamond", "Master", "Legend", "Grandmaster",
        "Godlike", "CELESTIAL", "DIVINE", "ASCENDED"
    };
    private static final String[] DIV_STYLES = {
        "§7", "§f", "§6", "§3", "§2", "§4§l", "§e§l", "§5§l", "§b§l", "§d§l", "§c§l"
    };
    private static final int[] ROMAN_VALUES = { 50, 40, 10, 9, 5, 4, 1 };
    private static final String[] ROMAN_SYMBOLS = { "L", "XL", "X", "IX", "V", "IV", "I" };

    public DuelsGame() {
        super(
            StatScope.DUELS,
            "duels",
            "Duels",
            DuelsPlayer.class,
            new int[] { 0, 1, 2, 3, 4, 5, 6, 7, 8, 11 },
            StatDefinition.team(),
            new StatDefinition("division", "DIV", "Division", 56, 92, Style.BADGE),
            StatDefinition.name(),
            new StatDefinition("kdr", "KDR", "KDR", 40, 72, Style.VALUE),
            new StatDefinition("wlr", "WLR", "WLR", 40, 72, Style.VALUE),
            new StatDefinition("wins", "WINS", "Wins", 42, 72, Style.VALUE),
            new StatDefinition("losses", "LOSSES", "Losses", 48, 72, Style.VALUE),
            new StatDefinition("kills", "KILLS", "Kills", 42, 72, Style.VALUE),
            new StatDefinition("deaths", "DEATHS", "Deaths", 50, 72, Style.VALUE),
            new StatDefinition("winstreak", "WS", "Winstreak", 36, 72, Style.VALUE),
            StatDefinition.none(),
            StatDefinition.health(),
            StatDefinition.tags(),
            StatDefinition.ping()
        );
    }

    @Override
    public boolean usesRankNames(GameSnapshot snapshot) {
        return "SUMO_DUEL".equalsIgnoreCase(snapshot.getMode())
            || "CLASSIC_DUEL".equalsIgnoreCase(snapshot.getMode());
    }

    @Override
    public GameType scoreboardType(String heading) {
        return heading.contains("duel") ? GameType.DUELS : null;
    }

    @Override
    public boolean matches(GameSnapshot snapshot) {
        return snapshot.getGameType() == GameType.DUELS;
    }

    @Override
    public String modeLabel(String mode) {
        return DuelsMode.valueOf(mode.toUpperCase(Locale.ROOT)).getDisplayName();
    }

    @Override
    public List<String> modes() {
        return MODE_NAMES;
    }

    @Override
    public String detectMode(GameSnapshot snapshot) {
        return DuelsMode.fromSnapshot(snapshot).name().toLowerCase(Locale.ROOT);
    }

    @Override
    public ProviderResult<DuelsPlayer> parse(HypixelPlayerData data, String modeName) {
        try {
            JsonObject stats = getObject(data.player(), "stats");
            if (!hasObject(stats, "Duels")) {
                return ProviderResult.failure(FetchFailureReason.NO_PLAYER_DATA, "No Duels stats supplied");
            }
            JsonObject duels = getObject(stats, "Duels");
            DuelsMode mode = modeName == null
                ? DuelsMode.OVERALL
                : DuelsMode.valueOf(modeName.toUpperCase(Locale.ROOT));
            if (!mode.isOverall() && !hasModeStats(duels, mode)) {
                return ProviderResult.failure(
                    FetchFailureReason.NO_PLAYER_DATA,
                    "No stats supplied for " + mode.getDisplayName()
                );
            }

            int kills = sumStat(duels, mode, "kills");
            int deaths = sumStat(duels, mode, "deaths");
            int wins = sumStat(duels, mode, "wins");
            int losses = sumStat(duels, mode, "losses");
            int winstreak = resolveWinstreak(duels, mode);

            return ProviderResult.success(
                new DuelsPlayer(
                    data.name(),
                    data.formattedName(),
                    mode,
                    formatDivision(wins, mode),
                    kills,
                    deaths,
                    wins,
                    losses,
                    winstreak
                )
            );
        } catch (Exception e) {
            return ProviderResult.failure(FetchFailureReason.PARSE_ERROR, e.getMessage());
        }
    }

    @Override
    public TabStats tabStats(DuelsPlayer player) {
        Map<String, String> values = new LinkedHashMap<>();
        values.put("division", player.getDivision());
        values.put("kdr", player.getFormattedKdrWithColor());
        values.put("wlr", player.getFormattedWlrWithColor());
        values.put("wins", formatTabCountForDisplay(player.getFormattedWinsWithColor()));
        values.put("losses", formatTabCountForDisplay(player.getFormattedLossesWithColor()));
        values.put("kills", formatTabCountForDisplay(player.getFormattedKillsWithColor()));
        values.put("deaths", formatTabCountForDisplay(player.getFormattedDeathsWithColor()));
        values.put("winstreak", formatTabCountForDisplay(player.getFormattedWinstreakWithColor()));
        return new TabStats(null, player.getFormattedNameWithRank(), values);
    }

    @Override
    public String chatStats(DuelsPlayer player) {
        if (player == null) {
            return "";
        }
        String modeSuffix = player.getMode() == null || player.getMode().isOverall()
            ? " §7(Overall)"
            : " §7(" + player.getMode().getDisplayName() + ")";
        return String.format(
            "%s §r%s§r%s§7 |§r KDR: %s§r§7 |§r WLR: %s§r§7 |§r WS: %s§r",
            player.getFormattedNameWithRank(),
            player.getDivision(),
            modeSuffix,
            player.getFormattedKdrWithColor(),
            player.getFormattedWlrWithColor(),
            player.getFormattedWinstreakWithColor()
        );
    }

    static String formatDivision(int wins, DuelsMode mode) {
        if (mode == DuelsMode.ARENA) {
            return "§7-";
        }
        int numerator = mode.isOverall() ? 2 : 1;
        int denominator = mode.hasHalfTitleRequirements() ? 2 : 1;
        for (int rank = DIV_REQ.length - 1; rank >= 0; rank--) {
            int required = DIV_REQ[rank] * numerator / denominator;
            if (wins < required) {
                continue;
            }
            int step = DIV_STEPS[rank] * numerator / denominator;
            int tier = Math.min(rank == DIV_REQ.length - 1 ? 50 : 5, (wins - required) / step + 1);
            return DIV_STYLES[rank] + DIV_NAMES[rank] + (tier == 1 ? "" : " " + toRoman(tier));
        }
        return "§7-";
    }

    private static String toRoman(int value) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < ROMAN_VALUES.length; i++) {
            while (value >= ROMAN_VALUES[i]) {
                out.append(ROMAN_SYMBOLS[i]);
                value -= ROMAN_VALUES[i];
            }
        }
        return out.toString();
    }

    private static boolean hasModeStats(JsonObject duels, DuelsMode mode) {
        for (String prefix : mode.getStatPrefixes()) {
            if (duels.has(prefix + "_wins") || duels.has(prefix + "_losses")
                || duels.has(prefix + "_kills") || duels.has(prefix + "_deaths")) {
                return true;
            }
        }
        return false;
    }

    private static int sumStat(JsonObject duels, DuelsMode mode, String suffix) {
        if (mode.isOverall()) {
            return getInt(duels, suffix, 0);
        }
        int total = 0;
        for (String prefix : mode.getStatPrefixes()) {
            total += getInt(duels, prefix + "_" + suffix, 0);
            if (mode == DuelsMode.BRIDGE && ("kills".equals(suffix) || "deaths".equals(suffix))) {
                total += getInt(duels, prefix + "_bridge_" + suffix, 0);
            }
        }
        return total;
    }

    // -1 means the API did not supply this streak; it is not a zero streak.
    private static int resolveWinstreak(JsonObject stats, DuelsMode mode) {
        if (mode.isOverall()) {
            return getInt(stats, "currentStreak", getInt(stats, "current_winstreak", -1));
        }
        if (mode.getStatPrefixes().length == 1) {
            return getInt(stats, "current_winstreak_mode_" + mode.getStatPrefixes()[0], -1);
        }
        for (String family : mode.getDivisionPrefixes()) {
            String key = "current_" + family + "_winstreak";
            if (stats.has(key)) {
                return getInt(stats, key, -1);
            }
        }
        return -1;
    }

    private static List<String> buildModeNames() {
        List<String> names = new ArrayList<>();
        for (DuelsMode mode : DuelsMode.values()) {
            names.add(mode.name().toLowerCase(Locale.ROOT));
        }
        return Collections.unmodifiableList(names);
    }
}
