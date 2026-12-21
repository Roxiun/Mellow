package com.roxiun.mellow.feature.stats;

import com.roxiun.mellow.api.FetchFailureReason;
import com.roxiun.mellow.cache.PlayerCache;
import com.roxiun.mellow.cache.PlayerProfile;
import com.roxiun.mellow.cache.ProfileFetchResult;
import com.roxiun.mellow.config.MellowOneConfig;
import com.roxiun.mellow.feature.tags.TagPolicy;
import com.roxiun.mellow.gamestate.GameSnapshot;
import com.roxiun.mellow.gamestate.HypixelFeatures;
import com.roxiun.mellow.gamestate.PartyState;
import com.roxiun.mellow.lists.PlayerListEntry;
import com.roxiun.mellow.lists.PlayerListStore;
import com.roxiun.mellow.net.AsyncExecutor;
import com.roxiun.mellow.net.MainThreadDispatcher;
import com.roxiun.mellow.stats.BedwarsPlayer;
import com.roxiun.mellow.stats.GameRegistry;
import com.roxiun.mellow.stats.StatScope;
import com.roxiun.mellow.stats.StatsSelection;
import com.roxiun.mellow.util.AlertSoundGate;
import com.roxiun.mellow.util.ChatUtils;
import com.roxiun.mellow.util.FormattingUtils;
import com.roxiun.mellow.util.PlayerUtils;
import com.roxiun.mellow.util.UUIDUtils;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.hypixel.data.type.GameType;
import net.minecraft.client.Minecraft;
//? if ornithe {
import com.roxiun.mellow.platform.event.ClientChatReceivedEvent;
//?} else {
/*import net.minecraftforge.client.event.ClientChatReceivedEvent;
*///?}

/** Looks up stats and blacklist/tag warnings for chatters in BedWars pregame or lobby mentions. */
public final class PregameStats {

    private static final Pattern BEDWARS_CHAT_PATTERN = Pattern.compile(
        "^(?:\\[.*?\\]\\s*)*(\\w{3,16})(?::| ») (.*)$"
    );

    private final Minecraft mc = Minecraft.getMinecraft();
    private final PlayerCache playerCache;
    private final MellowOneConfig config;
    private final PlayerListStore blacklistStore;
    private final PlayerListStore annoylistStore;
    private final PlayerListStore tagIgnoreStore;

    private final Set<String> alreadyLookedUp = ConcurrentHashMap.newKeySet();
    private final Set<String> alertedSources = ConcurrentHashMap.newKeySet();
    private final AlertSoundGate alertSoundGate = new AlertSoundGate();
    private boolean autoLeaveTriggeredThisPregame;
    private String cachedSelfName;
    private Pattern cachedMentionPattern;

    public PregameStats(
        PlayerCache playerCache,
        MellowOneConfig config,
        PlayerListStore blacklistStore,
        PlayerListStore annoylistStore,
        PlayerListStore tagIgnoreStore
    ) {
        this.playerCache = playerCache;
        this.config = config;
        this.blacklistStore = blacklistStore;
        this.annoylistStore = annoylistStore;
        this.tagIgnoreStore = tagIgnoreStore;
    }

    public void onWorldChange() {
        alreadyLookedUp.clear();
        alertedSources.clear();
        alertSoundGate.reset();
        autoLeaveTriggeredThisPregame = false;
    }

    public void onChat(ClientChatReceivedEvent event) {
        if ((!config.pregameStats && !config.mentionLobbyStats) || mc.thePlayer == null) {
            return;
        }
        GameSnapshot snapshot = HypixelFeatures.getInstance().getGameSnapshot();
        boolean pregameTrigger = config.pregameStats && snapshot.isInBedwarsSession() && snapshot.isPregame();
        boolean mentionTrigger = config.mentionLobbyStats && isInBedwarsLobby(snapshot);
        if (!pregameTrigger && !mentionTrigger) {
            return;
        }

        String message = ChatUtils.stripFormatting(event.message.getUnformattedText()).trim();
        ParsedChatMessage parsed = parseChatMessage(message);
        if (parsed == null) {
            return;
        }
        String username = parsed.sender;
        String selfName = mc.thePlayer.getName();
        if (selfName != null && username.equalsIgnoreCase(selfName)) {
            return;
        }
        if (!pregameTrigger && !containsSelfMention(parsed.content, selfName)) {
            return;
        }
        if (isPartyMemberByName(username)) {
            return;
        }
        String normalizedUser = username.toLowerCase(Locale.ROOT);
        if (hasObfuscatedSender(event.message.getFormattedText())) {
            alreadyLookedUp.add(normalizedUser);
            return;
        }
        if (!alreadyLookedUp.add(normalizedUser)) {
            return;
        }

        long session = snapshot.getSessionId();
        AsyncExecutor.getInstance().profileIo(() -> handlePlayer(username, normalizedUser, session));
    }

