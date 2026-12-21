package com.roxiun.mellow.api;

public final class ProviderResult<T> {

    private final T value;
    private final FetchFailureReason failureReason;
    private final String error;
    private final String retryAfter;

    private ProviderResult(T value, FetchFailureReason failureReason, String error, String retryAfter) {
        this.value = value;
        this.failureReason = failureReason;
        this.error = error;
        this.retryAfter = retryAfter;
    }

    public static <T> ProviderResult<T> success(T value) {
        return new ProviderResult<>(value, null, null, null);
    }

    public static <T> ProviderResult<T> failure(String error) {
        return failure(FetchFailureReason.UNKNOWN, error, null);
    }

    public static <T> ProviderResult<T> failure(FetchFailureReason reason, String error) {
        return failure(reason, error, null);
    }

    public static <T> ProviderResult<T> failure(FetchFailureReason reason, String error, String retryAfter) {
        return new ProviderResult<>(
            null,
            reason == null ? FetchFailureReason.UNKNOWN : reason,
            error,
            retryAfter
        );
    }

    public boolean isSuccess() {
        return failureReason == null;
    }

    public T getValue() {
        return value;
    }

    public FetchFailureReason getFailureReason() {
        return failureReason;
    }

    public String getError() {
        return error;
    }

    public String getRetryAfter() {
        return retryAfter;
    }
}
