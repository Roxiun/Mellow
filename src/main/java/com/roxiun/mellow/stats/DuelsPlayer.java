package com.roxiun.mellow.stats;

import static com.roxiun.mellow.stats.StatFormatting.*;

public final class DuelsPlayer {

    private final String name;
    private final String formattedNameWithRank;
    private final DuelsMode mode;
    private final String division;
    private final int kills;
    private final int deaths;
    private final int wins;
    private final int losses;
    private final int winstreak;

    public DuelsPlayer(
        String name,
        String formattedNameWithRank,
        DuelsMode mode,
        String division,
        int kills,
        int deaths,
        int wins,
        int losses,
        int winstreak
    ) {
        this.name = name;
        this.formattedNameWithRank = formattedNameWithRank;
        this.mode = mode == null ? DuelsMode.OVERALL : mode;
        this.division = division == null || division.trim().isEmpty() ? "§7Unranked" : division;
        this.kills = Math.max(0, kills);
        this.deaths = Math.max(0, deaths);
        this.wins = Math.max(0, wins);
        this.losses = Math.max(0, losses);
        this.winstreak = Math.max(-1, winstreak);
    }

    public String getName() { return name; }

    public String getFormattedNameWithRank() {
        return formattedNameWithRank == null || formattedNameWithRank.isEmpty() ? name : formattedNameWithRank;
    }

    public DuelsMode getMode() { return mode; }
    public String getDivision() { return division; }
    public int getKills() { return kills; }
    public int getDeaths() { return deaths; }
    public int getWins() { return wins; }
    public int getLosses() { return losses; }
    public int getWinstreak() { return winstreak; }

    public double getKdr() { return ratio(kills, deaths); }
    public double getWlr() { return ratio(wins, losses); }

    public String getFormattedKdrWithColor() { return formatColoredRatio(getKdr(), RATIO_STANDARD, TIER_9); }
    public String getFormattedWlrWithColor() { return formatColoredRatio(getWlr(), RATIO_STANDARD, TIER_9); }
    public String getFormattedWinsWithColor() { return formatColoredCount(wins, WINS_STANDARD, TIER_10); }
    public String getFormattedLossesWithColor() { return formatColoredCount(losses, WINS_STANDARD, TIER_10); }
    public String getFormattedKillsWithColor() { return formatColoredCount(kills, KILLS_STANDARD, TIER_10); }
    public String getFormattedDeathsWithColor() { return formatColoredCount(deaths, KILLS_STANDARD, TIER_10); }

    public String getFormattedWinstreakWithColor() {
        return winstreak < 0 ? "§7?" : formatColoredCount(winstreak, WINSTREAK_DUELS, TIER_9);
    }
}
