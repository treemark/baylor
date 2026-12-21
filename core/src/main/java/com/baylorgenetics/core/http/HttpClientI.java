package com.baylorgenetics.core.http;

import java.io.InputStream;

public interface HttpClientI {

	// <T> Future<T> executeAsyncGet(GetTaskI<T> task);
	//
	// Future<?> executeRunnable(Runnable task);
	//
	// <T> Future<T> executeCallable(Callable<T> task);

	byte[] get(String url);

	InputStream getInputStream(String url);

}