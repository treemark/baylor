package com.baylorgenetics.core.property;

import java.io.InputStream;

public interface PropertyManager {
	public boolean injectProperties(Object bean);

	public void loadProperties(InputStream in);

	// public void registerPropertyListener(PropertyListener listener);
	//
	// public void unregisterPropertyListener(PropertyListener listener);

}
