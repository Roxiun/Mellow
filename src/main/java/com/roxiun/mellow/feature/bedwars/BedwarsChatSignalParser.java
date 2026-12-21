package com.roxiun.mellow.feature.bedwars;

import java.util.Locale;
import java.util.regex.Pattern;

public final class BedwarsChatSignalParser {

    // Same sender syntax used by pregame chat handling; do not assume a purchase sender format.
    private static final Pattern PLAYER_CHAT = Pattern.compile("^(?:\\[.*?\\]\\s*)*(\\w{3,16})(?::| ») .*$");

    private BedwarsChatSignalParser() {}

    private static boolean isPlayerChat(String message) {
        return (message.indexOf(':') >= 0 || message.indexOf('»') >= 0)
            && PLAYER_CHAT.matcher(message).matches();
    }

    public static boolean isBedwarsStartMessage(String message) {
        return message != null
            && message.contains("Protect your bed and destroy the enemy beds.")
            && message.indexOf(':') < 0
            && !message.contains("SHOUT");
    }

    public static boolean isBedwarsRespawnMessage(String message) {
        return message != null
            && message.contains("You will respawn because you still have a bed!")
            && message.indexOf(':') < 0
            && !message.contains("SHOUT");
    }

    public static boolean isPregameCountdownMessage(String message) {
        return message != null
            && message.startsWith("The game starts in ")
            && message.contains(" seconds!");
    }

    public static boolean isPurchaseMessage(String message) {
        return message != null
            && message.toLowerCase(Locale.ROOT).contains("purchased")
            && !isPlayerChat(message);
    }

    public static boolean isTrapSignalMessage(String message) {
        if (message == null) {
            return false;
        }
        String lower = message.toLowerCase(Locale.ROOT);
        boolean matchesSignal = lower.contains("trap was set off!")
            || lower.contains("reveal trap set off")
            || (lower.contains("removed") && lower.contains("trap from the queue"));
        return matchesSignal && !isPlayerChat(message);
    }
}
