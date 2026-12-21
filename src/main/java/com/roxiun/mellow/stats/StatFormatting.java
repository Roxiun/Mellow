package com.roxiun.mellow.stats;

import com.roxiun.mellow.util.ChatUtils;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/** Shared number formatting, ratio calculation, bracket handling, and tier color ladders. */
public final class StatFormatting {

    public static final String[] TIER_10 = { "§7", "§f", "§a", "§2", "§e", "§6", "§c", "§4", "§d", "§5" };
    public static final String[] TIER_9 = { "§7", "§f", "§a", "§e", "§6", "§c", "§4", "§d", "§5" };

    // Shared standard ladders reused across Duels, SkyWars, Build Battle, and TNT Run.
    public static final double[] RATIO_STANDARD = { 0.4, 0.8, 1.2, 2.0, 3.0, 5.0, 7.0, 10.0 };
    public static final double[] WINS_STANDARD = { 5, 25, 100, 250, 500, 1000, 2500, 5000, 10000 };
    public static final double[] KILLS_STANDARD = { 25, 100, 300, 1000, 2500, 5000, 10000, 15000, 25000 };
    public static final double[] WINSTREAK_DUELS = { 1, 3, 5, 10, 15, 25, 50, 100 };

    // BedWars-specific ladders.
    public static final double[] BW_FKDR = { 1, 3, 5, 7, 10, 20, 30, 50, 100 };
    public static final double[] BW_RATIO = { 0.3, 0.9, 1.5, 2.1, 3.0, 6.0, 9.0, 15.0, 30.0 };
    public static final double[] BW_WINS = { 150, 300, 450, 1500, 2250, 4500, 7500, 15000, 30000 };
    public static final double[] BW_BEDS = { 250, 500, 1250, 2500, 3750, 7500, 12500, 25000, 50000 };
    public static final double[] BW_FINALS = { 500, 1000, 2500, 5000, 7500, 15000, 25000, 50000, 100000 };
    public static final double[] BW_WINSTREAK = { 5, 15, 25, 40, 50, 75, 100, 250, 500 };

    private static final ThreadLocal<DecimalFormat> RATIO_FORMAT = ThreadLocal.withInitial(() ->
        new DecimalFormat("#.##", DecimalFormatSymbols.getInstance(Locale.US))
    );

    private StatFormatting() {}

    public static double ratio(int numerator, int denominator) {
        return denominator == 0 ? numerator : (double) numerator / denominator;
    }

    public static String formatRatio(double value) {
        return RATIO_FORMAT.get().format(value);
    }

    /** Returns the color for value against ascending lower-bound thresholds. */
    public static String colorTier(double value, double[] thresholds, String[] palette) {
        for (int i = thresholds.length - 1; i >= 0; i--) {
            if (value >= thresholds[i]) {
                return palette[i + 1];
            }
        }
        return palette[0];
    }

    public static String formatColoredRatio(double value, double[] thresholds, String[] palette) {
        return colorTier(value, thresholds, palette) + formatRatio(value);
    }

    public static String formatColoredCount(int value, double[] thresholds, String[] palette) {
        return colorTier(value, thresholds, palette) + value;
    }

    public static String formatTabCountForDisplay(String value) {
        if (value == null || value.isEmpty()) {
            return value;
        }
        int index = 0;
        while (index + 1 < value.length() && value.charAt(index) == '§') {
            index += 2;
        }
        String prefix = value.substring(0, index);
        String numericPart = value.substring(index);
        if (numericPart.isEmpty()) {
            return value;
        }
        try {
            long parsed = Long.parseLong(numericPart);
            return prefix + String.format(Locale.US, "%,d", parsed);
        } catch (NumberFormatException ignored) {
            return value;
        }
    }

    public static boolean hasOuterBrackets(String value) {
        if (value == null || value.isEmpty()) {
            return false;
        }
        String plain = ChatUtils.stripFormatting(value).trim();
        return (plain.startsWith("[") && plain.endsWith("]"))
            || (plain.startsWith("{") && plain.endsWith("}"));
    }

    public static String stripOuterBrackets(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        String trimmed = value.trim();
        String plain = ChatUtils.stripFormatting(trimmed);
        boolean square = plain.startsWith("[") && plain.endsWith("]");
        boolean curly = plain.startsWith("{") && plain.endsWith("}");
        if (!square && !curly) {
            return trimmed;
        }
        int open = trimmed.indexOf(square ? '[' : '{');
        int close = trimmed.lastIndexOf(square ? ']' : '}');
        if (open >= 0 && close > open) {
            return trimmed.substring(0, open) + trimmed.substring(open + 1, close) + trimmed.substring(close + 1);
        }
        return trimmed;
    }
}
