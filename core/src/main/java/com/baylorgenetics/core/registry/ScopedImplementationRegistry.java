package com.baylorgenetics.core.registry;

import javax.inject.Inject;
import javax.inject.Singleton;


public class ScopedImplementationRegistry extends ImplementationRegistryImpl implements ImplementationRegistry {

	private ImplementationRegistry parent;

	@Inject
	public ScopedImplementationRegistry(ImplementationRegistry parent) {
		this.parent = parent;
	}

	@Override
	public <T> ImplementationList<T> getListByClass(Class<T> theClass) {
		return null;
	}

	@Override
	public ImplementationList getAnnoList(Class anno) {
		return null;
	}

	@Override
	public <T> ImplementationList<T> getSet(Class<T> theInterface) {
		return null;
	}

	@Override
	public <T> ImplementationList<T> getList(Class<T> theInterface) {
		return null;
	}

}
