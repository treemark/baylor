package com.baylorgenetics.core.http;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

import javax.inject.Inject;
import javax.inject.Singleton;


import lombok.SneakyThrows;
import org.apache.commons.io.IOUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

//import org.apache.log4j.lf5.util.StreamUtils;

public class HttpClientAltImpl implements HttpClientI {

	Logger logger = LoggerFactory.getLogger(this.getClass());

	@Inject
	public HttpClientAltImpl() {

	}

	@SneakyThrows
    @Override
	public byte[] get(String urlString) {
//		try {
			URL url = new URL(urlString);
			HttpURLConnection urlConnection = (HttpURLConnection) url.openConnection();
			try {
				InputStream in = new BufferedInputStream(urlConnection.getInputStream());
				ByteArrayOutputStream out = new ByteArrayOutputStream();
				// StreamUtil.readInWriteOut(in, out);
				IOUtils.copy(in, out);

//				StreamUtils.copyThenClose(in, out);
				byte[] bytes = out.toByteArray();
				IOUtils.closeQuietly(in);
				IOUtils.closeQuietly(out);
				return bytes;
			} finally {
				urlConnection.disconnect();
			}
//		} catch (Exception e) {
//			logger.error("Failed to get. " + urlString, e);
//			throw new RuntimeException(e);
//		}

	}

	@Override
	public InputStream getInputStream(String url) {
		byte[] body = this.get(url);
		return new ByteArrayInputStream(body);
	}

}
