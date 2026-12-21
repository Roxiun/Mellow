package com.roxiun.mellow.feature.nicks;

import com.roxiun.mellow.api.supplemental.AuroraApi;
import com.roxiun.mellow.config.MellowOneConfig;
import com.roxiun.mellow.gamestate.HypixelFeatures;
import com.roxiun.mellow.net.AsyncExecutor;
import com.roxiun.mellow.util.ChatUtils;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.client.network.NetworkPlayerInfo;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
//? if ornithe {
import com.roxiun.mellow.platform.event.ClientChatReceivedEvent;
//?} else {
/*import net.minecraftforge.client.event.ClientChatReceivedEvent;
*///?}

/** Automatically denicks nicked BedWars players by intersecting Aurora finals and beds milestones. */
public final class NumberDenicker {

    private static final Logger LOGGER = LogManager.getLogger("Mellow");
    private static final Pattern FINAL_KILL_PATTERN = Pattern.compile(
        "^(\\w+) was ([\\w-]+)'s final #([\\d,]+)\\. FINAL KILL!$"
    );
    private static final Pattern BED_DESTRUCTION_PATTERN = Pattern.compile(
        "^(?:BED DESTRUCTION > )?(\\w+) (?:Bed|bed) was bed #([\\d,]+) destroyed by ([\\w-]+)!$"
    );

    private final Minecraft mc = Minecraft.getMinecraft();
    private final MellowOneConfig config;
    private final AuroraApi auroraApi;
    private final NickUtils nickUtils;
    private final Map<String, PotentialNick> nickToPotentials = new HashMap<>();

    public NumberDenicker(MellowOneConfig config, NickUtils nickUtils, AuroraApi auroraApi) {
        this.config = config;
        this.auroraApi = auroraApi;
        this.nickUtils = nickUtils;
    }

    public void onWorldChange() {
        nickToPotentials.clear();
    }

    public void onChat(ClientChatReceivedEvent event) {
        if (!config.numberDenicker || !HypixelFeatures.getInstance().getGameSnapshot().isInBedwarsMatch()) {
            return;
        }
        String message = ChatUtils.stripFormatting(event.message.getUnformattedText()).trim();
        if (message.contains("FINAL KILL!")) {
            Matcher matcher = FINAL_KILL_PATTERN.matcher(message);
            if (matcher.find()) {
                String numberStr = matcher.group(3).replace(",", "");
                try {
                    if (Integer.parseInt(numberStr) >= config.minFinalsForDenick) {
                        triggerLookup("finals", matcher.group(2), numberStr);
                    }
                } catch (NumberFormatException ignored) {
                }
            }
            return;
        }
        if (message.contains("was bed #")) {
            Matcher matcher = BED_DESTRUCTION_PATTERN.matcher(message);
            if (matcher.find()) {
                triggerLookup("beds", matcher.group(3), matcher.group(2).replace(",", ""));
            }
        }
    }

    private void triggerLookup(String type, String nickName, String numberStr) {
        NetHandlerPlayClient netHandler = mc.getNetHandler();
        NetworkPlayerInfo playerInfo = netHandler == null ? null : netHandler.getPlayerInfo(nickName);
        if (playerInfo == null
            || !nickUtils.isNicked(nickName)
            || nickUtils.getResolvedRealNameForNick(nickName) != null) {
            return;
        }
        PotentialNick player = nickToPotentials.computeIfAbsent(nickName, k -> new PotentialNick());
        boolean finals = "finals".equals(type);
        if (finals
            ? (player.finalsInFlight || (player.finalsChecked && player.fuzzyFinals != null))
            : (player.bedsInFlight || (player.bedsChecked && player.fuzzyBeds != null))) {
            return;
        }
        if (finals) player.finalsInFlight = true;
        else player.bedsInFlight = true;

        ChatUtils.sendMessage("§aAttempting to denick " + nickName + " with " + numberStr + " " + type);
        int range = DenickQuery.range(finals ? config.finalsRange : config.bedsRange);
        int max = DenickQuery.limit(config.maxResults);
        String apiKey = config.auroraApiKey;

        AsyncExecutor.getInstance().profileIo(() -> {
            try {
                AuroraApi.AuroraResponse response = auroraApi.queryStats(type, numberStr, range, max, apiKey);
                mc.addScheduledTask(() -> handleResponse(type, finals, nickName, player, playerInfo, range, response));
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("NumberDenicker Aurora lookup failed: {}", e.getMessage());
                mc.addScheduledTask(() -> {
                    if (nickToPotentials.get(nickName) != player || nickUtils.getResolvedRealNameForNick(nickName) != null) {
                        return;
                    }
                    if (finals) player.finalsInFlight = false;
                    else player.bedsInFlight = false;
                    ChatUtils.sendMessage("§cError fetching data from Aurora API.");
                });
            }
        });
    }

