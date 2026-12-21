package com.baylorgenetics.core.monitor;

import java.util.ArrayList;
import java.util.List;

import javax.inject.Inject;
import javax.inject.Singleton;

import javax.inject.Singleton;

@Singleton
public class MonitorService {

	// @Inject
	// Lazy<Set<Monitored>> monitoredServices;// = new Lazy(new
	// // ArrayList<Monitored>());

	@Inject
	public MonitorService() {

	}

	public List<Object> pollMonitoredServices() {
		List<Object> results = new ArrayList<Object>();
		// for (Monitored monitored : monitoredServices.get()) {
		// try {
		// Object bean = monitored.monitor();
		// if (bean != null && !bean.getClass().isArray())
		// results.add(bean);
		// else {
		// Object[] array = (Object[]) bean;
		// if (array != null)
		// for (Object o : array) {
		// results.add(o);
		// }
		// }
		// } catch (Exception e) {
		//
		// }
		// }
		return results;
	}
}
