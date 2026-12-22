package com.baylorgenetics.agentic.ssh;

import java.util.List;

/** Result for {@code ssh_list_hosts}. */
public record SshListHostsResult(int count, List<HostRow> hosts) {

    public record HostRow(
            String alias,
            String hostname,
            Integer port,
            String user,
            String destination,
            String environment,
            String description,
            boolean readOnly) {
    }
}
