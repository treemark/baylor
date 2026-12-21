package com.baylorgenetics.core.registry.scheduler;

import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.junit.Before;
import org.junit.Test;

import com.baylorgenetics.core.CoreComponent;
import com.baylorgenetics.core.DaggerCoreComponent;
import com.baylorgenetics.core.DroneCoreModule;
import com.baylorgenetics.core.logger.DroneLogConfigurator;

public class SchedulerTest {
	private CoreComponent core;
	Logger logger = LoggerFactory.getLogger(this.getClass());

	@Before
	public void initDagger() {
		this.core = DaggerCoreComponent.builder().droneCoreModule(new DroneCoreModule()).build();
		DroneLogConfigurator.configure();
	}

	@Test
	public void fireEvents() throws InterruptedException {
		Runnable command = new Runnable() {
			long last = -1;

			@Override
			public void run() {
				long now = System.currentTimeMillis();
//				logger.info(now - last);
				last = now;
			}

		};
		this.core.scheduler().scheduleAtFixedRate(command, 0, 33, TimeUnit.MILLISECONDS);
		Thread.sleep(5000);
		logger.info("Done");
	}
}
