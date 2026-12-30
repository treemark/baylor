package com.baylorgenetics.core.registry;

import java.lang.ref.WeakReference;
import java.util.Arrays;
import java.util.Comparator;
import java.util.WeakHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.junit.Assert;
import org.junit.BeforeClass;
import org.junit.Test;

import com.baylorgenetics.core.logger.DroneLogConfigurator;

public class WeakListTest {

	Logger logger = LoggerFactory.getLogger(this.getClass());

	static ThreadPoolExecutor executor = new ThreadPoolExecutor(5, 10, 0L, TimeUnit.MINUTES,
			new LinkedBlockingQueue<Runnable>());

	@BeforeClass
	public static void initLogger() {
		DroneLogConfigurator.configure();
	}

	public static class TestObject {

		int value = (int) Math.round(1000 * Math.random());

//		@Override
//		protected void finalize() throws Throwable {
//			System.out.println("Test Object finalized");
//		}
	}

	// @Test
	public void testWeakHashMap() {
		Object o = new Object();
		WeakHashMap<Object, Object> weakMap = new WeakHashMap<Object, Object>();
		weakMap.put(o, "");
		weakMap.put(o, "");
		Assert.assertEquals(weakMap.size(), 1);
	}

	// @Test
	public void testGC() throws InterruptedException {
		WeakHashMap<Object, Object> weakMap = new WeakHashMap<Object, Object>();
		if (true) {
			Object o = new Object();
			weakMap.put(o, "");
		}
		System.gc();
		Thread.sleep(1000);
		Object foo = weakMap.keySet().iterator().next();
		Assert.assertEquals(0, weakMap.size());
	}

	// @Test
	public void testGC2() throws InterruptedException {
		WeakReference weak;
		if (true) {
			weak = new WeakReference(new Object());
		}
		Assert.assertNotNull(weak.get());
		System.gc();
		Thread.sleep(1000);
		Assert.assertNull(weak.get());
	}

	// @Test
	public void testGC3() throws InterruptedException {
		WeakReference[] weak = new WeakReference[10];
		for (int i = 0; i < 10; i++) {
			weak[i] = new WeakReference(new TestObject());
		}
		for (int i = 0; i < 10; i++) {
			Assert.assertNotNull(weak[i].get());
		}
		for (WeakReference ref : weak)
			Assert.assertNotNull(ref.get());

		System.gc();
		Thread.sleep(1000);
		for (int i = 0; i < 10; i++) {
			Assert.assertNull(weak[i].get());
		}
	}

	public static class Task implements Runnable {

		public Task() {

		}

		@Override
		public void run() {
			for (int i = 0; i < 10; i++)
				list.add(new TestObject());
		}
	}

	static WeakList<TestObject> list = new WeakList<TestObject>(new Comparator<TestObject>() {
		@Override
		public int compare(TestObject o1, TestObject o2) {
			return compareInt(o1.value, o2.value);
		}

	});

	static int compareInt(int i, int j) {
		return (i == j) ? 0 : (i > j) ? 1 : -1;
	}

	@Test
	public void testWithExecutor() throws InterruptedException {
		TestObject hardRef = new TestObject();
		if (true) {
			Task one = new Task();
			executor.execute(one);
		}
		Thread.sleep(100);
		System.gc();
		Thread.sleep(100);
		for (Object o : list) {
			Assert.assertEquals(hardRef, o);
		}

	}

	@Test
	public void testWithExecutorSorted() throws InterruptedException {
		TestObject[] hardRefs = { new TestObject(), new TestObject(), new TestObject(), new TestObject() };
		list.addAll(Arrays.asList(hardRefs));
		if (true) {
			Task one = new Task();
			executor.execute(one);
		}
		Thread.sleep(100);
		System.gc();
		Thread.sleep(100);
		TestObject last = null;
		int i = 0;
		for (TestObject o : list) {
			Assert.assertTrue(last == null || compareInt(last.value, o.value) < 0);
			last = o;
			i++;
		}
		Assert.assertEquals(4, i);

	}

}
