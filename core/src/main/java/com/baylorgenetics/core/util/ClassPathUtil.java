package com.baylorgenetics.core.util;

import java.io.InputStream;

public class ClassPathUtil {
	public static String getPackagePath(Class cls) {
		String retval = cls.getName().replaceAll("\\.", "/");
		retval = retval.substring(0, retval.lastIndexOf("/"));
		return retval;
	}

	public static String getPathRelativeTo(Class cls, String resource) {
		return getPackagePath(cls) + resource;
	}

	public static InputStream getInputStreamRelativeTo(Class cls, String resource) {
		return cls.getResourceAsStream(getPathRelativeTo(cls, resource));
	}
}
