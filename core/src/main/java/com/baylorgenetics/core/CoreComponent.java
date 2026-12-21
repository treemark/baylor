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

import dagger.Component;

@Singleton
@Component(modules = { DroneCoreModule.class })
public interface CoreComponent {
	DroneCoreApp coreApp();

	HttpClientI httpClient();

	@Named("coreThreadPool")
	ExecutorService executor();

	@Named("workingDir")
	File workingDir();

	CoreScheduler scheduler();

	CoreThreadPool threadPool();

	ProcessMonitor procMon();

	LogEventQueue eventQueue();

	ImplementationRegistry registry();

	BeanShellService beanShellSrv();

	Cloner cloner();

	ShellOut shellOut();

	CoreComponentWrapperModule wrapper();
}