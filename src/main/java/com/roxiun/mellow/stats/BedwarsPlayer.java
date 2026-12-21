package com.roxiun.mellow.stats;

import static com.roxiun.mellow.stats.StatFormatting.*;

public final class BedwarsPlayer {

    private final String name;
    private final String formattedNameWithRank;
    private final String stars;
    private final double fkdr;
    private final int winstreak;
    private final boolean hasWinstreakData;
    private final int finalKills;
    private final int finalDeaths;
    private final int wins;
    private final int losses;
    private final int bedsBroken;
    private final int bedsLost;

    public BedwarsPlayer(
        String name,
        String formattedNameWithRank,
        String stars,
        double fkdr,
        int winstreak,
        boolean hasWinstreakData,
        int finalKills,
        int finalDeaths,
        int wins,
        int losses,
        int bedsBroken,
        int bedsLost
    ) {
        this.name = name;
        this.formattedNameWithRank = formattedNameWithRank;
        this.stars = stars;
        this.fkdr = fkdr;
        this.winstreak = winstreak;
        this.hasWinstreakData = hasWinstreakData;
        this.finalKills = finalKills;
        this.finalDeaths = finalDeaths;
        this.wins = wins;
        this.losses = losses;
        this.bedsBroken = bedsBroken;
        this.bedsLost = bedsLost;
    }

    public String getName() { return name; }

    public String getFormattedNameWithRank() {
        return formattedNameWithRank == null || formattedNameWithRank.isEmpty() ? name : formattedNameWithRank;
    }

    public String getStars() { return stars; }
    public double getFkdr() { return fkdr; }
    public int getWinstreak() { return winstreak; }
    public boolean hasWinstreakData() { return hasWinstreakData; }
    public int getFinalKills() { return finalKills; }
    public int getFinalDeaths() { return finalDeaths; }
    public int getWins() { return wins; }
    public int getLosses() { return losses; }
    public int getBedsBroken() { return bedsBroken; }
    public int getBedsLost() { return bedsLost; }
    public int getFinals() { return finalKills; }

    public double getWLR() { return ratio(wins, losses); }
    public double getBBLR() { return ratio(bedsBroken, bedsLost); }

    public String getFkdrColor() { return colorTier(fkdr, BW_FKDR, TIER_10); }
    public String getFormattedFkdr() { return formatRatio(fkdr); }
    public String getFormattedFkdrWithColor() { return formatColoredRatio(fkdr, BW_FKDR, TIER_10); }
    public String getFormattedWLRWithColor() { return formatColoredRatio(getWLR(), BW_RATIO, TIER_10); }
    public String getFormattedBBLRWithColor() { return formatColoredRatio(getBBLR(), BW_RATIO, TIER_10); }
    public String getFormattedWinsWithColor() { return formatColoredCount(wins, BW_WINS, TIER_10); }
    public String getFormattedBedsWithColor() { return formatColoredCount(bedsBroken, BW_BEDS, TIER_10); }
    public String getFormattedFinalsWithColor() { return formatColoredCount(finalKills, BW_FINALS, TIER_10); }

    public String getFormattedWinstreakWithColor() {
        return hasWinstreakData ? formatColoredCount(winstreak, BW_WINSTREAK, TIER_10) : "§7?";
    }
}
