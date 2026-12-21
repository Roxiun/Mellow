package com.roxiun.mellow.api.hypixel;

public enum ProviderId {
    HYPIXEL_PUBLIC("Hypixel Public API"),
    NADESHIKO("Nadeshiko"),
    ABYSS("Abyss"),
    BORDIC("Bordic"),
    BEDLIFY("Bedlify"),
    SMART_KEYLESS("Smart Keyless");

    private static final ProviderId[] VALUES = values();
    private final String displayName;

    ProviderId(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }

    public static ProviderId fromConfigIndex(int index) {
        return index >= 0 && index < VALUES.length ? VALUES[index] : HYPIXEL_PUBLIC;
    }
}
