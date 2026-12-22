package com.baylorgenetics.core;

import java.io.File;

import javax.inject.Inject;
import javax.inject.Singleton;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import com.baylorgenetics.core.logger.DroneLogConfigurator;
import com.baylorgenetics.core.logger.LogEventQueue;
import com.baylorgenetics.core.registry.ImplementationRegistry;
import com.baylorgenetics.core.scheduler.CoreScheduler;
import com.baylorgenetics.core.shell.BeanShellService;
import com.baylorgenetics.core.thread.CoreThreadPool;

@Singleton
public class DroneCoreApp {
	@Inject
	public DroneCoreApp() {
	}

	@Inject
	CoreScheduler scheduler;

	@Inject
	CoreThreadPool executor;

	@Inject
	LogEventQueue logQueue;

	// @Inject
	// CoreComponent coreComp;

	Logger logger = LoggerFactory.getLogger(this.getClass());

	@Inject
	public BeanShellService shellSrv;

	@Inject
	ImplementationRegistry reg;

	private CoreComponent coreComponent;

	public static void main(String[] args) {
		CoreComponent core = createCore();

	}

	public static CoreComponent createCore() {
		// configure before building the graph so no constructor logs through logback's default stdout config
		DroneLogConfigurator.configure();
		CoreComponent coreComponent = DaggerCoreComponent.create();
		DroneCoreApp core = coreComponent.coreApp();
		core.setComponent(coreComponent);
		core.run();
		return coreComponent;
	}

	public static CoreComponent createCore(File workingDir) {
		DroneLogConfigurator.configure();
		DroneCoreModule droneCoreModule = new DroneCoreModule(workingDir);
		CoreComponent coreComponent = DaggerCoreComponent.builder().droneCoreModule(droneCoreModule).build();
		DroneCoreApp core = coreComponent.coreApp();
		core.setComponent(coreComponent);
		core.run();
		return coreComponent;
	}

	public void setComponent(CoreComponent coreComponent) {
		this.coreComponent = coreComponent;
	}

	boolean initialized = false;

	public void run() {
		this.init();
	}

	public void init() {
		DroneLogConfigurator.configure();
		fireListeners();
	}

	private void fireListeners() {
		reg.initializeNewInstances();
	}

	public ImplementationRegistry getRegistry() {
		return reg;
	}
}
