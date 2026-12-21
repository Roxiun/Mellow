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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.LongSupplier;

/** Coral (Urchin v3) tag provider supporting single and 100-player batch lookups. */
public class CoralApi extends TagProvider {

    private static final String SINGLE_ENDPOINT = "https://api.urchin.gg/v3/player/tags";
    private static final String BATCH_ENDPOINT = "https://api.urchin.gg/v3/players";

    public CoralApi() {
        this(MellowHttp.shared(), System::currentTimeMillis);
    }

    CoralApi(MellowHttp http, LongSupplier clock) {
        super("Coral", http, clock);
    }

    public List<PlayerTag> fetchTags(String uuid, String playerName, String coralKey) throws IOException {
        String apiKey = normalizeApiKey(coralKey);
        if (apiKey.isEmpty()) {
            throw new IOException("A Coral API key is required.");
        }
        String identifier = selectIdentifier(uuid, playerName);
        if (identifier.isEmpty()) {
            throw new IOException("A player UUID or username is required.");
        }
        return fetchCachedSingle(identifier + "|" + apiKey, () -> {
            String url = SINGLE_ENDPOINT + "?player=" + MellowHttp.urlEncode(identifier);
            String payload = requestJson(url, apiKey, null);
            return parseSingleResponse(payload);
        });
    }

    public Map<String, ProviderResult<List<PlayerTag>>> fetchBatch(Set<String> uuids, String key) {
        String apiKey = normalizeApiKey(key);
        if (apiKey.isEmpty()) {
            return allFailed(uuids, "A Coral API key is required.");
        }
        return fetchCachedBatch(uuids, apiKey, missing -> {
            if (missing.size() > 100) {
                throw new IOException("Batch exceeds 100 players");
            }
            JsonArray array = new JsonArray();
            for (String id : missing) {
                array.add(new JsonPrimitive(id));
            }
            JsonObject body = new JsonObject();
            body.add("uuids", array);
            String payload = requestJson(BATCH_ENDPOINT, apiKey, body.toString());
            try {
                JsonObject response = MellowHttp.parseJsonObject(payload);
                JsonObject players = response.getAsJsonObject("players");
                if (players == null) {
                    throw new IOException("Missing players");
                }
                Map<String, List<PlayerTag>> parsed = new LinkedHashMap<>();
                for (Map.Entry<String, JsonElement> entry : players.entrySet()) {
                    if (!entry.getValue().isJsonArray()) {
                        throw new IOException("Coral batch entry did not contain tags.");
                    }
                    parsed.put(
                        UUIDUtils.normalizeIdentifier(entry.getKey()),
                        parseTagArray(entry.getValue().getAsJsonArray())
                    );
                }
                return parsed;
            } catch (IOException e) {
                throw e;
            } catch (RuntimeException error) {
                throw new IOException("Malformed Coral batch response", error);
            }
        });
    }

    private List<PlayerTag> parseSingleResponse(String payload) throws IOException {
        try {
            JsonObject json = MellowHttp.parseJsonObject(payload);
            JsonArray tagsArray = json.getAsJsonArray("tags");
            if (tagsArray == null) {
                throw new IOException("Coral response did not contain tags.");
            }
            return parseTagArray(tagsArray);
        } catch (IOException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new IOException("Unable to parse Coral tag response.", e);
        }
    }

    private List<PlayerTag> parseTagArray(JsonArray tagsArray) {
        List<PlayerTag> tags = new ArrayList<>(tagsArray.size());
        for (JsonElement element : tagsArray) {
            JsonObject obj = element.getAsJsonObject();
            String type = obj.get("tag_type").getAsString();
            String reason = JsonStats.getString(obj, "reason", "");
            tags.add(new PlayerTag("Coral", type, formatText(type, reason), formatIcon(type), true));
        }
        return tags;
    }

    public static String formatText(String type, String reason) {
        if (type == null || type.isEmpty()) {
            return "";
        }
        String displayReason = reason != null && !reason.isEmpty() ? reason : "No reason provided";
        String formattedType;
        switch (type.toLowerCase(Locale.ROOT)) {
            case "sniper": formattedType = "§4§lSniper"; break;
            case "blatant_cheater": formattedType = "§4§lBlatant Cheater"; break;
            case "closet_cheater": formattedType = "§e§lCloset Cheater"; break;
            case "confirmed_cheater": formattedType = "§4§lConfirmed Cheater"; break;
            case "replays_needed": formattedType = "§7§lReplays Needed"; break;
            case "caution": formattedType = "§e§lCaution"; break;
            case "possible_sniper": formattedType = "§e§lPossible Sniper"; break;
            case "legit_sniper": formattedType = "§e§lLegit Sniper"; break;
            case "account": formattedType = "§e§lAccount"; break;
            case "info": formattedType = "§f§lInfo"; break;
            default: formattedType = type; break;
        }
        return formattedType + " §7(" + displayReason + ")";
    }

    public static String formatIcon(String type) {
        if (type == null) {
            return "";
        }
        switch (type.toLowerCase(Locale.ROOT)) {
            case "sniper": return FormattingUtils.formatTagBadge("S", "§4");
            case "blatant_cheater": return FormattingUtils.formatTagBadge("BC", "§4");
            case "closet_cheater": return FormattingUtils.formatTagBadge("CC", "§6");
            case "confirmed_cheater": return FormattingUtils.formatTagBadge("CC", "§c");
            case "replays_needed": return FormattingUtils.formatTagBadge("RN", "§7");
            case "possible_sniper": return FormattingUtils.formatTagBadge("PS", "§e");
            case "legit_sniper": return FormattingUtils.formatTagBadge("LS", "§3");
            case "caution": return FormattingUtils.formatTagBadge("C", "§e");
            default: return "";
        }
    }
}
