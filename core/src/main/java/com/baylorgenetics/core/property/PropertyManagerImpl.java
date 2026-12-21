package com.baylorgenetics.core.property;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import javax.inject.Inject;
import javax.inject.Singleton;

import javax.inject.Singleton;

import com.baylorgenetics.core.DroneCoreException;
import com.baylorgenetics.core.registry.ImplementationList;

@Singleton
public class PropertyManagerImpl implements PropertyManager {

	Properties properties;

	@Inject
	ImplementationList<PropertyListener> listeners;

	@Inject
	public PropertyManagerImpl() {
		// TODO Auto-generated constructor stub
	}

	@Override
	public synchronized boolean injectProperties(Object bean) {
		try {
			if (bean instanceof PropertyListener) {
				// this.listeners.add((PropertyListener) bean);
			}
			boolean changedField = false;
			List<Field> fields = this.getAllAnnotatedFields(bean.getClass());
			for (Field f : fields) {
				Value anno = f.getAnnotation(Value.class);
				if (anno != null) {
					String propertyName = anno.value();
					String propertyValue = this.properties.getProperty(propertyName);
					if (propertyValue != null) {
						if (f.getType().isAssignableFrom(String.class)) {
							if (setField(bean, (String) propertyValue, f))
								changedField = true;

						} else if (Integer.class.isAssignableFrom(f.getType()) || f.getType() == int.class) {
							Integer value = Integer.decode(propertyValue);
							if (setField(bean, value, f))
								changedField = true;

						}
					}
				}
			}
			return changedField;
		} catch (Exception e) {
			throw new DroneCoreException("Failed to inject proeprties into bean: " + bean, e);
		}
	}

	private boolean setField(Object bean, Object value, Field f) {
		try {
			Object oldValue = f.get(bean);
			f.set(bean, value);
			return !equals(value, oldValue);
		} catch (Exception e) {
			throw new DroneCoreException("Failed to set field." + f, e);
		}
	}

	private boolean equals(Object value, Object oldValue) {
		return oldValue == value || oldValue != null && oldValue.equals(value);
	}

	private List<Field> getAllAnnotatedFields(Class<? extends Object> cls) {
		List<Field> fields = new ArrayList<Field>();
		while (cls != null) {
			for (Field f : cls.getDeclaredFields()) {
				Value anno = f.getAnnotation(Value.class);
				if (anno != null) {
					fields.add(f);
					f.setAccessible(true);
				}
			}
			cls = cls.getSuperclass();
		}

		return fields;
	}

	@Override
	public void loadProperties(InputStream in) {
		Properties props = new Properties();
		try {
			props.load(in);
		} catch (IOException e) {
			throw new DroneCoreException("Failed to load properties from input stream", e);
		}
		Properties oldProps = properties;
		properties = props;

		for (PropertyListener listener : listeners) {
			if (this.injectProperties(listener))
				listener.onPropertiesChanged();
		}

	}

}
