package com.roxiun.mellow.util;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.roxiun.mellow.stats.JsonStats;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

public final class BedwarsStarFormatter {

    private static final Map<Integer, PrestigeFormat> PRESTIGES = loadPrestiges();

    private BedwarsStarFormatter() {}

    public static String format(int level) {
        if (level < 0) {
            level = 0;
        }
        int prestigeIndex = level >= 5000 ? 50 : level / 100;
        PrestigeFormat format = PRESTIGES.get(prestigeIndex);
        while (format == null && prestigeIndex > 0) {
            format = PRESTIGES.get(--prestigeIndex);
        }
        return format == null ? "§f[" + level + "✫]" : format.apply(level);
    }

    private static Map<Integer, PrestigeFormat> loadPrestiges() {
        Map<Integer, PrestigeFormat> map = new HashMap<>();
        InputStream stream = BedwarsStarFormatter.class
            .getClassLoader()
            .getResourceAsStream("assets/mellow/data/prestiges.json");
        if (stream == null) {
            return map;
        }
        try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            JsonObject root = new JsonParser().parse(reader).getAsJsonObject();
            JsonObject prestiges = root.getAsJsonObject("prestiges");
            for (Map.Entry<String, JsonElement> entry : prestiges.entrySet()) {
                int key = Integer.parseInt(entry.getKey());
                JsonObject value = entry.getValue().getAsJsonObject();
                JsonObject colors = value.getAsJsonObject("colors");
                map.put(
                    key,
                    new PrestigeFormat(
                        JsonStats.getString(colors, "leftBracket", "§f"),
                        JsonStats.getString(colors, "rightBracket", ""),
                        JsonStats.getString(colors, "starColor", ""),
                        JsonStats.getString(value, "starSymbol", "✫"),
                        getStringArray(colors.getAsJsonArray("numberColors"))
                    )
                );
            }
        } catch (Exception ignored) {
        }
        return map;
    }

    private static String[] getStringArray(JsonArray array) {
        String[] values = new String[] { "", "", "", "" };
        if (array == null) {
            return values;
        }
        for (int i = 0; i < array.size() && i < values.length; i++) {
            try {
                values[i] = array.get(i).getAsString();
            } catch (Exception ignored) {
                values[i] = "";
            }
        }
        return values;
    }

    private static final class PrestigeFormat {
        private final String leftBracket;
        private final String rightBracket;
        private final String starColor;
        private final String starSymbol;
        private final String[] numberColors;

        private PrestigeFormat(
            String leftBracket,
            String rightBracket,
            String starColor,
            String starSymbol,
            String[] numberColors
        ) {
            this.leftBracket = leftBracket;
            this.rightBracket = rightBracket;
            this.starColor = starColor;
            this.starSymbol = starSymbol;
            this.numberColors = numberColors;
        }

        private String apply(int level) {
            String value = String.valueOf(level);
            StringBuilder builder = new StringBuilder(24);
            builder.append(leftBracket).append('[');
            for (int i = 0; i < value.length(); i++) {
                if (i < numberColors.length) {
                    builder.append(numberColors[i]);
                }
                builder.append(value.charAt(i));
            }
            return builder.append(starColor).append(starSymbol).append(rightBracket).append(']').toString();
        }
    }
}
