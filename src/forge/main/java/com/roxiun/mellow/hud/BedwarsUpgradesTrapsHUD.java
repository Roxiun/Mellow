package com.roxiun.mellow.hud;

import cc.polyfrost.oneconfig.config.annotations.Dropdown;
import cc.polyfrost.oneconfig.config.annotations.Switch;
import cc.polyfrost.oneconfig.config.core.OneColor;
import cc.polyfrost.oneconfig.hud.TextHud;
import com.roxiun.mellow.gamestate.HypixelFeatures;
import com.roxiun.mellow.util.MinecraftColor;
import java.util.List;

public class BedwarsUpgradesTrapsHUD extends TextHud {

    @Switch(name = "Short Names", description = "Use short names (Sharp, Prot, FF, Haste, etc.)")
    public boolean shortNames = false;

    @Switch(name = "Roman Numerals", description = "Use Roman numerals (I, II, III, IV) instead of numbers")
    public boolean romanNumerals = true;

    @Dropdown(
        name = "Heading Color",
        description = "Color for section headings (Upgrades/Traps)",
        options = {
            "Black", "Dark Blue", "Dark Green", "Dark Aqua", "Dark Red", "Dark Purple", "Gold", "Gray",
            "Dark Gray", "Blue", "Green", "Aqua", "Red", "Light Purple", "Yellow", "White"
        }
    )
    public int headingColorIndex = 5;

    @Dropdown(
        name = "Text Color",
        description = "Color for upgrade and trap names",
        options = {
            "Black", "Dark Blue", "Dark Green", "Dark Aqua", "Dark Red", "Dark Purple", "Gold", "Gray",
            "Dark Gray", "Blue", "Green", "Aqua", "Red", "Light Purple", "Yellow", "White"
        }
    )
    public int textColorIndex = 15;

    public BedwarsUpgradesTrapsHUD() {
        super(
            true,
            5,
            65,
            1,
            false,
            false,
            0,
            0,
            0,
            new OneColor(0, 0, 0, 0),
            false,
            0,
            new OneColor(0, 0, 0, 0)
        );
        textType = 1;
    }

    @Override
    public boolean shouldShow() {
        return super.shouldShow() && HypixelFeatures.getInstance().isInBedwarsMatch();
    }

    @Override
    protected void getLines(List<String> lines, boolean example) {
        if (example) {
            lines.add("§d§lUpgrades:");
            lines.add("§fSharpened Swords §7II");
            lines.add("§fReinforced Armor §7III");
            lines.add("§fHeal Pool");
            lines.add("");
            lines.add("§d§lTraps:");
            lines.add("§fCounter-Offensive Trap");
            lines.add("§fBlindness Trap");
            return;
        }
        lines.clear();
        String headingCode = MinecraftColor.fromIndex(headingColorIndex).getColorCode();
        String textCode = MinecraftColor.fromIndex(textColorIndex).getColorCode();
        lines.addAll(
            HypixelFeatures.getInstance().getBedwarsUpgradesDisplayLines(
                shortNames,
                romanNumerals,
                headingCode,
                textCode
            )
        );
    }
}
