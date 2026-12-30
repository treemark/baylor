package com.baylorgenetics.core.thread;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public class TimeLimitedCodeBlock {

	// static final ExecutorService executor = Executors.newSingleThreadExecutor();

	public static void runWithTimeout(ExecutorService executor, final Runnable runnable, long timeout,
			TimeUnit timeUnit) throws TimeoutException {
		runWithTimeout(executor, new Callable<Object>() {
			@Override
			public Object call() throws Exception {
				runnable.run();
				return null;
			}
		}, timeout, timeUnit);
	}

	public static <T> T runWithTimeout(ExecutorService executor, Callable<T> callable, long timeout, TimeUnit timeUnit)
			throws TimeoutException {
		final Future<T> future = executor.submit(callable);
		try {
			return future.get(timeout, timeUnit);
		} catch (TimeoutException e) {
			// remove this if you do not want to cancel the job in progress
			// or set the argument to 'false' if you do not want to interrupt the thread
			future.cancel(true);
			throw e;
		} catch (ExecutionException e) {
			// unwrap the root cause
			Throwable t = e.getCause();
			throw new RuntimeException(t);
		} catch (InterruptedException e) {
			throw new RuntimeException(e);
		}
	}
}