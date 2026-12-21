package com.baylorgenetics.agentic.ssh;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * Resolved ssh-hosts.json configuration.
 *
 * @param keyFile "" = pass no {@code -i} and let ssh resolve its own identities
 */
public record SshConfig(
        Path path,
        String sshBin,
        String keyFile,
        Path knownHostsFile,
        Path auditDir,
        int connectTimeoutSec,
        int timeoutSec,
        int maxOutputBytes,
        Map<String, HostEntry> hosts) {

    public List<String> sortedAliases() {
        return hosts.keySet().stream().sorted().toList();
    }
}
