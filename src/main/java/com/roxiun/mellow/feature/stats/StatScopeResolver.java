package com.roxiun.mellow.feature.stats;

import com.roxiun.mellow.gamestate.GameSnapshot;
import com.roxiun.mellow.stats.StatScope;

public final class StatScopeResolver {

    private StatScopeResolver() {}

    public static StatScope resolveSupportedScope(GameSnapshot snapshot) {
        if (snapshot == null || !snapshot.isOnHypixel()) {
            return null;
        }
        return snapshot.getStatsGame() == null ? null : snapshot.getStatsGame().scope();
    }

    public static boolean isSupportedStatsSession(GameSnapshot snapshot) {
        if (snapshot == null || !snapshot.isOnHypixel()) {
            return false;
        }
        StatScope scope = resolveSupportedScope(snapshot);
        if (snapshot.isReplay()) {
            return scope != null;
        }
        return scope != null && !snapshot.isLobby() && (scope == StatScope.BEDWARS
            ? snapshot.isInBedwarsMatch()
            : snapshot.getServerName() != null && !snapshot.getServerName().isEmpty());
    }
}
