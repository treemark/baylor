package com.baylorgenetics.core.thread;

import java.lang.reflect.Method;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


public class AndroidOSProcess {

	static Class procClass;

	static Logger logger = LoggerFactory.getLogger(AndroidOSProcess.class);

	static private Method setPriorityMethod;

	private static Method myTidMethod;

	private static Method getThreadPriorityMethod;

	public static void setAndroidProcess(Class procClass2) {
		procClass = procClass2;
		logger.info("Setting proc " + procClass);
		try {
			for (Method m : procClass.getMethods()) {
				if (m.getName().equals("setThreadPriority")
						&& m.getParameterTypes().length == 1)
					setPriorityMethod = m;
			}
			// setPriorityMethod = procClass.getMethod("setThreadPriority",
			// Integer.class);
			// myTidMethod = procClass.getMethod("myTid", null);
			// getThreadPriorityMethod =
			// procClass.getMethod("getThreadPriority",
			// Integer.class);
		} catch (Exception e) {
			logger.error("failed to reflect android.os.Process ", e);
		}
	}

	public static void setThreadPriority(int priority) {
		try {
			logger.info("ThreadPriorityRequested " + priority
					+ " setPriorityMethod:" + setPriorityMethod);
			if (setPriorityMethod != null)
				setPriorityMethod.invoke(null, priority);
			// int setPri = getThreadPriority(myTid());
			// logger.info("priority obtained " + setPri);
		} catch (Exception e) {
			logger.error("Failed to setThreadPriority");
		}
	}

	public static int myTid() {
		try {
			return (Integer) myTidMethod.invoke(null, (Object) null);
		} catch (Exception e) {
			logger.error("Failed to call myTid", e);
			return 0;
		}
	}

	public static int getThreadPriority(int tid) {
		try {
			return (Integer) getThreadPriorityMethod.invoke(null, (Object) null);
		} catch (Exception e) {
			logger.error("Failed to call getThreadPriority", e);
			return 0;
		}
	}

	public static final int THREAD_PRIORITY_AUDIO = -16;

	// Field descriptor #8 I
	public static final int THREAD_PRIORITY_BACKGROUND = 10;

	// Field descriptor #8 I
	public static final int THREAD_PRIORITY_DEFAULT = 0;

	// Field descriptor #8 I
	public static final int THREAD_PRIORITY_DISPLAY = -4;

	// Field descriptor #8 I
	public static final int THREAD_PRIORITY_FOREGROUND = -2;

	// Field descriptor #8 I
	public static final int THREAD_PRIORITY_LESS_FAVORABLE = 1;

	// Field descriptor #8 I
	public static final int THREAD_PRIORITY_LOWEST = 19;

	// Field descriptor #8 I
	public static final int THREAD_PRIORITY_MORE_FAVORABLE = -1;

	// Field descriptor #8 I
	public static final int THREAD_PRIORITY_URGENT_AUDIO = -19;

	// Field descriptor #8 I
	public static final int THREAD_PRIORITY_URGENT_DISPLAY = -8;

}
