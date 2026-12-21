package com.baylorgenetics.core;

import java.io.File;
import java.util.concurrent.ExecutorService;

import javax.inject.Named;
import javax.inject.Singleton;

import com.baylorgenetics.core.http.HttpClientI;
import com.baylorgenetics.core.logger.LogEventQueue;
import com.baylorgenetics.core.registry.ImplementationRegistry;
import com.baylorgenetics.core.scheduler.CoreScheduler;
import com.baylorgenetics.core.shell.BeanShellService;
import com.baylorgenetics.core.shell.ShellOut;
import com.baylorgenetics.core.thread.CoreThreadPool;
import com.baylorgenetics.core.thread.ProcessMonitor;
import com.rits.cloning.Cloner;

import dagger.Module;
import dagger.Provides;

@Module
public class CoreComponentWrapperModule {
	private CoreComponent coreComponent;

	public CoreComponentWrapperModule(CoreComponent core) {
		this.coreComponent = core;
	}

	@Provides
	CoreComponent core() {
		return coreComponent;
	}

	@Provides
	@Singleton
	CoreComponentWrapperModule self() {
		return this;
	}

	@Provides
	@Singleton
	public DroneCoreApp coreApp() {
		return coreComponent.coreApp();
	}

	@Provides
	@Singleton
	public HttpClientI httpClient() {
		return coreComponent.httpClient();
	}

	@Provides
	@Singleton
	@Named("coreThreadPool")
	public ExecutorService executor() {
		return coreComponent.executor();
	}

	@Provides
	@Singleton
	@Named("workingDir")
	public File workingDir() {
		return coreComponent.workingDir();
	}

	@Provides
	@Singleton
	public CoreScheduler scheduler() {
		return coreComponent.scheduler();
	}

	@Provides
	@Singleton
	public CoreThreadPool threadPool() {
		return coreComponent.threadPool();
	}

	@Provides
	@Singleton
	public ProcessMonitor procMon() {
		return coreComponent.procMon();
	}

	@Provides
	@Singleton
	public LogEventQueue eventQueue() {
		return coreComponent.eventQueue();
	}

	@Provides
	@Singleton
	public ImplementationRegistry registry() {
		return coreComponent.registry();
	}

	@Provides
	@Singleton
	public BeanShellService beanShellSrv() {
		return coreComponent.beanShellSrv();
	}

	@Provides
	@Singleton
	public Cloner cloner() {
		return coreComponent.cloner();
	}

	@Provides
	@Singleton
	ShellOut shellOut() {
		return coreComponent.shellOut();
	}

}
