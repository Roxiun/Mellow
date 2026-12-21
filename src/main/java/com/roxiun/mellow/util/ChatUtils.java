package com.roxiun.mellow.util;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.command.ICommandSender;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.IChatComponent;

public final class ChatUtils {

    private static final String PREFIX = "§r§8[§5Mellow§8]§r ";
    private static final String MULTILINE_PREFIX = "§r§5▐§r ";
    // Minecraft 1.8.9 limits the entire chat packet, including the command, to 100 characters.
    private static final int MAX_OUTBOUND_CHAT_LENGTH = 100;

    private ChatUtils() {}

    public static void sendMessage(String message) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.thePlayer == null) {
            return;
        }
        mc.thePlayer.addChatMessage(new ChatComponentText(PREFIX + message));
    }

    public static void sendMessage(IChatComponent message) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.thePlayer == null) {
            return;
        }
        mc.thePlayer.addChatMessage(new ChatComponentText(PREFIX).appendSibling(message));
    }

    public static void sendCommandMessage(ICommandSender sender, String message) {
        sender.addChatMessage(new ChatComponentText(PREFIX + message));
    }

    public static void sendCommandMessage(ICommandSender sender, IChatComponent message) {
        sender.addChatMessage(new ChatComponentText(PREFIX).appendSibling(message));
    }

    public static void sendMultilineCommandMessage(ICommandSender sender, String message) {
        sendMultilineCommandMessage(sender, new ChatComponentText(message));
    }

    public static void sendMultilineCommandMessage(ICommandSender sender, IChatComponent message) {
        sender.addChatMessage(new ChatComponentText(MULTILINE_PREFIX).appendSibling(message));
    }

    public static void sendMultilineCommandMessage(ICommandSender sender, List<String> messages) {
        for (String msg : messages) {
            sendMultilineCommandMessage(sender, msg);
        }
    }

    public static void sendChatCommandMessage(String commandPrefix, String message) {
        String command = formatChatCommandMessage(commandPrefix, message);
        Minecraft mc = Minecraft.getMinecraft();
        if (command != null && mc != null && mc.thePlayer != null) {
            mc.thePlayer.sendChatMessage(command);
        }
    }

    static String formatChatCommandMessage(String commandPrefix, String message) {
        if (commandPrefix == null || commandPrefix.trim().isEmpty() || message == null) {
            return null;
        }
        String prefix = commandPrefix.trim();
        if (!prefix.startsWith("/")) {
            prefix = "/" + prefix;
        }
        String text = stripFormatting(message).replace('\r', ' ').replace('\n', ' ').trim();
        int available = MAX_OUTBOUND_CHAT_LENGTH - prefix.length() - 1;
        if (text.isEmpty() || available < 4) {
            return null;
        }
        if (text.length() > available) {
            int end = available - 3;
            // Do not cut a supplementary Unicode character in half.
            if (Character.isHighSurrogate(text.charAt(end - 1))) {
                end--;
            }
            text = text.substring(0, end) + "...";
        }
        return prefix + " " + text;
    }

    /** Strips Minecraft section-sign formatting codes without regex compilation. */
    public static String stripFormatting(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        int first = value.indexOf('§');
        if (first < 0) {
            return value;
        }
        StringBuilder out = new StringBuilder(value.length());
        out.append(value, 0, first);
        int len = value.length();
        for (int i = first; i < len; i++) {
            if (value.charAt(i) == '§' && i + 1 < len) {
                i++;
                continue;
            }
            out.append(value.charAt(i));
        }
        return out.toString();
    }

    /** Strips formatting codes and collapses whitespace/control chars into single spaces. */
    public static String sanitizeSingleLine(String value) {
        String stripped = stripFormatting(value);
        if (stripped.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder(stripped.length());
        boolean inSpace = true;
        for (int i = 0; i < stripped.length(); i++) {
            char c = stripped.charAt(i);
            if (Character.isWhitespace(c) || Character.isISOControl(c)) {
                if (!inSpace) {
                    out.append(' ');
                    inSpace = true;
                }
            } else {
                out.append(c);
                inSpace = false;
            }
        }
        if (out.length() > 0 && out.charAt(out.length() - 1) == ' ') {
            out.setLength(out.length() - 1);
        }
        return out.toString();
    }
}
