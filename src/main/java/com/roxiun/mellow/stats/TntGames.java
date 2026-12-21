package com.roxiun.mellow.stats;

import com.google.gson.JsonObject;
import com.roxiun.mellow.api.FetchFailureReason;
import com.roxiun.mellow.api.ProviderResult;
import com.roxiun.mellow.api.hypixel.HypixelPlayerData;
import com.roxiun.mellow.cache.TabStats;
import com.roxiun.mellow.gamestate.GameSnapshot;
import com.roxiun.mellow.stats.StatDefinition.Style;
import com.roxiun.mellow.util.ChatUtils;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.hypixel.data.type.GameType;

import static com.roxiun.mellow.stats.JsonStats.*;
import static com.roxiun.mellow.stats.StatFormatting.*;

/** TNT Games definitions: TNT Run, TNT Tag, and Bow Spleef sharing TNT mode detection. */
public final class TntGames {

    private TntGames() {}

    static boolean matchesTntSubgame(
        GameSnapshot snapshot,
        String exactModeId,
        boolean checkMap,
        String... sidebarTokens
    ) {
        if (snapshot == null || snapshot.getGameType() != GameType.TNTGAMES) {
            return false;
        }
        String mode = snapshot.getMode();
        if (mode != null && !mode.isEmpty()) {
            return exactModeId.equalsIgnoreCase(mode);
        }
        if (checkMap && containsAnyToken(snapshot.getMap(), sidebarTokens)) {
            return true;
        }
        if (containsAnyToken(snapshot.getScoreboardTitle(), sidebarTokens)) {
            return true;
        }
        List<String> lines = snapshot.getScoreboardLines();
        if (lines != null) {
            for (String line : lines) {
                if (containsAnyToken(line, sidebarTokens)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean containsAnyToken(String value, String[] tokens) {
        if (value == null || value.isEmpty()) {
            return false;
        }
        String normalized = ChatUtils.sanitizeSingleLine(value).toLowerCase(Locale.ROOT)
            .replace('_', ' ').replace('-', ' ');
        for (String token : tokens) {
            if (normalized.contains(token)) {
                return true;
            }
        }
        return false;
    }

    public static final class TntRunGame extends GameDefinition<TntRunPlayer> {

        private static final String[] WIN_KEYS = { "wins_tntrun", "tntgames_tnt_run_wins" };
        private static final String[] DEATH_KEYS = {
            "deaths_tntrun", "deaths_tourney_tnt_run_0", "tntgames_tnt_run_deaths"
        };

        public TntRunGame() {
            super(
                StatScope.TNT_RUN,
                "tnt_run",
                "TNT Run",
                TntRunPlayer.class,
                new int[] { 0, 2, 1, 3 },
                StatDefinition.team(),
                new StatDefinition("wins", "WINS", "Wins", 42, 72, Style.VALUE),
                StatDefinition.name(),
                new StatDefinition("ratio", "RATIO", "Ratio", 44, 72, Style.VALUE),
                StatDefinition.none(),
                StatDefinition.health(),
                StatDefinition.tags(),
                StatDefinition.ping()
            );
        }

        @Override public boolean usesRankNames(GameSnapshot snapshot) { return true; }

        @Override
        public GameType scoreboardType(String heading) {
            return heading.contains("tnt games") || heading.contains("tnt run") ? GameType.TNTGAMES : null;
        }

        @Override
        public boolean matches(GameSnapshot snapshot) {
            return matchesTntSubgame(snapshot, "TNTRUN", true, "tntrun", "tnt run");
        }

        @Override
        public ProviderResult<TntRunPlayer> parse(HypixelPlayerData data, String mode) {
            try {
                JsonObject player = data.player();
                JsonObject stats = getObject(player, "stats");
                if (!hasObject(stats, "TNTGames")
                    && !hasKey(stats, "wins_tntrun", "tntgames_tnt_run_wins", "deaths_tntrun", "tntgames_tnt_run_deaths")
                    && !hasKey(player, "wins_tntrun", "tntgames_tnt_run_wins", "deaths_tntrun", "tntgames_tnt_run_deaths")) {
                    return ProviderResult.failure(FetchFailureReason.NO_PLAYER_DATA, "No TNTGames stats supplied");
                }
                JsonObject[] sources = { getObject(stats, "TNTGames"), stats, player };
                int wins = Math.max(0, maxExistingIntAcrossObjects(sources, WIN_KEYS));
                int deaths = Math.max(0, maxExistingIntAcrossObjects(sources, DEATH_KEYS));
                return ProviderResult.success(new TntRunPlayer(data.name(), data.formattedName(), wins, deaths));
            } catch (Exception e) {
                return ProviderResult.failure(FetchFailureReason.PARSE_ERROR, e.getMessage());
            }
        }

        @Override
        public TabStats tabStats(TntRunPlayer player) {
            Map<String, String> values = new LinkedHashMap<>();
            values.put("wins", formatTabCountForDisplay(player.getFormattedWinsWithColor()));
            values.put("ratio", player.getFormattedRatioWithColor());
            return new TabStats(null, player.getFormattedNameWithRank(), values);
        }

        @Override
        public String chatStats(TntRunPlayer player) {
            return player == null
                ? ""
                : String.format("%s §r§7|§r WINS: %s§r§7 |§r RATIO: %s§r",
                    player.getFormattedNameWithRank(),
                    player.getFormattedWinsWithColor(),
                    player.getFormattedRatioWithColor());
        }
    }

    public static final class TntRunPlayer {
        private final String name;
        private final String formattedNameWithRank;
        private final int wins;
        private final int deaths;

        public TntRunPlayer(String name, String formattedNameWithRank, int wins, int deaths) {
            this.name = name;
            this.formattedNameWithRank = formattedNameWithRank;
            this.wins = Math.max(0, wins);
            this.deaths = Math.max(0, deaths);
        }

        public String getFormattedNameWithRank() {
            return formattedNameWithRank == null || formattedNameWithRank.isEmpty() ? name : formattedNameWithRank;
        }

        public int getWins() { return wins; }
        public int getDeaths() { return deaths; }
        public double getRatio() { return ratio(wins, deaths); }
        public String getFormattedWinsWithColor() { return formatColoredCount(wins, WINS_STANDARD, TIER_10); }
        public String getFormattedRatioWithColor() { return formatColoredRatio(getRatio(), RATIO_STANDARD, TIER_9); }
    }

    public static final class TntTagGame extends GameDefinition<TntTagPlayer> {

        public TntTagGame() {
            super(
                StatScope.TNT_TAG,
                "tnt_tag",
                "TNT Tag",
                TntTagPlayer.class,
                new int[] { 0, 2, 1 },
                StatDefinition.team(),
                new StatDefinition("wins", "WINS", "Wins", 42, 72, Style.VALUE),
                StatDefinition.name(),
                StatDefinition.none(),
                StatDefinition.health(),
                StatDefinition.tags(),
                StatDefinition.ping()
            );
        }

        @Override public boolean usesRankNames(GameSnapshot snapshot) { return true; }

        @Override
        public GameType scoreboardType(String heading) {
            return heading.contains("tnt tag") ? GameType.TNTGAMES : null;
        }

        @Override
        public boolean matches(GameSnapshot snapshot) {
            return matchesTntSubgame(snapshot, "TNTAG", false, "tnt tag");
        }

        @Override
        public ProviderResult<TntTagPlayer> parse(HypixelPlayerData data, String mode) {
            JsonObject stats = getObject(getObject(data.player(), "stats"), "TNTGames");
            if (!hasKey(stats, "wins_tntag", "deaths_tntag")) {
                return ProviderResult.failure(FetchFailureReason.NO_PLAYER_DATA, "No TNT Tag stats supplied");
            }
            return ProviderResult.success(new TntTagPlayer(data.formattedName(), getInt(stats, "wins_tntag", 0)));
        }

        @Override
        public TabStats tabStats(TntTagPlayer player) {
            Map<String, String> values = new LinkedHashMap<>();
            values.put("wins", formatTabCountForDisplay("§7" + player.getWins()));
            return new TabStats(null, player.getFormattedName(), values);
        }

        @Override
        public String chatStats(TntTagPlayer player) {
            return player == null ? "" : player.getFormattedName() + " §r§7|§r WINS: " + player.getWins() + "§r";
        }
    }

    public static final class TntTagPlayer {
        private final String formattedName;
        private final int wins;

        public TntTagPlayer(String formattedName, int wins) {
            this.formattedName = formattedName;
            this.wins = Math.max(0, wins);
        }

        public String getFormattedName() { return formattedName; }
        public int getWins() { return wins; }
    }

    public static final class BowSpleefGame extends GameDefinition<BowSpleefPlayer> {

        public BowSpleefGame() {
            super(
                StatScope.BOW_SPLEEF,
                "bow_spleef",
                "Bow Spleef",
                BowSpleefPlayer.class,
                new int[] { 0, 2, 1, 3, 4 },
                StatDefinition.team(),
                new StatDefinition("wins", "WINS", "Wins", 42, 72, Style.VALUE),
                StatDefinition.name(),
                new StatDefinition("deaths", "DEATHS", "Deaths", 44, 72, Style.VALUE),
                new StatDefinition("ratio", "RATIO", "Ratio", 44, 72, Style.VALUE),
                StatDefinition.none(),
                StatDefinition.health(),
                StatDefinition.tags(),
                StatDefinition.ping()
            );
        }

        @Override public boolean usesRankNames(GameSnapshot snapshot) { return true; }

        @Override
        public GameType scoreboardType(String heading) {
            return heading.contains("bow spleef") ? GameType.TNTGAMES : null;
        }

        @Override
        public boolean matches(GameSnapshot snapshot) {
            return matchesTntSubgame(snapshot, "BOWSPLEEF", false, "bow spleef");
        }

        @Override
        public ProviderResult<BowSpleefPlayer> parse(HypixelPlayerData data, String mode) {
            JsonObject stats = getObject(getObject(data.player(), "stats"), "TNTGames");
            if (!hasKey(stats, "wins_bowspleef", "deaths_bowspleef")) {
                return ProviderResult.failure(FetchFailureReason.NO_PLAYER_DATA, "No Bow Spleef stats supplied");
            }
            return ProviderResult.success(
                new BowSpleefPlayer(
                    data.formattedName(),
                    getInt(stats, "wins_bowspleef", 0),
                    getInt(stats, "deaths_bowspleef", 0)
                )
            );
        }

        @Override
        public TabStats tabStats(BowSpleefPlayer player) {
            Map<String, String> values = new LinkedHashMap<>();
            values.put("wins", formatTabCountForDisplay("§7" + player.getWins()));
            values.put("deaths", formatTabCountForDisplay("§7" + player.getDeaths()));
            values.put("ratio", "§7" + formatRatio(player.getRatio()));
            return new TabStats(null, player.getFormattedName(), values);
        }

        @Override
        public String chatStats(BowSpleefPlayer player) {
            return player == null
                ? ""
                : player.getFormattedName() + " §r§7|§r WINS: " + player.getWins()
                    + " §r§7|§r DEATHS: " + player.getDeaths()
                    + " §r§7|§r RATIO: " + formatRatio(player.getRatio()) + "§r";
        }
    }

    public static final class BowSpleefPlayer {
        private final String formattedName;
        private final int wins;
        private final int deaths;

        public BowSpleefPlayer(String formattedName, int wins, int deaths) {
            this.formattedName = formattedName;
            this.wins = Math.max(0, wins);
            this.deaths = Math.max(0, deaths);
        }

        public String getFormattedName() { return formattedName; }
        public int getWins() { return wins; }
        public int getDeaths() { return deaths; }
        public double getRatio() { return ratio(wins, deaths); }
    }
}