    static ParsedChatMessage parseChatMessage(String message) {
        if (message == null || message.startsWith("Usage: /")) {
            return null;
        }
        Matcher matcher = BEDWARS_CHAT_PATTERN.matcher(message);
        return matcher.find() ? new ParsedChatMessage(matcher.group(1), matcher.group(2)) : null;
    }

    private boolean containsSelfMention(String content, String selfName) {
        if (content == null || content.isEmpty() || selfName == null || selfName.isEmpty()) {
            return false;
        }
        if (!selfName.equals(cachedSelfName)) {
            cachedSelfName = selfName;
            cachedMentionPattern = Pattern.compile(
                "(?i)(^|[^A-Za-z0-9_])" + Pattern.quote(selfName) + "($|[^A-Za-z0-9_])"
            );
        }
        return cachedMentionPattern.matcher(content).find();
    }

    private static boolean isInBedwarsLobby(GameSnapshot snapshot) {
        if (snapshot == null || !snapshot.isOnHypixel() || !snapshot.isLobby()) {
            return false;
        }
        return snapshot.getGameType() == GameType.BEDWARS
            || snapshot.getScoreboardTitle().toLowerCase(Locale.ROOT).contains("bed wars");
    }

    private void handlePlayer(String username, String normalizedUser, long session) {
        ProfileFetchResult identityResult = playerCache.getIdentityResult(username, false);
        PlayerProfile identity = identityResult.getProfile();
        if (identity == null) {
            inSession(session, () -> alreadyLookedUp.remove(normalizedUser));
            return;
        }
        inSession(session, () -> publishProfile(username, normalizedUser, identityResult, false));
        if (config.printBlacklistTags && TagPolicy.anyEnabled(config)) {
            AsyncExecutor.getInstance().supplementalIo(() -> {
                PlayerProfile tagged = playerCache.enrichProfileWithTags(identity);
                inSession(session, () -> publishProfile(username, normalizedUser, ProfileFetchResult.success(tagged, null), false));
            });
        }
        ProfileFetchResult result = playerCache.getProfileForIdentity(
            username, identity.getUuid(), false, StatsSelection.overall(StatScope.BEDWARS)
        );
        inSession(session, () -> publishProfile(username, normalizedUser, result, true));
    }

