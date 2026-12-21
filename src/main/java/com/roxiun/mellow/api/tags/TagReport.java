package com.roxiun.mellow.api.tags;

import com.roxiun.mellow.util.FormattingUtils;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Immutable per-source tag outcomes: an unavailable provider is never an empty successful lookup. */
public final class TagReport {

    public static final TagReport EMPTY = new TagReport(Collections.emptyList(), Collections.emptyMap());

    private final List<PlayerTag> tags;
    private final Map<String, String> failures;

    public TagReport(List<PlayerTag> tags, Map<String, String> failures) {
        this.tags = tags == null || tags.isEmpty()
            ? Collections.emptyList()
            : Collections.unmodifiableList(new ArrayList<>(tags));
        this.failures = failures == null || failures.isEmpty()
            ? Collections.emptyMap()
            : Collections.unmodifiableMap(new LinkedHashMap<>(failures));
    }

    public static TagReport empty() {
        return EMPTY;
    }

    public TagReport withTags(List<PlayerTag> additional) {
        if (additional == null || additional.isEmpty()) {
            return this;
        }
        List<PlayerTag> combined = new ArrayList<>(tags.size() + additional.size());
        combined.addAll(tags);
        combined.addAll(additional);
        return new TagReport(combined, failures);
    }

    public List<PlayerTag> getTags() {
        return tags;
    }

    public Map<String, String> getFailures() {
        return failures;
    }

    public List<PlayerTag> from(String source) {
        if (tags.isEmpty() || source == null) {
            return Collections.emptyList();
        }
        List<PlayerTag> result = new ArrayList<>();
        for (PlayerTag tag : tags) {
            if (source.equals(tag.getSource())) {
                result.add(tag);
            }
        }
        return Collections.unmodifiableList(result);
    }

    public boolean has(String source) {
        if (source == null) {
            return false;
        }
        for (PlayerTag tag : tags) {
            if (source.equals(tag.getSource())) {
                return true;
            }
        }
        return false;
    }

    public String text(String source) {
        StringBuilder out = new StringBuilder();
        for (PlayerTag tag : tags) {
            if (source.equals(tag.getSource())) {
                if (out.length() > 0) {
                    out.append(", ");
                }
                out.append(tag.getText());
            }
        }
        return out.toString();
    }

    /** Retains previously known tags only for sources that failed this refresh. */
    public TagReport retainFailedSources(TagReport previous) {
        if (previous == null || previous.tags.isEmpty() || failures.isEmpty()) {
            return this;
        }
        List<PlayerTag> combined = new ArrayList<>(tags);
        boolean added = false;
        for (PlayerTag tag : previous.tags) {
            if (failures.containsKey(tag.getSource()) || failures.containsKey("Tags")) {
                combined.add(tag);
                added = true;
            }
        }
        return added ? new TagReport(combined, failures) : this;
    }

    public List<String> messages() {
        return messages(false);
    }

    /** Commands may display one line per provider or one line per tag. */
    public List<String> messages(boolean groupBySource) {
        List<String> lines = new ArrayList<>();
        Set<String> sources = new LinkedHashSet<>();
        for (PlayerTag tag : tags) {
            sources.add(tag.getSource());
        }
        for (String source : sources) {
            if (groupBySource) {
                lines.add(FormattingUtils.formatTagSource(source, true) + ": " + text(source));
                continue;
            }
            boolean first = true;
            for (PlayerTag tag : from(source)) {
                lines.add((first ? FormattingUtils.formatTagSource(source, true) + ": " : "") + tag.getText());
                first = false;
            }
        }
        for (Map.Entry<String, String> failure : failures.entrySet()) {
            lines.add("§e" + failure.getKey() + " unavailable: " + failure.getValue());
        }
        return lines;
    }
}
