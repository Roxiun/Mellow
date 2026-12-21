package com.roxiun.mellow.util;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.annotations.SerializedName;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.network.NetworkPlayerInfo;

public final class SkinUtils {

    private static final String NICK_SKINS_RESOURCE = "/assets/mellow/data/nick-skins.txt";
    private static final Gson GSON = new Gson();
    private static final Set<String> NICK_SKINS = loadNickSkins();

    private SkinUtils() {}

    public static String getRealName(NetworkPlayerInfo playerInfo) {
        if (playerInfo == null) {
            return null;
        }
        try {
            GameProfile profile = playerInfo.getGameProfile();
            if (profile == null) {
                return null;
            }
            Collection<Property> textures = profile.getProperties().get("textures");
            if (textures == null || textures.isEmpty()) {
                return null;
            }
            Property property = textures.iterator().next();
            if (property == null || property.getValue() == null) {
                return null;
            }

            byte[] decoded = Base64.getDecoder().decode(property.getValue());
            SkinProfile skinProfile = GSON.fromJson(
                new String(decoded, StandardCharsets.UTF_8),
                SkinProfile.class
            );
            if (skinProfile == null || skinProfile.textures == null
                || skinProfile.textures.skin == null || skinProfile.textures.skin.url == null) {
                return null;
            }

            String url = skinProfile.textures.skin.url;
            int slash = url.lastIndexOf('/');
            if (slash < 0 || slash + 1 >= url.length()) {
                return null;
            }
            String hash = url.substring(slash + 1);
            return NICK_SKINS.contains(hash) ? null : skinProfile.profileName;
        } catch (IllegalArgumentException | JsonParseException ignored) {
            return null;
        }
    }

    private static Set<String> loadNickSkins() {
        InputStream stream = SkinUtils.class.getResourceAsStream(NICK_SKINS_RESOURCE);
        if (stream == null) {
            return Collections.emptySet();
        }
        Set<String> hashes = new HashSet<>(256);
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String trimmed = line.trim();
                if (!trimmed.isEmpty() && !trimmed.startsWith("#")) {
                    hashes.add(trimmed);
                }
            }
        } catch (IOException ignored) {
        }
        return Collections.unmodifiableSet(hashes);
    }

    private static final class SkinProfile {
        @SerializedName("profileName")
        String profileName;
        @SerializedName("textures")
        Textures textures;
    }

    private static final class Textures {
        @SerializedName("SKIN")
        Skin skin;
    }

    private static final class Skin {
        @SerializedName("url")
        String url;
    }
}
