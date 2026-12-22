package com.baylorgenetics.core.boot;

/**
 * Headless vs app profile switches, read from system properties.
 *
 * <p>{@code baylor.core.profile=headless} is for stdio tools (MCP servers): logging
 * goes to stderr, the BeanShell telnetd and process monitor stay off, and pool /
 * scheduler threads are daemons so the JVM can exit when stdin closes. The default
 * profile ({@code app}) keeps the historical behaviour.</p>
 */
public final class CoreProfile {

	public static final String PROFILE_PROPERTY = "baylor.core.profile";
	public static final String LOG_TARGET_PROPERTY = "baylor.core.log.target";
	public static final String LOG_LEVEL_PROPERTY = "baylor.core.log.level";
	public static final String SHELL_ENABLED_PROPERTY = "baylor.shell.enabled";
	public static final String PROCESS_MONITOR_PROPERTY = "baylor.processmonitor.enabled";
	public static final String DAEMON_THREADS_PROPERTY = "baylor.core.daemonThreads";

	public static final String PROFILE_APP = "app";
	public static final String PROFILE_HEADLESS = "headless";

	public static final String LOG_STDOUT = "stdout";
	public static final String LOG_STDERR = "stderr";
	/** Leave the application's own logback configuration untouched. */
	public static final String LOG_EXTERNAL = "external";

	private CoreProfile() {
	}

	public static boolean headless() {
		return PROFILE_HEADLESS.equalsIgnoreCase(prop(PROFILE_PROPERTY, PROFILE_APP));
	}

	/** {@code stdout} | {@code stderr} | {@code external}. Headless defaults to stderr. */
	public static String logTarget() {
		return prop(LOG_TARGET_PROPERTY, headless() ? LOG_STDERR : LOG_STDOUT).toLowerCase();
	}

	public static String logLevel() {
		return prop(LOG_LEVEL_PROPERTY, "INFO").toUpperCase();
	}

	public static boolean shellEnabled() {
		return bool(SHELL_ENABLED_PROPERTY, !headless());
	}

	public static boolean processMonitorEnabled() {
		return bool(PROCESS_MONITOR_PROPERTY, !headless());
	}

	public static boolean daemonThreads() {
		return bool(DAEMON_THREADS_PROPERTY, headless());
	}

	private static String prop(String name, String def) {
		String v = System.getProperty(name);
		return (v == null || v.isBlank()) ? def : v.trim();
	}

	private static boolean bool(String name, boolean def) {
		String v = System.getProperty(name);
		return (v == null || v.isBlank()) ? def : Boolean.parseBoolean(v.trim());
	}
}
