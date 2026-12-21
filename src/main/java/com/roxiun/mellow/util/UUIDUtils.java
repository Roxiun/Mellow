package com.roxiun.mellow.util;

import java.util.Locale;
import java.util.UUID;

public final class UUIDUtils {

    private UUIDUtils() {}

    /** Parses either a 32-char compact or 36-char hyphenated UUID string. */
    public static UUID fromString(String value) {
        if (value == null) {
            throw new IllegalArgumentException("UUID string cannot be null");
        }
        String trimmed = value.trim();
        if (trimmed.length() == 32 && isHex(trimmed)) {
            long mostSig = Long.parseUnsignedLong(trimmed.substring(0, 16), 16);
            long leastSig = Long.parseUnsignedLong(trimmed.substring(16, 32), 16);
            return new UUID(mostSig, leastSig);
        }
        return UUID.fromString(trimmed);
    }

    /** Returns null instead of throwing if the input is not a valid UUID. */
    public static UUID tryFromString(String value) {
        if (value == null) {
            return null;
        }
        try {
            return fromString(value);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    /** Formats a UUID as a 32-character lowercase hex string without hyphens. */
    public static String toCompact(UUID uuid) {
        if (uuid == null) {
            return "";
        }
        return formatCompact(uuid.getMostSignificantBits(), uuid.getLeastSignificantBits());
    }

    /**
     * Normalizes a UUID or username identifier for cache keys:
     * hyphenated UUIDs become 32-char lowercase hex; other strings are trimmed & lowercased.
     */
    public static String normalizeIdentifier(String value) {
        if (value == null) {
            return "";
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return "";
        }
        if (trimmed.length() == 36 && isHyphenatedUuid(trimmed)) {
            StringBuilder compact = new StringBuilder(32);
            for (int i = 0; i < 36; i++) {
                char c = trimmed.charAt(i);
                if (c != '-') {
                    compact.append(Character.toLowerCase(c));
                }
            }
            return compact.toString();
        }
        return trimmed.toLowerCase(Locale.ROOT);
    }

    /** Returns a 32-char lowercase hex UUID, or empty string if the input is not a valid UUID. */
    public static String normalizeUuid(String value) {
        String normalized = normalizeIdentifier(value);
        return isCompactUuid(normalized) ? normalized : "";
    }

    /** Formats a 32-char compact UUID with hyphens, or returns the input unchanged if not compact. */
    public static String toDashed(String compact) {
        if (!isCompactUuid(compact)) {
            return compact;
        }
        return new StringBuilder(36)
            .append(compact, 0, 8).append('-')
            .append(compact, 8, 12).append('-')
            .append(compact, 12, 16).append('-')
            .append(compact, 16, 20).append('-')
            .append(compact, 20, 32)
            .toString();
    }

    public static boolean isCompactUuid(String value) {
        return value != null && value.length() == 32 && isHex(value);
    }

    private static boolean isHyphenatedUuid(String value) {
        if (value.charAt(8) != '-' || value.charAt(13) != '-'
            || value.charAt(18) != '-' || value.charAt(23) != '-') {
            return false;
        }
        for (int i = 0; i < 36; i++) {
            if (i == 8 || i == 13 || i == 18 || i == 23) {
                continue;
            }
            if (!isHexChar(value.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private static boolean isHex(String value) {
        for (int i = 0; i < value.length(); i++) {
            if (!isHexChar(value.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private static boolean isHexChar(char c) {
        return (c >= '0' && c <= '9')
            || (c >= 'a' && c <= 'f')
            || (c >= 'A' && c <= 'F');
    }

    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private static String formatCompact(long msb, long lsb) {
        char[] out = new char[32];
        writeHex(out, 0, msb);
        writeHex(out, 16, lsb);
        return new String(out);
    }

    private static void writeHex(char[] out, int offset, long value) {
        for (int i = 15; i >= 0; i--) {
            out[offset + i] = HEX[(int) (value & 0xF)];
            value >>>= 4;
        }
    }
}
