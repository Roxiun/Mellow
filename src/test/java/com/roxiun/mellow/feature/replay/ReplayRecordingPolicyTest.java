package com.roxiun.mellow.feature.replay;

import static org.junit.Assert.*;

import com.roxiun.mellow.gamestate.GamePhase;
import com.roxiun.mellow.gamestate.GameSnapshot;
import com.roxiun.mellow.gamestate.PartyState;
import java.util.Collections;
import net.hypixel.data.type.GameType;
import org.junit.Test;

public class ReplayRecordingPolicyTest {

    @Test
    public void buffersOnlyBedwarsOrBrieflyUnknownTransitions() {
        assertTrue(ReplayManager.shouldBuffer(bedwars(false, true), 0, 100));
        assertTrue(ReplayManager.shouldBuffer(bedwars(false, false), 0, 100));
        assertFalse(ReplayManager.shouldBuffer(bedwars(true, false), 200, 100));
        assertFalse(ReplayManager.shouldBuffer(otherGame(), 200, 100));
        assertFalse(ReplayManager.shouldBuffer(
            new GameSnapshot(true, "mini123A", null, "mode", "map", GamePhase.LOBBY, "Title", Collections.emptyList(), PartyState.empty(), 1L, 1L),
            200, 100
        ));
        assertTrue(ReplayManager.shouldBuffer(GameSnapshot.empty(), 200, 100));
        assertFalse(ReplayManager.shouldBuffer(GameSnapshot.empty(), 200, 200));
        assertFalse(ReplayManager.shouldBuffer(GameSnapshot.empty(), 0, 100));
    }

    @Test
    public void recordsOnlyLiveBedwarsMatches() {
        assertTrue(ReplayManager.isRecordableMatch(bedwars(false, false)));
        assertFalse(ReplayManager.isRecordableMatch(bedwars(false, true)));
        assertFalse(ReplayManager.isRecordableMatch(bedwars(true, false)));
        assertFalse(ReplayManager.isRecordableMatch(otherGame()));
        assertFalse(ReplayManager.isRecordableMatch(null));
    }

    private static GameSnapshot bedwars(boolean lobby, boolean pregame) {
        return new GameSnapshot(
            true, "mini123A", GameType.BEDWARS, "BEDWARS_TWO_FOUR", "Picnic",
            lobby ? GamePhase.LOBBY : pregame ? GamePhase.PREGAME : GamePhase.LIVE,
            "Bed Wars", Collections.singletonList(pregame ? "Players: 8/8" : "Diamond II in 5:00"),
            PartyState.empty(), 1L, 1L
        );
    }

    private static GameSnapshot otherGame() {
        return new GameSnapshot(
            true, "sw123A", GameType.SKYWARS, "Solo", "Shire", GamePhase.LIVE,
            "SkyWars", Collections.singletonList("Players left: 12"), PartyState.empty(), 1L, 1L
        );
    }
}
