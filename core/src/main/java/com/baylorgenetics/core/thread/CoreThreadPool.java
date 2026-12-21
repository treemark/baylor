package com.baylorgenetics.core.thread;

import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import javax.inject.Inject;
import javax.inject.Singleton;

import com.baylorgenetics.core.registry.ImplementationRegistry;

@Singleton
public class CoreThreadPool extends MonitoredThreadPoolExecutor {
	@Inject
	public CoreThreadPool(ImplementationRegistry reg) {
		super(10, 10, 0L, TimeUnit.MINUTES, new LinkedBlockingQueue<Runnable>(), "CoreThread");
		reg.register(this);
	}

	public CoreThreadPool() {
		super(10, 10, 0L, TimeUnit.MINUTES, new LinkedBlockingQueue<Runnable>(), "CoreThread");
	}
}