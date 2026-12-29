package com.baylorgenetics.agentic.cli;

import java.io.PrintStream;
import java.util.List;

import com.baylorgenetics.agentic.mcp.AgenticPaths;
import com.baylorgenetics.agentic.mcp.McpModule;
import com.baylorgenetics.agentic.mcp.McpServerLauncher;
import com.baylorgenetics.core.boot.CoreProfile;
import com.baylorgenetics.core.logger.DroneLogConfigurator;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Single-jar entry point for the Baylor agentic tools. Running the jar with no arguments
 * prints instructions; subcommands: serve, doctor, install, help.
 */
public final class BaylorAgenticMain {

    private BaylorAgenticMain() {
    }

    public static void main(String[] args) throws Exception {
        System.exit(run(args, System.out, System.err));
    }

    static int run(String[] args, PrintStream out, PrintStream err) throws Exception {
        setHeadlessProperties();

        String cmd = args.length == 0 ? "help" : args[0];
        List<String> rest = args.length <= 1 ? List.of() : List.of(args).subList(1, args.length);
        ObjectMapper mapper = McpModule.newMapper();
        AgenticPaths paths = new AgenticPaths(System::getenv);

        switch (cmd) {
            case "help", "--help", "-h" -> {
                out.println(Help.text());
                return 0;
            }
            case "serve" -> {
                if (rest.isEmpty()) {
                    err.println("usage: java -jar baylor-agentic-tools.jar serve <server-name>");
                    return 2;
                }
                ServerRegistry registry = ServerRegistry.load();
                McpServerLauncher launcher = registry.resolve(rest.get(0));
                if (launcher == null) {
                    err.println("unknown server: " + rest.get(0) + " (known: " + registry.names() + ")");
                    return 2;
                }
                launcher.serve();
                return 0;
            }
            case "doctor" -> {
                return new Doctor(paths, mapper).run(out);
            }
            case "install" -> {
                if (rest.isEmpty()) {
                    err.println("usage: java -jar baylor-agentic-tools.jar install cline");
                    return 2;
                }
                new Installer(paths, mapper).install(rest.get(0), out);
                return 0;
            }
            default -> {
                err.println("unknown command: " + cmd);
                out.println(Help.text());
                return 2;
            }
        }
    }

    /**
     * MCP servers are stdio programs: keep core logging on stderr and disable the telnetd
     * shell / process monitor / non-daemon threads. Set before any core or logback class is
     * touched so the status listener and profile are honored on first use.
     */
    private static void setHeadlessProperties() {
        System.setProperty("baylor.core.profile", "headless");
        System.setProperty("baylor.core.log.level", "warn");
        System.setProperty("logback.statusListenerClass", "ch.qos.logback.core.status.NopStatusListener");
        // Force stderr + WARN before anything logs. The executable jar bundles several
        // logback.xml files (core's is stdout/INFO); without this, a pre-init log line
        // (e.g. BeanShellSessiond's "socket not bound") would land on stdout and corrupt
        // the MCP stream.
        DroneLogConfigurator.configure(CoreProfile.LOG_STDERR, "warn");
    }
}
