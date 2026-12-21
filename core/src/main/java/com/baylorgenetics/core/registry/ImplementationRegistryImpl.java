package com.baylorgenetics.core.registry;

/**
 * Weak-reference-backed implementation of {@link ImplementationRegistry}.
 *
 * <p>This class is a core architectural layer for embedded and game-like runtimes.
 * It provides runtime discovery and event reachability for live instantiated objects
 * without owning their lifetime. Registered objects remain visible only while some
 * other part of the application still holds a strong reference to them.</p>
 *
 * <p>For the full design rationale, see:</p>
 * <ul>
 *   <li>{@code core/README.md}</li>
 *   <li>{@code core/DESIGN.md}</li>
 *   <li>{@code graphics/README.md} for app bootstrap ordering and {@code component.app()} semantics</li>
 * </ul>
 */

import java.lang.annotation.Annotation;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.inject.Inject;
import javax.inject.Singleton;

import org.apache.commons.collections.comparators.ComparableComparator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import com.baylorgenetics.core.bean.BeanUtils;
import com.baylorgenetics.core.lifecycle.LifeCycleListener;
import com.baylorgenetics.core.shell.ShellOut;
import com.baylorgenetics.core.shell.ShellUtility;

import dagger.Lazy;

@Singleton
public class ImplementationRegistryImpl implements ImplementationRegistry {

	// Map<Class, Set<Object>> registry = new HashMap<Class, Set<Object>>();
	Map<Class, ImplementationList> sorted = new HashMap<Class, ImplementationList>();
	Map<Class, ImplementationList> byAnno = new HashMap<Class, ImplementationList>();

	ImplementationList<ImplementationListener> listeners = new WeakList<ImplementationListener>();
	// Map<Class, ImplementationList> byClass = new HashMap<Class,
	// ImplementationList>();

	Logger logger = LoggerFactory.getLogger(this.getClass());

	// @Inject
	// PropertyManager propertyMan;

	@Inject
	Lazy<ShellOut> out;

	Set<LifeCycleListener> uninitialized = new HashSet<LifeCycleListener>();

	RegistryShell shellTool = new RegistryShell();

	public class RegistryShell implements ShellUtility {

		@Override
		public String[] importStatements() {
			return null;
		}

		public void listImpls() {
			StringBuffer sb = new StringBuffer();
			for (Map.Entry<Class, ImplementationList> entry : sorted.entrySet()) {
				sb.append(entry.getKey().getSimpleName()).append("\n");
				for (Object o : entry.getValue()) {
					if (o != null)
						sb.append("\t").append(o.getClass().getSimpleName()).append("\n");
				}
			}
			out.get().println(sb.toString());
		}

		public Object getImpl(String simpleName) {
			for (Map.Entry<Class, ImplementationList> entry : sorted.entrySet()) {
				if (entry.getKey().getSimpleName().equals(simpleName)) {
					Object o = entry.getValue().iterator().next();
					out.get().println("Found obj: " + o.getClass().toString());
					return o;
				}
			}
			out.get().println("No class with simpleName: " + simpleName + " found.");
			return null;
		}

	}

	private Comparator comparitor = new Comparator<Object>() {
		@Override
		public int compare(Object o1, Object o2) {
			Integer i1 = getOrder(o1);
			Integer i2 = getOrder(o2);
			return i1.compareTo(i2);
		}

		public int getOrder(Object o) {
			Ordered anno = o.getClass().getAnnotation(Ordered.class);
			return (anno == null) ? 0 : anno.value();
		}
	};

	@Inject
	public ImplementationRegistryImpl() {
		this.register(shellTool);
	}

	@Override
	public synchronized void register(Object o) {
		Class<? extends Object> c = o.getClass();
		logger.debug("Registering " + c.getSimpleName());
		Class[] theInterfaces = BeanUtils.getAllInterfaces(c);

		Class<? extends Object> p = c;
		while (p != null && p != Object.class) {
			ImplementationList byClass = getListByClass(p);
			byClass.add(o);
			p = p.getSuperclass();
		}

		for (Class theInterface : theInterfaces) {
			ImplementationList byInterface = getList(theInterface);// .add(o);
			byInterface.add(o);
		}

		for (Annotation anno : BeanUtils.getClassAnnotations(o.getClass())) {
			ImplementationList byAnno2 = getAnnoList(anno.annotationType());
			byAnno2.add(o);
		}

		if (o instanceof LifeCycleListener) {
			uninitialized.add((LifeCycleListener) o);
		}

		for (Iterator<ImplementationListener> i = this.listeners.iterator(); i.hasNext();) {
			ImplementationListener listener = i.next();
			listener.onInstantiation(o);
		}
	}

	@Override

	public synchronized ImplementationList getAnnoList(Class anno) {
		ImplementationList list = byAnno.get(anno);
		if (list == null) {
			list = new WeakList(comparitor);
			byAnno.put(anno, list);
		}
		return list;
	}

	// public synchronized <T> ImplementationList<T> getSet(Class<T> theInterface) {
	// Set s = registry.get(theInterface);
	// if (s == null) {
	// s = Collections.synchronizedSet(new HashSet());
	// registry.put(theInterface, s);
	// }
	// return s;
	//
	// }

	@Override
	public synchronized <T> ImplementationList<T> getList(Class<T> theInterface) {
		ImplementationList s = sorted.get(theInterface);
		if (s == null) {
			if (Comparable.class.isAssignableFrom(theInterface)) {
				s = new WeakList<T>(new ComparableComparator());
			} else
				s = new WeakList<T>(comparitor);
			sorted.put(theInterface, s);
		}
		return s;
	}

	@Override

	public synchronized <T> ImplementationList<T> getListByClass(Class<T> theClass) {
		ImplementationList s = sorted.get(theClass);
		if (s == null) {
			s = new WeakList(comparitor);
			sorted.put(theClass, s);
		}
		return s;
	}

	@Override
	public <T> ImplementationList<T> getSet(Class<T> theInterface) {
		return this.getList(theInterface);
	}

	Object initLock = new Object();

	@Override
	public void initializeNewInstances() {
		synchronized (initLock) {
			List<LifeCycleListener> listeners = new ArrayList<LifeCycleListener>(uninitialized);
			listeners.sort(comparitor);
			logger.info("Firing LifeCycleListeners {} {} " , Thread.currentThread().getName(),listeners.size());
			for (LifeCycleListener listener : listeners) {
				try {
					logger.info("Firing LifeCycleListener: " + listener.getClass().getSimpleName());
					listener.onStartup();
				} catch (Exception e) {
					logger.error("LifeCycleListener: " + listener.getClass().getSimpleName()
							+ " threw unexpected exeception. ", e);
				}

			}
			logger.info("Completed Firing LifeCycleListeners: ");
			this.uninitialized.clear();
		}
	}

	@Override
	public void registerListener(ImplementationListener listener) {
		this.listeners.add(listener);
	}

}
