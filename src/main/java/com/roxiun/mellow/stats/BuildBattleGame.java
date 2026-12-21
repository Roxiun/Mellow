package com.roxiun.mellow.stats;

import com.google.gson.JsonObject;
import com.roxiun.mellow.api.FetchFailureReason;
import com.roxiun.mellow.api.ProviderResult;
import com.roxiun.mellow.api.hypixel.HypixelPlayerData;
import com.roxiun.mellow.cache.TabStats;
import com.roxiun.mellow.gamestate.GameSnapshot;
import com.roxiun.mellow.stats.StatDefinition.Style;
import java.util.LinkedHashMap;
import java.util.Map;
import net.hypixel.data.type.GameType;

import static com.roxiun.mellow.stats.JsonStats.*;
import static com.roxiun.mellow.stats.StatFormatting.*;

public final class BuildBattleGame extends GameDefinition<BuildBattleGame.BuildBattlePlayer> {

    private static final String[] SCORE_KEYS = { "score", "buildbattle_build_battle_score" };
    private static final String[] WIN_KEYS = { "wins", "buildbattle_wins", "buildbattle_build_battle_wins" };
    private static final String[] MODE_WIN_KEYS = {
        "wins_solo_normal", "wins_teams_normal", "wins_guess_the_build",
        "wins_guess_the_build_teams", "wins_solo_pro", "wins_speed_builders"
    };
    private static final int[] TITLE_SCORES = {
        0, 100, 250, 500, 1000, 2000, 3500, 5000, 7500, 10000,
        15000, 20000, 30000, 50000, 100000, 200000, 300000, 400000, 500000
    };
    private static final String[] TITLE_LABELS = {
        "§fRookie", "§7Untrained", "§8Amateur", "§aProspect", "§2Apprentice",
        "§bExperienced", "§3Seasoned", "§9Trained", "§1Skilled", "§5Talented",
        "§dProfessional", "§cArtisan", "§4Expert", "§6Master", "§aLegend",
        "§bGrandmaster", "§dCelestial", "§cDivine", "§6Ascended"
    };

    public BuildBattleGame() {
        super(
            StatScope.BUILD_BATTLE,
            "build_battle",
            "Build Battle",
            BuildBattlePlayer.class,
            new int[] { 0, 1, 2, 3 },
            StatDefinition.team(),
            new StatDefinition("title", "TITLE", "Title", 86, 136, Style.TITLE),
            StatDefinition.name(),
            new StatDefinition("wins", "WINS", "Wins", 42, 72, Style.VALUE),
            StatDefinition.none(),
            StatDefinition.health(),
            StatDefinition.tags(),
            StatDefinition.ping()
        );
    }

    @Override
    public GameType scoreboardType(String heading) {
        return heading.contains("build battle") ? GameType.BUILD_BATTLE : null;
    }

    @Override
    public boolean matches(GameSnapshot snapshot) {
        return snapshot.getGameType() == GameType.BUILD_BATTLE;
    }

    @Override
    public ProviderResult<BuildBattlePlayer> parse(HypixelPlayerData data, String mode) {
        try {
            JsonObject playerObject = data.player();
            JsonObject stats = getObject(playerObject, "stats");
            if (!hasObject(stats, "BuildBattle")
                && !hasKey(stats, "score", "wins", "buildbattle_build_battle_score", "buildbattle_wins", "buildbattle_build_battle_wins")
                && !hasKey(playerObject, "score", "wins", "buildbattle_build_battle_score", "buildbattle_wins", "buildbattle_build_battle_wins")) {
                return ProviderResult.failure(FetchFailureReason.NO_PLAYER_DATA, "No BuildBattle stats supplied");
            }
            JsonObject[] sources = { getObject(stats, "BuildBattle"), stats, playerObject };
            int score = Math.max(0, maxExistingIntAcrossObjects(sources, SCORE_KEYS));
            int wins = maxExistingIntAcrossObjects(sources, WIN_KEYS);
            if (wins == Integer.MIN_VALUE) {
                wins = sumBestPerKeyAcrossObjects(sources, MODE_WIN_KEYS);
            }
            return ProviderResult.success(
                new BuildBattlePlayer(data.name(), data.formattedName(), score, Math.max(0, wins))
            );
        } catch (Exception e) {
            return ProviderResult.failure(FetchFailureReason.PARSE_ERROR, e.getMessage());
        }
    }

    @Override
    public TabStats tabStats(BuildBattlePlayer player) {
        Map<String, String> values = new LinkedHashMap<>();
        values.put("title", player.getFormattedTitle());
        values.put("wins", formatTabCountForDisplay(player.getFormattedWinsWithColor()));
        return new TabStats(null, player.getFormattedNameWithRank(), values);
    }

    @Override
    public String chatStats(BuildBattlePlayer player) {
        return player == null
            ? ""
            : String.format("%s §r%s§r§7 |§r WINS: %s§r",
                player.getFormattedNameWithRank(),
                player.getFormattedTitle(),
                player.getFormattedWinsWithColor());
    }

    public static final class BuildBattlePlayer {
        private final String name;
        private final String formattedNameWithRank;
        private final int score;
        private final int wins;

        public BuildBattlePlayer(String name, String formattedNameWithRank, int score, int wins) {
            this.name = name;
            this.formattedNameWithRank = formattedNameWithRank;
            this.score = Math.max(0, score);
            this.wins = Math.max(0, wins);
        }

        public String getFormattedNameWithRank() {
            return formattedNameWithRank == null || formattedNameWithRank.isEmpty() ? name : formattedNameWithRank;
        }

        public int getWins() { return wins; }

        public String getFormattedTitle() {
            for (int i = TITLE_SCORES.length - 1; i >= 0; i--) {
                if (score >= TITLE_SCORES[i]) {
                    return TITLE_LABELS[i];
                }
            }
            return TITLE_LABELS[0];
        }

        public String getFormattedWinsWithColor() {
            return formatColoredCount(wins, WINS_STANDARD, TIER_10);
        }
    }
}
