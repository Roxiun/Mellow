package com.roxiun.mellow.feature.stats;

import com.roxiun.mellow.Mellow;
import com.roxiun.mellow.api.FetchFailureReason;
import com.roxiun.mellow.api.tags.TagReport;
import com.roxiun.mellow.cache.PlayerCache;
import com.roxiun.mellow.cache.PlayerProfile;
import com.roxiun.mellow.cache.ProfileFetchResult;
import com.roxiun.mellow.cache.TabStats;
import com.roxiun.mellow.config.MellowOneConfig;
import com.roxiun.mellow.feature.nicks.NickUtils;
import com.roxiun.mellow.feature.stats.tab.ExtendedTabStatsColumns;
import com.roxiun.mellow.feature.tags.TagPolicy;
import com.roxiun.mellow.feature.tags.TagUtils;
import com.roxiun.mellow.gamestate.GameSnapshot;
import com.roxiun.mellow.gamestate.HypixelFeatures;
import com.roxiun.mellow.lists.PlayerListEntry;
import com.roxiun.mellow.lists.PlayerListStore;
import com.roxiun.mellow.net.AsyncExecutor;
import com.roxiun.mellow.net.LookupTracker;
import com.roxiun.mellow.stats.BedwarsPlayer;
import com.roxiun.mellow.stats.GameRegistry;
import com.roxiun.mellow.stats.StatScope;
import com.roxiun.mellow.stats.StatsSelection;
import com.roxiun.mellow.util.AlertSoundGate;
import com.roxiun.mellow.util.ChatUtils;
import com.roxiun.mellow.util.FormattingUtils;
import com.roxiun.mellow.util.PlayerUtils;
import com.roxiun.mellow.util.UUIDUtils;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.scoreboard.ScorePlayerTeam;

/** Orchestrates live-match player stat/tag lookups, tab rows, chat stats, and blacklist warnings. */
public final class StatsChecker {

    private static final int BEDWARS_WINSTREAK_COLUMN = 4;
    private static final int[] MIN_FKDR_VALUES = {
        0, 1, 2, 3, 4, 5, 10, 15, 20, 25, 30, 40, 50, 60, 70, 80, 90, 100
    };
    private static final Pattern VALID_USERNAME = Pattern.compile("[a-zA-Z0-9_]{1,16}");
    private static final Pattern NON_ALPHA = Pattern.compile("[^a-z]");

    private final PlayerCache playerCache;
    private final NickUtils nickUtils;
    private final MellowOneConfig config;
    private final Map<String, TabStats> tabStats;
    private final TagUtils tagUtils;
    private final PlayerListStore blacklistStore;
    private final PlayerListStore annoylistStore;
    private final PlayerListStore tagIgnoreStore;
    private final Minecraft mc = Minecraft.getMinecraft();

    private final Set<String> reportedFailuresThisMatch = ConcurrentHashMap.newKeySet();
    private final Set<UUID> outboundWarnedThisMatch = ConcurrentHashMap.newKeySet();
    private final Set<String> alertedSources = ConcurrentHashMap.newKeySet();
    private final AlertSoundGate alertSoundGate = new AlertSoundGate();

    private final Map<String, TagReport> matchTags = new HashMap<>();
    private final Map<String, PlayerProfile> matchProfiles = new HashMap<>();
    private final LookupTracker<String> winstreakLookups = new LookupTracker<>();
    private final LookupTracker<String> statsLookups = new LookupTracker<>();
    private final LookupTracker<String> tagRequests = new LookupTracker<>();
    private long fetchGeneration;

    public StatsChecker(
        PlayerCache playerCache,
        NickUtils nickUtils,
        MellowOneConfig config,
        Map<String, TabStats> tabStats,
        TagUtils tagUtils,
        PlayerListStore blacklistStore,
        PlayerListStore annoylistStore,
        PlayerListStore tagIgnoreStore
    ) {
        this.playerCache = playerCache;
        this.nickUtils = nickUtils;
        this.config = config;
        this.tabStats = tabStats;
        this.tagUtils = tagUtils;
        this.blacklistStore = blacklistStore;
        this.annoylistStore = annoylistStore;
        this.tagIgnoreStore = tagIgnoreStore;
    }

