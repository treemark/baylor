package com.baylorgenetics.core.bean;

import java.awt.Color;
import java.awt.Component;
import java.awt.GridLayout;
import java.lang.annotation.Annotation;
import java.lang.reflect.*;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import javax.swing.border.BevelBorder;
import javax.swing.border.Border;

import org.apache.commons.collections.CollectionUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


//import com.rez1.common.collection.Join;
//import com.rez1.common.common.util.ReflectionUtils;

public class BeanUtils {

	public static class Property implements Comparable<Property> {
		static Pattern getPat = Pattern.compile("\\Aget");
		Field f;
		FieldLabel label;
		Method m;
		String name;

		public Property(Field f) {
			this.f = f;
			this.name = f.getName();
			this.name = Character.toUpperCase(this.name.charAt(0)) + this.name.substring(1);
			this.label = f.getAnnotation(FieldLabel.class);
		}

		public Property(Method m) {
			this.m = m;
			Matcher mtch = getPat.matcher(m.getName());
			this.name = mtch.replaceFirst("");
			this.label = m.getAnnotation(FieldLabel.class);
		}

		int compareInt(int i, int j) {
			return (i == j) ? 0 : (i > j) ? 1 : -1;
		}

		@Override
		public int compareTo(Property o) {
			int ordercomp = compareInt(this.order(), o.order());
			if (ordercomp != 0)
				return ordercomp;
			return this.getLabel().compareTo(o.getLabel());
		}

		public Object get(Object o) throws IllegalArgumentException, IllegalAccessException, InvocationTargetException {
			if (m == null)
				return f.get(o);
			else
				return m.invoke(o);
		}

		public String getLabel() {
			return (label != null) ? label.value() : name;
		}

		public String getName() {
			return name;
		}

		public int order() {
			return (label == null) ? Integer.MAX_VALUE : label.order();
		}

		// public void set(Object o, Object value)
		// throws IllegalAccessException, IllegalArgumentException,
		// InvocationTargetException {
		// if (m == null)
		// f.set(o, value);
		// else
		//
		// }
	}

	private static Map<Class, List<Annotation>> annoMap = Collections
			.synchronizedMap(new HashMap<Class, List<Annotation>>());
	static Map<Class, List<Field>> fieldMap = Collections.synchronizedMap(new HashMap<Class, List<Field>>());
	static Map<Class, List<Class>> classMap = Collections.synchronizedMap(new HashMap<Class, List<Class>>());

	private static final String GET_ID = "getId";

	// public String toDelimitedListOfIds(Collection c, String sep) {
	// try {
	// List<String> ids = new LinkedList<String>();
	// for (Object o : c) {
	// Object id = o.getClass().getMethod(GET_ID).invoke(o, null);
	// ids.add(id.toString());
	// }
	// return Join.join(ids, sep);
	// } catch (Exception e) {
	// throw new IllegalArgumentException("Cannot transform collection", e);
	// }
	// }

	private static Logger logger = LoggerFactory.getLogger(BeanUtils.class);

	static MethodComparitor methodComparitor = new MethodComparitor();

	static Map<Class, List<Method>> methodMap = Collections.synchronizedMap(new HashMap<Class, List<Method>>());

	static Map<Class<? extends Object>, List<Method>> methods = new HashMap<Class<? extends Object>, List<Method>>();

	static DecimalFormat numberFormat = new DecimalFormat("######.##");

	static Map<Class<? extends Object>, List<Property>> properties = Collections
			.synchronizedMap(new HashMap<Class<? extends Object>, List<Property>>());

	static Map<Class, List<Field>> visibleFieldMap = Collections.synchronizedMap(new HashMap<Class, List<Field>>());

	public static <T> T escapeBean(T bean) {
		Class[] parameterTypes = { String.class };
		for (Method m : bean.getClass().getMethods()) {
			if (m.getReturnType().equals(String.class) && m.getName().startsWith("get")) {
				try {
					String value = (String) m.invoke(bean, (Object) null);
					Method setter = bean.getClass().getMethod(m.getName().replaceFirst("get", "set"), parameterTypes);
					String[] args = { escapeHtmlEntities(value) };
					setter.invoke(bean, (Object) args);
				} catch (SecurityException e) {
				} catch (NoSuchMethodException e) {
				} catch (IllegalArgumentException e) {
				} catch (IllegalAccessException e) {
				} catch (InvocationTargetException e) {
				}
			}
		}
		return bean;
	}

