package com.roxiun.mellow.util;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.scoreboard.Score;
import net.minecraft.scoreboard.ScoreObjective;
import net.minecraft.scoreboard.ScorePlayerTeam;
import net.minecraft.scoreboard.Scoreboard;

public final class ScoreboardUtils {

    public static final class SidebarSnapshot {
        public static final SidebarSnapshot EMPTY = new SidebarSnapshot("", Collections.emptyList());

        private final String title;
        private final List<String> lines;

        public SidebarSnapshot(String title, List<String> lines) {
            this.title = title;
            this.lines = lines;
        }

        public String getTitle() {
            return title;
        }

        public List<String> getLines() {
            return lines;
        }
    }

    private ScoreboardUtils() {}

    /** Reads sidebar title and lines in a single scoreboard lookup. */
    public static SidebarSnapshot readSidebar() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.theWorld == null) {
            return SidebarSnapshot.EMPTY;
        }
        Scoreboard scoreboard = mc.theWorld.getScoreboard();
        if (scoreboard == null) {
            return SidebarSnapshot.EMPTY;
        }
        ScoreObjective objective = scoreboard.getObjectiveInDisplaySlot(1);
        if (objective == null) {
            return SidebarSnapshot.EMPTY;
        }

        String title = ChatUtils.stripFormatting(objective.getDisplayName()).trim();
        Collection<Score> allScores = scoreboard.getSortedScores(objective);
        List<Score> filtered = new ArrayList<>(Math.min(allScores.size(), 15));
        for (Score score : allScores) {
            if (score != null && score.getPlayerName() != null && !score.getPlayerName().startsWith("#")) {
                filtered.add(score);
            }
        }
        int start = Math.max(0, filtered.size() - 15);
        List<String> lines = new ArrayList<>(filtered.size() - start);
        for (int i = filtered.size() - 1; i >= start; i--) {
            Score score = filtered.get(i);
            ScorePlayerTeam team = scoreboard.getPlayersTeam(score.getPlayerName());
            String formatted = ScorePlayerTeam.formatPlayerName(team, score.getPlayerName());
            String cleaned = ChatUtils.stripFormatting(formatted).trim();
            if (!cleaned.isEmpty()) {
                lines.add(cleaned);
            }
        }
        return new SidebarSnapshot(title, lines);
    }

    public static String getSidebarTitle() {
        return readSidebar().getTitle();
    }

    public static List<String> getSidebarLines() {
        return readSidebar().getLines();
    }
}
