package com.baylorgenetics.agentic.ssh;

import java.util.Set;
import java.util.regex.Pattern;

/**
 * Read-only guardrail: first-token allowlist plus a few subcommand rules.
 * A guardrail, not a sandbox — remove an alias from config to revoke access.
 */
public final class ReadOnlyGuard {

    static final Set<String> ALLOW = Set.of(
            "ls", "ll", "cat", "head", "tail", "grep", "egrep", "fgrep", "zcat", "wc", "stat",
            "file", "df", "du", "free", "uptime", "uname", "hostname", "whoami", "id", "date",
            "ps", "pgrep", "pstree", "ss", "netstat", "ip", "echo", "sort", "uniq", "cut", "tr",
            "dmesg", "lsblk", "mount", "lsof", "nproc", "lscpu", "vmstat", "iostat", "getent",
            "dig", "nslookup", "systemctl", "journalctl");

    static final Set<String> SYSTEMCTL_OK = Set.of(
            "status", "is-active", "is-failed", "is-enabled", "list-units", "list-timers", "show", "cat");

    static final Pattern JOURNAL_BAD =
            Pattern.compile("^--(vacuum|rotate|flush|sync|relinquish|setup-keys|update-catalog)");

    static final Pattern META = Pattern.compile("[><;&|`]|\\$\\(");

    private ReadOnlyGuard() {
    }

    /** Returns null if allowed, else the reason string. */
    public static String violation(String command) {
        String c = command.stripLeading();
        if (c.indexOf('\n') >= 0 || c.indexOf('\r') >= 0) {
            return "multi-line commands are not allowed on a readOnly host";
        }
        if (META.matcher(c).find()) {
            return "shell metacharacters (>, <, ;, &, |, backticks, $(...)) are not allowed on a readOnly host";
        }
        String[] words = c.split("\\s+");
        String first = words.length > 0 ? words[0] : "";
        int slash = first.lastIndexOf('/');
        if (slash >= 0) {
            first = first.substring(slash + 1);
        }
        if ("systemctl".equals(first)) {
            String sub = null;
            for (int i = 1; i < words.length; i++) {
                if (!words[i].startsWith("-")) {
                    sub = words[i];
                    break;
                }
            }
            if (sub == null || !SYSTEMCTL_OK.contains(sub)) {
                return "systemctl '" + (sub == null ? "" : sub) + "' is not allowed on a readOnly host";
            }
            return null;
        }
        if ("journalctl".equals(first)) {
            for (int i = 1; i < words.length; i++) {
                if (JOURNAL_BAD.matcher(words[i]).find()) {
                    return "journalctl option '" + words[i] + "' is not allowed on a readOnly host";
                }
            }
            return null;
        }
        if (!ALLOW.contains(first)) {
            return "'" + first + "' is not in the readOnly allowlist";
        }
        return null;
    }
}
