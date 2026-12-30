package com.baylor.code.analysis;

import com.baylor.code.analysis.cli.IndexCommand;
import com.baylor.code.analysis.cli.RenderCallGraphCommand;
import com.baylor.code.analysis.cli.StaticAnalysisCli;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.ConfigurableApplicationContext;
import picocli.CommandLine;

/**
 * Entry point for the static code analysis tool. Boots the Spring context (so the JPA
 * schema is validated against the local PostgreSQL), then hands control to a hand-wired
 * Picocli {@link CommandLine} whose subcommands ({@code index}, {@code render-call-graph})
 * are Spring beans injected from that context.
 *
 * <p>Invoked directly during development ({@code java -jar static-analysis.jar index
 * --full-reindex}) or spawned by the unified CLI's {@code run} command from within
 * {@code baylor-agentic-tools.jar}. Repository discovery config is read from the classpath
 * {@code repositories.yaml} by default; override with {@code --repositories-config}.</p>
 */
@SpringBootApplication
public class StaticAnalysisApplication {

    public static void main(String[] args) {
        ConfigurableApplicationContext context =
                SpringApplication.run(StaticAnalysisApplication.class, args);
        CommandLine commandLine = new CommandLine(new StaticAnalysisCli());
        commandLine.addSubcommand(context.getBean(IndexCommand.class));
        commandLine.addSubcommand(context.getBean(RenderCallGraphCommand.class));
        int exitCode = commandLine.execute(args);
        context.close();
        System.exit(exitCode);
    }
}

