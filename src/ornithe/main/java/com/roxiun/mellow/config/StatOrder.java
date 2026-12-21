package com.roxiun.mellow.config;

import com.roxiun.mellow.stats.GameRegistry;
import java.util.Arrays;
import java.util.concurrent.ConcurrentHashMap;

/** Maps configured stat names to renderer column indices with per-scope caching. */
public final class StatOrder {

    private static final int[] EMPTY = new int[0];
    private static final ConcurrentHashMap<String[], CachedOrder> CACHE = new ConcurrentHashMap<>();

    public static final String[] BEDWARS = GameRegistry.BEDWARS.columnOptions();
    public static final String[] SKYWARS = GameRegistry.SKYWARS.columnOptions();
    public static final String[] DUELS = GameRegistry.DUELS.columnOptions();
    public static final String[] BUILD_BATTLE = GameRegistry.BUILD_BATTLE.columnOptions();
    public static final String[] TNT_RUN = GameRegistry.TNT_RUN.columnOptions();
    public static final String[] TNT_TAG = GameRegistry.TNT_TAG.columnOptions();
    public static final String[] BOW_SPLEEF = GameRegistry.BOW_SPLEEF.columnOptions();
    public static final String[] MURDER_MYSTERY = GameRegistry.MURDER_MYSTERY.columnOptions();

    private StatOrder() {}

    public static int[] toColumns(String[] options, String[] selected) {
        if (options == null || selected == null || selected.length == 0) {
            return EMPTY;
        }
        CachedOrder cached = CACHE.get(options);
        if (cached != null && Arrays.equals(cached.selected, selected)) {
            return cached.columns;
        }

        boolean[] seen = new boolean[options.length];
        int[] buffer = new int[Math.min(selected.length, options.length)];
        int count = 0;
        for (String name : selected) {
            if (name == null || "None".equals(name)) {
                continue;
            }
            int idx = indexOf(options, name);
            if (idx >= 0 && !seen[idx]) {
                seen[idx] = true;
                buffer[count++] = idx;
            }
        }
        int[] result = count == buffer.length ? buffer : Arrays.copyOf(buffer, count);
        if (CACHE.size() < 64) {
            CACHE.put(options, new CachedOrder(selected.clone(), result));
        }
        return result;
    }

    private static int indexOf(String[] options, String target) {
        for (int i = 0; i < options.length; i++) {
            if (target.equals(options[i])) {
                return i;
            }
        }
        return -1;
    }

    private static final class CachedOrder {
        final String[] selected;
        final int[] columns;

        CachedOrder(String[] selected, int[] columns) {
            this.selected = selected;
            this.columns = columns;
        }
    }
}
