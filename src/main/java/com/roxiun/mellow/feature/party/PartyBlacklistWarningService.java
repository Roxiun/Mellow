package com.roxiun.mellow.feature.party;

import com.roxiun.mellow.api.tags.TagReport;
import com.roxiun.mellow.cache.PlayerCache;
import com.roxiun.mellow.config.MellowOneConfig;
import com.roxiun.mellow.feature.tags.TagPolicy;
import com.roxiun.mellow.gamestate.GameSnapshot;
import com.roxiun.mellow.lists.PlayerListEntry;
import com.roxiun.mellow.lists.PlayerListStore;
import com.roxiun.mellow.net.AsyncExecutor;
import com.roxiun.mellow.net.LookupTracker;
import com.roxiun.mellow.net.MainThreadDispatcher;
import com.roxiun.mellow.util.AlertSoundGate;
import com.roxiun.mellow.util.ChatUtils;
import com.roxiun.mellow.util.FormattingUtils;
import com.roxiun.mellow.util.UUIDUtils;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetworkPlayerInfo;

/** Party membership has connection lifetime, independent of the current match. Client-thread owner. */
public final class PartyBlacklistWarningService {

    private final Minecraft mc = Minecraft.getMinecraft();
    private final PlayerListStore blacklist;
    private final MellowOneConfig config;
    private final PlayerCache players;
    private final PlayerListStore ignored;
    private final Map<UUID, TagReport> reportsByMember = new HashMap<>();
    private final Map<UUID, Set<String>> warned = new HashMap<>();
    private final AlertSoundGate sound = new AlertSoundGate();
    private final LookupTracker<UUID> lookups = new LookupTracker<>();

    private Set<UUID> members = Collections.emptySet();
    private long lastLocalCheck;
    private long lastStateVersion = Long.MIN_VALUE;
    private String settings = "";

    public PartyBlacklistWarningService(
        PlayerListStore blacklist,
        MellowOneConfig config,
        PlayerCache players,
        PlayerListStore ignored
    ) {
        this.blacklist = blacklist;
        this.config = config;
        this.players = players;
        this.ignored = ignored;
    }

    public void onSnapshotUpdate(GameSnapshot snapshot) {
        if (snapshot == null || !snapshot.isOnHypixel()) {
            if (!members.isEmpty() || lastStateVersion != Long.MIN_VALUE) {
                reset();
            }
            return;
        }
        if (!config.partyBlacklistWarning) {
            members = Collections.emptySet();
            return;
        }

        String nextSettings = TagPolicy.settingsKey(config);
        boolean settingsChanged = !settings.equals(nextSettings);
        if (settingsChanged) {
            settings = nextSettings;
            lookups.clear();
            reportsByMember.clear();
        }

        long version = snapshot.getStateVersion();
        long now = System.currentTimeMillis();
        if (!settingsChanged && version == lastStateVersion && now - lastLocalCheck < 1000L) {
            return;
        }
        lastStateVersion = version;

        Map<UUID, ?> rawMembers = snapshot.getPartyState().getMembers();
        if (rawMembers == null || rawMembers.isEmpty()) {
            members = Collections.emptySet();
            return;
        }

        UUID selfId = mc.getSession() != null && mc.getSession().getProfile() != null
            ? mc.getSession().getProfile().getId() : null;
        Set<UUID> current = new LinkedHashSet<>(rawMembers.size());
        for (UUID id : rawMembers.keySet()) {
            if (!id.equals(selfId)) {
                current.add(id);
            }
        }
        members = current;
        if (current.isEmpty()) {
            return;
        }

        if (now - lastLocalCheck >= 1000L) {
            lastLocalCheck = now;
            for (UUID uuid : current) {
                PlayerListEntry local = blacklist.get(uuid);
                if (local != null) {
                    warn(uuid, Collections.singletonMap("Local", local.getReason()));
                }
            }
        }

        if (!TagPolicy.anyEnabled(config)) {
            return;
        }

        Map<UUID, LookupTracker.Attempt> attempts = new LinkedHashMap<>();
        Set<String> uuids = new LinkedHashSet<>();
        for (UUID uuid : current) {
            if (ignored != null && ignored.contains(uuid)) continue;
            TagReport saved = reportsByMember.get(uuid);
            if (saved != null) {
                warn(uuid, TagPolicy.warnings(saved, true, false));
            }
            LookupTracker.Attempt attempt = lookups.begin(uuid);
            if (attempt != null) {
                attempts.put(uuid, attempt);
                uuids.add(uuid.toString());
            }
        }
        if (uuids.isEmpty()) {
            return;
        }

        AsyncExecutor.getInstance().supplementalIo(() -> {
            try {
                Map<String, TagReport> reports = players.fetchTagReports(uuids);
                MainThreadDispatcher.run(() -> {
                    for (Map.Entry<UUID, LookupTracker.Attempt> entry : attempts.entrySet()) {
                        UUID uuid = entry.getKey();
                        TagReport report = reports.get(UUIDUtils.toCompact(uuid));
                        if (!lookups.finish(uuid, entry.getValue(), report != null && report.getFailures().isEmpty(), TagPolicy.retryDelayMillis(report))) {
                            continue;
                        }
                        if (report != null) {
                            reportsByMember.put(uuid, report);
                            if (members.contains(uuid) && config.partyBlacklistWarning) {
                                warn(uuid, TagPolicy.warnings(report, true, ignored != null && ignored.contains(uuid)));
                            }
                        }
                    }
                });
            } catch (RuntimeException error) {
                MainThreadDispatcher.run(() -> attempts.forEach((uuid, attempt) -> lookups.finish(uuid, attempt, false)));
            }
        });
    }

