package com.roxiun.mellow.stats;

import com.google.gson.JsonObject;
import com.roxiun.mellow.api.FetchFailureReason;
import com.roxiun.mellow.api.ProviderResult;
import com.roxiun.mellow.api.hypixel.HypixelPlayerData;
import com.roxiun.mellow.cache.TabStats;
import com.roxiun.mellow.gamestate.GameSnapshot;
import com.roxiun.mellow.stats.StatDefinition.Style;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.hypixel.data.type.GameType;

import static com.roxiun.mellow.stats.JsonStats.*;

public final class MurderMysteryGame extends GameDefinition<MurderMysteryGame.MurderMysteryPlayer> {

    private static final List<String> MODES = Collections.unmodifiableList(
        Arrays.asList("overall", "classic", "double_up", "assassins", "infection")
    );

    public MurderMysteryGame() {
        super(
            StatScope.MURDER_MYSTERY,
            "murder_mystery",
            "Murder Mystery",
            MurderMysteryPlayer.class,
            new int[] { 0, 2, 1, 3, 4 },
            StatDefinition.team(),
            new StatDefinition("wins", "WINS", "Wins", 42, 72, Style.VALUE),
            StatDefinition.name(),
            new StatDefinition("kills", "KILLS", "Kills", 44, 72, Style.VALUE),
            new StatDefinition("games", "GAMES", "Games", 44, 72, Style.VALUE),
            StatDefinition.none(),
            StatDefinition.health(),
            StatDefinition.tags(),
            StatDefinition.ping()
        );
    }

    @Override
    public GameType scoreboardType(String heading) {
        return heading.contains("murder mystery") ? GameType.MURDER_MYSTERY : null;
    }

    @Override
    public boolean matches(GameSnapshot snapshot) {
        return snapshot.getGameType() == GameType.MURDER_MYSTERY;
    }

    @Override
    public List<String> modes() {
        return MODES;
    }

    @Override
    public String modeLabel(String mode) {
        if ("double_up".equals(mode)) {
            return "Double Up";
        }
        return Character.toUpperCase(mode.charAt(0)) + mode.substring(1);
    }

    @Override
    public String detectMode(GameSnapshot snapshot) {
        String mode = snapshot.getMode();
        if (mode != null) {
            mode = mode.toLowerCase(Locale.ROOT).replace("murder_", "");
            if (MODES.contains(mode)) {
                return mode;
            }
        }
        return "overall";
    }

    @Override
    public ProviderResult<MurderMysteryPlayer> parse(HypixelPlayerData data, String mode) {
        JsonObject stats = getObject(getObject(data.player(), "stats"), "MurderMystery");
        String suffix = "overall".equals(mode) ? "" : "_MURDER_" + mode.toUpperCase(Locale.ROOT);
        if (!hasKey(stats, "games" + suffix, "wins" + suffix, "kills" + suffix)) {
            return ProviderResult.failure(
                FetchFailureReason.NO_PLAYER_DATA,
                "No Murder Mystery stats supplied for " + mode
            );
        }
        int kills = "infection".equals(mode)
            ? getInt(stats, "kills_as_infected" + suffix, 0) + getInt(stats, "kills_as_survivor" + suffix, 0)
            : getInt(stats, "kills" + suffix, 0);
        return ProviderResult.success(
            new MurderMysteryPlayer(
                data.formattedName(),
                getInt(stats, "wins" + suffix, 0),
                kills,
                getInt(stats, "games" + suffix, 0)
            )
        );
    }

    @Override
    public TabStats tabStats(MurderMysteryPlayer player) {
        Map<String, String> values = new LinkedHashMap<>();
        values.put("wins", StatFormatting.formatTabCountForDisplay("§7" + player.getWins()));
        values.put("kills", StatFormatting.formatTabCountForDisplay("§7" + player.getKills()));
        values.put("games", StatFormatting.formatTabCountForDisplay("§7" + player.getGames()));
        return new TabStats(null, player.getFormattedName(), values);
    }

    @Override
    public String chatStats(MurderMysteryPlayer player) {
        return player == null
            ? ""
            : player.getFormattedName() + " §r§7|§r WINS: " + player.getWins()
                + " §r§7|§r KILLS: " + player.getKills()
                + " §r§7|§r GAMES: " + player.getGames() + "§r";
    }

    public static final class MurderMysteryPlayer {
        private final String formattedName;
        private final int wins;
        private final int kills;
        private final int games;

        public MurderMysteryPlayer(String formattedName, int wins, int kills, int games) {
            this.formattedName = formattedName;
            this.wins = Math.max(0, wins);
            this.kills = Math.max(0, kills);
            this.games = Math.max(0, games);
        }

        public String getFormattedName() { return formattedName; }
        public int getWins() { return wins; }
        public int getKills() { return kills; }
        public int getGames() { return games; }
    }
}
