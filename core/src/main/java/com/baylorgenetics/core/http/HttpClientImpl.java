package com.baylorgenetics.core.http;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

import javax.inject.Inject;
import javax.inject.Singleton;

import javax.inject.Singleton;

import org.apache.commons.httpclient.HttpClient;
import org.apache.commons.httpclient.HttpMethod;
import org.apache.commons.httpclient.MultiThreadedHttpConnectionManager;
import org.apache.commons.httpclient.methods.GetMethod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import com.baylorgenetics.core.stream.StreamUtil;

@Singleton
public class HttpClientImpl implements HttpClientI {
	// PoolingHttpClientConnectionManager cm = new
	// PoolingHttpClientConnectionManager();
	// CloseableHttpClient httpClient = HttpClients.createDefault();// =
	// // HttpClients.custom().setConnectionManager(cm).build();
	// @Inject
	// MonitoredThreadPoolExecutor executor = new MonitoredThreadPoolExecutor(4,
	// 4, 0L, TimeUnit.MILLISECONDS,
	// new LinkedBlockingQueue<Runnable>(), "HttpThread");
	// HttpClient client = HttpClientBuilder.create().build();
	HttpClient client;
	Logger logger = LoggerFactory.getLogger(this.getClass());

	@Inject
	public HttpClientImpl() {
		MultiThreadedHttpConnectionManager connectionManager = new MultiThreadedHttpConnectionManager();
		client = new HttpClient(connectionManager);
	}

	@Override
	public byte[] get(String url) {
		HttpMethod get = new GetMethod(url);
		try {
			int response = client.executeMethod(get);
			// byte[] body = get.getResponseBody();
			InputStream in = get.getResponseBodyAsStream();
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			StreamUtil.readInWriteOut(in, out);
			return out.toByteArray();
		} catch (IOException e) {
			logger.error("Failed to get data from : " + url);
			throw new RuntimeException(e);
		} finally {
			get.releaseConnection();
		}

	}

	@Override
	public InputStream getInputStream(String url) {
		byte[] body = this.get(url);
		return new ByteArrayInputStream(body);
	}

}
