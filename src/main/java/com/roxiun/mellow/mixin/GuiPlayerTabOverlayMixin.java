package com.roxiun.mellow.mixin;

import com.roxiun.mellow.Mellow;
import com.roxiun.mellow.api.tags.PlayerTag;
import com.roxiun.mellow.cache.TabStats;
import com.roxiun.mellow.feature.stats.StatScopeResolver;
import com.roxiun.mellow.feature.stats.tab.ExtendedTabStatsColumns;
import com.roxiun.mellow.feature.stats.tab.TabHealthValueResolver;
import com.roxiun.mellow.feature.stats.tab.TabNameFormatter;
import com.roxiun.mellow.feature.stats.tab.VanillaHudTabIntegration;
import com.roxiun.mellow.feature.tags.TagPolicy;
import com.roxiun.mellow.gamestate.HypixelFeatures;
import com.roxiun.mellow.stats.StatDefinition;
import com.roxiun.mellow.stats.StatScope;
import com.roxiun.mellow.util.ChatUtils;
import com.roxiun.mellow.util.PlayerUtils;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiPlayerTabOverlay;
import net.minecraft.client.network.NetworkPlayerInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GuiPlayerTabOverlay.class)
public class GuiPlayerTabOverlayMixin {

    private static final String MIDDLE_DOT = "\u30fb";
    private static final TabStats EMPTY_NICK_STATS = TabStats.tagsOnly(null, null);

    @Inject(method = "getPlayerName", at = @At("HEAD"), cancellable = true)
    public void getPlayerName(
        NetworkPlayerInfo info,
        CallbackInfoReturnable<String> cir
    ) {
        if (Mellow.config == null || !Mellow.config.tabStats || VanillaHudTabIntegration.active()) {
            return;
        }
        String playerName = info.getGameProfile().getName();
        if (playerName == null) {
            return;
        }
        StatScope scope = StatScopeResolver.resolveSupportedScope(
            HypixelFeatures.getInstance().getGameSnapshot()
        );
        if (scope == null) {
            return;
        }

        boolean isNicked = Mellow.nickUtils != null && Mellow.nickUtils.isNicked(playerName);
        String resolvedRealName = Mellow.nickUtils == null
            ? null
            : Mellow.nickUtils.getResolvedRealNameForNick(playerName);
        TabStats stats = resolvedRealName != null
            ? Mellow.nickUtils.getResolvedTabStatsForNick(playerName, scope)
            : Mellow.tabStats.get(playerName);

        String originalDisplayName = PlayerUtils.getRawTabListName(info);
        String newDisplayName;
        if (stats != null) {
            newDisplayName = formatEntry(info, playerName, stats, scope, resolvedRealName);
        } else if (isNicked && !originalDisplayName.contains("§8[§5NICK§8]")) {
            newDisplayName = formatEntry(info, playerName, EMPTY_NICK_STATS, scope, resolvedRealName);
        } else {
            newDisplayName = originalDisplayName;
        }

        newDisplayName = appendListTags(newDisplayName, info.getGameProfile().getId());
        if (!originalDisplayName.equals(newDisplayName)) {
            cir.setReturnValue(newDisplayName);
        }
    }

    private String formatEntry(
        NetworkPlayerInfo info,
        String playerName,
        TabStats stats,
        StatScope scope,
        String resolvedRealName
    ) {
        String[] tabData = PlayerUtils.getTabDisplayName2(playerName);
        String team = tabData[0];
        String name = tabData[1];
        String teamColor = PlayerUtils.getTeamColor(team);

        int[] configured = ExtendedTabStatsColumns.getConfiguredStatsForScope(scope, Mellow.config);
        StringBuilder result = new StringBuilder(64);
        int partCount = 0;
        boolean previousIsTeam = false;

        for (int statIndex : configured) {
            String value = formatStat(statIndex, team, name, teamColor, stats, scope, resolvedRealName, info);
            if (value == null || value.trim().isEmpty()) {
                continue;
            }
            if (partCount > 0) {
                if (shouldShowDot(partCount, previousIsTeam)) {
                    result.append(MIDDLE_DOT).append("§r");
                } else if (!previousIsTeam) {
                    result.append(' ');
                }
            }
            result.append(value);
            previousIsTeam = statIndex == 0;
            partCount++;
        }

        for (PlayerTag tag : TagPolicy.visible(stats.getTags(), Mellow.config)) {
            result.append(' ').append(tag.getIcon());
        }
        return result.toString();
    }

