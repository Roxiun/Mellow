package com.roxiun.mellow.feature.bedwars;
import org.junit.Test;
import static org.junit.Assert.*;
public class BedwarsSignalsTest {
    @Test public void playerChatCannotPurchaseUpgrades() {
        assertTrue(BedwarsChatSignalParser.isPurchaseMessage("You purchased Reinforced Armor IV"));
        assertTrue(BedwarsChatSignalParser.isPurchaseMessage("Teammate purchased Sharpened Swords"));
        assertTrue(BedwarsChatSignalParser.isPurchaseMessage("[MVP+] Teammate purchased Sharpened Swords"));
        assertTrue(BedwarsChatSignalParser.isTrapSignalMessage("System alert: Your trap was set off!"));
        assertFalse(BedwarsChatSignalParser.isTrapSignalMessage("Player: trap was set off!"));
        assertFalse(BedwarsChatSignalParser.isPurchaseMessage("[MVP+] Example: I purchased Reinforced Armor IV"));
        assertFalse(BedwarsChatSignalParser.isPurchaseMessage("Example: You purchased Sharpened Swords"));
    }
    @Test public void countdownIsNotLiveEvidence() {
        assertFalse(BedwarsChatSignalParser.isBedwarsStartMessage("The game starts in 1 seconds!"));
        assertTrue(BedwarsChatSignalParser.isBedwarsStartMessage("Protect your bed and destroy the enemy beds."));
        assertTrue(BedwarsChatSignalParser.isBedwarsRespawnMessage("You will respawn because you still have a bed!"));
        assertFalse(BedwarsChatSignalParser.isBedwarsStartMessage("Player: Protect your bed and destroy the enemy beds."));
    }
    @Test public void respawnPreservesPurchasedUpgrades() {
        BedwarsFeatures features = new BedwarsFeatures();
        com.roxiun.mellow.gamestate.GameSnapshot snapshot = new com.roxiun.mellow.gamestate.GameSnapshot(
            true, "mini", net.hypixel.data.type.GameType.BEDWARS, "", "", com.roxiun.mellow.gamestate.GamePhase.LIVE,
            "BED WARS", java.util.Collections.emptyList(), com.roxiun.mellow.gamestate.PartyState.empty(), 1, 1);
        features.onChat("You purchased Reinforced Armor IV", snapshot);
        assertEquals(4, features.getUpgradesService().getReinforcedArmor());
        features.onChat("You will respawn because you still have a bed!", snapshot);
        assertEquals(4, features.getUpgradesService().getReinforcedArmor());
        features.onChat("Player: I purchased Reinforced Armor IV", snapshot);
        features.reset();
        assertEquals(0, features.getUpgradesService().getReinforcedArmor());
    }

    @Test public void upgradesParseTrapsAndFormatWithAndWithoutColorCodes() {
        BedwarsUpgradesService svc = new BedwarsUpgradesService();
        svc.processPurchaseMessage("§aYou purchased §6Sharpened Swords");
        svc.processPurchaseMessage("§aTeammate purchased §6Reinforced Armor III!");
        svc.processPurchaseMessage("§aYou purchased §6Golden Forge");
        svc.processPurchaseMessage("§aYou purchased §6Counter-Offensive Trap");
        svc.processPurchaseMessage("§aYou purchased §6Blindness Trap");
        svc.processTrapTriggeredMessage("§cCounter-Offensive Trap was set off!");

        assertEquals(1, svc.getSharpSwords());
        assertEquals(3, svc.getReinforcedArmor());
        assertEquals(2, svc.getForgeLevel());
        assertEquals(java.util.Collections.singletonList("Blindness Trap"), svc.getActiveTraps());

        java.util.List<String> plain = svc.getDisplayLines(true, false, "", "");
        assertTrue(plain.contains("Upgrades:"));
        assertTrue(plain.contains("Sharp"));
        assertTrue(plain.contains("Prot 3"));
        assertTrue(plain.contains("Golden Forge"));
        assertTrue(plain.contains("Blind"));

        java.util.List<String> colored = svc.getDisplayLines(false, true, "§5", "§f");
        assertTrue(colored.contains("§5§lUpgrades:"));
        assertTrue(colored.contains("§fReinforced Armor §7III"));
    }

    @Test public void timerTracksEightAndFourTeamSpawnsAcrossTiers() {
        BedwarsTimerService timer = new BedwarsTimerService();
        com.roxiun.mellow.gamestate.GameSnapshot eightTeam = new com.roxiun.mellow.gamestate.GameSnapshot(
            true, "mini", net.hypixel.data.type.GameType.BEDWARS, "BEDWARS_EIGHT_ONE", "Airshow",
            com.roxiun.mellow.gamestate.GamePhase.LIVE, "BED WARS",
            java.util.Arrays.asList("Diamond II in 4:59"),
            com.roxiun.mellow.gamestate.PartyState.empty(), 1, 1);
        timer.update(eightTeam);
        BedwarsTimerService.State state = timer.getState();
        // elapsed = 360 - 299 + 1 = 62s -> emerald first spawn 31s (count 1, next 31+65-62=34s); diamond 1,31,61 (count 3, next 91-62=29s)
        assertEquals(1, state.emeraldCount);
        assertEquals(34, state.emeraldNext);
        assertEquals(3, state.diamondCount);
        assertEquals(29, state.diamondNext);
    }
}
