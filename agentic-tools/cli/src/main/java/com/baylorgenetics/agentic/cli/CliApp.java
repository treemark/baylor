package com.baylorgenetics.agentic.cli;

import java.io.PrintStream;
import java.util.List;

import javax.inject.Inject;
import javax.inject.Singleton;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.baylorgenetics.agentic.mcp.McpServerLauncher;
import com.baylorgenetics.core.lifecycle.LifeCycleListener;
import com.baylorgenetics.core.registry.ImplementationRegistry;

/**
 * Startup owner and command dispatcher for the single-jar CLI. Registered as a
 * {@link LifeCycleListener} so readiness is logged once core fires its listeners.
 */
@Singleton
public class CliApp implements LifeCycleListener {

    private static final Logger log = LoggerFactory.getLogger(CliApp.class);

    private final ServerRegistry registry;
    private final Doctor doctor;
    private final Installer installer;
    private final StaticAnalysisRunner runner;

    @Inject
    public CliApp(ImplementationRegistry registry, ServerRegistry servers, Doctor doctor, Installer installer,
                  StaticAnalysisRunner runner) {
        this.registry = servers;
        this.doctor = doctor;
        this.installer = installer;
        this.runner = runner;
        registry.register(this);
    }

    @Override
    public void onStartup() {
        log.info("baylor-agentic-tools ready ({} servers)", registry.names().size());
    }

    int run(String[] args, PrintStream out, PrintStream err) throws Exception {
        String cmd = args.length == 0 ? "help" : args[0];
        List<String> rest = args.length <= 1 ? List.of() : List.of(args).subList(1, args.length);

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
                McpServerLauncher launcher = registry.resolve(rest.get(0));
                if (launcher == null) {
                    err.println("unknown server: " + rest.get(0) + " (known: " + registry.names() + ")");
                    return 2;
                }
                launcher.serve();
                return 0;
            }
            case "doctor" -> {
                return doctor.run(out);
            }
            case "install" -> {
                if (rest.isEmpty()) {
                    err.println("usage: java -jar baylor-agentic-tools.jar install cline");
                    return 2;
                }
                installer.install(rest.get(0), out);
                return 0;
            }
            case "run" -> {
                if (rest.isEmpty()) {
                    err.println("usage: java -jar baylor-agentic-tools.jar run <index|render-call-graph> [args...]");
                    return 2;
                }
                return runner.run(rest);
            }
            default -> {
                err.println("unknown command: " + cmd);
                out.println(Help.text());
                return 2;
            }
        }
    }
}
