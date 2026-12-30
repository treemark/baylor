package com.baylorgenetics.core.stream;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.StringWriter;
import java.net.SocketException;

public class StreamUtil {
	public static void readInWriteOut(InputStream in, OutputStream out)
			throws SocketException, IOException {
		// BufferedInputStream fileBufferdData = new BufferedInputStream(in);
		byte buf[] = new byte[4096];
		int len;
		while ((len = in.read(buf, 0, buf.length)) != -1)
			out.write(buf, 0, len);
	}

	public static String readIn(InputStream in) throws IOException {
		StringWriter out = new StringWriter();
		InputStreamReader r = new InputStreamReader(in);
		char buf[] = new char[4096];
		int len;
		while ((len = r.read(buf, 0, buf.length)) != -1)
			out.write(buf, 0, len);
		return out.toString();
	}
}