    public List<String> fetchTabStatsForPlayers(List<String> names, boolean clearBeforeFetch, boolean forceRefresh) {
        if (clearBeforeFetch || forceRefresh) resetLookups();
        if (clearBeforeFetch) tabStats.clear();
        List<String> scheduled = new ArrayList<>();
        if (names == null || names.isEmpty()) return scheduled;

        GameSnapshot snapshot = HypixelFeatures.getInstance().getGameSnapshot();
        StatsSelection selection = GameRegistry.detect(snapshot);
        if (selection == null) return scheduled;

        long generation = fetchGeneration;
        long session = snapshot.getSessionId();
        StatScope scope = selection.game().scope();
        boolean isReplay = snapshot.isReplay();

        List<Runnable> statsRequests = new ArrayList<>();
        Set<String> statsUuids = new LinkedHashSet<>();
        Map<String, PlayerProfile> tagLookups = new LinkedHashMap<>();
        Map<String, LookupTracker.Attempt> tagAttempts = new LinkedHashMap<>();

        for (String name : names) {
            UUID uuid = PlayerUtils.getTabUuid(name);
            String lookupName = isReplay ? replayPlayerName(name, uuid) : name;
            if (lookupName == null) continue;
            if (!isReplay && (uuid == null || uuid.version() != 4 || nickUtils.isNicked(name))) continue;

            String key = name.toLowerCase(Locale.ROOT);
            scheduled.add(key);
            if (forceRefresh) {
                playerCache.clearPlayerStats(lookupName);
            }

            if (!isReplay) {
                String uuidStr = uuid.toString();
                if (forceRefresh) {
                    playerCache.clearPlayerTags(uuidStr, name);
                    if (Mellow.auroraWinstreakService != null) {
                        Mellow.auroraWinstreakService.clearPlayer(UUIDUtils.toCompact(uuid));
                    }
                }
                if (matchProfiles.containsKey(key)) {
                    warmHiddenWinstreakCache(matchProfiles.get(key), scope);
                }
                PlayerProfile identity = PlayerProfile.identity(uuidStr, name);
                if (shouldScanForInGameWarnings()) {
                    sendBlacklistAndTagAlerts(
                        identity.withTags(matchTags.getOrDefault(name, TagReport.empty())),
                        name,
                        tagRequests.finished(key)
                    );
                }
                if (shouldDeferRemoteTagLookup()) {
                    LookupTracker.Attempt attempt = tagRequests.begin(key);
                    if (attempt != null) {
                        tagLookups.put(name, identity);
                        tagAttempts.put(name, attempt);
                    }
                }
            }

            if (!config.tabStats && !config.printStats) continue;

            LookupTracker.Attempt statsAttempt = statsLookups.begin(key);
            if (statsAttempt == null) continue;
            if (!isReplay) statsUuids.add(uuid.toString());

            statsRequests.add(() -> runPlayerStatsFetch(
                name, lookupName, key, uuid, isReplay, selection, scope, session, generation, forceRefresh, statsAttempt
            ));
        }

        dispatchStatsRequests(statsUuids, statsRequests);
        if (!tagLookups.isEmpty()) {
            dispatchTagLookups(tagLookups, tagAttempts, scope, session, generation);
        }
        return scheduled;
    }

