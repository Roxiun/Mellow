package com.roxiun.mellow.lists;

/** Persisted entry in a local player list (blacklist, annoylist, or tag ignore list). */
public final class PlayerListEntry {

    public static final String EXTERNAL_IMPORT_REASON = "Added from external file";
    public static final String TXT_IMPORT_REASON = "Added from TXT file";

    // Field names are serialized directly to JSON; keep them unchanged for file compatibility.
    private final String name;
    private final String reason;

    public PlayerListEntry(String name, String reason) {
        this.name = name;
        this.reason = reason;
    }

    public String getName() {
        return name;
    }

    public String getReason() {
        return reason;
    }

    public static boolean isImportPlaceholderReason(String reason) {
        if (reason == null) {
            return false;
        }
        String trimmed = reason.trim();
        return trimmed.equalsIgnoreCase(EXTERNAL_IMPORT_REASON)
            || trimmed.equalsIgnoreCase(TXT_IMPORT_REASON);
    }

    /** Returns a clean user-provided reason, or empty string for missing/placeholder reasons. */
    public static String cleanDisplayReason(String reason) {
        if (reason == null) {
            return "";
        }
        String trimmed = reason.trim();
        if (trimmed.isEmpty() || "(none)".equalsIgnoreCase(trimmed) || isImportPlaceholderReason(trimmed)) {
            return "";
        }
        return trimmed;
    }

    /** Formats " §7- §c<reason>" when a meaningful reason exists, or empty string otherwise. */
    public static String formatAlertReasonSuffix(String reason) {
        String clean = cleanDisplayReason(reason);
        return clean.isEmpty() ? "" : " §7- §c" + clean;
    }

    /** Formats local blacklist detail for /bw command output. */
    public static String formatLocalBlacklistWarning(PlayerListEntry entry) {
        String clean = entry == null ? "" : cleanDisplayReason(entry.getReason());
        return clean.isEmpty()
            ? "§4This player is on your local blacklist."
            : "§4This player is on your local blacklist: §c" + clean;
    }
}
