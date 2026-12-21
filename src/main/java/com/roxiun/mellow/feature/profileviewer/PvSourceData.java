package com.roxiun.mellow.feature.profileviewer;

import java.util.Collections;
import java.util.Map;

/** Immutable parsed BedWars/profile fields for Profile Viewer. */
public final class PvSourceData {

    private static final PvSourceData EMPTY = new PvSourceData(
        Collections.emptyMap(), Collections.emptyMap(), 0, 0, 0, 0, 0, 0, 0, 0
    );

    private final Map<String, Integer> bedwarsStats;
    private final Map<String, String> socialLinks;
    private final int bedwarsLevel;
    private final int networkLevel;
    private final int karma;
    private final int gifted;
    private final int achievementPoints;
    private final int tokens;
    private final int slumberTickets;
    private final int bedwarsExperience;

    public PvSourceData(
        Map<String, Integer> bedwarsStats,
        Map<String, String> socialLinks,
        int bedwarsLevel,
        int networkLevel,
        int karma,
        int gifted,
        int achievementPoints,
        int tokens,
        int slumberTickets,
        int bedwarsExperience
    ) {
        this.bedwarsStats = bedwarsStats == null ? Collections.emptyMap() : Collections.unmodifiableMap(bedwarsStats);
        this.socialLinks = socialLinks == null ? Collections.emptyMap() : Collections.unmodifiableMap(socialLinks);
        this.bedwarsLevel = Math.max(0, bedwarsLevel);
        this.networkLevel = Math.max(0, networkLevel);
        this.karma = Math.max(0, karma);
        this.gifted = Math.max(0, gifted);
        this.achievementPoints = Math.max(0, achievementPoints);
        this.tokens = Math.max(0, tokens);
        this.slumberTickets = Math.max(0, slumberTickets);
        this.bedwarsExperience = Math.max(0, bedwarsExperience);
    }

    public static PvSourceData empty() {
        return EMPTY;
    }

    public int bedwarsStat(String key) {
        Integer value = bedwarsStats.get(key);
        return value == null ? 0 : value;
    }

    public String social(String key) {
        String value = socialLinks.get(key);
        return value == null ? "" : value;
    }

    public int getBedwarsLevel() { return bedwarsLevel; }
    public int getNetworkLevel() { return networkLevel; }
    public int getKarma() { return karma; }
    public int getGifted() { return gifted; }
    public int getAchievementPoints() { return achievementPoints; }
    public int getTokens() { return tokens; }
    public int getSlumberTickets() { return slumberTickets; }
    public int getBedwarsExperience() { return bedwarsExperience; }
}
