package com.baylorgenetics.agentic.mcp;

import java.nio.file.Path;
import java.util.function.Function;

import javax.inject.Inject;
import javax.inject.Singleton;

/**
 * Shared locations for agentic tools. {@code ~/.baylor-agentic/} holds
 * machine-specific state (allowlists, known hosts, audit logs) that is never
 * committed to the repo.
 */
@Singleton
public class AgenticPaths {

    public static final String DIR_NAME = ".baylor-agentic";

    private final Function<String, String> lookup;

    @Inject
    public AgenticPaths() {
        this(System::getenv);
    }

    /** Test seam: binds lookups to a fixed environment. */
    public AgenticPaths(Function<String, String> lookup) {
        this.lookup = lookup;
    }

    /** Environment variable value, or null when unset. */
    public String env(String name) {
        return lookup.apply(name);
    }

    /** {@code $HOME}, else {@code %USERPROFILE%}, else {@code "."}. */
    public Path home() {
        String h = env("HOME");
        if (h == null || h.isEmpty()) {
            h = env("USERPROFILE");
        }
        return Path.of((h == null || h.isEmpty()) ? "." : h);
    }

    /** {@code ~/.baylor-agentic} */
    public Path stateDir() {
        return home().resolve(DIR_NAME);
    }

    /** {@code ~/.baylor-agentic/<name>} */
    public Path stateFile(String name) {
        return stateDir().resolve(name);
    }

    /**
     * Resolves a path setting: {@code ~/x} against home, an absolute path as is,
     * anything else against {@code base}. Always returns a forward-slash path so
     * messages read the same on Windows and Unix.
     */
    public String under(Path base, String setting) {
        if (setting.startsWith("~/") || setting.startsWith("~\\")) {
            return slash(home().resolve(setting.substring(2)));
        }
        if (isAbsolute(setting)) {
            return slash(Path.of(setting));
        }
        return slash(base.resolve(setting));
    }

    /** Operator-facing path form (forward slashes). */
    public static String slash(Path p) {
        return p.toString().replace('\\', '/');
    }

    static boolean isAbsolute(String p) {
        return p.matches("^[A-Za-z]:[\\\\/].*") || p.startsWith("/") || p.startsWith("\\");
    }
}