    private void runPlayerStatsFetch(
        String name,
        String lookupName,
        String key,
        UUID uuid,
        boolean isReplay,
        StatsSelection selection,
        StatScope scope,
        long session,
        long generation,
        boolean forceRefresh,
        LookupTracker.Attempt statsAttempt
    ) {
        try {
            ProfileFetchResult result = isReplay
                ? playerCache.getSelectedProfileResult(lookupName, selection, false, false)
                : playerCache.getProfileForIdentity(name, uuid.toString(), false, selection);
            PlayerProfile profile = result.getProfile();
            boolean hasStats = profile != null && profile.hasStats(scope);
            String chatMessage = hasStats && config.printStats && passesScopeFilters(profile, scope, config.minFkdr)
                ? formatChatStats(profile, scope)
                : null;
            mc.addScheduledTask(() -> {
                if (!isCurrent(session, generation)) return;
                statsLookups.finish(key, statsAttempt, hasStats || result.getFailureReason() == FetchFailureReason.MISSING_API_KEY);
                if (!hasStats) {
                    maybeReportLiveFetchFailure(lookupName, result);
                    return;
                }
                matchProfiles.put(key, profile);
                TagReport tags = matchTags.getOrDefault(
                    name,
                    tabStats.containsKey(name) ? tabStats.get(name).getTags() : TagReport.empty()
                );
                updateTabRow(name, profile.withTags(tags), scope);
                if (passesScopeFilters(profile, scope, config.minFkdr)
                    && config.printStats
                    && chatMessage != null
                    && (forceRefresh || alertedSources.add(key + ":stats"))) {
                    ChatUtils.sendMessage(chatMessage);
                }
                warmHiddenWinstreakCache(profile, scope);
            });
        } catch (RuntimeException error) {
            mc.addScheduledTask(() -> {
                if (isCurrent(session, generation)) statsLookups.finish(key, statsAttempt, false);
            });
        }
    }

    private void dispatchStatsRequests(Set<String> statsUuids, List<Runnable> statsRequests) {
        if (statsRequests.isEmpty()) return;
        if (!statsUuids.isEmpty()
            && playerCache.getSelectedProvider() != null
            && playerCache.getSelectedProvider().supportsBatch()) {
            AsyncExecutor.getInstance().profileIo(() -> {
                try {
                    playerCache.prefetchStats(statsUuids);
                } finally {
                    // Fan out after batch prefetch so cache misses don't serialize on a single worker.
                    for (Runnable request : statsRequests) {
                        AsyncExecutor.getInstance().profileIo(request);
                    }
                }
            });
        } else {
            for (Runnable request : statsRequests) {
                AsyncExecutor.getInstance().profileIo(request);
            }
        }
    }

    private void dispatchTagLookups(
        Map<String, PlayerProfile> tagLookups,
        Map<String, LookupTracker.Attempt> tagAttempts,
        StatScope scope,
        long session,
        long generation
    ) {
        AsyncExecutor.getInstance().supplementalIo(() -> {
            Set<String> uuids = new LinkedHashSet<>(tagLookups.size());
            for (PlayerProfile identity : tagLookups.values()) {
                uuids.add(identity.getUuid());
            }
            Map<String, TagReport> reports;
            try {
                reports = playerCache.fetchTagReports(uuids);
            } catch (RuntimeException error) {
                reports = new LinkedHashMap<>();
                TagReport failed = new TagReport(Collections.emptyList(), Collections.singletonMap("Tags", "Request failed"));
                for (String uuid : uuids) {
                    reports.put(UUIDUtils.normalizeUuid(uuid), failed);
                }
            }
            Map<String, TagReport> fetchedReports = reports;
            mc.addScheduledTask(() -> {
                if (!isCurrent(session, generation)) return;
                for (Map.Entry<String, PlayerProfile> entry : tagLookups.entrySet()) {
                    String name = entry.getKey();
                    String key = name.toLowerCase(Locale.ROOT);
                    TagReport report = fetchedReports.get(UUIDUtils.normalizeUuid(entry.getValue().getUuid()));
                    if (report == null) {
                        report = new TagReport(Collections.emptyList(), Collections.singletonMap("Tags", "Missing result"));
                    }
                    tagRequests.finish(key, tagAttempts.get(name), report.getFailures().isEmpty(), TagPolicy.retryDelayMillis(report));
                    report = report.retainFailedSources(matchTags.getOrDefault(name, TagReport.empty()));
                    matchTags.put(name, report);

                    if (config.showAutomaticStatsErrors) {
                        for (Map.Entry<String, String> failure : report.getFailures().entrySet()) {
                            if (reportedFailuresThisMatch.add("tags:" + failure.getKey())) {
                                ChatUtils.sendMessage("§e" + failure.getKey() + " tags unavailable: " + failure.getValue());
                            }
                        }
                    }

                    TabStats row = tabStats.get(name);
                    TagReport displayTags = row == null ? report : report.retainFailedSources(row.getTags());
                    PlayerProfile displayProfile = matchProfiles.getOrDefault(key, entry.getValue());
                    updateTabRow(name, displayProfile.withTags(displayTags), scope);
                    if (shouldScanForInGameWarnings()) {
                        sendBlacklistAndTagAlerts(entry.getValue().withTags(report), name, tagRequests.finished(key));
                    }
                }
            });
        });
    }

