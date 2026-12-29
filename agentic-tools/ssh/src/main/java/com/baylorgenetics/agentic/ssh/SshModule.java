package com.baylorgenetics.agentic.ssh;

import javax.inject.Singleton;

import com.baylorgenetics.agentic.mcp.McpServerInfo;
import com.baylorgenetics.agentic.mcp.McpTool;

import dagger.Module;
import dagger.Provides;
import dagger.multibindings.IntoSet;

/** baylor-ssh bindings: server identity and the two MCP tools. */
@Module
public class SshModule {

    public static final String SERVER_NAME = "baylor-ssh-mcp";
    public static final String SERVER_VERSION = "0.1.0";

    static final String INSTRUCTIONS =
            "Call ssh_list_hosts first; ssh_exec accepts only those aliases. "
                    + "Prefer readOnly hosts and non-mutating commands; confirm with the user before changing anything.";

    @Provides
    @Singleton
    McpServerInfo serverInfo() {
        return McpServerInfo.of(SERVER_NAME, SERVER_VERSION, INSTRUCTIONS);
    }

    @Provides
    @Singleton
    ProcessRunner processRunner(SshExecutor impl) {
        return impl;
    }

    @Provides
    @IntoSet
    McpTool<?, ?> sshListHosts(SshListHostsTool tool) {
        return tool;
    }

    @Provides
    @IntoSet
    McpTool<?, ?> sshExec(SshExecTool tool) {
        return tool;
    }
}
