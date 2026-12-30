package com.baylor.code.analysis.cli;

import picocli.CommandLine;
import picocli.CommandLine.Command;

/** Root Picocli command; {@code index} and {@code render-call-graph} are added as subcommands. */
@Command(name = "static-analysis",
        description = "AST-based source indexer and call-graph renderer.",
        mixinStandardHelpOptions = true)
public class StaticAnalysisCli implements Runnable {

    @Override
    public void run() {
        CommandLine.usage(this, System.out);
    }
}