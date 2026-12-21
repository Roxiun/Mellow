package com.roxiun.mellow.cache;

import com.roxiun.mellow.api.tags.TagReport;
import com.roxiun.mellow.stats.GameDefinition;
import com.roxiun.mellow.stats.GameRegistry;
import com.roxiun.mellow.stats.StatScope;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public final class PlayerProfile {

    private final String uuid;
    private final String name;
    private final Map<GameDefinition<?>, Object> stats = new LinkedHashMap<>();
    private final TagReport tags;
    private final long firstLogin;

    public static PlayerProfile identity(String uuid, String name) {
        return new PlayerProfile(uuid, name, Collections.emptyMap(), TagReport.empty(), 0L);
    }

    public PlayerProfile(String uuid, String name, Map<GameDefinition<?>, ?> stats, TagReport tags) {
        this(uuid, name, stats, tags, 0L);
    }

    public PlayerProfile(
        String uuid,
        String name,
        Map<GameDefinition<?>, ?> stats,
        TagReport tags,
        long firstLogin
    ) {
        this.uuid = uuid;
        this.name = name;
        this.firstLogin = firstLogin;
        if (stats != null) {
            for (Map.Entry<GameDefinition<?>, ?> entry : stats.entrySet()) {
                GameDefinition<?> game = entry.getKey();
                this.stats.put(game, game.type().cast(entry.getValue()));
            }
        }
        this.tags = tags == null ? TagReport.empty() : tags;
    }

    public String getUuid() {
        return uuid;
    }

    public String getName() {
        return name;
    }

    public TagReport getTags() {
        return tags;
    }

    public long getFirstLogin() {
        return firstLogin;
    }

    public PlayerProfile withTags(TagReport newTags) {
        return new PlayerProfile(uuid, name, stats, newTags, firstLogin);
    }

    public <T> T getStats(GameDefinition<T> game) {
        return game.type().cast(stats.get(game));
    }

    public boolean hasStats(StatScope scope) {
        GameDefinition<?> game = GameRegistry.find(scope);
        return game != null && stats.get(game) != null;
    }

    public TabStats getTabStats(StatScope scope) {
        GameDefinition<?> game = GameRegistry.find(scope);
        return game == null ? TabStats.tagsOnly(tags, name) : tabStats(game);
    }

    private <T> TabStats tabStats(GameDefinition<T> game) {
        T value = getStats(game);
        return value == null ? TabStats.tagsOnly(tags, name) : game.tabStats(value).withTags(tags);
    }

    public String chatStats(StatScope scope) {
        GameDefinition<?> game = GameRegistry.find(scope);
        return game == null ? "" : chatStats(game);
    }

    private <T> String chatStats(GameDefinition<T> game) {
        T value = getStats(game);
        return value == null ? "" : game.chatStats(value);
    }
}