    private boolean shouldShowDot(int position, boolean previousIsTeam) {
        switch (position) {
            case 1: return Mellow.config.showDot12;
            case 2: return Mellow.config.showDot23;
            case 3: return Mellow.config.showDot34;
            case 4: return Mellow.config.showDot45;
            case 5: return Mellow.config.showDot56;
            case 6: return Mellow.config.showDot67;
            case 7: return Mellow.config.showDot78;
            case 8: return Mellow.config.showDot89;
            case 9: return Mellow.config.showDot910;
            default:
                //? if ornithe {
                return !previousIsTeam;
                //?} else {
                /*return false;
                *///?}
        }
    }

    private String formatStat(
        int statIndex,
        String team,
        String name,
        String teamColor,
        TabStats stats,
        StatScope scope,
        String resolvedRealName,
        NetworkPlayerInfo playerInfo
    ) {
        StatDefinition stat = ExtendedTabStatsColumns.definition(scope, statIndex);
        if (stat == null) {
            return null;
        }
        String value = stat.value(stats);
        switch (stat.style()) {
            case TEAM:
                return team;
            case NAME:
                if (resolvedRealName != null && !resolvedRealName.trim().isEmpty()) {
                    return "§r" + teamColor + name + " §7(" + resolvedRealName + "§7)";
                }
                return TabNameFormatter.format(
                    playerInfo,
                    team,
                    stats == null ? null : stats.getFormattedNameWithRank(),
                    HypixelFeatures.getInstance().getGameSnapshot(),
                    Mellow.config.showRanksInGameTabStats,
                    Mellow.nickUtils != null && Mellow.nickUtils.isNicked(name)
                );
            case BEDWARS_STARS:
            case BADGE:
            case TITLE:
                boolean nicked = Mellow.nickUtils != null && Mellow.nickUtils.isNicked(name);
                if (nicked && (value == null || value.isEmpty())) {
                    return Mellow.config.showNickWithBrackets ? "§5[§lNICK§r§5]§r" : "§5§lNICK§r";
                }
                if (value == null || value.isEmpty()) {
                    return null;
                }
                return stat.style() == StatDefinition.Style.BEDWARS_STARS
                    ? formatStarsForTab(value, Mellow.config.showStarsWithBrackets)
                    : value + "§r";
            case HEALTH:
                return TabHealthValueResolver.getFormattedHealth(Minecraft.getMinecraft(), playerInfo);
            case NONE:
            case TAGS:
            case PING:
                return null;
            default:
                return value == null || value.isEmpty() ? null : value;
        }
    }

    private String appendListTags(String displayName, UUID playerUUID) {
        String base = displayName == null ? "" : displayName;
        if (playerUUID == null) {
            return base;
        }
        boolean blacklisted = Mellow.blacklistManager != null && Mellow.blacklistManager.contains(playerUUID);
        boolean annoyed = Mellow.annoylistManager != null && Mellow.annoylistManager.contains(playerUUID);
        if (!blacklisted && !annoyed) {
            return base;
        }
        StringBuilder sb = new StringBuilder(base.length() + 28).append(base);
        if (blacklisted) sb.append(" §8[§4LIST§8]");
        if (annoyed) sb.append(" §8[§3ANNOY§8]");
        return sb.toString();
    }

    private static String formatStarsForTab(String stars, boolean withBrackets) {
        if (stars == null || stars.isEmpty()) {
            return "";
        }
        String plain = ChatUtils.stripFormatting(stars);
        boolean hasBrackets = plain.startsWith("[") && plain.endsWith("]");
        if (withBrackets) {
            return (hasBrackets ? stars : "§7[" + stars + "§7]") + "§r";
        }
        if (hasBrackets) {
            int open = stars.indexOf('[');
            int close = stars.lastIndexOf(']');
            if (open >= 0 && close > open) {
                return stars.substring(0, open) + stars.substring(open + 1, close) + stars.substring(close + 1) + "§r";
            }
        }
        return stars + "§r";
    }
}
