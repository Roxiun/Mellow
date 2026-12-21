package com.roxiun.mellow.feature.bedwars;

import com.roxiun.mellow.gamestate.GameSnapshot;
import com.roxiun.mellow.gamestate.ScoreboardObservation;
import java.util.List;
import java.util.Locale;

/** Computes BedWars diamond and emerald generator spawn counts and countdowns from sidebar stage state. */
public final class BedwarsTimerService {

    public static final class State {
        public static final State EMPTY = new State(0, 0, 0, 0);

        public final int emeraldCount;
        public final int emeraldNext;
        public final int diamondCount;
        public final int diamondNext;

        public State(int emeraldCount, int emeraldNext, int diamondCount, int diamondNext) {
            this.emeraldCount = emeraldCount;
            this.emeraldNext = emeraldNext;
            this.diamondCount = diamondCount;
            this.diamondNext = diamondNext;
        }

        public String getEmeraldDisplayText() {
            return "§2(§f" + emeraldCount + "§2): §7" + Math.max(0, emeraldNext) + "s";
        }

        public String getDiamondDisplayText() {
            return "§b(§f" + diamondCount + "§b): §7" + Math.max(0, diamondNext) + "s";
        }
    }

    private static final int[] EMERALD_UPGRADES = { 12 * 60, 24 * 60 };
    private static final int[] DIAMOND_UPGRADES = { 6 * 60, 18 * 60 };
    private static final int[] EMERALD_EIGHT_INTERVALS = { 65, 50, 35 };
    private static final int[] EMERALD_FOUR_INTERVALS = { 55, 40, 27 };
    private static final int[] DIAMOND_INTERVALS = { 30, 23, 12 };

    private GameSnapshot lastSnapshot;
    private State state = State.EMPTY;

    public State getState() {
        return state;
    }

    public void reset() {
        state = State.EMPTY;
        lastSnapshot = null;
    }

    public void update(GameSnapshot snapshot) {
        if (snapshot == null || !snapshot.isInBedwarsSession()) {
            reset();
            return;
        }
        if (lastSnapshot == snapshot) {
            return;
        }
        lastSnapshot = snapshot;

        ScoreboardObservation stage = snapshot.getObservation();
        if (stage.stageSeconds < 0) {
            return;
        }

        int elapsed = stage.stageSeconds - stage.stageRemaining + 1;
        int[] emeraldIntervals = isEightTeamMode(snapshot.getMode(), snapshot.getScoreboardLines())
            ? EMERALD_EIGHT_INTERVALS
            : EMERALD_FOUR_INTERVALS;

        long emerald = calculateSpawns(elapsed, 31, EMERALD_UPGRADES, emeraldIntervals);
        long diamond = calculateSpawns(elapsed, 1, DIAMOND_UPGRADES, DIAMOND_INTERVALS);
        state = new State(
            (int) (emerald >>> 32),
            (int) emerald,
            (int) (diamond >>> 32),
            (int) diamond
        );
    }

    private static boolean isEightTeamMode(String locationMode, List<String> lines) {
        if (locationMode != null) {
            String upper = locationMode.toUpperCase(Locale.ROOT);
            if (upper.contains("_EIGHT_")) return true;
            if (upper.contains("_FOUR_")) return false;
        }
        for (String line : lines) {
            if (line.contains("Pink:")) {
                return true;
            }
        }
        return false;
    }

    /** Packs (count << 32) | (nextSeconds & 0xFFFFFFFFL) to avoid intermediate allocations. */
    private static long calculateSpawns(int elapsedTime, int firstSpawn, int[] upgrades, int[] intervals) {
        if (elapsedTime < firstSpawn) {
            return firstSpawn - elapsedTime;
        }
        int count = 1;
        int lastSpawn = firstSpawn;
        int upgradeIndex = 0;
        int nextUpgrade = upgrades[0];

        while (true) {
            int tier = lastSpawn >= upgrades[1] ? 2 : (lastSpawn >= upgrades[0] ? 1 : 0);
            int nextSpawn = lastSpawn + intervals[tier];
            if (nextUpgrade <= elapsedTime && nextUpgrade < nextSpawn) {
                count++;
                lastSpawn = nextUpgrade;
                upgradeIndex++;
                nextUpgrade = upgradeIndex < upgrades.length ? upgrades[upgradeIndex] : Integer.MAX_VALUE;
                continue;
            }
            if (nextSpawn > elapsedTime) {
                int next = Math.max(1, nextSpawn - elapsedTime);
                return (((long) count) << 32) | (next & 0xFFFFFFFFL);
            }
            count++;
            lastSpawn = nextSpawn;
        }
    }
}
