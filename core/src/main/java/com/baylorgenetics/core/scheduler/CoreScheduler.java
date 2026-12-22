package com.baylorgenetics.core.scheduler;

import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import javax.inject.Inject;
import javax.inject.Singleton;

import com.baylorgenetics.core.boot.CoreProfile;
import com.baylorgenetics.core.perf.StackAwareStopWatch;
import com.baylorgenetics.core.registry.ImplementationRegistry;
import com.baylorgenetics.core.thread.MonitoredThreadPoolExecutor;
import com.baylorgenetics.core.thread.NamedThreadFactory;
import com.baylorgenetics.core.thread.ProcessMonitor;
import lombok.extern.slf4j.Slf4j;

@Singleton
@Slf4j
public class CoreScheduler extends ScheduledThreadPoolExecutor {

	@Inject
	ProcessMonitor procMon;

	@Inject
	public CoreScheduler(ImplementationRegistry reg) {
		super(10);
		setThreadFactory(new NamedThreadFactory("CoreScheduler", CoreProfile.daemonThreads()));
		reg.register(this);
	}

	@Override
	public ScheduledFuture<?> schedule(Runnable command, long delay, TimeUnit unit) {
		if (command == null)
			throw new IllegalArgumentException();
		MonitoredRunnable monitoredRunnable = new MonitoredRunnable(command);
		return super.schedule(monitoredRunnable, delay, unit);
	}

	@Override
	public ScheduledFuture<?> scheduleAtFixedRate(Runnable command, long initialDelay, long period, TimeUnit unit) {
		if (command == null)
			throw new IllegalArgumentException();
		MonitoredRunnable monitoredRunnable = new MonitoredRunnable(command);
		return super.scheduleAtFixedRate(monitoredRunnable, initialDelay, period, unit);
	}

	@Override
	public ScheduledFuture<?> scheduleWithFixedDelay(Runnable command, long initialDelay, long delay, TimeUnit unit) {
		if (command == null)
			throw new IllegalArgumentException();
		MonitoredRunnable monitoredRunnable = new MonitoredRunnable(command);
		return super.scheduleWithFixedDelay(monitoredRunnable, initialDelay, delay, unit);
	}

	public class MonitoredRunnable implements Runnable {
		private final Runnable target;

		public MonitoredRunnable(Runnable target) {
			this.target = target;
		}

		@Override
		public void run() {
			try {
				String name = MonitoredThreadPoolExecutor.lastDotGroupingOnly(target.getClass().toString());
				procMon.startProcess(target.getClass(), name);
//				StackAwareStopWatch.timeOperation(target.getClass(), name, () -> {
					target.run();
//				});
			} catch (Throwable t) {
				log.error("Failed to run task: {}", target.getClass().getName(), t);
				throw t;
			} finally {
				procMon.closeProcess();
			}
		}
	}

	// protected <V> RunnableScheduledFuture<V> decorateTask(Runnable runnable,
	// final RunnableScheduledFuture<V> task) {
	// final ScheduledThreadPoolExecutor exec = this;
	// return new RunnableScheduledFuture<V>() {
	// // delegate to task, except for:
	// public boolean cancel(boolean mayInterruptIfRunning) {
	// boolean result = task.cancel(mayInterruptIfRunning);
	// exec.remove(this); // try to remove it from queue
	// return result ;
	// }
	//
	// @Override
	// public void run() {
	// task.run();
	//
	// }
	//
	// @Override
	// public boolean isCancelled() {
	// return task.isCancelled();
	// }
	//
	// @Override
	// public boolean isDone() {
	// return task.isDone();
	// }
	//
	// @Override
	// public V get() throws InterruptedException, ExecutionException {
	// return task.get();
	// }
	//
	// @Override
	// public V get(long timeout, TimeUnit unit)
	// throws InterruptedException, ExecutionException, TimeoutException {
	// return task.get(timeout, unit);
	// }
	//
	// @Override
	// public long getDelay(TimeUnit unit) {
	// return task.getDelay(unit);
	// }
	//
	// @Override
	// public int compareTo(Delayed o) {
	// return task.compareTo(o):
	// }
	//
	// @Override
	// public boolean isPeriodic() {
	// return task.isPeriodic();
	// }
	// };
	// }
}