    private void handleResponse(
        String type,
        boolean finals,
        String nickName,
        PotentialNick player,
        NetworkPlayerInfo playerInfo,
        int range,
        AuroraApi.AuroraResponse response
    ) {
        if (nickToPotentials.get(nickName) != player) {
            return;
        }
        if (finals) player.finalsInFlight = false;
        else player.bedsInFlight = false;

        if (mc.getNetHandler() == null
            || mc.getNetHandler().getPlayerInfo(nickName) != playerInfo
            || nickUtils.getResolvedRealNameForNick(nickName) != null
            || response == null
            || !response.success
            || response.data == null) {
            return;
        }

        List<String> fuzzyMatches = new ArrayList<>();
        List<String> exactMatches = new ArrayList<>();
        StringBuilder fuzzyLog = config.numberDenickerFuzzy ? new StringBuilder() : null;

        for (AuroraApi.PlayerMatch candidate : response.data) {
            if (candidate.distance <= range) {
                fuzzyMatches.add(candidate.name);
                if (fuzzyLog != null) {
                    if (fuzzyLog.length() > 0) fuzzyLog.append(", ");
                    fuzzyLog.append("§a").append(candidate.name).append(" §7(distance: ").append(candidate.distance).append(")");
                }
            }
            if (candidate.distance == 0) {
                exactMatches.add(candidate.name);
            }
        }

        if (fuzzyLog != null) {
            ChatUtils.sendMessage("§aFound potential " + type + " players: " + fuzzyLog);
        }
        if (finals) player.fuzzyFinals = fuzzyMatches;
        else player.fuzzyBeds = fuzzyMatches;

        if (player.fuzzyFinals != null && player.fuzzyBeds != null) {
            List<String> shared = intersectIgnoreCase(player.fuzzyFinals, player.fuzzyBeds);
            if (shared.isEmpty()) {
                ChatUtils.sendMessage("§cNo fuzzy match found for " + nickName);
            } else {
                ChatUtils.sendMessage("§aFound fuzzy matches for " + nickName + ": " + String.join(", ", shared));
            }
        }

        player.recordMatches(type, exactMatches);
        if (player.finalsChecked && player.bedsChecked) {
            String realName = player.getMatch();
            if (realName != null) {
                if (nickUtils.resolveNick(nickName, realName, NickUtils.ResolutionSource.NUMBER)) {
                    ChatUtils.sendMessage("§6" + realName + "§7 might be nicked as " + nickName + "§7.");
                    if (mc.thePlayer != null) {
                        mc.thePlayer.playSound("note.pling", 1.0f, 1.0f);
                    }
                }
            } else {
                ChatUtils.sendMessage("§cNo definitive name found for " + nickName);
            }
        }
    }

    private static List<String> intersectIgnoreCase(List<String> left, List<String> right) {
        Set<String> rightKeys = new HashSet<>(right.size() * 2);
        for (String name : right) {
            rightKeys.add(name.toLowerCase(Locale.ROOT));
        }
        List<String> shared = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String name : left) {
            String key = name.toLowerCase(Locale.ROOT);
            if (rightKeys.contains(key) && seen.add(key)) {
                shared.add(name);
            }
        }
        return shared;
    }

    static final class PotentialNick {

        private final List<String> potentials = new ArrayList<>();
        boolean finalsInFlight;
        boolean bedsInFlight;
        boolean finalsChecked;
        boolean bedsChecked;
        List<String> fuzzyFinals;
        List<String> fuzzyBeds;

        String getMatch() {
            return finalsChecked && bedsChecked && potentials.size() == 1 ? potentials.get(0) : null;
        }

        void recordMatches(String type, List<String> matches) {
            Set<String> incoming = new HashSet<>(matches.size() * 2);
            for (String match : matches) {
                incoming.add(match.toLowerCase(Locale.ROOT));
            }
            if (!finalsChecked && !bedsChecked) {
                Set<String> seen = new HashSet<>();
                for (String match : matches) {
                    if (seen.add(match.toLowerCase(Locale.ROOT))) {
                        potentials.add(match);
                    }
                }
            } else {
                potentials.removeIf(p -> !incoming.contains(p.toLowerCase(Locale.ROOT)));
            }
            if ("finals".equals(type)) finalsChecked = true;
            else bedsChecked = true;
        }
    }
}
