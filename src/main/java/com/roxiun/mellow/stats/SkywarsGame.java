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
import java.util.Map;
import net.hypixel.data.type.GameType;

import static com.roxiun.mellow.stats.JsonStats.*;
import static com.roxiun.mellow.stats.StatFormatting.*;

public final class SkywarsGame extends GameDefinition<SkywarsPlayer> {

    private static final String DEFAULT_EMBLEM = "✯";

    public SkywarsGame() {
        super(
            StatScope.SKYWARS,
            "skywars",
            "SkyWars",
            SkywarsPlayer.class,
            new int[] { 0, 1, 2, 3, 4, 8 },
            StatDefinition.team(),
            new StatDefinition("level", "LEVEL", "Level", 56, 70, Style.BADGE),
            StatDefinition.name(),
            new StatDefinition("kdr", "KDR", "KDR", 40, 72, Style.VALUE),
            new StatDefinition("wlr", "WLR", "WLR", 40, 72, Style.VALUE),
            new StatDefinition("wins", "WINS", "Wins", 42, 72, Style.VALUE),
            new StatDefinition("kills", "KILLS", "Kills", 42, 72, Style.VALUE),
            StatDefinition.none(),
            StatDefinition.health(),
            StatDefinition.tags(),
            StatDefinition.ping()
        );
    }

    @Override
    public GameType scoreboardType(String heading) {
        return heading.contains("skywars") || heading.contains("sky wars") ? GameType.SKYWARS : null;
    }

    @Override
    public boolean matches(GameSnapshot snapshot) {
        return snapshot.getGameType() == GameType.SKYWARS;
    }

    @Override
    public ProviderResult<SkywarsPlayer> parse(HypixelPlayerData data, String mode) {
        try {
            JsonObject playerObject = data.player();
            JsonObject stats = getObject(playerObject, "stats");
            if (!hasObject(stats, "SkyWars")) {
                return ProviderResult.failure(FetchFailureReason.NO_PLAYER_DATA, "No SkyWars stats supplied");
            }
            JsonObject sw = getObject(stats, "SkyWars");
            JsonObject achievements = getObject(playerObject, "achievements");

            int kills = getInt(sw, "kills", 0);
            int deaths = getInt(sw, "deaths", 0);
            int wins = getInt(sw, "wins", 0);
            int losses = getInt(sw, "losses", 0);

            String levelFormatted = resolveLevelFormatted(achievements, sw);
            String levelWithBrackets = resolveLevelWithBrackets(levelFormatted, sw);

            return ProviderResult.success(
                new SkywarsPlayer(
                    data.name(),
                    data.formattedName(),
                    levelFormatted,
                    levelWithBrackets,
                    ratio(kills, deaths),
                    wins,
                    losses,
                    kills,
                    deaths
                )
            );
        } catch (Exception e) {
            return ProviderResult.failure(FetchFailureReason.PARSE_ERROR, e.getMessage());
        }
    }

    @Override
    public TabStats tabStats(SkywarsPlayer player) {
        Map<String, String> values = new LinkedHashMap<>();
        values.put("level", player.getLevelFormattedWithBrackets());
        values.put("kdr", player.getFormattedKdrWithColor());
        values.put("wlr", player.getFormattedWlrWithColor());
        values.put("wins", formatTabCountForDisplay(player.getFormattedWinsWithColor()));
        values.put("kills", formatTabCountForDisplay(player.getFormattedKillsWithColor()));
        return new TabStats(null, player.getFormattedNameWithRank(), values);
    }

    @Override
    public String chatStats(SkywarsPlayer player) {
        if (player == null) {
            return "";
        }
        return String.format(
            "%s §r%s§r§7 |§r KDR: %s§r§7 |§r WLR: %s§r",
            player.getFormattedNameWithRank(),
            player.getLevelFormatted(),
            player.getFormattedKdrWithColor(),
            player.getFormattedWlrWithColor()
        );
    }

    private static String resolveLevelFormatted(JsonObject achievements, JsonObject sw) {
        String formatted = normalizeFormatting(getString(sw, "levelFormatted", ""));
        String bracketed = normalizeFormatting(getString(sw, "levelFormattedWithBrackets", ""));
        String bracketedInner = stripOuterBrackets(bracketed);

        if (!formatted.isEmpty()) {
            if (hasEmblem(formatted)) {
                return formatted;
            }
            if (!bracketedInner.isEmpty() && hasEmblem(bracketedInner)) {
                return bracketedInner;
            }
            return formatted + DEFAULT_EMBLEM;
        }
        if (!bracketedInner.isEmpty()) {
            return hasEmblem(bracketedInner) ? bracketedInner : bracketedInner + DEFAULT_EMBLEM;
        }
        int achievementLevel = getInt(achievements, "skywars_level", -1);
        if (achievementLevel >= 0) {
            return "§7" + achievementLevel + DEFAULT_EMBLEM;
        }
        int level = getInt(sw, "level", -1);
        if (level >= 0) {
            return "§7" + level + DEFAULT_EMBLEM;
        }
        int exp = getInt(sw, "skywars_experience", -1);
        return "§7" + Math.max(0, exp) + DEFAULT_EMBLEM;
    }

    private static String resolveLevelWithBrackets(String levelFormatted, JsonObject sw) {
        String bracketed = normalizeFormatting(getString(sw, "levelFormattedWithBrackets", ""));
        if (!bracketed.isEmpty()) {
            return bracketed;
        }
        String level = levelFormatted == null || levelFormatted.isEmpty()
            ? "§70" + DEFAULT_EMBLEM
            : (hasEmblem(levelFormatted) ? levelFormatted : levelFormatted + DEFAULT_EMBLEM);
        if (hasOuterBrackets(level)) {
            return level;
        }
        String bracketColor = "§7";
        int idx = level.indexOf('§');
        if (idx >= 0 && idx + 1 < level.length()) {
            bracketColor = level.substring(idx, idx + 2);
        }
        return bracketColor + "[" + level + bracketColor + "]";
    }

    private static boolean hasEmblem(String formatted) {
        String plain = ChatUtils.stripFormatting(formatted).trim();
        for (int i = 0; i < plain.length(); i++) {
            char c = plain.charAt(i);
            if (!Character.isDigit(c) && c != '[' && c != ']') {
                return true;
            }
        }
        return false;
    }
}
