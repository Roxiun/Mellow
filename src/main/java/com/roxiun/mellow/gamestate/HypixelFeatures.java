package com.roxiun.mellow.gamestate;

import com.roxiun.mellow.feature.bedwars.BedwarsFeatures;
import java.util.List;
import java.util.function.Consumer;
import net.hypixel.data.type.GameType;

public final class HypixelFeatures {

    private static final HypixelFeatures INSTANCE = new HypixelFeatures();

    private final GameStateManager gameStateManager = new GameStateManager();
    private final BedwarsFeatures bedwarsFeatures = new BedwarsFeatures();
    private volatile boolean initialized;

    private HypixelFeatures() {}

    public static HypixelFeatures getInstance() {
        return INSTANCE;
    }

    public void initialize() {
        if (initialized) {
            return;
        }
        synchronized (this) {
            if (initialized) {
                return;
            }
            gameStateManager.initialize();
            initialized = true;
        }
    }

    public void onClientTick() {
        initialize();
        gameStateManager.onClientTick();
        bedwarsFeatures.onTick(gameStateManager.getSnapshot());
    }

    public void onChat(String message) {
        gameStateManager.onChat(message);
        bedwarsFeatures.onChat(message, gameStateManager.getSnapshot());
    }

    public void onWorldChange() {
        gameStateManager.onWorldChange();
        bedwarsFeatures.reset();
    }

    public void onDisconnect() {
        gameStateManager.onDisconnect();
        bedwarsFeatures.reset();
    }

    public GameSnapshot getGameSnapshot() {
        return gameStateManager.getSnapshot();
    }

    public void addGameStateListener(Consumer<GameSnapshot> listener) {
        gameStateManager.addListener(listener);
    }

    public PartyState getPartyState() {
        return gameStateManager.getSnapshot().getPartyState();
    }

    public boolean isInBedwarsMatch() {
        return gameStateManager.getSnapshot().isInBedwarsMatch();
    }

    public boolean isInBedwarsSession() {
        return gameStateManager.getSnapshot().isInBedwarsSession();
    }

    public boolean isInPregameLobby() {
        GameSnapshot snapshot = gameStateManager.getSnapshot();
        return snapshot.getGameType() == GameType.BEDWARS && snapshot.isPregame();
    }

    public String getEmeraldCounterText() {
        return bedwarsFeatures.getTimerState().getEmeraldDisplayText();
    }

    public String getDiamondCounterText() {
        return bedwarsFeatures.getTimerState().getDiamondDisplayText();
    }

    public int getEmeraldCounterTime() {
        return bedwarsFeatures.getTimerState().emeraldNext;
    }

    public int getEmeraldSpawnCount() {
        return bedwarsFeatures.getTimerState().emeraldCount;
    }

    public int getDiamondCounterTime() {
        return bedwarsFeatures.getTimerState().diamondNext;
    }

    public int getDiamondSpawnCount() {
        return bedwarsFeatures.getTimerState().diamondCount;
    }

    public List<String> getBedwarsUpgradesDisplayLines(
        boolean useShortNames,
        boolean useRomanNumerals,
        String headingPrefix,
        String textPrefix
    ) {
        return bedwarsFeatures
            .getUpgradesService()
            .getDisplayLines(useShortNames, useRomanNumerals, headingPrefix, textPrefix);
    }
}
