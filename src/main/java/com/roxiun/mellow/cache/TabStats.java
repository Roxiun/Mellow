package com.roxiun.mellow.cache;

import com.roxiun.mellow.api.tags.TagReport;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Render-ready tab values keyed by stat ID. */
public final class TabStats {

    private final TagReport tags;
    private final String formattedNameWithRank;
    private final Map<String, String> values;

    public TabStats(TagReport tags, String formattedNameWithRank, Map<String, String> values) {
        this.tags = tags == null ? TagReport.empty() : tags;
        this.formattedNameWithRank = formattedNameWithRank;
        this.values = values == null || values.isEmpty()
            ? Collections.emptyMap()
            : Collections.unmodifiableMap(new LinkedHashMap<>(values));
    }

    public static TabStats tagsOnly(TagReport tags, String playerName) {
        return new TabStats(tags, playerName, Collections.emptyMap());
    }

    public String value(String id) {
        return values.get(id);
    }

    public TagReport getTags() {
        return tags;
    }

    public String getFormattedNameWithRank() {
        return formattedNameWithRank;
    }

    public TabStats withTags(TagReport newTags) {
        return new TabStats(newTags, formattedNameWithRank, values);
    }
}
