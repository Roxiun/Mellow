package com.roxiun.mellow.stats;

import com.roxiun.mellow.gamestate.GameSnapshot;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.hypixel.data.type.GameType;

public final class GameRegistry {

    public static final BedwarsGame BEDWARS = new BedwarsGame();
    public static final SkywarsGame SKYWARS = new SkywarsGame();
    public static final DuelsGame DUELS = new DuelsGame();
    public static final BuildBattleGame BUILD_BATTLE = new BuildBattleGame();
    public static final TntGames.TntRunGame TNT_RUN = new TntGames.TntRunGame();
    public static final TntGames.TntTagGame TNT_TAG = new TntGames.TntTagGame();
    public static final TntGames.BowSpleefGame BOW_SPLEEF = new TntGames.BowSpleefGame();
    public static final MurderMysteryGame MURDER_MYSTERY = new MurderMysteryGame();

    private static final List<GameDefinition<?>> GAMES = Collections.unmodifiableList(
        Arrays.asList(BEDWARS, SKYWARS, DUELS, BUILD_BATTLE, TNT_RUN, TNT_TAG, BOW_SPLEEF, MURDER_MYSTERY)
    );
    private static final Map<StatScope, GameDefinition<?>> BY_SCOPE = buildScopeIndex();

    private GameRegistry() {}

    private static Map<StatScope, GameDefinition<?>> buildScopeIndex() {
        Map<StatScope, GameDefinition<?>> map = new EnumMap<>(StatScope.class);
        for (GameDefinition<?> game : GAMES) {
            map.put(game.scope(), game);
        }
        return map;
    }

    public static List<GameDefinition<?>> all() {
        return GAMES;
    }

    public static GameDefinition<?> find(StatScope scope) {
        return scope == null ? null : BY_SCOPE.get(scope);
    }

    public static GameDefinition<?> find(String id) {
        if (id == null) {
            return null;
        }
        for (GameDefinition<?> game : GAMES) {
            if (game.id().equalsIgnoreCase(id)) {
                return game;
            }
        }
        return null;
    }

    public static GameType scoreboardType(String heading) {
        for (GameDefinition<?> game : GAMES) {
            GameType type = game.scoreboardType(heading);
            if (type != null) {
                return type;
            }
        }
        return null;
    }

    /** Called when constructing context, never from a render hook. */
    public static GameDefinition<?> identify(GameSnapshot snapshot) {
        if (snapshot == null || !snapshot.isOnHypixel()) {
            return null;
        }
        // A TNT lobby has no selected game. Its leaderboard is not location evidence.
        if (snapshot.isLobby() && snapshot.getGameType() == GameType.TNTGAMES) {
            return null;
        }
        for (GameDefinition<?> game : GAMES) {
            if (game.matches(snapshot)) {
                return game;
            }
        }
        return null;
    }

    public static StatsSelection detect(GameSnapshot snapshot) {
        return snapshot == null || snapshot.getStatsGame() == null
            ? null
            : new StatsSelection(snapshot.getStatsGame(), snapshot.getStatsMode());
    }
}
