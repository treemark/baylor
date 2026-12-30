package com.baylorgenetics.core.stream;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

public class FileBufferingInputStream extends InputStream {

	private InputStream input;
	private FileOutputStream output;
	// private ByteBuffer buffer;

	public FileBufferingInputStream(InputStream input, File f) throws IOException {
		this.input = input;
		this.output = new FileOutputStream(f);
	}

	@Override
	public int read() throws IOException {
		byte[] b = new byte[1];
		read(b, 0, 1);
		return b[0];
	}

	@Override
	public int read(byte[] bytes) throws IOException {
		return read(bytes, 0, bytes.length);
	}

	@Override
	public int read(byte[] bytes, int offset, int length) throws IOException {

		int read = input.read(bytes, offset, length);

		if (read <= 0) {
			input.close();
			input = null;
			output.flush();
			output.close();
			return -1;
		} else {
			output.write(bytes, offset, read);
			return read;
		}

	}

}