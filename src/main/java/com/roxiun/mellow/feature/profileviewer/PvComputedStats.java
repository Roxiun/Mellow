package com.roxiun.mellow.feature.profileviewer;

import com.roxiun.mellow.stats.BedwarsMode;
import com.roxiun.mellow.stats.BedwarsPlayer;
import com.roxiun.mellow.util.ChatUtils;

/** Derived BedWars mode metrics and XP progress helpers for Profile Viewer. */
public final class PvComputedStats {

    private static final int EXPERIENCE_PER_PRESTIGE = 487_000;
    private static final int[] STAR_EXPERIENCE = { 500, 1000, 2000, 3500, 5000 };

    public final int level;
    public final int wins;
    public final int losses;
    public final int gamesPlayed;
    public final int finalKills;
    public final int finalDeaths;
    public final int kills;
    public final int deaths;
    public final int beds;
    public final int bedsLost;
    public final int tokens;
    public final int slumberTickets;

    public final double wlr;
    public final double kdr;
    public final double fkdr;
    public final double bblr;
    public final double killsPerGame;
    public final double killsPerStar;
    public final double finalsPerGame;
    public final double finalsPerStar;
    public final double bedsPerGame;
    public final double bedsPerStar;
    public final double clutchRatePercent;
    public final double winRatePercent;
    public final int skillIndex;

    private PvComputedStats(
        int level,
        int wins,
        int losses,
        int finalKills,
        int finalDeaths,
        int kills,
        int deaths,
        int beds,
        int bedsLost,
        int tokens,
        int slumberTickets
    ) {
        this.level = level;
        this.wins = wins;
        this.losses = losses;
        this.gamesPlayed = wins + losses;
        this.finalKills = finalKills;
        this.finalDeaths = finalDeaths;
        this.kills = kills;
        this.deaths = deaths;
        this.beds = beds;
        this.bedsLost = bedsLost;
        this.tokens = tokens;
        this.slumberTickets = slumberTickets;

        this.wlr = ratio(wins, losses);
        this.kdr = ratio(kills, deaths);
        this.fkdr = ratio(finalKills, finalDeaths);
        this.bblr = ratio(beds, bedsLost);
        this.killsPerGame = ratio(kills, gamesPlayed);
        this.killsPerStar = ratio(kills, level);
        this.finalsPerGame = ratio(finalKills, gamesPlayed);
        this.finalsPerStar = ratio(finalKills, level);
        this.bedsPerGame = ratio(beds, gamesPlayed);
        this.bedsPerStar = ratio(beds, level);
        this.clutchRatePercent = bedsLost > 0
            ? round1(Math.max(0.0, ((double) (wins - (gamesPlayed - bedsLost)) / bedsLost) * 100.0))
            : 0.0;
        this.winRatePercent = gamesPlayed > 0 ? round1((100.0 * wins) / gamesPlayed) : 0.0;
        this.skillIndex = (int) (fkdr * fkdr) * Math.max(level, 1);
    }

    public static PvComputedStats from(PvSourceData sourceData, BedwarsPlayer fallback, BedwarsMode mode) {
        int wins = 0;
        int losses = 0;
        int finalKills = 0;
        int finalDeaths = 0;
        int kills = 0;
        int deaths = 0;
        int beds = 0;
        int bedsLost = 0;

        for (String prefix : mode.getStatPrefixes()) {
            wins += sourceData.bedwarsStat(prefix + "wins_bedwars");
            losses += sourceData.bedwarsStat(prefix + "losses_bedwars");
            finalKills += sourceData.bedwarsStat(prefix + "final_kills_bedwars");
            finalDeaths += sourceData.bedwarsStat(prefix + "final_deaths_bedwars");
            kills += sourceData.bedwarsStat(prefix + "kills_bedwars");
            deaths += sourceData.bedwarsStat(prefix + "deaths_bedwars");
            beds += sourceData.bedwarsStat(prefix + "beds_broken_bedwars");
            bedsLost += sourceData.bedwarsStat(prefix + "beds_lost_bedwars");
        }

        if (mode == BedwarsMode.OVERALL && fallback != null
            && wins == 0 && losses == 0 && finalKills == 0 && finalDeaths == 0 && beds == 0 && bedsLost == 0) {
            wins = fallback.getWins();
            losses = fallback.getLosses();
            finalKills = fallback.getFinalKills();
            finalDeaths = fallback.getFinalDeaths();
            beds = fallback.getBedsBroken();
            bedsLost = fallback.getBedsLost();
        }

        int level = sourceData.getBedwarsLevel();
        if (level <= 0 && fallback != null) {
            level = extractDigits(fallback.getStars());
        }

        return new PvComputedStats(
            level, wins, losses, finalKills, finalDeaths, kills, deaths, beds, bedsLost,
            sourceData.getTokens(), sourceData.getSlumberTickets()
        );
    }

    public static int currentExpInLevel(int totalExperience) {
        int inPrestige = Math.max(0, totalExperience) % EXPERIENCE_PER_PRESTIGE;
        int acc = 0;
        for (int i = 0; i < 4; i++) {
            if (inPrestige < acc + STAR_EXPERIENCE[i]) {
                return inPrestige - acc;
            }
            acc += STAR_EXPERIENCE[i];
        }
        return (inPrestige - acc) % STAR_EXPERIENCE[4];
    }

    public static int requiredExpForLevel(int totalExperience) {
        int inPrestige = Math.max(0, totalExperience) % EXPERIENCE_PER_PRESTIGE;
        int acc = 0;
        for (int i = 0; i < 4; i++) {
            if (inPrestige < acc + STAR_EXPERIENCE[i]) {
                return STAR_EXPERIENCE[i];
            }
            acc += STAR_EXPERIENCE[i];
        }
        return STAR_EXPERIENCE[4];
    }

    public static String progressBar(int totalExperience) {
        int current = currentExpInLevel(totalExperience);
        int required = requiredExpForLevel(totalExperience);
        int filled = required <= 0 ? 0 : Math.min(10, (current * 10 + required - 1) / required);
        StringBuilder bar = new StringBuilder(48).append(" §8[");
        for (int i = 0; i < 10; i++) {
            bar.append(i < filled ? "§b■" : "§7■");
        }
        return bar.append("§8] ").toString();
    }

    private static double ratio(int num, int den) {
        if (num == 0) return 0.0;
        return den == 0 ? round2(num) : round2((double) num / den);
    }

    private static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private static double round1(double value) {
        return Math.round(value * 10.0) / 10.0;
    }

    private static int extractDigits(String stars) {
        String plain = ChatUtils.stripFormatting(stars);
        int result = 0;
        boolean any = false;
        for (int i = 0; i < plain.length(); i++) {
            char c = plain.charAt(i);
            if (c >= '0' && c <= '9') {
                result = result * 10 + (c - '0');
                any = true;
            }
        }
        return any ? result : 0;
    }
}
