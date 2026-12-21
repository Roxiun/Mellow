package com.roxiun.mellow.gamestate;

import com.roxiun.mellow.stats.GameRegistry;
import com.roxiun.mellow.util.ChatUtils;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.hypixel.data.type.GameType;

/** Facts extracted once from a sidebar. Missing evidence never means a match started. */
public final class ScoreboardObservation {

    private static final Pattern TIME = Pattern.compile("(\\d{1,2}):(\\d{2})");
    private static final Pattern START = Pattern.compile(".*start(?:s|ing)? in (\\d{1,2})\\s*(?:s|seconds?)[.!]?.*");
    private static final Pattern NON_REPLAY_FIELD = Pattern.compile("[^a-z0-9: ]");
    private static final Pattern PLAYERS_WAITING = Pattern.compile("players(?::|\\s|$).*");
    private static final Pattern NEXT_EVENT_PREFIX = Pattern.compile("^next event:\\s*");
    private static final Pattern TRAILING_IN = Pattern.compile("\\s+in\\s*$");
    private static final Pattern TIER_2 = Pattern.compile("\\b(?:ii|2)\\b");
    private static final Pattern TIER_3 = Pattern.compile("\\b(?:iii|3)\\b");

    public static final ScoreboardObservation EMPTY = new ScoreboardObservation(null, false, false, false, -1, -1, -1);

    public final GameType gameType;
    public final boolean replay;
    public final boolean waiting;
    public final boolean live;
    public final int countdownSeconds;
    public final int stageSeconds;
    public final int stageRemaining;

    private ScoreboardObservation(
        GameType type,
        boolean replay,
        boolean waiting,
        boolean live,
        int countdown,
        int stage,
        int remaining
    ) {
        this.gameType = type;
        this.replay = replay;
        this.waiting = waiting;
        this.live = live;
        this.countdownSeconds = countdown;
        this.stageSeconds = stage;
        this.stageRemaining = remaining;
    }

    public static ScoreboardObservation parse(String title, List<String> lines) {
        return parse(title, lines, true);
    }

    static ScoreboardObservation parse(String title, List<String> lines, boolean detectPhase) {
        if ((title == null || title.isEmpty()) && (lines == null || lines.isEmpty())) {
            return EMPTY;
        }
        String heading = normalize(title);
        boolean replay = "replay".equals(heading);
        GameType type = GameRegistry.scoreboardType(heading);
        boolean waiting = false;
        boolean live = false;
        int countdown = -1;
        int stage = -1;
        int remaining = -1;

        for (String raw : lines == null ? Collections.<String>emptyList() : lines) {
            String line = normalize(raw);
            if (replay) {
                String field = NON_REPLAY_FIELD.matcher(line).replaceAll("");
                if (field.startsWith("game:")) {
                    type = GameRegistry.scoreboardType(field.substring(5).trim());
                }
                continue;
            }
            boolean starting = detectPhase
                && (line.contains("starting in") || line.contains("starts in") || line.contains("start in"));
            if (detectPhase) {
                waiting |= (PLAYERS_WAITING.matcher(line).matches() && !line.startsWith("players left"))
                    || starting
                    || line.contains("waiting for players");
            }
            Matcher time = TIME.matcher(line);
            if (time.find()) {
                int seconds = Integer.parseInt(time.group(1)) * 60 + Integer.parseInt(time.group(2));
                if (starting) {
                    countdown = seconds;
                }
                int scheduled = stageTime(line.substring(0, time.start()));
                if (scheduled >= 0 && stage < 0) {
                    stage = scheduled;
                    remaining = seconds;
                    live = true;
                }
            }
            if (detectPhase) {
                Matcher start = START.matcher(line);
                if (start.matches()) {
                    countdown = Integer.parseInt(start.group(1));
                }
            }
        }
        return new ScoreboardObservation(type, replay, waiting, live, countdown, stage, remaining);
    }

    public static GamePhase resolve(GamePhase previous, boolean lobby, ScoreboardObservation observation) {
        if (lobby) return GamePhase.LOBBY;
        if (observation.live) return GamePhase.LIVE;
        if (previous == GamePhase.LIVE) return previous;
        if (observation.waiting) return GamePhase.PREGAME;
        return previous == GamePhase.PREGAME ? previous : GamePhase.UNKNOWN;
    }

    private static int stageTime(String value) {
        String event = TRAILING_IN.matcher(NEXT_EVENT_PREFIX.matcher(value).replaceFirst("")).replaceFirst("").trim();
        if (event.contains("diamond")) {
            if (TIER_2.matcher(event).find()) return 360;
            if (TIER_3.matcher(event).find()) return 1080;
        }
        if (event.contains("emerald")) {
            if (TIER_2.matcher(event).find()) return 720;
            if (TIER_3.matcher(event).find()) return 1440;
        }
        if (event.contains("sudden death")) return 2400;
        if (event.contains("game end") || event.contains("end game")) return 3000;
        if (event.contains("bed gone") || event.contains("beds gone")
            || event.contains("bed destroyed") || event.contains("beds destroyed")) return 1800;
        return -1;
    }

    private static String normalize(String value) {
        return ChatUtils.sanitizeSingleLine(value).toLowerCase(Locale.ROOT);
    }
}