	public static String escapeHtmlEntities(String value) {
		if (value == null) {
			return "";
		}
		return value.replaceAll("&", "&amp;").replaceAll("<", "&lt;").replaceAll(">", "&gt;");
	}

	static public List<Property> getAllProperties(Class cls) {
		List<Property> props = properties.get(cls);
		if (props == null) {
			Map<String, Property> map = new HashMap<String, Property>();
			List<Field> fields = getAllFields(cls);
			List<Method> getters = getAllGetters(cls);
			for (Field f : fields) {
				try {
					f.setAccessible(true);
					Property p = new Property(f);
					map.put(p.getName(), p);
				} catch (InaccessibleObjectException e) {

				}
			}
			for (Method m : getters) {
				Property p = new Property(m);
				map.put(p.getName(), p);
			}
			props = new ArrayList<Property>(map.values());
			Collections.sort(props);
			properties.put(cls, props);
		}
		return props;
	}

	static public List<Field> getAllFields(Class cls) {
		List<Field> fields = fieldMap.get(cls);
		if (fields == null) {
			fields = new ArrayList<Field>();
			for (Field f : cls.getDeclaredFields()) {
				if (!f.getName().startsWith("shadow$"))
					fields.add(f);
			}
			if (cls.getSuperclass() != null) {
				fields.addAll(getAllFields(cls.getSuperclass()));
			}
			Collections.sort(fields, new FieldComparitor());
			fieldMap.put(cls, fields);
		}
		return fields;
	}

	static public List<Class> getAllDeclaringClasses(Class cls) {
		List<Class> innerClasses = classMap.get(cls);
		if (innerClasses == null) {
			innerClasses = new ArrayList<Class>();
			innerClasses.addAll(Arrays.asList(cls.getDeclaredClasses()));
			if (cls.getSuperclass() != null) {
				innerClasses.addAll(getAllDeclaringClasses(cls.getSuperclass()));
			}
			classMap.put(cls, innerClasses);
		}
		return innerClasses;
	}

	static public List<Method> getAllGetters(Class cls) {
		List<Method> methods = methodMap.get(cls);
		if (methods == null) {
			methods = new ArrayList<Method>();
			for (Method m : cls.getDeclaredMethods())
				if ((m.getName().startsWith("get") || m.getName().startsWith("is"))
						&& m.getParameterTypes().length == 0)
					methods.add(m);
			if (cls.getSuperclass() != null) {
				methods.addAll(getAllGetters(cls.getSuperclass()));
			}
			Collections.sort(methods, new MethodComparitor());
			methodMap.put(cls, methods);
		}
		return methods;
	}

	public static Class[] getAllInterfaces(Class<? extends Object> c) {
		Set<Class> classes = new HashSet<Class>();
		while (c != null) {
			Collection<? extends Class> interfaces = Arrays.asList(c.getInterfaces());
			for (Class interfce : interfaces) {
				classes.add(interfce);
				for (Class superInter : interfce.getInterfaces()) {
					classes.add(superInter);
				}
			}
			// classes.addAll(interfaces);
			c = c.getSuperclass();
		}
		return classes.toArray(new Class[classes.size()]);
	}

	public static List<Method> getAllMethods(Class<? extends Object> class1) {
		List<Method> list = methods.get(class1);
		if (list == null) {
			list = new ArrayList<Method>(Arrays.asList(class1.getMethods()));
			Collections.sort(list, methodComparitor);

			methods.put(class1, list);
		}
		return list;
	}

	static public List<Field> getAllVisibileFields(Class cls) {
		List<Field> fields = visibleFieldMap.get(cls);
		if (fields == null) {
			fields = new ArrayList<Field>();
			List<Field> desclaredField = Arrays.asList(cls.getDeclaredFields());
			for (Field f : desclaredField) {
				FieldLabel label = f.getAnnotation(FieldLabel.class);
				if (label == null || label.visible())
					fields.add(f);
			}
			if (cls.getSuperclass() != null) {
				fields.addAll(getAllVisibileFields(cls.getSuperclass()));
			}
			Collections.sort(fields, new LabeledFieldComparitor());
			visibleFieldMap.put(cls, fields);
		}
		return fields;
	}

