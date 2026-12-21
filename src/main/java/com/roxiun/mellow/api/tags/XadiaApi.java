package com.roxiun.mellow.api.tags;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.roxiun.mellow.api.ProviderResult;
import com.roxiun.mellow.net.MellowHttp;
import com.roxiun.mellow.stats.JsonStats;
import com.roxiun.mellow.util.FormattingUtils;
import com.roxiun.mellow.util.UUIDUtils;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.LongSupplier;

/** Xadia v1 tag provider supporting verified/unverified tags and 100-player batches. */
public class XadiaApi extends TagProvider {

    private static final String ENDPOINT = "https://xadia.club/v1/players";

    public XadiaApi() {
        this(MellowHttp.shared(), System::currentTimeMillis);
    }

    XadiaApi(MellowHttp http, LongSupplier clock) {
        super("Xadia", http, clock);
    }

    public List<PlayerTag> fetchTags(
        String uuid,
        String playerName,
        String xadiaKey,
        boolean verifiedOnly
    ) throws IOException {
        String apiKey = normalizeApiKey(xadiaKey);
        if (apiKey.isEmpty()) {
            throw new IOException("A Xadia API key is required.");
        }
        String identifier = selectIdentifier(uuid, playerName);
        if (identifier.isEmpty()) {
            throw new IOException("A player UUID or username is required.");
        }
        String cacheKey = identifier + "|" + apiKey + "|" + verifiedOnly;
        return fetchCachedSingle(cacheKey, () -> {
            JsonArray players = new JsonArray();
            players.add(new JsonPrimitive(identifier));
            JsonObject body = new JsonObject();
            body.add("players", players);
            body.addProperty("verified_only", verifiedOnly);
            String payload = requestJson(ENDPOINT, apiKey, body.toString());
            return parseSingleResponse(payload);
        });
    }

    public Map<String, ProviderResult<List<PlayerTag>>> fetchBatch(
        Set<String> uuids,
        String key,
        boolean verifiedOnly
    ) {
        String apiKey = normalizeApiKey(key);
        if (apiKey.isEmpty()) {
            return allFailed(uuids, "A Xadia API key is required.");
        }
        return fetchCachedBatch(uuids, apiKey + "|" + verifiedOnly, missing -> {
            if (missing.size() > 100) {
                throw new IOException("Batch exceeds 100 players");
            }
            JsonArray array = new JsonArray();
            for (String id : missing) {
                array.add(new JsonPrimitive(id));
            }
            JsonObject body = new JsonObject();
            body.add("players", array);
            body.addProperty("verified_only", verifiedOnly);
            String payload = requestJson(ENDPOINT, apiKey, body.toString());
            try {
                JsonObject response = MellowHttp.parseJsonObject(payload);
                JsonArray results = response.getAsJsonArray("results");
                if (results == null) {
                    throw new IOException("Missing results");
                }
                Map<String, List<PlayerTag>> parsed = new LinkedHashMap<>();
                for (JsonElement element : results) {
                    JsonObject player = element.getAsJsonObject();
                    String id = UUIDUtils.normalizeIdentifier(player.get("query").getAsString());
                    parsed.put(id, parsePlayerObject(player));
                }
                return parsed;
            } catch (IOException e) {
                throw e;
            } catch (RuntimeException error) {
                throw new IOException("Malformed Xadia batch response", error);
            }
        });
    }

    private List<PlayerTag> parseSingleResponse(String payload) throws IOException {
        try {
            JsonObject json = MellowHttp.parseJsonObject(payload);
            JsonArray results = json.getAsJsonArray("results");
            if (results == null || results.size() != 1) {
                throw new IOException("Xadia response did not contain the requested player.");
            }
            return parsePlayerObject(results.get(0).getAsJsonObject());
        } catch (IOException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new IOException("Unable to parse Xadia tag response.", e);
        }
    }

    private List<PlayerTag> parsePlayerObject(JsonObject player) throws IOException {
        if (!player.get("found").getAsBoolean()) {
            return Collections.emptyList();
        }
        JsonArray tagsArray = player.getAsJsonArray("tags");
        if (tagsArray == null) {
            throw new IOException("Xadia response did not contain tags.");
        }
        List<PlayerTag> tags = new ArrayList<>(tagsArray.size());
        for (JsonElement element : tagsArray) {
            JsonObject tag = element.getAsJsonObject();
            String type = tag.get("type").getAsString();
            String label = tag.get("label").getAsString();
            String reason = JsonStats.getString(tag, "reason", "");
            JsonElement verifiedEl = tag.get("verified");
            Boolean verified = verifiedEl == null || verifiedEl.isJsonNull()
                ? null
                : verifiedEl.getAsBoolean();
            tags.add(
                new PlayerTag(
                    "Xadia",
                    type,
                    formatText(type, label, reason, verified),
                    formatIcon(type, label),
                    true
                )
            );
        }
        return tags;
    }

    public static String formatText(String type, String label, String reason, Boolean verified) {
        String displayLabel = "possibly_cheating".equals(type) ? "Risky" : label;
        StringBuilder text = new StringBuilder(FormattingUtils.formatTagLabel(displayLabel, colorForType(type)));
        if (Boolean.FALSE.equals(verified)) {
            text.append(" §e[Unverified]");
        } else if (Boolean.TRUE.equals(verified)) {
            text.append(" §a[Verified]");
        }
        if (reason != null && !reason.trim().isEmpty()) {
            text.append(" §7(").append(reason).append(')');
        }
        return text.toString();
    }

    public static String formatIcon(String type, String label) {
        String icon;
        switch (type == null ? "" : type) {
            case "hacker": icon = "H"; break;
            case "sniper": icon = "S"; break;
            case "caution": icon = "C"; break;
            case "possibly_cheating": icon = "R"; break;
            case "legit_sniper": icon = "LS"; break;
            case "alt": icon = "A"; break;
            default: icon = label; break;
        }
        return FormattingUtils.formatTagBadge(icon, colorForType(type));
    }

    private static String colorForType(String type) {
        if (type == null) {
            return "§d";
        }
        switch (type) {
            case "hacker": return "§c";
            case "sniper": return "§4";
            case "legit_sniper": return "§3";
            case "alt": return "§d";
            case "caution": return "§e";
            case "possibly_cheating": return "§6";
            default: return "§d";
        }
    }
}
