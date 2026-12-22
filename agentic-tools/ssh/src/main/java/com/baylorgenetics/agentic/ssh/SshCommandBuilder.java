package com.baylorgenetics.agentic.ssh;

import java.util.ArrayList;
import java.util.List;

import com.baylorgenetics.agentic.mcp.AgenticPaths;

/**
 * Builds the ssh argv:
 * {@code ssh [-i key -o IdentitiesOnly=yes] -o UserKnownHostsFile=... -o BatchMode=yes
 * -o ConnectTimeout=n -o StrictHostKeyChecking=yes -o LogLevel=ERROR [-p port] dest command}.
 */
public final class SshCommandBuilder {

    private SshCommandBuilder() {
    }

    public static List<String> build(SshConfig cfg, HostEntry host, String command) {
        String key = host.keyFileOverride() != null ? host.keyFileOverride() : cfg.keyFile();
        List<String> argv = new ArrayList<>();
        argv.add(cfg.sshBin());
        if (key != null && !key.isEmpty()) {
            argv.add("-i");
            argv.add(key);
            argv.add("-o");
            argv.add("IdentitiesOnly=yes");
        }
        argv.add("-o");
        argv.add("UserKnownHostsFile=" + AgenticPaths.slash(cfg.knownHostsFile()));
        argv.add("-o");
        argv.add("BatchMode=yes");
        argv.add("-o");
        argv.add("ConnectTimeout=" + cfg.connectTimeoutSec());
        argv.add("-o");
        argv.add("StrictHostKeyChecking=yes");
        argv.add("-o");
        argv.add("LogLevel=ERROR");
        if (host.port() != 0) {
            argv.add("-p");
            argv.add(Integer.toString(host.port()));
        }
        argv.add(host.destination());
        argv.add(command);
        return argv;
    }
}
