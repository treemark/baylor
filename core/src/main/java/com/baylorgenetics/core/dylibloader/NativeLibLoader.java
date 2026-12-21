package com.baylorgenetics.core.dylibloader;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.file.Files;

public class NativeLibLoader {

    /**
     * Extracts a native library from the classpath and loads it.
     * 
     * @param resourcePath The path inside the JAR to the native lib, e.g. "/darwin-aarch64/libSDL2.dylib"
     * @param libName The file name to write the extracted file to, e.g. "libSDL2.dylib"
     */
    public static void loadNativeLibraryFromJar(String resourcePath, String libName) throws Exception {
        // Load library as a resource stream from JAR
        try (InputStream in = NativeLibLoader.class.getResourceAsStream(resourcePath)) {
            if (in == null) {
                throw new IllegalArgumentException("Native library " + resourcePath + " not found in JAR.");
            }

            // Create temporary directory to extract the native lib
            File tempDir = Files.createTempDirectory("nativeLibs").toFile();
            tempDir.deleteOnExit();

            // Target file inside the temp directory
            File tempLib = new File(tempDir, libName);
            tempLib.deleteOnExit();

            // Copy resource bytes to temp file
            try (FileOutputStream out = new FileOutputStream(tempLib)) {
                byte[] buffer = new byte[4096];
                int bytesRead;
                while ((bytesRead = in.read(buffer)) != -1) {
                    out.write(buffer, 0, bytesRead);
                }
            }

            // Load native library from extracted file location
            System.load(tempLib.getAbsolutePath());
            System.out.println("Loaded native library from: " + tempLib.getAbsolutePath());
        }
    }

    public static void main(String[] args) {
        try {
            // Example usage - path inside JAR, and file name to write
            loadNativeLibraryFromJar("/darwin-aarch64/libSDL2.dylib", "libSDL2.dylib");

            // Now you can call native methods that depend on this library...
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
