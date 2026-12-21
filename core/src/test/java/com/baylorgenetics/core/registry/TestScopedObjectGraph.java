package com.baylorgenetics.core.registry;

import javax.inject.Inject;
import javax.inject.Singleton;


import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.junit.Test;

import com.baylorgenetics.core.lifecycle.LifeCycleListener;
import com.baylorgenetics.core.logger.DroneLogConfigurator;

public class TestScopedObjectGraph {

	@Test
	public void testScoped() {
		DroneLogConfigurator.configure();
		//
		// ObjectGraph core = ObjectGraph.create(new DroneCoreModule());
		// DroneCoreApp coreApp = core.get(DroneCoreApp.class);
		// coreApp.setGraph(core);
		// coreApp.init();
		//
		// ImplementationRegistry reg = coreApp.getRegistry();

		// TestApp testap = coreApp.createSubGraph(TestApp.class, new TestModule());

		// ObjectGraphHolder objGrpHolder = coreApp.getHolder();
		//
		// ObjectGraph scoped = core.plus(new ScopedModule(), new TestModule());
		// TestApp testApp = scoped.get(TestApp.class);
		// ImplementationRegistry scopeReg = testApp.reg;
		//
		// Assert.assertNotEquals(reg, scopeReg);
	}

	// @Module(injects = { TestApp.class }, complete = false)
	// public static class TestModule {
	//
	// }

	public static class TestApp implements LifeCycleListener {

		Logger logger = LoggerFactory.getLogger(this.getClass());

		@Inject
		public TestApp(ImplementationRegistry reg) {
			reg.register(this);
		}

		@Override
		public void onStartup() {
			logger.info("init");
		}
	}
}
