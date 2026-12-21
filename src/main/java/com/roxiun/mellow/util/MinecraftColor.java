package com.roxiun.mellow.util;

import net.minecraft.util.EnumChatFormatting;

public enum MinecraftColor {
    BLACK(EnumChatFormatting.BLACK, 0, 0, 0),
    DARK_BLUE(EnumChatFormatting.DARK_BLUE, 0, 0, 170),
    DARK_GREEN(EnumChatFormatting.DARK_GREEN, 0, 170, 0),
    DARK_AQUA(EnumChatFormatting.DARK_AQUA, 0, 170, 170),
    DARK_RED(EnumChatFormatting.DARK_RED, 170, 0, 0),
    DARK_PURPLE(EnumChatFormatting.DARK_PURPLE, 170, 0, 170),
    GOLD(EnumChatFormatting.GOLD, 255, 170, 0),
    GRAY(EnumChatFormatting.GRAY, 170, 170, 170),
    DARK_GRAY(EnumChatFormatting.DARK_GRAY, 85, 85, 85),
    BLUE(EnumChatFormatting.BLUE, 85, 85, 255),
    GREEN(EnumChatFormatting.GREEN, 85, 255, 85),
    AQUA(EnumChatFormatting.AQUA, 85, 255, 255),
    RED(EnumChatFormatting.RED, 255, 85, 85),
    LIGHT_PURPLE(EnumChatFormatting.LIGHT_PURPLE, 255, 85, 255),
    YELLOW(EnumChatFormatting.YELLOW, 255, 255, 85),
    WHITE(EnumChatFormatting.WHITE, 255, 255, 255);

    private static final MinecraftColor[] VALUES = values();

    private final EnumChatFormatting formatting;
    private final int red;
    private final int green;
    private final int blue;

    MinecraftColor(EnumChatFormatting formatting, int red, int green, int blue) {
        this.formatting = formatting;
        this.red = red;
        this.green = green;
        this.blue = blue;
    }

    public int getRed() {
        return red;
    }

    public int getGreen() {
        return green;
    }

    public int getBlue() {
        return blue;
    }

    public String getColorCode() {
        return formatting.toString();
    }

    public static MinecraftColor fromIndex(int index) {
        return index >= 0 && index < VALUES.length ? VALUES[index] : WHITE;
    }

    public static String codeByName(String name, String fallback) {
        if (name == null || name.isEmpty()) {
            return fallback;
        }
        try {
            return valueOf(name.toUpperCase(java.util.Locale.ROOT)).getColorCode();
        } catch (IllegalArgumentException ignored) {
            return fallback;
        }
    }

    /** Maps an RGB integer to the closest Minecraft 1.8 legacy chat colour code. */
    public static String closestCode(int rgb) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        MinecraftColor closest = BLACK;
        int bestDistance = Integer.MAX_VALUE;
        for (MinecraftColor color : VALUES) {
            int dr = r - color.red;
            int dg = g - color.green;
            int db = b - color.blue;
            int distance = dr * dr + dg * dg + db * db;
            if (distance < bestDistance) {
                bestDistance = distance;
                closest = color;
            }
        }
        return closest.getColorCode();
    }
}
