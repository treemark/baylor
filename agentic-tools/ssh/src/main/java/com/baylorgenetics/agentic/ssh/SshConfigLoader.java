package com.baylorgenetics.agentic.ssh;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Loads ssh-hosts.json. Config path: {@code $BAYLOR_SSH_CONFIG}, else
 * {@code $HOME/.baylor-agentic/ssh-hosts.json}. Relative path settings resolve
 * against the config file's directory; {@code ~/} resolves against home.
 */
public final class SshConfigLoader {

    static final String DEFAULT_KEY_FILE = "~/.ssh/baylor-agent_ed25519";
    static final String DEFAULT_KNOWN_HOSTS = "ssh/known_hosts";
    static final String DEFAULT_AUDIT_DIR = "audit";
    static final int DEFAULT_CONNECT_TIMEOUT = 10;
    static final int DEFAULT_TIMEOUT = 60;
    static final int DEFAULT_MAX_OUTPUT = 65536;

    private static final String[] SSH_CANDIDATES = {"C:/Program Files/Git/usr/bin/ssh.exe"};

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final Function<String, String> env;

    public SshConfigLoader() {
        this(System::getenv);
    }

    SshConfigLoader(Function<String, String> env) {
        this.env = env;
    }

    /** Thrown with the operator-facing message (matches the Perl server's error strings). */
    public static final class ConfigException extends RuntimeException {
        public ConfigException(String message) {
            super(message);
        }
    }

    public SshConfig load() {
        Path path = configPath();
        if (!Files.isRegularFile(path)) {
            throw new ConfigException("config not found: " + slash(path));
        }
        String raw;
        try {
            raw = Files.readString(path, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new ConfigException("cannot read config: " + slash(path) + " (" + e.getMessage() + ")");
        }
        JsonNode root;
        try {
            root = MAPPER.readTree(raw);
        } catch (IOException e) {
            root = null;
        }
        if (root == null || !root.isObject()) {
            throw new ConfigException("config is not valid JSON: " + slash(path));
        }

        Path base = path.toAbsolutePath().getParent();
        JsonNode d = root.get("defaults");
        if (d == null || !d.isObject()) {
            d = MAPPER.createObjectNode();
        }

        String keyDefault = d.hasNonNull("keyFile") ? text(d, "keyFile") : DEFAULT_KEY_FILE;
        String knownHostsDefault = d.hasNonNull("knownHostsFile") ? text(d, "knownHostsFile") : DEFAULT_KNOWN_HOSTS;
        String auditDefault = d.hasNonNull("auditDir") ? text(d, "auditDir") : DEFAULT_AUDIT_DIR;

        Map<String, HostEntry> hosts = new TreeMap<>();
        JsonNode h = root.get("hosts");
        if (h != null && h.isObject()) {
            Iterator<Map.Entry<String, JsonNode>> it = h.fields();
            while (it.hasNext()) {
                Map.Entry<String, JsonNode> e = it.next();
                JsonNode v = e.getValue();
                if (v == null || !v.isObject()) {
                    continue;
                }
                String hostname = text(v, "hostname");
                if (hostname.isEmpty()) {
                    continue;
                }
                hosts.put(e.getKey(), new HostEntry(
                        hostname,
                        intVal(v, "port", 0),
                        text(v, "user"),
                        v.has("keyFile") ? expandKey(base, text(v, "keyFile")) : null,
                        text(v, "environment"),
                        text(v, "description"),
                        boolVal(v, "readOnly")));
            }
        }

        return new SshConfig(
                path,
                resolveBin("BAYLOR_SSH_BIN", SSH_CANDIDATES, "ssh"),
                expandKey(base, keyDefault),
                Path.of(underBase(base, knownHostsDefault)),
                Path.of(underBase(base, auditDefault)),
                intVal(d, "connectTimeoutSec", DEFAULT_CONNECT_TIMEOUT),
                intVal(d, "timeoutSec", DEFAULT_TIMEOUT),
                intVal(d, "maxOutputBytes", DEFAULT_MAX_OUTPUT),
                hosts);
    }

    Path configPath() {
        String override = env.apply("BAYLOR_SSH_CONFIG");
        if (override != null && !override.isEmpty()) {
            return Path.of(override);
        }
        return Path.of(home(), ".baylor-agentic", "ssh-hosts.json");
    }

    private String home() {
        String h = env.apply("HOME");
        if (h == null || h.isEmpty()) {
            h = env.apply("USERPROFILE");
        }
        return (h == null || h.isEmpty()) ? "." : h;
    }

    private String resolveBin(String envName, String[] candidates, String fallback) {
        String fromEnv = env.apply(envName);
        if (fromEnv != null && !fromEnv.isEmpty() && Files.isRegularFile(Path.of(fromEnv))) {
            return fromEnv;
        }
        for (String c : candidates) {
            if (Files.isRegularFile(Path.of(c))) {
                return c;
            }
        }
        return fallback;
    }

    /** Resolve a path setting: {@code ~/x} against home, relative against the config dir. */
    String underBase(Path base, String p) {
        if (p.startsWith("~/") || p.startsWith("~\\")) {
            return slash(Path.of(home(), p.substring(2)));
        }
        return isAbs(p) ? slash(Path.of(p)) : slash(base.resolve(p));
    }

    /**
     * Resolve a keyFile setting. Empty, "none" or "ssh-config" means: pass no
     * {@code -i} and let ssh use its own identity resolution.
     */
    String expandKey(Path base, String p) {
        if (p == null) {
            return "";
        }
        String trimmed = p.trim();
        if (trimmed.isEmpty() || trimmed.equalsIgnoreCase("none") || trimmed.equalsIgnoreCase("ssh-config")) {
            return "";
        }
        return underBase(base, trimmed);
    }

    private static boolean isAbs(String p) {
        return p.matches("^[A-Za-z]:[\\\\/].*") || p.startsWith("/") || p.startsWith("\\");
    }

    static String slash(Path p) {
        return p.toString().replace('\\', '/');
    }

    private static String text(JsonNode node, String field) {
        JsonNode n = node.get(field);
        return (n == null || n.isNull()) ? "" : n.asText("");
    }

    private static int intVal(JsonNode node, String field, int def) {
        JsonNode n = node.get(field);
        if (n == null || n.isNull()) {
            return def;
        }
        return n.asInt(def);
    }

    private static boolean boolVal(JsonNode node, String field) {
        JsonNode n = node.get(field);
        return n != null && n.asBoolean(false);
    }
}
