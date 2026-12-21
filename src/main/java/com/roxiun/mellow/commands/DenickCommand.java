package com.roxiun.mellow.commands;

import com.roxiun.mellow.api.supplemental.AuroraApi;
import com.roxiun.mellow.config.MellowOneConfig;
import com.roxiun.mellow.feature.nicks.DenickQuery;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.command.ICommandSender;
import net.minecraft.util.BlockPos;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public final class DenickCommand extends MellowCommandBase {

    private static final Logger LOGGER = LogManager.getLogger("Mellow");

    private final MellowOneConfig config;
    private final AuroraApi auroraApi;

    public DenickCommand(MellowOneConfig config, AuroraApi auroraApi) {
        this.config = config;
        this.auroraApi = auroraApi;
    }

    @Override
    public String getCommandName() {
        return "denick";
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return DenickQuery.USAGE;
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        final DenickQuery query;
        try {
            query = DenickQuery.parse(args);
        } catch (IllegalArgumentException e) {
            reply(sender, "§c" + e.getMessage());
            return;
        }

        int finalsRange = DenickQuery.range(config.finalsRange);
        int bedsRange = DenickQuery.range(config.bedsRange);
        int max = DenickQuery.limit(config.maxResults);
        String key = config.auroraApiKey;
        reply(sender, "§aSearching for players...");

        runAsync(() -> {
            try {
                List<DenickQuery.Match> matches = query.search(auroraApi, finalsRange, bedsRange, max, key);
                if (matches.isEmpty()) {
                    replyAsync(sender, query.isCombined()
                        ? "§cNo shared matches in the returned results." : "§cNo players found.");
                    return;
                }
                List<String> lines = new ArrayList<>(matches.size() + 1);
                lines.add("§a" + matches.size() + (query.isCombined() ? " players matched both stats:" : " players found:"));
                for (DenickQuery.Match match : matches) {
                    StringBuilder distances = new StringBuilder();
                    if (match.bedsDistance != null) {
                        distances.append("beds: ").append(distance(match.bedsDistance));
                    }
                    if (match.finalsDistance != null) {
                        if (distances.length() > 0) distances.append(", ");
                        distances.append("finals: ").append(distance(match.finalsDistance));
                    }
                    lines.add("§a" + match.name + " §7— " + distances);
                }
                replyLinesAsync(sender, lines);
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("Aurora denick search failed: {}", e.getMessage());
                replyAsync(sender, "§cSearch failed while fetching data from Aurora API. Please try again.");
            }
        });
    }

    private static String distance(int distance) {
        return distance == 0 ? "exact" : distance + " away";
    }

    @Override
    public List<String> addTabCompletionOptions(ICommandSender sender, String[] args, BlockPos pos) {
        if (args.length == 1) {
            return getListOfStringsMatchingLastWord(args, "finals", "beds");
        }
        if (args.length == 3) {
            if ("finals".equalsIgnoreCase(args[0])) return getListOfStringsMatchingLastWord(args, "beds");
            if ("beds".equalsIgnoreCase(args[0])) return getListOfStringsMatchingLastWord(args, "finals");
        }
        return null;
    }
}
