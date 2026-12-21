package com.roxiun.mellow.feature.bedwars;

import com.roxiun.mellow.util.ChatUtils;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Tracks active BedWars team upgrades and trap queue from Hypixel chat messages. */
public final class BedwarsUpgradesService {

    private static final String[] FORGE_LEVELS = {
        "",
        "Iron Forge",
        "Golden Forge",
        "Emerald Forge",
        "Molten Forge"
    };
    private static final String[] ROMAN = { "", "I", "II", "III", "IV" };

    private static final Pattern EDGE_QUOTES = Pattern.compile("^[\\s\"'`]+|[\\s\"'`]+$");
    private static final Pattern TRAILING_PUNCT = Pattern.compile("[.!?]+$");
    private static final Pattern LEVEL_SUFFIX = Pattern.compile("(?:\\s+|^)(IV|III|II|I|[1-4])$", Pattern.CASE_INSENSITIVE);
    private static final Pattern TRAP_TRIGGERED = Pattern.compile("^(.+?)\\s+Trap was set off!$", Pattern.CASE_INSENSITIVE);
    private static final Pattern TRAP_REMOVED = Pattern.compile("^Removed\\s+(.+?)\\s+Trap from the queue!$", Pattern.CASE_INSENSITIVE);

    private int sharpSwords;
    private int reinforcedArmor;
    private int maniacMiner;
    private int cushionedBoots;
    private int forgeLevel;
    private boolean healPool;
    private int deadShot;
    private final List<String> activeTraps = new ArrayList<>();

    public void reset() {
        sharpSwords = 0;
        reinforcedArmor = 0;
        maniacMiner = 0;
        cushionedBoots = 0;
        forgeLevel = 0;
        healPool = false;
        deadShot = 0;
        activeTraps.clear();
    }

    public void processPurchaseMessage(String message) {
        String cleaned = ChatUtils.stripFormatting(message).trim();
        if (!BedwarsChatSignalParser.isPurchaseMessage(cleaned)) {
            return;
        }
        int idx = cleaned.toLowerCase(Locale.ROOT).indexOf("purchased");
        if (idx < 0) {
            return;
        }
        String item = cleaned.substring(idx + "purchased".length()).trim();
        item = EDGE_QUOTES.matcher(item).replaceAll("");
        item = TRAILING_PUNCT.matcher(item).replaceAll("").trim();
        String lower = item.toLowerCase(Locale.ROOT);

        if (lower.contains("trap")) {
            activeTraps.add(item);
        } else if (lower.startsWith("sharpened swords")) {
            sharpSwords = Math.max(sharpSwords, extractLevel(item));
        } else if (lower.startsWith("reinforced armor")) {
            reinforcedArmor = Math.max(reinforcedArmor, extractLevel(item));
        } else if (lower.startsWith("maniac miner")) {
            maniacMiner = Math.max(maniacMiner, extractLevel(item));
        } else if (lower.startsWith("cushioned boots")) {
            cushionedBoots = Math.max(cushionedBoots, extractLevel(item));
        } else if (lower.startsWith("heal pool")) {
            healPool = true;
        } else if (lower.startsWith("deadshot")) {
            deadShot = Math.max(deadShot, extractLevel(item));
        } else {
            for (int i = 1; i < FORGE_LEVELS.length; i++) {
                if (item.equalsIgnoreCase(FORGE_LEVELS[i])) {
                    forgeLevel = Math.max(forgeLevel, i);
                    return;
                }
            }
        }
    }

    public void processTrapTriggeredMessage(String message) {
        String cleaned = ChatUtils.stripFormatting(message).trim();
        Matcher triggered = TRAP_TRIGGERED.matcher(cleaned);
        if (triggered.matches()) {
            removeFirstTrap(triggered.group(1).trim() + " Trap");
            return;
        }
        if (cleaned.toLowerCase(Locale.ROOT).contains("reveal trap set off")) {
            removeFirstTrap("Reveal Trap");
            return;
        }
        Matcher removed = TRAP_REMOVED.matcher(cleaned);
        if (removed.matches()) {
            removeFirstTrap(removed.group(1).trim() + " Trap");
        }
    }

    private void removeFirstTrap(String trapName) {
        for (int i = 0; i < activeTraps.size(); i++) {
            if (activeTraps.get(i).equalsIgnoreCase(trapName)) {
                activeTraps.remove(i);
                return;
            }
        }
    }

