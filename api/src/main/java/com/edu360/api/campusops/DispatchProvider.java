package com.edu360.api.campusops;

public interface DispatchProvider {
    boolean supports(String channel);
    DispatchProviderResult send(DispatchMessage message);

    /** True only when the adapter can accept this channel with its current deployment configuration. */
    default boolean isConfigured(String channel) { return supports(channel); }
}