    /** Only disconnect/manual refresh starts a new connection lookup lifetime. */
    public void reset() {
        lookups.clear();
        warned.clear();
        reportsByMember.clear();
        members = Collections.emptySet();
        lastLocalCheck = 0L;
        lastStateVersion = Long.MIN_VALUE;
        sound.reset();
    }

    private void warn(UUID uuid, Map<String, String> sources) {
        Set<String> seen = warned.computeIfAbsent(uuid, id -> new HashSet<>());
        Map<String, String> fresh = new LinkedHashMap<>();
        for (Map.Entry<String, String> source : sources.entrySet()) {
            if (seen.add(source.getKey())) {
                fresh.put(source.getKey(), source.getValue());
            }
        }
        if (fresh.isEmpty()) {
            return;
        }
        String name = displayName(uuid);
        StringBuilder sourceText = new StringBuilder();
        for (String key : fresh.keySet()) {
            if (sourceText.length() > 0) sourceText.append("§7, ");
            sourceText.append(FormattingUtils.formatTagSource(key, false));
        }
        ChatUtils.sendMessage("§cWarning: flagged party member detected: " + name + " §7["
            + sourceText + "§7]. Consider leaving to avoid risk.");
        if (config.partyBlacklistWarningShowTagDetails) {
            ChatUtils.sendMessage("§7- " + name + " §7tagged for: " + formatDetails(fresh));
        }
        sound.reset();
        sound.tryPlayPling(mc, 1.0F, 0.8F);
    }

    static String formatDetails(Map<String, String> sources) {
        List<String> details = new ArrayList<>(sources.size());
        for (Map.Entry<String, String> source : sources.entrySet()) {
            String label = FormattingUtils.formatTagSource(source.getKey(), false);
            String reason = source.getValue();
            if ("Local".equals(source.getKey()) && PlayerListEntry.isImportPlaceholderReason(reason)) {
                details.add(label);
                continue;
            }
            reason = reason == null ? "" : reason.replace("\r", "").replace("\n", "§7, ")
                .replace("(null)", "(Unknown reason)").trim();
            details.add(label + "§7: " + (reason.isEmpty() ? "§7Unknown reason" : reason));
        }
        return String.join(" §7| ", details);
    }

    private String displayName(UUID uuid) {
        if (mc.getNetHandler() != null) {
            NetworkPlayerInfo info = mc.getNetHandler().getPlayerInfo(uuid);
            if (info != null && info.getGameProfile() != null) {
                return info.getGameProfile().getName();
            }
        }
        PlayerListEntry local = blacklist.get(uuid);
        return local != null && local.getName() != null ? local.getName() : uuid.toString();
    }
}
