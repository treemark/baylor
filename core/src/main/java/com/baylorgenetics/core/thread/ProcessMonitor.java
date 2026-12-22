package com.baylorgenetics.core.thread;

import java.lang.Thread.State;
import java.lang.ref.Reference;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

import javax.inject.Inject;
import javax.inject.Singleton;

import lombok.extern.slf4j.Slf4j;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import com.baylorgenetics.core.boot.CoreProfile;
import com.baylorgenetics.core.lifecycle.LifeCycleListener;
import com.baylorgenetics.core.logger.LogEventQueue;
import com.baylorgenetics.core.perf.StackAwareStopWatch;
import com.baylorgenetics.core.registry.ImplementationList;
import com.baylorgenetics.core.registry.ImplementationRegistry;
import com.baylorgenetics.core.scheduler.CoreScheduler;
import com.baylorgenetics.core.shell.ShellOut;
import com.baylorgenetics.core.shell.ShellUtility;

import dagger.Lazy;

@Singleton
@Slf4j
public class ProcessMonitor implements LifeCycleListener {

    static ThreadLocal<ProcessInfo> processInfo = new ThreadLocal<ProcessInfo>();
    // private Set<ProcessInfo> activeProcesses =
    // Collections.synchronizedSet(new HashSet<ProcessInfo>());
    static final public Map<Thread, ProcessInfo> activeProcesses = new ConcurrentHashMap<Thread, ProcessInfo>();
    @Inject
    Lazy<LogEventQueue> logQueue;

    @Inject
    Lazy<ShellOut> out;

    Logger logger = LoggerFactory.getLogger(this.getClass());

    @Inject
    Lazy<CoreScheduler> scheduler;

    @Inject
    ImplementationList<StalledProcessEventListener> stallListeners;

    // static ProcessMonitor instance;

    static final int MAX_AGE_BEFORE_FLUSH = 5000;

    public static void tick() {
        if (processInfo.get() != null) {
            processInfo.get().registerTick();
        } else {
            log.warn("No active process.");
        }
    }

    public void checkForFlush(Class cls, String name) {
        tick();
        if (true)
            return;
        ProcessInfo info = processInfo.get();
        if (info != null) {
            if (System.currentTimeMillis() - info.eventDate() > MAX_AGE_BEFORE_FLUSH) {
                this.flushInfo(cls, name);
            }
        }

    }

    // public Set<ProcessInfo> getActiveProcesses() {
    // return this.activeProcesses;
    // }

    @Inject
    ProcessMonitor(ImplementationRegistry reg) {
        reg.register(this);
        reg.register(shellTool);
        // instance = this;
    }


//    private static ProcessInfo getProcessInfo() {
////        ProcessInfo info = processInfo.get();
////        if (info == null) {
////            throw new IllegalStateException("No process info set");
////        } else {
//        ProcessInfo info = new ProcessInfo();
//        info.setName("unknown");
//        info.registerTick();
//        info.setThread(Thread.currentThread());
//        info.setEventDate(System.currentTimeMillis());
//        activeProcesses.put(Thread.currentThread(), info);
//        processInfo.set(info);
////        }
//        return info;
//    }

    public void startProcess(Class cls, String name) {
//        logger.info("Starting process: {} {}", cls.getName(), name);
        if (processInfo.get() != null) {
            logger.warn("Process already started");
            processInfo.remove();
        }
        if (activeProcesses.remove(Thread.currentThread())!= null) {
            logger.warn("Process already in active processes");
        }
        ProcessInfo info = new ProcessInfo();
        processInfo.set(info);
        info.registerTick();
        info.setThread(Thread.currentThread());
        info.setEventDate(System.currentTimeMillis());
        activeProcesses.put(Thread.currentThread(), info);
        info.setName(name);
        info.setThread(Thread.currentThread());
        info.active = true;
        info.setEventDate(System.currentTimeMillis());
        StackAwareStopWatch.clearWatches();
//		info.setStopWatch(StackAwareStopWatch.startWatch(cls, name));
        logQueue.get().logProcessStart(info);
    }

    public void closeProcess() {
        ProcessInfo info = processInfo.get();
        if (info != null) {
//            logger.info("Stopping process:  {}", info.getName());
            // info.setHost(System.getenv().get("HOSTNAME"));
            info.setEndDate(System.currentTimeMillis());
            info.active = false;
//			if (info.getStopWatch() != null)
//				info.getStopWatch().stop();

            activeProcesses.remove(info.getThread());

//			Map<String, StackAwareStopWatch> watches = StackAwareStopWatch.getWatches();
//			for (StackAwareStopWatch watch : watches.values())
//				logWatch(watch);

            StackAwareStopWatch.clearWatches();
            processInfo.remove();
        } else {
            logger.warn("No process info to close");
            activeProcesses.remove(Thread.currentThread());
        }
    }

