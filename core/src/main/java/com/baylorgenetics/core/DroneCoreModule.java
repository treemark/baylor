package com.baylorgenetics.core;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;

import javax.inject.Named;
import javax.inject.Singleton;

import com.baylorgenetics.core.http.HttpClientAltImpl;
import com.baylorgenetics.core.http.HttpClientI;
import com.baylorgenetics.core.lifecycle.LifeCycleListener;
import com.baylorgenetics.core.property.PropertyListener;
import com.baylorgenetics.core.property.PropertyManager;
import com.baylorgenetics.core.property.PropertyManagerImpl;
import com.baylorgenetics.core.registry.ImplementationList;
import com.baylorgenetics.core.registry.ImplementationRegistry;
import com.baylorgenetics.core.registry.ImplementationRegistryImpl;
import com.baylorgenetics.core.scheduler.CoreScheduler;
import com.baylorgenetics.core.shell.ShellUtility;
import com.baylorgenetics.core.shell.BeanShellSessiond.SessiondConnection;
import com.baylorgenetics.core.thread.CoreThreadPool;
import com.baylorgenetics.core.thread.StalledProcessEventListener;
import com.rits.cloning.Cloner;

import dagger.Module;
import dagger.Provides;

@Module()
public class DroneCoreModule {

	public static void main(String[] args) {
		try {

			// ObjectGraph objectGraph = ObjectGraph.create(new DroneCoreModule());
			// DroneCoreApp coreApp = objectGraph.get(DroneCoreApp.class);
			// coreApp.run();
		} catch (Throwable t) {
			t.printStackTrace();
		} finally {
			System.out.println("All Done!");
		}
	}

	private File workingDir;

	public DroneCoreModule() {
		this(new File("."));
	}

	public DroneCoreModule(File workingDir) {
		this.workingDir = workingDir;
	}

	@Provides
	@Singleton
	@Named("workingDir")
	File workingDir() {
		return workingDir;
	}

	// ImplementationRegistry registry = new ImplementationRegistryImpl();

	@Provides
	@Singleton
	HttpClientI httpClient(HttpClientAltImpl impl) {
		return impl;
	}

	@Provides
	@Singleton
	ImplementationRegistry registry(ImplementationRegistryImpl impl) {
		return impl;
	}

	@Provides
	@Singleton
	ImplementationList<LifeCycleListener> lifecycleListeners(ImplementationRegistry reg) {
		return reg.getList(LifeCycleListener.class);
	}

	@Provides
	@Singleton
	ImplementationList<ShellUtility> shellUtils(ImplementationRegistry reg) {
		return reg.getSet(ShellUtility.class);
	}

	@Provides
	@Singleton
	ImplementationList<SessiondConnection> shellSessions(ImplementationRegistry reg) {
		return reg.getList(SessiondConnection.class);
	}

	@Provides
	@Singleton
	ImplementationList<StalledProcessEventListener> stallListeners(ImplementationRegistry reg) {
		return reg.getList(StalledProcessEventListener.class);
	}

	@Provides
	@Singleton
	ImplementationList<PropertyListener> listeners(ImplementationRegistry reg) {
		return reg.getList(PropertyListener.class);
	}

	@Provides
	@Singleton
	@Named("coreThreadPool")
	ExecutorService coreThreadPool(CoreThreadPool pool) {
		return pool;
	}

	@Provides
	@Singleton
	ScheduledThreadPoolExecutor coreScheduler(CoreScheduler pool) {
		return pool;
	}

	@Provides
	@Singleton
	PropertyManager propertyManager(PropertyManagerImpl impl) {
		return impl;
	}

	@Provides
	@Singleton
	Cloner cloner() {
		return new Cloner();
	}

	@Provides
	CoreComponentWrapperModule wrapper(CoreComponent comp) {
		return new CoreComponentWrapperModule(comp);
	}

}