	private static Object[] getArray(Object val) {
		if (val instanceof Object[])
			return (Object[]) val;
		int arrlength = Array.getLength(val);
		Object[] outputArray = new Object[arrlength];
		for (int i = 0; i < arrlength; ++i) {
			outputArray[i] = Array.get(val, i);
		}
		return outputArray;
	}

	/**
	 * Compares the field values of two beans
	 * 
	 * @param before
	 * @param after
	 * @return
	 */
	public static List<String> getChangedFields(Object before, Object after) {
		List<String> changedFields = new ArrayList<String>();

		if (before != null && after != null) {
			Field[] beforeFields = before.getClass().getDeclaredFields();
			Field[] afterFields = after.getClass().getDeclaredFields();

			int i = 0;
			for (Field f : beforeFields) {
				try {
					Object value1 = null;
					Object value2 = null;

					f.setAccessible(true);
					value1 = f.get(before);

					afterFields[i].setAccessible(true);
					value2 = afterFields[i].get(after);

					// shortcut for both null.
					if (value1 == null && value2 == null) {
						// skip it
					} else if ((value1 == null && value2 != null) || (value1 != null && value2 == null)) {
						// handle the null versus not null cases
						changedFields.add(f.getName());
					} else if (value1 instanceof Collection && value2 instanceof Collection) {
						if (!CollectionUtils.isEqualCollection((Collection) value1, (Collection) value2)) {
							changedFields.add(f.getName());
						}
					} else if (value1 instanceof Object[] && value2 instanceof Object[]) {
						// special case. when the field is an object array
						// we have to compare the values in the array.
						if (!Arrays.equals((Object[]) value1, (Object[]) value2)) {
							changedFields.add(f.getName());
						}
					} else if ((!value1.equals(value2))) {
						changedFields.add(f.getName());
					}
					i++;
				} catch (Exception e) {
					logger.warn("Error in getChangedFields:" + f.getName(), e);
					throw new RuntimeException("Error in getChangedFields:" + f.getName(), e);
				}
			}
		}

		return changedFields;
	}

	public static <T> T getClassAnnotation(Class<? extends Object> cls, Class<T> annoclass) {
		for (Annotation a : getClassAnnotations(cls)) {
			if (a.annotationType().equals(annoclass))
				return (T) a;
		}
		return null;
	}

	public static List<Annotation> getClassAnnotations(Class<? extends Object> cls) {
		List<Annotation> annos = annoMap.get(cls);
		if (annos == null) {
			annos = new ArrayList<Annotation>();
			annos.addAll(Arrays.asList(cls.getAnnotations()));
			if (cls.getSuperclass() != null) {
				annos.addAll(getClassAnnotations(cls.getSuperclass()));
			}
			annoMap.put(cls, annos);
		}
		return annos;
	}

	static public String getLabel(Field f) {
		FieldLabel label = f.getAnnotation(FieldLabel.class);
		return (label == null) ? f.getName() : label.value();
	}

	public static String pad(Object o, String unit, int amount) {
		String string = o + unit;
		char[] pad = new char[amount - string.length()];
		Arrays.fill(pad, ' ');
		return string + new String(pad);
	}

	public static JPanel toJPanel(Object o) {
		JPanel outerBox = new JPanel();
		Border border = new BevelBorder(BevelBorder.RAISED);

		outerBox.setBorder(border);
		try {
			outerBox.setLayout(new GridLayout(0, 2, 2, 2));
			// outerBox.setSize(new Dimension(100, 100));
			outerBox.setOpaque(true);
			outerBox.setBackground(Color.WHITE);
			// JPanel labels = new JPanel();
			// labels.setPreferredSize(new Dimension(1, 1));
			// labels.setLayout(new BoxLayout(labels, BoxLayout.Y_AXIS));
			// labels.add(Box.createVerticalGlue());
			List<Field> fields = new ArrayList<Field>(getAllFields(o.getClass()));
			Collections.sort(fields, new FieldComparitor());
			int i = 0;
			for (Field f : fields) {
				i++;
				f.setAccessible(true);
				JLabel name = new JLabel(f.getName(), SwingConstants.LEFT);
				// name.setBackground(new Color(10, 10, 10));
				if (i % 2 == 0)
					name.setOpaque(true);
				name.setAlignmentX(Component.RIGHT_ALIGNMENT);
				outerBox.add(name);
				String valueAsString = "";
				try {
					Object val = f.get(o);
					if (val instanceof Float) {
						valueAsString = numberFormat.format(val);
					} else
						valueAsString = val + "";
				} catch (Exception e) {
					valueAsString = e.getMessage();
				}
				JLabel value = new JLabel(valueAsString, SwingConstants.LEFT);
				// value.setBackground(new Color(10, 10, 10));
				if (i % 2 == 0)
					value.setOpaque(true);
				outerBox.add(value);
				// outerBox.setAlignmentX(Component.LEFT_ALIGNMENT);
			}
		} catch (NullPointerException e) {

		}
		return outerBox;
	}