    private void logWatch(StackAwareStopWatch watch) {
        logQueue.get().logWatch(watch);

    }

    private void cleanThreadLocals() {
        try {
            // Get a reference to the thread locals table of the current thread
            Thread thread = Thread.currentThread();
            Field threadLocalsField = Thread.class.getDeclaredField("threadLocals");
            threadLocalsField.setAccessible(true);
            Object threadLocalTable = threadLocalsField.get(thread);

            // Get a reference to the array holding the thread local variables
            // inside the
            // ThreadLocalMap of the current thread
            if (threadLocalTable != null) {
                Class threadLocalMapClass = Class.forName("java.lang.ThreadLocal$ThreadLocalMap");
                Field tableField = threadLocalMapClass.getDeclaredField("table");
                tableField.setAccessible(true);
                Object table = tableField.get(threadLocalTable);

                // The key to the ThreadLocalMap is a WeakReference object. The
                // referent field of this object
                // is a reference to the actual ThreadLocal variable
                Field referentField = Reference.class.getDeclaredField("referent");
                referentField.setAccessible(true);

                for (int i = 0; i < Array.getLength(table); i++) {
                    // Each entry in the table array of ThreadLocalMap is an
                    // Entry
                    // object
                    // representing the thread local reference and its value
                    Object entry = Array.get(table, i);
                    if (entry != null) {
                        // Get a reference to the thread local object and remove
                        // it
                        // from the table
                        ThreadLocal threadLocal = (ThreadLocal) referentField.get(entry);
                        threadLocal.remove();
                    }
                }
            }
        } catch (Exception e) {
            // We will tolerate an exception here and just log it
            logger.error("Failed to clean locals");
        }
    }

//	public void before(Thread t, Runnable r) {
//
//		Class cls = r.getClass();
//		String name = lastDotGroupingOnly(cls.toString());
//		this.startProcess(cls, name);
//
//	}

    private String lastDotGroupingOnly(String string) {
        int i = string.lastIndexOf('.');
        return string.substring(i + 1, string.length());
    }

//	public void after(Runnable r, Throwable t) {
//		try {
//			if (t != null)
//				LoggerFactory.getLogger(r.getClass()).error("Exception in task:", t);
//		} finally {
//			this.closeProcess();
//		}
//		// t.setName(t.)
//	}

    @Override
    public void onStartup() {
        if (!CoreProfile.processMonitorEnabled()) {
            logger.info("ProcessMonitor poll disabled (set {}=true to enable)", CoreProfile.PROCESS_MONITOR_PROPERTY);
            return;
        }
        Runnable processPoll = new Runnable() {

            @Override
            public void run() {
                synchronized (activeProcesses) {
                    for (ProcessInfo info : activeProcesses.values()) {
                        try {
                            if (info.stallAlert)
                                if (System.currentTimeMillis() - info.getLastTick() > 10000
                                        && info.getThread().getState() != State.WAITING) {

                                    String methodName = (info.getThread().getStackTrace().length > 1)
                                            ? info.getThread().getStackTrace()[1].getMethodName()
                                            : "Unknown";
                                    if (!info.stalled) {
                                        logger.error(methodName + "  Stalled proc? \n" + info.toString());
//										for (StalledProcessEventListener listener : stallListeners) {
//											listener.onStall(info);
//										}
                                    }
                                    info.stalled = true;
                                } else {
                                    if (info.stalled) {//&& processInfo.get() != null
                                        logger.info("process recovered  {} " + info.getName());
                                        info.stalled = false;
                                    }
                                }
                            // logger.info(info.toString());
                        } catch (Exception e) {
                            logger.error("Failed to log stalled proc ", e);
                        }
                    }
                }

            }

        };
        scheduler.get().scheduleWithFixedDelay(processPoll, 0, 1000, TimeUnit.MILLISECONDS);
    }

    public void flushInfo(Class cls, String name) {
//		this.closeProcess();
//		this.startProcess(cls, name);

    }

    public ProcessInfo getInfoFor(Thread thread) {
        return this.activeProcesses.get(thread);
    }

    ProcMonShellUtil shellTool = new ProcMonShellUtil();

    public class ProcMonShellUtil implements ShellUtility {

        @Override
        public String[] importStatements() {
            return null;
        }

        public void listActiveProcs() {
            synchronized (activeProcesses) {
                for (ProcessInfo info : activeProcesses.values()) {
                    out.get().println(info.toString());
                }
            }
        }

    }
}
