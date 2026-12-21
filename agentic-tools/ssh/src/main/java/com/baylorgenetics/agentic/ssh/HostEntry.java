package com.baylorgenetics.agentic.ssh;

/**
 * One allowlisted host.
 *
 * @param port            0 = let ssh decide (no {@code -p})
 * @param user            "" = let ssh decide (bare destination)
 * @param keyFileOverride null = inherit config default; "" = pass no {@code -i}
 */
public record HostEntry(
        String hostname,
        int port,
        String user,
        String keyFileOverride,
        String environment,
        String description,
        boolean readOnly) {

    public String destination() {
        return user.isEmpty() ? hostname : user + "@" + hostname;
    }
}
