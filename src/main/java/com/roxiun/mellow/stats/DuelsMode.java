package com.roxiun.mellow.stats;

import com.roxiun.mellow.gamestate.GameSnapshot;
import java.util.List;
import java.util.Locale;
import net.hypixel.data.type.GameType;

public enum DuelsMode {
    CLASSIC("Classic",
        arr("CLASSIC", "CLASSIC_DUEL"),
        arr("classic", "classic duel"),
        arr("classic_duel", "classic_doubles"),
        arr("classic")),
    UHC("UHC",
        arr("UHC", "UHC_DUEL", "UHC_DOUBLES"),
        arr("uhc", "uhc duel"),
        arr("uhc_duel", "uhc_doubles", "uhc_four", "uhc_meetup"),
        arr("uhc")),
    OP("OP",
        arr("OP", "OP_DUEL", "OP_DOUBLES"),
        arr("op duel", "op duels", "op doubles"),
        arr("op_duel", "op_doubles"),
        arr("op")),
    SKYWARS("SkyWars",
        arr("SW", "SW_DUEL", "SW_DOUBLES", "SKYWARS"),
        arr("skywars duel", "sw duel", "sw doubles"),
        arr("sw_duel", "sw_doubles"),
        arr("skywars")),
    BRIDGE("Bridge",
        arr("BRIDGE", "BRIDGE_DUEL", "BRIDGE_2V2", "BRIDGE_3V3V3V3", "BRIDGE_2V2V2V2",
            "BRIDGE_FOUR", "BRIDGE_THREES", "BRIDGE_CVC", "CAPTURE_THREES"),
        arr("bridge", "bridge duel"),
        arr("bridge_duel", "bridge_doubles", "bridge_threes", "bridge_four",
            "bridge_2v2v2v2", "bridge_3v3v3v3", "capture_threes"),
        arr("bridge")),
    SUMO("Sumo",
        arr("SUMO", "SUMO_DUEL"),
        arr("sumo", "sumo duel"),
        arr("sumo_duel"),
        arr("sumo")),
    BOXING("Boxing",
        arr("BOXING", "BOXING_DUEL"),
        arr("boxing", "boxing duel"),
        arr("boxing_duel"),
        arr("boxing")),
    COMBO("Combo",
        arr("COMBO", "COMBO_DUEL"),
        arr("combo", "combo duel"),
        arr("combo_duel"),
        arr("combo")),
    NODEBUFF("NoDebuff",
        arr("POTION", "POTION_DUEL", "NODEBUFF", "NO_DEBUFF"),
        arr("nodebuff", "no debuff", "potion duel"),
        arr("potion_duel"),
        arr("no_debuff", "potion")),
    BOW("Bow",
        arr("BOW", "BOW_DUEL"),
        arr("bow duel"),
        arr("bow_duel"),
        arr("bow")),
    BLITZ("Blitz",
        arr("BLITZ", "BLITZ_DUEL"),
        arr("blitz", "blitz duel"),
        arr("blitz_duel"),
        arr("blitz")),
    TNT("TNT",
        arr("TNT", "TNT_DUEL", "TNT_GAMES_DUEL"),
        arr("tnt", "tnt duel", "tnt games"),
        arr("tnt_games_duel", "tnt_duel"),
        arr("tnt_games", "tnt")),
    MEGA_WALLS("MegaWalls",
        arr("MW", "MW_DUEL", "MEGA_WALLS", "MEGA_WALLS_DUEL"),
        arr("mega walls", "mw duel", "mega walls duel"),
        arr("mw_duel", "mw_doubles"),
        arr("mega_walls", "mw")),
    PARKOUR("Parkour",
        arr("PARKOUR", "PARKOUR_DUEL", "PARKOUR_EIGHT"),
        arr("parkour", "parkour duel"),
        arr("parkour_eight"),
        arr("parkour")),
    SPLEEF("Spleef",
        arr("SPLEEF", "SPLEEF_DUEL", "BOWSPLEEF", "BOWSPLEEF_DUEL"),
        arr("spleef", "bow spleef"),
        arr("spleef_duel", "bowspleef_duel"),
        arr("spleef")),
    QUAKE("Quakecraft",
        arr("QUAKE", "QUAKE_DUEL", "QUAKECRAFT"),
        arr("quake"),
        arr("quake_duel"),
        arr("quakecraft")),
    BEDWARS("Bed Wars",
        arr("BEDWARS_TWO_ONE_DUELS", "BEDWARS_TWO_ONE_DUELS_RUSH"),
        arr("bed wars", "bedwars", "bed rush"),
        arr("bedwars_two_one_duels", "bedwars_two_one_duels_rush"),
        arr("bedwars")),
    ARENA("Duel Arena",
        arr("DUEL_ARENA"),
        arr("duel arena", "duels arena"),
        arr("duel_arena"),
        arr("")),
    OVERALL("Overall", arr(), arr(), arr(), arr("all_modes"));