    // The viewer has a real UUID. Recorded players use v2 IDs and carry a reset in their tab key.
    static String replayPlayerName(String tabName, UUID id) {
        if (id == null || id.version() != 2 || tabName == null) return null;
        String name = ChatUtils.stripFormatting(tabName);
        return VALID_USERNAME.matcher(name).matches() ? name : null;
    }

    /** Apply the same display policy regardless of whether stats or tags arrive first. */
    static TabStats mergeTabRow(
        TabStats previous,
        PlayerProfile profile,
        StatScope scope,
        int minFkdr,
        boolean showRemoteTags
    ) {
        if (profile.hasStats(scope)) {
            return passesScopeFilters(profile, scope, minFkdr) ? profile.getTabStats(scope) : null;
        }
        if (!showRemoteTags) return previous;
        return previous == null ? profile.getTabStats(scope) : previous.withTags(profile.getTags());
    }

    private void updateTabRow(String name, PlayerProfile profile, StatScope scope) {
        if (!config.tabStats) return;
        TabStats row = mergeTabRow(tabStats.get(name), profile, scope, config.minFkdr, TagPolicy.anyVisibleInTab(config));
        if (row == null) tabStats.remove(name);
        else tabStats.put(name, row);
    }

    private boolean isCurrent(long session, long generation) {
        GameSnapshot current = HypixelFeatures.getInstance().getGameSnapshot();
        return generation == fetchGeneration
            && current.getSessionId() == session
            && StatScopeResolver.isSupportedStatsSession(current);
    }

    private boolean shouldDeferRemoteTagLookup() {
        return config != null && (TagPolicy.anyVisibleInTab(config) || (config.printBlacklistTags && TagPolicy.anyEnabled(config)));
    }

    private void maybeReportLiveFetchFailure(String playerName, ProfileFetchResult result) {
        if (!config.showAutomaticStatsErrors || playerName == null || playerName.trim().isEmpty()) return;
        if (result != null && result.getFailureReason() == FetchFailureReason.UUID_UNAVAILABLE) return;
        String reasonKey = result == null || result.getFailureReason() == null ? "UNKNOWN" : result.getFailureReason().name();
        if (!reportedFailuresThisMatch.add(playerName.toLowerCase(Locale.ROOT) + ":" + reasonKey)) return;
        String reason = StatsFetchFailureFormatter.describe(result);
        mc.addScheduledTask(() -> ChatUtils.sendMessage("§cFailed to fetch stats for: §r" + playerName + "§c (" + reason + ")"));
    }

    public void resetLookups() {
        fetchGeneration++;
        statsLookups.clear();
        tagRequests.clear();
        matchTags.clear();
        matchProfiles.clear();
        winstreakLookups.clear();
        if (Mellow.auroraWinstreakService != null) Mellow.auroraWinstreakService.clearMatch();
    }

    public void resetInGameMatchWarningState() {
        resetLookups();
        alertedSources.clear();
        alertSoundGate.reset();
        reportedFailuresThisMatch.clear();
        outboundWarnedThisMatch.clear();
    }

    public boolean shouldScanForInGameWarnings() {
        if (config == null) return false;
        return config.inGameBlacklistWarningDestination != 0
            || !blacklistStore.entries().isEmpty()
            || (annoylistStore != null && !annoylistStore.entries().isEmpty())
            || (config.printBlacklistTags && TagPolicy.anyEnabled(config));
    }

