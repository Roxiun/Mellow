package com.roxiun.mellow.api;

public enum FetchFailureReason {
    MISSING_API_KEY,
    UUID_UNAVAILABLE,
    RATE_LIMITED,
    NETWORK_ERROR,
    NO_PLAYER_DATA,
    PARSE_ERROR,
    PROVIDER_ERROR,
    UNKNOWN
}
