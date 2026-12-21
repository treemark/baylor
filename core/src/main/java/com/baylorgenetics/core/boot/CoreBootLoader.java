package com.baylorgenetics.core.boot;

import javax.inject.Inject;
import javax.inject.Singleton;


import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import com.baylorgenetics.core.DroneCoreApp;
import com.baylorgenetics.core.registry.ImplementationRegistry;
import com.baylorgenetics.core.shell.ShellUtility;

public class CoreBootLoader {

	// @Singleton
	// @Component(modules = { DroneCoreModule.class })
	// public interface CoreBootLoaderApp {
	// DroneCoreApp core();
	// }

	@Inject
	public CoreBootLoader(ImplementationRegistry reg) {
		reg.register(this);
		reg.register(util);
	}

	BootShellUtil util = new BootShellUtil();

	public static CoreBootLoader loader;

	static Logger logger = LoggerFactory.getLogger(CoreBootLoader.class);

	@Inject
	DroneCoreApp coreApp;

	public static void main(String[] args) {
		// CoreBootLoaderApp app =
		// DaggerCoreBootLoader_CoreBootLoaderApp.builder().build();
		// app.core().init();
		// logger.info("Foo");

	}

	public class BootShellUtil implements ShellUtility {

		@Override
		public String[] importStatements() {
			return null;
		}

	}
}
