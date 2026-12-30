package com.baylorgenetics.agentic.cli;

/** Static usage/help text for the single-jar CLI. */
final class Help {

    private Help() {
    }

    static String text() {
        return """
                Baylor agentic tools (baylor-agentic-tools.jar)

                Commands:
                  serve <name>        Run an MCP server over stdio (e.g. baylor-ssh-mcp).
                  doctor              Check which servers/skills are installed for your client.
                  install cline       Install the jar + register MCP servers + copy skills for Cline.
                  run <command>       Run the static-analysis tool (index | render-call-graph).
                  help                This text.

                Quick start:
                  1. java -jar baylor-agentic-tools.jar install cline
                  2. Reload Cline (or restart the IDE).
                  3. Verify with: java -jar baylor-agentic-tools.jar doctor

                Servers can be enabled/disabled individually in Cline's MCP settings
                (set "disabled": true on a server to opt out).
                """;
    }
}