	public static List<Integer> toListOfIds(String delimitedIds, String sep) {
		List<Integer> ids = new LinkedList<Integer>();
		if (delimitedIds == null) {
			return ids;
		}
		for (String s : delimitedIds.split(sep)) {
			if (!s.equals("")) {
				ids.add(Integer.decode(s));
			}
		}
		return ids;
	}

	public static Map<String, Object> toMap(Object o) {
		Map<String, Object> map = new HashMap<String, Object>();
		for (Field f : getAllFields(o.getClass())) {
			f.setAccessible(true);
			try {
				String name = f.getName();
				Object value = f.get(o);
				map.put(name, value);
			} catch (Exception e) {
				logger.error("Failed to read field " + f.getName(), e);
			}
		}
		return map;
	}

	public static String toString(Object o) {
		StringBuilder sb = new StringBuilder();
		int maxLen = 0;
		List<Property> props = getAllProperties(o.getClass());
		if (props != null) {
			for (Property p : props) {
				maxLen = Math.max(maxLen, p.getName().length());
			}
			for (Property p : props) {
				sb.append("   ");
				sb.append(pad(p.getName(), ":", maxLen + 2));
				try {
					Object val = p.get(o);
					if (val != null && val.getClass().isArray()) {
						val = toStringFromArray(val);
					}
					sb.append(val);
				} catch (Exception e) {
					sb.append("" + e.getClass().getSimpleName());
				}
				sb.append("\n");
			}
		}
		return sb.toString();
	}

	private static String toStringFromArray(Object val) {

		return java.util.Arrays.toString(getArray(val));
		// return Arrays.asList(val).toString();
	}

	public static String toStringViaFields(Object o) {
		if (o == null)
			return "null";
		StringBuffer sb = new StringBuffer();
		sb.append(o.getClass().getSimpleName()).append("\n");

		int maxLen = 0;
		for (Field f : getAllFields(o.getClass())) {
			f.setAccessible(true);
			maxLen = Math.max(maxLen, f.getName().length());
		}

		for (Field f : getAllFields(o.getClass())) {
			f.setAccessible(true);
			sb.append("   ");
			sb.append(pad(f.getName(), ":", maxLen + 2));
			try {
				Object val = f.get(o);
				if (val != null && val.getClass().isArray()) {
					val = toStringFromArray(val);
				}
				sb.append(val);

			} catch (Exception e) {
				sb.append("" + e.getClass().getSimpleName());

			}
			sb.append("\n");
		}
		return sb.toString();
	}

	public static String toStringViaGetters(Object o) {
		if (o == null)
			return "null";
		StringBuffer sb = new StringBuffer();
		sb.append(o.getClass().getSimpleName()).append("\n");

		int maxLen = 0;
		for (Method f : getAllGetters(o.getClass())) {
			f.setAccessible(true);
			maxLen = Math.max(maxLen, f.getName().length());
		}

		for (Method f : getAllGetters(o.getClass())) {
			f.setAccessible(true);
			sb.append("   ");
			sb.append(pad(f.getName(), ":", maxLen + 2));
			try {
				Object val = f.invoke(o);
				if (val != null && val.getClass().isArray()) {
					val = toStringFromArray(val);
				}
				sb.append(val);

			} catch (Exception e) {
				sb.append("" + e.getClass().getSimpleName());

			}
			sb.append("\n");
		}
		return sb.toString();
	}

	private final Class[] noArgs = new Class[0];

	private final Object[] nullArgs = new Object[0];
}
