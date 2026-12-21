package com.roxiun.mellow.feature.stats.tab;

import com.roxiun.mellow.config.MellowOneConfig;
import com.roxiun.mellow.stats.GameDefinition;
import com.roxiun.mellow.stats.GameRegistry;
import com.roxiun.mellow.stats.StatDefinition;
import com.roxiun.mellow.stats.StatScope;
import java.util.ArrayList;
import java.util.List;

/** Resolves configured tab stat columns and metadata for each game scope. */
public final class ExtendedTabStatsColumns {

    public static final int COLUMN_GAP = 4;

    private ExtendedTabStatsColumns() {}

    public static int[] getConfiguredStatsForScope(StatScope scope, MellowOneConfig config) {
        GameDefinition<?> game = GameRegistry.find(scope);
        if (game == null) {
            return new int[0];
        }
        if (config == null) {
            return scope == StatScope.BUILD_BATTLE
                || scope == StatScope.TNT_RUN
                || scope == StatScope.TNT_TAG
                || scope == StatScope.BOW_SPLEEF
                || scope == StatScope.MURDER_MYSTERY
                ? game.defaultColumns()
                : new int[0];
        }
        return config.getConfiguredStats(scope);
    }

    public static List<Integer> getConfiguredColumns(StatScope scope, MellowOneConfig config) {
        List<Integer> result = new ArrayList<>();
        for (int column : getConfiguredStatsForScope(scope, config)) {
            if (isSupportedColumn(scope, column)) {
                result.add(column);
            }
        }
        return result;
    }

    public static StatDefinition definition(StatScope scope, int column) {
        GameDefinition<?> game = GameRegistry.find(scope);
        return game == null ? null : game.column(column);
    }

    public static boolean isSupportedColumn(StatScope scope, int column) {
        StatDefinition stat = definition(scope, column);
        return stat != null && stat.style() != StatDefinition.Style.NONE;
    }

    public static boolean hasStyle(StatScope scope, int column, StatDefinition.Style style) {
        StatDefinition stat = definition(scope, column);
        return stat != null && stat.style() == style;
    }
}