    private static int extractLevel(String item) {
        Matcher matcher = LEVEL_SUFFIX.matcher(item.trim());
        if (!matcher.find()) {
            return 1;
        }
        String token = matcher.group(1).toUpperCase(Locale.ROOT);
        switch (token) {
            case "I":
            case "1":
                return 1;
            case "II":
            case "2":
                return 2;
            case "III":
            case "3":
                return 3;
            case "IV":
            case "4":
                return 4;
            default:
                return 1;
        }
    }

    /**
     * Formats upgrade and trap lines. Pass Minecraft color prefixes (e.g. "§5", "§f") on Forge,
     * or empty strings ("", "") for unformatted text HUDs (Ornithe).
     */
    public List<String> getDisplayLines(
        boolean shortNames,
        boolean romanNumerals,
        String headingPrefix,
        String textPrefix
    ) {
        boolean styled = (headingPrefix != null && !headingPrefix.isEmpty())
            || (textPrefix != null && !textPrefix.isEmpty());
        String head = headingPrefix == null ? "" : headingPrefix;
        String text = textPrefix == null ? "" : textPrefix;
        String levelSep = styled ? " §7" : " ";

        List<String> lines = new ArrayList<>();
        lines.add(styled ? head + "§lUpgrades:" : "Upgrades:");
        int upgradesStart = lines.size();

        if (sharpSwords == 2) {
            lines.add(text + (shortNames ? "Sharp" : "Sharpened Swords") + levelSep + formatLevel(2, romanNumerals));
        } else if (sharpSwords == 1) {
            lines.add(text + (shortNames ? "Sharp" : "Sharpened Swords"));
        }
        appendLeveled(lines, text, levelSep, reinforcedArmor, shortNames ? "Prot" : "Reinforced Armor", romanNumerals);
        appendLeveled(lines, text, levelSep, maniacMiner, shortNames ? "Haste" : "Maniac Miner", romanNumerals);
        appendLeveled(lines, text, levelSep, cushionedBoots, shortNames ? "FF" : "Cushioned Boots", romanNumerals);
        if (forgeLevel > 0 && forgeLevel < FORGE_LEVELS.length) {
            lines.add(text + FORGE_LEVELS[forgeLevel]);
        }
        if (healPool) {
            lines.add(text + "Heal Pool");
        }
        appendLeveled(lines, text, levelSep, deadShot, "deadShot", romanNumerals);
        if (lines.size() == upgradesStart) {
            lines.add(text + "None");
        }

        lines.add("");
        lines.add(styled ? head + "§lTraps:" : "Traps:");
        if (activeTraps.isEmpty()) {
            lines.add(text + "None");
        } else {
            for (String trap : activeTraps) {
                lines.add(text + (shortNames ? shortTrapName(trap) : trap));
            }
        }
        return lines;
    }

    public static List<String> getExampleDisplayLines(boolean shortNames, boolean romanNumerals) {
        BedwarsUpgradesService example = new BedwarsUpgradesService();
        example.sharpSwords = 2;
        example.reinforcedArmor = 3;
        example.healPool = true;
        example.activeTraps.add("Counter-Offensive Trap");
        example.activeTraps.add("Blindness Trap");
        return example.getDisplayLines(shortNames, romanNumerals, "", "");
    }

    private static void appendLeveled(
        List<String> lines,
        String textPrefix,
        String levelSep,
        int level,
        String name,
        boolean romanNumerals
    ) {
        if (level > 0) {
            lines.add(textPrefix + name + levelSep + formatLevel(level, romanNumerals));
        }
    }

    private static String formatLevel(int level, boolean romanNumerals) {
        return romanNumerals && level >= 1 && level < ROMAN.length ? ROMAN[level] : String.valueOf(level);
    }

    private static String shortTrapName(String fullName) {
        String name = fullName;
        if (name.toLowerCase(Locale.ROOT).endsWith(" trap")) {
            name = name.substring(0, name.length() - 5).trim();
        }
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.contains("fatigue")) return "Fatigue";
        if (lower.contains("reveal") || lower.contains("alarm")) return "Reveal";
        if (lower.contains("counter")) return "Jump";
        if (lower.contains("blind")) return "Blind";
        if (lower.startsWith("it's a trap")) return "Trap";
        return name;
    }

    public int getReinforcedArmor() {
        return reinforcedArmor;
    }

    public int getSharpSwords() {
        return sharpSwords;
    }

    public int getForgeLevel() {
        return forgeLevel;
    }

    public List<String> getActiveTraps() {
        return Collections.unmodifiableList(activeTraps);
    }
}