    private void warmHiddenWinstreakCache(PlayerProfile profile, StatScope scope) {
        if (config == null
            || scope != StatScope.BEDWARS
            || !config.tabStats
            || !config.extendedTabStatsView
            || !config.showHiddenWinstreaks
            || Mellow.auroraWinstreakService == null
            || !ExtendedTabStatsColumns.getConfiguredColumns(scope, config).contains(BEDWARS_WINSTREAK_COLUMN)) {
            return;
        }
        BedwarsPlayer bw = profile.getStats(GameRegistry.BEDWARS);
        UUID playerUuid = UUIDUtils.tryFromString(profile.getUuid());
        if (bw == null || playerUuid == null || (bw.hasWinstreakData() && bw.getWinstreak() > 0)) {
            return;
        }
        int minStars = config.winstreakMinStars <= 0 ? 0 : config.winstreakMinStars * 100;
        double minFkdr = (config.winstreakMinFkdr >= 0 && config.winstreakMinFkdr < MIN_FKDR_VALUES.length)
            ? MIN_FKDR_VALUES[config.winstreakMinFkdr] : 0;
        if (parseStarsInt(bw.getStars()) < minStars || bw.getFkdr() < minFkdr) {
            return;
        }

        String compactUuid = UUIDUtils.toCompact(playerUuid);
        if (Mellow.auroraWinstreakService.hasMatchWinstreak(compactUuid)) return;
        int cachedWs = Mellow.auroraWinstreakService.getCachedWinstreak(compactUuid);
        if (cachedWs >= 0) {
            Mellow.auroraWinstreakService.pinForMatch(compactUuid, cachedWs);
            return;
        }
        LookupTracker.Attempt attempt = winstreakLookups.begin(compactUuid);
        if (attempt == null) return;

        AsyncExecutor.getInstance().supplementalIo(() -> {
            try {
                int winstreak = Mellow.auroraWinstreakService.getOrFetch(compactUuid);
                mc.addScheduledTask(() -> {
                    if (winstreakLookups.finish(compactUuid, attempt, winstreak >= 0) && winstreak >= 0) {
                        Mellow.auroraWinstreakService.pinForMatch(compactUuid, winstreak);
                    }
                });
            } catch (Exception e) {
                winstreakLookups.finish(compactUuid, attempt, false);
                if (config.showAutomaticStatsErrors && Mellow.auroraWinstreakService.markErrorShownIfFirst()) {
                    String detail = e.getMessage() == null ? "unknown" : e.getMessage();
                    mc.addScheduledTask(() -> ChatUtils.sendMessage("§cAurora Winstreak API error: §6" + detail));
                }
            }
        });
    }

    private String formatChatStats(PlayerProfile profile, StatScope scope) {
        if (scope != StatScope.BEDWARS) {
            return profile.chatStats(scope);
        }
        BedwarsPlayer player = profile.getStats(GameRegistry.BEDWARS);
        if (player == null) return "";

        String winstreak = "";
        if (!player.hasWinstreakData()) winstreak = "§7?";
        else if (player.getWinstreak() > 0) winstreak = FormattingUtils.formatWinstreak(String.valueOf(player.getWinstreak()));

        StringBuilder out = new StringBuilder()
            .append(player.getFormattedNameWithRank())
            .append(" §r").append(player.getStars())
            .append("§r§7 |§r FKDR: ").append(player.getFkdrColor()).append(player.getFormattedFkdr());
        if (!winstreak.isEmpty()) {
            out.append(" §r§7|§r WS: ").append(winstreak).append("§r");
        }
        if (config.tags) {
            String tagsValue = tagUtils.buildTags(
                profile.getName(), profile.getUuid(), parseStarsInt(player.getStars()),
                player.getFkdr(), player.getWinstreak(), player.getFinalKills(),
                player.getFinalDeaths(), profile.getFirstLogin()
            );
            if (tagsValue.endsWith(" ")) tagsValue = tagsValue.substring(0, tagsValue.length() - 1);
            out.append(winstreak.isEmpty() ? " §r§7|§r [ " : " [ ").append(tagsValue).append(" ]");
        }
        return out.toString();
    }

