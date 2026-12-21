package com.roxiun.mellow.stats;

import static com.roxiun.mellow.stats.StatFormatting.*;

public final class SkywarsPlayer {

    private final String name;
    private final String formattedNameWithRank;
    private final String levelFormatted;
    private final String levelFormattedWithBrackets;
    private final double kdr;
    private final int wins;
    private final int losses;
    private final int kills;
    private final int deaths;

    public SkywarsPlayer(
        String name,
        String formattedNameWithRank,
        String levelFormatted,
        String levelFormattedWithBrackets,
        double kdr,
        int wins,
        int losses,
        int kills,
        int deaths
    ) {
        this.name = name;
        this.formattedNameWithRank = formattedNameWithRank;
        this.levelFormatted = levelFormatted;
        this.levelFormattedWithBrackets = levelFormattedWithBrackets;
        this.kdr = kdr;
        this.wins = wins;
        this.losses = losses;
        this.kills = kills;
        this.deaths = deaths;
    }

    public String getName() { return name; }

    public String getFormattedNameWithRank() {
        return formattedNameWithRank == null || formattedNameWithRank.isEmpty() ? name : formattedNameWithRank;
    }

    public String getLevelFormatted() {
        return levelFormatted == null ? "§70" : levelFormatted;
    }

    public String getLevelFormattedWithBrackets() {
        return levelFormattedWithBrackets == null ? "§7[§70✯§7]" : levelFormattedWithBrackets;
    }

    public double getKdr() { return kdr; }
    public double getWlr() { return ratio(wins, losses); }
    public int getWins() { return wins; }
    public int getLosses() { return losses; }
    public int getKills() { return kills; }
    public int getDeaths() { return deaths; }

    public String getFormattedKdrWithColor() { return formatColoredRatio(kdr, RATIO_STANDARD, TIER_9); }
    public String getFormattedWlrWithColor() { return formatColoredRatio(getWlr(), RATIO_STANDARD, TIER_9); }
    public String getFormattedWinsWithColor() { return formatColoredCount(wins, WINS_STANDARD, TIER_10); }
    public String getFormattedKillsWithColor() { return formatColoredCount(kills, KILLS_STANDARD, TIER_10); }
}