    private static final DuelsMode[] VALUES = values();

    private final String displayName;
    private final String[] normalizedModeTokens;
    private final String[] normalizedScoreboardTokens;
    private final String[] statPrefixes;
    private final String[] divisionPrefixes;

    DuelsMode(
        String displayName,
        String[] modeTokens,
        String[] scoreboardTokens,
        String[] statPrefixes,
        String[] divisionPrefixes
    ) {
        this.displayName = displayName;
        this.normalizedModeTokens = normalizeAll(modeTokens);
        this.normalizedScoreboardTokens = normalizeAll(scoreboardTokens);
        this.statPrefixes = statPrefixes;
        this.divisionPrefixes = divisionPrefixes;
    }

    private static String[] arr(String... values) {
        return values;
    }

    public String getDisplayName() { return displayName; }
    public String[] getStatPrefixes() { return statPrefixes; }
    public String[] getDivisionPrefixes() { return divisionPrefixes; }
    public boolean isOverall() { return this == OVERALL; }

    public boolean hasHalfTitleRequirements() {
        return this == MEGA_WALLS || this == PARKOUR || this == BOXING
            || this == NODEBUFF || this == BRIDGE;
    }

    public static DuelsMode fromSnapshot(GameSnapshot snapshot) {
        if (snapshot == null || snapshot.getGameType() != GameType.DUELS || snapshot.isLobby()) {
            return OVERALL;
        }
        String normalizedMode = normalize(snapshot.getMode());
        if (!normalizedMode.isEmpty()) {
            return longestMatch(normalizedMode, false);
        }
        DuelsMode titleMatch = longestMatch(normalize(snapshot.getScoreboardTitle()), true);
        if (titleMatch != OVERALL) {
            return titleMatch;
        }
        List<String> lines = snapshot.getScoreboardLines();
        if (lines != null) {
            for (String line : lines) {
                DuelsMode lineMatch = longestMatch(normalize(line), true);
                if (lineMatch != OVERALL) {
                    return lineMatch;
                }
            }
        }
        return OVERALL;
    }

    private static DuelsMode longestMatch(String text, boolean scoreboard) {
        if (text.isEmpty()) {
            return OVERALL;
        }
        DuelsMode best = OVERALL;
        int bestLength = 0;
        for (DuelsMode mode : VALUES) {
            String[] tokens = scoreboard ? mode.normalizedScoreboardTokens : mode.normalizedModeTokens;
            for (String token : tokens) {
                boolean matches = scoreboard
                    ? text.contains(token)
                    : text.equals(token) || text.startsWith(token + "_");
                if (matches && token.length() > bestLength) {
                    best = mode;
                    bestLength = token.length();
                }
            }
        }
        return best;
    }

    private static String[] normalizeAll(String[] raw) {
        String[] result = new String[raw.length];
        for (int i = 0; i < raw.length; i++) {
            result[i] = normalize(raw[i]);
        }
        return result;
    }

    private static String normalize(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder(value.length());
        boolean inSpace = true;
        for (int i = 0; i < value.length(); i++) {
            char c = Character.toLowerCase(value.charAt(i));
            if (c == '-') {
                c = '_';
            }
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_') {
                out.append(c);
                inSpace = false;
            } else if (!inSpace) {
                out.append(' ');
                inSpace = true;
            }
        }
        if (out.length() > 0 && out.charAt(out.length() - 1) == ' ') {
            out.setLength(out.length() - 1);
        }
        return out.toString();
    }
}