    private void sendBlacklistAndTagAlerts(PlayerProfile profile, String tabPlayerName, boolean remoteComplete) {
        if (profile == null) return;
        UUID uuid = UUIDUtils.tryFromString(profile.getUuid());
        if (uuid == null) return;

        boolean ignored = tagIgnoreStore != null && tagIgnoreStore.contains(uuid);
        Map<String, String> allSources = TagPolicy.warnings(profile.getTags(), config.printBlacklistTags, ignored);
        Map<String, String> freshSources = new LinkedHashMap<>(allSources);
        freshSources.entrySet().removeIf(entry -> !alertedSources.add(uuid + ":" + entry.getKey()));
        for (Map.Entry<String, String> source : freshSources.entrySet()) {
            ChatUtils.sendMessage("§c" + profile.getName() + " is tagged on "
                + FormattingUtils.formatTagSource(source.getKey(), false) + "§c for: " + source.getValue());
        }

        PlayerListEntry local = blacklistStore.get(uuid);
        boolean blacklisted = local != null && alertedSources.add(uuid + ":local");
        PlayerListEntry annoy = annoylistStore == null ? null : annoylistStore.get(uuid);
        boolean annoylisted = annoy != null && alertedSources.add(uuid + ":annoy");

        if (blacklisted) {
            String clean = PlayerListEntry.cleanDisplayReason(local.getReason());
            ChatUtils.sendMessage("§6" + profile.getName() + " §cis on your blacklist" + (clean.isEmpty() ? "" : ": " + clean));
        }
        if (annoylisted) {
            String reason = annoy.getReason();
            ChatUtils.sendMessage("§6" + profile.getName() + " §3is on your annoy list: "
                + (reason == null || reason.trim().isEmpty() ? "(none)" : reason));
        }
        if ((remoteComplete || !shouldDeferRemoteTagLookup())
            && shouldSendOutboundWarning(uuid, tabPlayerName, local != null, !allSources.isEmpty())) {
            sendOutboundOpponentWarning(profile, tabPlayerName, local, allSources);
        }
        if (blacklisted || annoylisted || !freshSources.isEmpty()) {
            alertSoundGate.tryPlayPling(mc, 1.0F, 1.0F);
        }
    }

    private boolean shouldSendOutboundWarning(UUID uuid, String tabPlayerName, boolean blacklisted, boolean tagged) {
        if ((!blacklisted && !tagged) || config == null) return false;
        int dest = config.inGameBlacklistWarningDestination;
        if (dest != 1 && dest != 2) return false;
        GameSnapshot snapshot = HypixelFeatures.getInstance().getGameSnapshot();
        if (snapshot == null || !snapshot.isInBedwarsMatch()) return false;
        if (dest == 1 && isBedwarsSolos(snapshot)) return false;
        return isOpponent(tabPlayerName) && outboundWarnedThisMatch.add(uuid);
    }

    private void sendOutboundOpponentWarning(
        PlayerProfile profile,
        String tabPlayerName,
        PlayerListEntry local,
        Map<String, String> sources
    ) {
        String commandPrefix = config.inGameBlacklistWarningDestination == 1 ? "/ac" : "/pc";
        String playerName = profile.getName() == null || profile.getName().trim().isEmpty() ? "Unknown" : profile.getName();
        String teamName = resolveOpponentTeamName(tabPlayerName, playerName);

        List<String> labels = new ArrayList<>(sources.keySet());
        List<String> details = new ArrayList<>();
        if (local != null) {
            labels.add(0, "Local");
            String clean = PlayerListEntry.cleanDisplayReason(local.getReason());
            details.add("Local: " + (clean.isEmpty() ? "listed locally" : normalizeOutboundDetail(clean)));
        }
        for (Map.Entry<String, String> source : sources.entrySet()) {
            details.add(source.getKey() + ": " + normalizeOutboundDetail(source.getValue()));
        }

        String main = teamName.isEmpty()
            ? "[Mellow] Flagged opponent: " + playerName + " [" + String.join(", ", labels) + "]"
            : "[Mellow] Flagged opponent on " + teamName + " team: " + playerName + " [" + String.join(", ", labels) + "]";
        String detail = details.isEmpty() ? null : "[Mellow] " + playerName + " tagged for: " + String.join(" | ", details);

        mc.addScheduledTask(() -> {
            ChatUtils.sendChatCommandMessage(commandPrefix, main);
            if (detail != null) ChatUtils.sendChatCommandMessage(commandPrefix, detail);
        });
    }

    private boolean isOpponent(String tabPlayerName) {
        if (mc == null || mc.thePlayer == null || tabPlayerName == null || tabPlayerName.trim().isEmpty()) return false;
        String selfTeam = resolveTeamKey(mc.thePlayer.getName());
        String otherTeam = resolveTeamKey(tabPlayerName);
        return !selfTeam.isEmpty() && !otherTeam.isEmpty() && !selfTeam.equalsIgnoreCase(otherTeam);
    }

