package com.baylorgenetics.core.boot;

import org.slf4j.LoggerFactory;

import com.baylorgenetics.core.CoreComponent;
import com.baylorgenetics.core.DroneCoreApp;

/**
 * Test-only bootstrap: boots core under whatever profile the JVM was launched
 * with, writes harness facts to stderr, then returns so the JVM must exit.
 */
public final class HeadlessBootMain {

    private HeadlessBootMain() {
    }

    public static void main(String[] args) {
        CoreComponent comp = DroneCoreApp.createCore();
        LoggerFactory.getLogger(HeadlessBootMain.class).info("headless boot probe");
        System.err.println("PROFILE_HEADLESS=" + CoreProfile.headless());
        System.err.println("LOG_TARGET=" + CoreProfile.logTarget());
        System.err.println("SHELL_STARTED=" + comp.beanShellSrv().isStarted());
        System.err.println("SCHEDULER_DAEMON="
                + comp.scheduler().getThreadFactory().newThread(() -> { }).isDaemon());
        System.err.println("POOL_DAEMON="
                + comp.threadPool().getThreadFactory().newThread(() -> { }).isDaemon());
    }
}
