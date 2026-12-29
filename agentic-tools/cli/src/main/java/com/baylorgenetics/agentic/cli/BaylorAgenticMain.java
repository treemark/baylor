package com.baylorgenetics.agentic.cli;

import java.io.PrintStream;

import com.baylorgenetics.core.boot.CoreProfile;
import com.baylorgenetics.core.logger.DroneLogConfigurator;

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

        // Same bootstrap as the MCP servers: materialize the app graph (which registers
        // the lifecycle listener), then init core so logging and onStartup fire.
        CliComponent component = DaggerCliComponent.create();
        CliApp app = component.app();
        component.core().init();

        return app.run(args, out, err);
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
