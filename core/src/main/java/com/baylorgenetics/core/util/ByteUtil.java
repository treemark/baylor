package com.baylorgenetics.core.util;

public class ByteUtil {

	private final static char[] HEX_ARRAY = "0123456789ABCDEF".toCharArray();

	public static String bytesToHex(byte[] bytes) {
		return bytesToHex(bytes, 0, bytes.length);
	}

	public static String bytesToHex(byte[] bytes, int offset, int len) {
		if (bytes == null) {
			return "null";
		}
		char[] hexChars = new char[bytes.length * 3];
		for (int j = offset; j < offset + len; j++) {
			int b = bytes[j];
			int v = b & 0xFF;
			hexChars[j * 3] = HEX_ARRAY[v >>> 4];
			hexChars[j * 3 + 1] = HEX_ARRAY[v & 0x0F];
			hexChars[j * 3 + 2] = ' ';
		}
		return new String(hexChars).trim();
	}

	public static String byteToHex(byte b) {
		char[] hexChars = new char[2];
		int v = b & 0xFF;
		hexChars[0] = HEX_ARRAY[v >>> 4];
		hexChars[1] = HEX_ARRAY[v & 0x0F];
		return new String(hexChars).trim();
	}

	public static byte[] hexToBytes(String hexStr) {
		String[] arr = hexStr.split(" ");
		byte[] result = new byte[arr.length];
		for (int i = 0; i < arr.length; i++) {
			byte b = Integer.decode("0x" + arr[i]).byteValue();
			result[i] = b;
		}
		return result;
	}
}
