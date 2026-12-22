package com.baylorgenetics.agentic.ssh;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

final class TestSupport {

    /** Sample allowlist used by the tool tests: one readOnly host, one user-less, one writable. */
    static final String HOSTS = """
            {
              "hosts": {
                "kafkaqa01": { "hostname": "10.27.117.54", "port": 22, "user": "testuser",
                               "environment": "qa", "description": "read-only smoke host", "readOnly": true },
                "nouser": { "hostname": "10.27.117.55", "environment": "qa",
                            "description": "username-agnostic entry", "readOnly": true },
                "writable": { "hostname": "10.27.117.56", "user": "deploy", "readOnly": false }
              }
            }
            """;

    private TestSupport() {
    }

    static Path write(Path dir, String name, String content) throws IOException {
        Path p = dir.resolve(name);
        Files.createDirectories(p.getParent());
        Files.writeString(p, content, StandardCharsets.UTF_8);
        return p;
    }

    /** Loader bound to a temp config file; env is otherwise empty (no HOME, no bin overrides). */
    static SshConfigLoader loader(Path configFile) {
        Map<String, String> env = new HashMap<>();
        env.put("BAYLOR_SSH_CONFIG", configFile.toString());
        return new SshConfigLoader(env::get);
    }

    /** Java executable of the running JVM (used to launch FakeSsh / the server as a child process). */
    static String javaBin() {
        Path bin = Path.of(System.getProperty("java.home"), "bin", "java");
        if (Files.isExecutable(bin)) {
            return bin.toString();
        }
        return bin + ".exe";
    }
}
