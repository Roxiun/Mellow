package com.roxiun.mellow.feature.bedwars;

import com.roxiun.mellow.gamestate.GameSnapshot;

public final class BedwarsFeatures {

    private final BedwarsTimerService timerService = new BedwarsTimerService();
    private final BedwarsUpgradesService upgradesService = new BedwarsUpgradesService();

    public void onTick(GameSnapshot snapshot) {
        timerService.update(snapshot);
        if (!snapshot.isInBedwarsSession()) {
            upgradesService.reset();
        }
    }

    public void onChat(String message, GameSnapshot snapshot) {
        if (BedwarsChatSignalParser.isBedwarsStartMessage(message)
            || BedwarsChatSignalParser.isPregameCountdownMessage(message)) {
            upgradesService.reset();
        }
        if (!snapshot.isInBedwarsSession()) {
            return;
        }
        if (BedwarsChatSignalParser.isPurchaseMessage(message)) {
            upgradesService.processPurchaseMessage(message);
        } else if (BedwarsChatSignalParser.isTrapSignalMessage(message)) {
            upgradesService.processTrapTriggeredMessage(message);
        }
    }

    public void reset() {
        timerService.reset();
        upgradesService.reset();
    }

    public BedwarsTimerService.State getTimerState() {
        return timerService.getState();
    }

    public BedwarsUpgradesService getUpgradesService() {
        return upgradesService;
    }
}