    private String resolveTeamKey(String playerName) {
        if (mc == null || mc.theWorld == null || mc.theWorld.getScoreboard() == null || playerName == null) return "";
        ScorePlayerTeam team = mc.theWorld.getScoreboard().getPlayersTeam(playerName);
        if (team == null) return "";
        String reg = team.getRegisteredName();
        return reg != null && !reg.trim().isEmpty() ? reg.trim() : ChatUtils.stripFormatting(team.getColorPrefix()).trim();
    }

    private String resolveOpponentTeamName(String primary, String fallback) {
        if (mc == null || mc.theWorld == null || mc.theWorld.getScoreboard() == null) return "";
        ScorePlayerTeam team = primary != null && !primary.trim().isEmpty()
            ? mc.theWorld.getScoreboard().getPlayersTeam(primary) : null;
        if (team == null && fallback != null && !fallback.trim().isEmpty()) {
            team = mc.theWorld.getScoreboard().getPlayersTeam(fallback);
        }
        if (team == null) return "";
        String fromReg = normalizeTeamName(team.getRegisteredName());
        if (!fromReg.isEmpty()) return fromReg;
        String fromPrefix = normalizeTeamName(team.getColorPrefix());
        if (!fromPrefix.isEmpty()) return fromPrefix;
        return mapColorCodeToTeamName(PlayerUtils.extractColorCode(team.getColorPrefix()));
    }

    private static boolean isBedwarsSolos(GameSnapshot snapshot) {
        String mode = snapshot.getMode();
        if (mode == null) return false;
        return mode.toLowerCase(Locale.ROOT).replace('-', '_').replace(' ', '_').contains("eight_one");
    }

    private static boolean passesScopeFilters(PlayerProfile profile, StatScope scope, int minFkdr) {
        if (scope != StatScope.BEDWARS) return true;
        BedwarsPlayer player = profile.getStats(GameRegistry.BEDWARS);
        return player != null && player.getFkdr() >= minFkdr;
    }

    private static int parseStarsInt(String stars) {
        String plain = ChatUtils.stripFormatting(stars);
        int value = 0;
        for (int i = 0; i < plain.length(); i++) {
            char c = plain.charAt(i);
            if (c >= '0' && c <= '9') value = value * 10 + (c - '0');
        }
        return value;
    }

    private static String normalizeTeamName(String value) {
        if (value == null) return "";
        String n = NON_ALPHA.matcher(ChatUtils.stripFormatting(value).toLowerCase(Locale.ROOT)).replaceAll("");
        if (n.isEmpty()) return "";
        if (n.equals("r") || n.contains("red")) return "Red";
        if (n.equals("b") || n.contains("blue")) return "Blue";
        if (n.equals("g") || n.contains("green")) return "Green";
        if (n.equals("y") || n.contains("yellow")) return "Yellow";
        if (n.equals("a") || n.contains("aqua") || n.contains("cyan")) return "Aqua";
        if (n.equals("w") || n.contains("white")) return "White";
        if (n.equals("p") || n.contains("pink") || n.contains("lightpurple") || n.contains("magenta")) return "Pink";
        if (n.equals("gr") || n.contains("gray") || n.contains("grey") || n.contains("silver")) return "Gray";
        return "";
    }

    private static String mapColorCodeToTeamName(char code) {
        switch (code) {
            case 'c': case '4': return "Red";
            case '9': case '1': return "Blue";
            case 'a': case '2': return "Green";
            case 'e': case '6': return "Yellow";
            case 'b': case '3': return "Aqua";
            case 'f': return "White";
            case 'd': case '5': return "Pink";
            case '7': case '8': return "Gray";
            default: return "";
        }
    }

    private static String normalizeOutboundDetail(String detail) {
        if (detail == null) return "unknown reason";
        String cleaned = ChatUtils.sanitizeSingleLine(
            ChatUtils.stripFormatting(detail).replace("\n", ", ").replace("(null)", "(unknown reason)")
        );
        return cleaned.isEmpty() ? "unknown reason" : cleaned;
    }
}
