package com.baylorgenetics.core.thread;

import java.util.concurrent.*;

import javax.inject.Inject;
import javax.inject.Singleton;


import com.baylorgenetics.core.boot.CoreProfile;
import com.baylorgenetics.core.perf.StackAwareStopWatch;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


public class MonitoredThreadPoolExecutor extends ThreadPoolExecutor {

    private String threadNamePrefix = "";

    Logger logger = LoggerFactory.getLogger(this.getClass());

    public MonitoredThreadPoolExecutor(int corePoolSize, int maximumPoolSize, long keepAliveTime, TimeUnit unit,
                                       BlockingQueue<Runnable> workQueue, RejectedExecutionHandler handler) {
        super(corePoolSize, maximumPoolSize, keepAliveTime, unit, workQueue, handler);

    }

    public MonitoredThreadPoolExecutor(int corePoolSize, int maximumPoolSize, long keepAliveTime, TimeUnit unit,
                                       BlockingQueue<Runnable> workQueue, ThreadFactory threadFactory, RejectedExecutionHandler handler) {
        super(corePoolSize, maximumPoolSize, keepAliveTime, unit, workQueue, threadFactory, handler);

    }

    public MonitoredThreadPoolExecutor(int corePoolSize, int maximumPoolSize, long keepAliveTime, TimeUnit unit,
                                       BlockingQueue<Runnable> workQueue, ThreadFactory threadFactory) {
        super(corePoolSize, maximumPoolSize, keepAliveTime, unit, workQueue, threadFactory);

    }

    public MonitoredThreadPoolExecutor(int corePoolSize, int maximumPoolSize, long keepAliveTime, TimeUnit unit,
                                       BlockingQueue<Runnable> workQueue, String name) {
        super(corePoolSize, maximumPoolSize, keepAliveTime, unit, workQueue,
                new NamedThreadFactory(name, CoreProfile.daemonThreads()));
    }

    @Inject
    ProcessMonitor procMon;

//	protected void before(Thread t, Runnable r) {
//
//		if (procMon != null) {
//			Class cls = r.getClass();
//			String name = lastDotGroupingOnly(cls.toString());
//			procMon.startProcess(cls, name);
//		}
//		super.beforeExecute(t, r);
//	}

    public static String lastDotGroupingOnly(String string) {
        try {
            int i = string.lastIndexOf('.');
            return string.substring(i + 1, string.length());
        } catch (Exception e) {
            return "Failed to get Name";
        }
    }

//	protected void after(Runnable r, Throwable t) {
//		try {
//			if (t != null)
//				LoggerFactory.getLogger(r.getClass()).error("Exception in task:", t);
//			if (procMon != null)
//				procMon.closeProcess();
//			super.afterExecute(r, t);
//		} finally {
//			if (procMon != null)
//				procMon.closeProcess();
//		}
//		// t.setName(t.)
//	}

    public void setThreadNamePrefix(String prefix) {
        this.threadNamePrefix = prefix;
    }

//	@Override
//	public void execute(Runnable command) {
//		try {
//			super.execute(command);
//		} catch (Throwable t) {
//			logger.error("Failed to execute command", t);
//		}
//	}

//    @Override
//    protected void beforeExecute(Thread t, Runnable r) {
//        logger.info("Before: {}", r.getClass().getName());
//        super.beforeExecute(t, r);
//    }
//
//    @Override
//    protected void afterExecute(Runnable r, Throwable t) {
//        logger.info("After: {}", r.getClass().getName());
//        super.afterExecute(r, t);
//    }


    @Override
    public void execute(Runnable r) {
        MonitoredRunnable wrappedCommand = new MonitoredRunnable(r);
        super.execute(wrappedCommand);
    }

    @Override
    protected <T> RunnableFuture<T> newTaskFor(Callable<T> callable) {
        logger.info("New Callable: {}", callable.getClass().getName());
        return super.newTaskFor(new MonitoredCallable<>(callable));
    }

    @Override
    protected <T> RunnableFuture<T> newTaskFor(Runnable runnable, T value) {
        logger.info("New Runnable: {}", runnable.getClass().getName());
        return super.newTaskFor(new MonitoredRunnable(runnable), value);
    }

    public class MonitoredRunnable implements Runnable {
        private final Runnable target;

        public MonitoredRunnable(Runnable target) {
            this.target = target;
        }

        @Override
        public void run() {
            try {
                String name = lastDotGroupingOnly(target.getClass().toString());
                procMon.startProcess(target.getClass(), name);
                StackAwareStopWatch.timeOperation(target.getClass(), name, () -> {
                    target.run();
                });
            } catch (Throwable t) {
                logger.error("Failed to run task: {}", target.getClass().getName(), t);
                throw t;
            } finally {
                procMon.closeProcess();
            }
        }
    }

    public  class MonitoredCallable<T> implements Callable<T> {

        private final Callable<T> target;

        public MonitoredCallable(Callable<T> target) {
            this.target = target;
        }

        @Override
        public T call() throws Exception {
            try {
                String name = lastDotGroupingOnly(target.getClass().toString());
                procMon.startProcess(target.getClass(), name);
                return StackAwareStopWatch.timeOperation(target.getClass(), name, () -> {
                    return target.call();
                });
            } catch (Throwable t) {
                logger.error("Failed to run task: {}", target.getClass().getName(), t);
                throw t;
            } finally {
                procMon.closeProcess();
            }
        }
    }
    //
    // public class MonitoredRunnable implements Runnable, Comparable {
    //
    // public Runnable target;
    //
    // public MonitoredRunnable(Runnable target) {
    // this.target = target;
    // }
    //
    // @Override
    // public void run() {
    //
    // try {
    // before(Thread.currentThread(), this);
    // target.run();
    // after(this, null);
    // } catch (Exception e) {
    // after(this, e);
    // } finally {
    // }
    // }
    //
    // @Override
    // public int compareTo(Object o) {
    // if (target instanceof Comparable) {
    // return ((Comparable) target).compareTo(o);
    // }
    // throw new UnsupportedOperationException("Runnable Target doesn't
    // implement comparable");
    // }
    // }

}