    private void publishProfile(String username, String normalizedUser, ProfileFetchResult result, boolean sendStats) {
        PlayerProfile profile = result.getProfile();
        BedwarsPlayer player = profile == null ? null : profile.getStats(GameRegistry.BEDWARS);

        if (sendStats && player == null) {
            alreadyLookedUp.remove(normalizedUser);
            if (result.getFailureReason() != FetchFailureReason.UUID_UNAVAILABLE && config.showAutomaticStatsErrors) {
                ChatUtils.sendMessage("§cFailed to fetch stats for: §r" + username
                    + "§c (" + StatsFetchFailureFormatter.describe(result) + ")");
            }
        }
        if (profile == null) {
            return;
        }

        if (config.showAutomaticStatsErrors) {
            for (Map.Entry<String, String> failure : profile.getTags().getFailures().entrySet()) {
                if (alertedSources.add("error:" + failure.getKey())) {
                    ChatUtils.sendMessage("§e" + failure.getKey() + " tags unavailable: " + failure.getValue());
                }
            }
        }
        UUID uuid = UUIDUtils.tryFromString(profile.getUuid());
        if (uuid == null || isPartyMember(uuid)) {
            return;
        }

        PlayerListEntry local = blacklistStore.get(uuid);
        boolean blacklisted = local != null && alertedSources.add(uuid + ":local");
        PlayerListEntry annoy = annoylistStore == null ? null : annoylistStore.get(uuid);
        boolean annoylisted = annoy != null && alertedSources.add(uuid + ":annoy");
        boolean tagsIgnored = tagIgnoreStore != null && tagIgnoreStore.contains(uuid);
        Map<String, String> tagWarnings = TagPolicy.warnings(profile.getTags(), config.printBlacklistTags, tagsIgnored);
        tagWarnings.entrySet().removeIf(entry -> !alertedSources.add(uuid + ":" + entry.getKey()));

        if (blacklisted) {
            String clean = PlayerListEntry.cleanDisplayReason(local.getReason());
            ChatUtils.sendMessage("§6" + username + " §cis on your blacklist" + (clean.isEmpty() ? "" : ": " + clean));
            maybeAutoLeave(username);
        }
        if (annoylisted) {
            String reason = annoy.getReason();
            ChatUtils.sendMessage("§6" + username + " §3is on your annoy list: "
                + (reason == null || reason.trim().isEmpty() ? "(none)" : reason));
        }
        if (sendStats && player != null) {
            ChatUtils.sendMessage(player.getStars() + " §r" + player.getFormattedNameWithRank()
                + " §7|§r FKDR: " + player.getFkdrColor() + player.getFormattedFkdr());
        }
        for (Map.Entry<String, String> source : tagWarnings.entrySet()) {
            ChatUtils.sendMessage("§c" + username + " is tagged on "
                + FormattingUtils.formatTagSource(source.getKey(), false) + "§c for: " + source.getValue());
        }
        if (blacklisted || annoylisted || !tagWarnings.isEmpty()) {
            alertSoundGate.tryPlayPling(mc, 1.0F, 1.0F);
        }
    }

    private static boolean hasObfuscatedSender(String formatted) {
        if (formatted == null || formatted.isEmpty()) return false;
        int idx = formatted.indexOf(": ");
        if (idx < 0) idx = formatted.indexOf(" » ");
        return idx > 0 && PlayerUtils.hasObfuscatedFormatting(formatted.substring(0, idx));
    }

    private boolean isPartyMemberByName(String username) {
        UUID uuid = PlayerUtils.getTabUuid(username);
        return uuid != null && isPartyMember(uuid);
    }

    private static boolean isPartyMember(UUID uuid) {
        PartyState party = HypixelFeatures.getInstance().getPartyState();
        return party != null && party.isInParty() && party.getMembers().containsKey(uuid);
    }

    private void maybeAutoLeave(String username) {
        if (!config.pregameStats || !config.autoLeaveBlacklistedPregameChat || autoLeaveTriggeredThisPregame) {
            return;
        }
        GameSnapshot snapshot = HypixelFeatures.getInstance().getGameSnapshot();
        if (snapshot == null || !snapshot.isOnHypixel() || snapshot.getGameType() != GameType.BEDWARS || !snapshot.isPregame()) {
            return;
        }
        int seconds = snapshot.getCountdownSeconds(System.currentTimeMillis());
        if (seconds <= 2) {
            return;
        }
        autoLeaveTriggeredThisPregame = true;
        ChatUtils.sendMessage("§eBlacklisted chatter detected (" + username + ") with §f" + seconds + "§es until start. Leaving pregame.");
        if (mc.thePlayer != null) {
            String cmd = config.autoLeaveBlacklistedPregameCommand == null ? "" : config.autoLeaveBlacklistedPregameCommand.trim();
            if (cmd.isEmpty()) cmd = "/lobby";
            else if (!cmd.startsWith("/")) cmd = "/" + cmd;
            mc.thePlayer.sendChatMessage(cmd);
        }
    }

    private static void inSession(long session, Runnable action) {
        MainThreadDispatcher.run(() -> {
            GameSnapshot current = HypixelFeatures.getInstance().getGameSnapshot();
            if (current.isOnHypixel() && current.getSessionId() == session && !current.isInBedwarsMatch()) {
                action.run();
            }
        });
    }

    static final class ParsedChatMessage {
        final String sender;
        final String content;

        private ParsedChatMessage(String sender, String content) {
            this.sender = sender;
            this.content = content;
        }
    }
}
