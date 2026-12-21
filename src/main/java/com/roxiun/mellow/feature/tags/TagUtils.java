package com.roxiun.mellow.feature.tags;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.roxiun.mellow.net.MellowHttp;
import com.roxiun.mellow.net.RequestCache;
import com.roxiun.mellow.util.UUIDUtils;
import com.roxiun.mellow.lists.PlayerListStore;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;
import net.minecraft.util.EnumChatFormatting;

/** Builds heuristic BedWars chat tags (blacklist, alt-like name, default skin, new login, etc.). */
public class TagUtils {

    private static final long SKIN_CACHE_TTL_MS = 300_000L;
    private static final long ONE_DAY_MS = 24L * 60L * 60L * 1000L;
    private static final Pattern FOUR_DIGITS = Pattern.compile("\\d.*\\d.*\\d.*\\d");
    private static final String[] SUSPICIOUS_KEYWORDS = {
        "msmc", "kikin", "g0ld", "fxrina_", "mal_", "fer_", "ly_", "tzi_", "verse_",
        "uwunova", "anas_", "myloalt_", "rayl_", "mchk_", "hellalts_", "disruptive",
        "solaralts_", "g0ldalts_", "unwilling", "predicative"
    };
    private static final String[] DEFAULT_SKIN_IDS = {
        "a3bd16079f764cd541e072e888fe43885e711f98658323db0f9a6045da91ee7a",
        "b66bc80f002b10371e2fa23de6f230dd5e2f3affc2e15786f65bc9be4c6eb71a",
        "e5cdc3243b2153ab28a159861be643a4fc1e3c17d291cdd3e57a7f370ad676f3",
        "f5dddb41dcafef616e959c2817808e0be741c89ffbfed39134a13e75b811863d",
        "4c05ab9e07b3505dc3ec11370c3bdce5570ad2fb2b562e9b9dd9cf271f81aa44",
        "31f477eb1a7beee631c2ca64d06f8f68fa93a3386d04452ab27f43acdf1b60cb",
        "6ac6ca262d67bcfb3dbc924ba8215a18195497c780058a5749de674217721892",
        "1abc803022d8300ab7578b189294cce39622d9a404cdc00d3feacfdf45be6981",
        "daf3d88ccb38f11f74814e92053d92f7728ddb1a7955652a60e30cb27ae6659f",
        "fece7017b1bb13926d1158864b283b8b930271f80a90482f174cca6a17e88236"
    };

    private final PlayerListStore blacklistStore;
    private final MellowHttp http;
    private final RequestCache<String, Boolean> defaultSkinCache = new RequestCache<>(
        1024,
        SKIN_CACHE_TTL_MS,
        30_000L,
        value -> value != null
    );

    public TagUtils(PlayerListStore blacklistStore) {
        this(blacklistStore, MellowHttp.shared());
    }

    TagUtils(PlayerListStore blacklistStore, MellowHttp http) {
        this.blacklistStore = blacklistStore;
        this.http = http == null ? MellowHttp.shared() : http;
    }

    public void clearCache() {
        defaultSkinCache.clear();
    }

    public String buildTags(
        String name,
        String uuid,
        int stars,
        double fkdr,
        int ws,
        int finals,
        int fdeaths,
        long firstLogin
    ) {
        StringBuilder tags = new StringBuilder(32);

        UUID parsedUuid = UUIDUtils.tryFromString(uuid);
        if (parsedUuid != null && blacklistStore != null && blacklistStore.contains(parsedUuid)) {
            tags.append(EnumChatFormatting.DARK_RED).append("BL §r");
        }

        if (name != null && isSuspiciousName(name)) {
            tags.append(EnumChatFormatting.YELLOW).append("N §r");
        }
        if (stars <= 6 && ws >= 1) {
            tags.append(EnumChatFormatting.GREEN).append("W §r");
        }
        if (stars <= 6 && fkdr >= 4) {
            tags.append(EnumChatFormatting.DARK_RED).append("F §r");
        }
        if (isDefaultSkin(uuid)) {
            tags.append(EnumChatFormatting.DARK_AQUA).append("SK §r");
        }
        if (isRecentFirstLogin(firstLogin)) {
            tags.append(EnumChatFormatting.RED).append("NL §r");
        }
        if (finals == 0 && fdeaths == 0) {
            tags.append(EnumChatFormatting.RED).append("0F §r");
        }

        return tags.toString();
    }

    private static boolean isSuspiciousName(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        for (String keyword : SUSPICIOUS_KEYWORDS) {
            if (lower.contains(keyword)) {
                return true;
            }
        }
        return FOUR_DIGITS.matcher(name).find();
    }

    private boolean isDefaultSkin(String uuid) {
        String compact = UUIDUtils.normalizeUuid(uuid);
        if (compact.isEmpty()) {
            return false;
        }
        Boolean cached = defaultSkinCache.get(compact, () -> fetchIsDefaultSkin(compact));
        return Boolean.TRUE.equals(cached);
    }

    private Boolean fetchIsDefaultSkin(String compactUuid) {
        try {
            MellowHttp.HttpResponse response = http.get(
                "https://sessionserver.mojang.com/session/minecraft/profile/" + compactUuid
            );
            if (!response.isSuccessful() || response.body().isEmpty()) {
                return null;
            }
            JsonObject root = MellowHttp.parseJsonObject(response.body());
            JsonArray properties = root.getAsJsonArray("properties");
            if (properties == null) {
                return Boolean.FALSE;
            }
            for (JsonElement element : properties) {
                if (!element.isJsonObject()) {
                    continue;
                }
                JsonObject prop = element.getAsJsonObject();
                if (!prop.has("value") || prop.get("value").isJsonNull()) {
                    continue;
                }
                String decoded = new String(
                    Base64.getDecoder().decode(prop.get("value").getAsString()),
                    StandardCharsets.UTF_8
                ).toLowerCase(Locale.ROOT);
                for (String defaultSkinId : DEFAULT_SKIN_IDS) {
                    if (decoded.contains(defaultSkinId)) {
                        return Boolean.TRUE;
                    }
                }
            }
            return Boolean.FALSE;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static boolean isRecentFirstLogin(long firstLogin) {
        if (firstLogin <= 0L) {
            return false;
        }
        Calendar current = Calendar.getInstance();
        clearTimeOfDay(current);
        Calendar login = Calendar.getInstance();
        login.setTime(new Date(firstLogin));
        clearTimeOfDay(login);
        return Math.abs(current.getTimeInMillis() - login.getTimeInMillis()) <= ONE_DAY_MS;
    }

    private static void clearTimeOfDay(Calendar calendar) {
        calendar.set(Calendar.HOUR_OF_DAY, 0);
        calendar.set(Calendar.MINUTE, 0);
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);
    }
}
