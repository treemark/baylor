package com.baylorgenetics.core.registry;

@FunctionalInterface
public interface ImplementationListener {
	public void onInstantiation(Object instance);
}
