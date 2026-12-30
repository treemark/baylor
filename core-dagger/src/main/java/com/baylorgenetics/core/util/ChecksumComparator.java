package com.baylorgenetics.core.util;

import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.zip.*;

public class ChecksumComparator {

    // Compute the SHA-256 hash of an InputStream
    private static String checksum(InputStream is) throws IOException, NoSuchAlgorithmException {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] buffer = new byte[4096];
        int read;
        while ((read = is.read(buffer)) != -1) {
            digest.update(buffer, 0, read);
        }
        byte[] hash = digest.digest();
        StringBuilder sb = new StringBuilder();
        for (byte b : hash) sb.append(String.format("%02x", b));
        return sb.toString();
    }

    // Returns a Map<relative path, checksum> for all files in a zip directory
    private static Map<String, String> zipDirectoryChecksums(File zipFile, String targetDirInZip)
            throws IOException, NoSuchAlgorithmException {
        try (ZipInputStream zis = new ZipInputStream(new FileInputStream(zipFile))) {
            return zipDirectoryChecksums(zis, targetDirInZip);
        }
    }

    private static Map<String, String> zipDirectoryChecksums(ZipInputStream zis, String targetDirInZip) throws IOException, NoSuchAlgorithmException {
        try (zis) {
            Map<String, String> result = new HashMap<>();
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                // Skip directories, and check if the entry is in the required directory
                if (!entry.isDirectory() && entry.getName().startsWith(targetDirInZip)) {
                    String relativePath = entry.getName().substring(targetDirInZip.length());
                    if (relativePath.startsWith("/")) relativePath = relativePath.substring(1);
                    result.put(relativePath, checksum(zis));
                }
            }
            return result;
        }
    }

    // Returns a Map<relative path, checksum> for all files in a real directory
    private static Map<String, String> fsDirectoryChecksums(Path dir) throws IOException, NoSuchAlgorithmException {
        Map<String, String> result = new HashMap<>();
        Files.walk(dir)
                .filter(Files::isRegularFile)
                .forEach(path -> {
                    try (InputStream is = Files.newInputStream(path)) {
                        String relativePath = dir.relativize(path).toString().replace("\\", "/");
                        result.put(relativePath, checksum(is));
                    } catch (IOException | NoSuchAlgorithmException e) {
                        throw new RuntimeException(e);
                    }
                });
        return result;
    }

    /**
     * Returns true if the contents of the directory in the zip file and the file system directory are different.
     */
    public static boolean areDifferent(File zipFile, String dirInZip, Path fsDir) throws IOException, NoSuchAlgorithmException {
        Map<String, String> zipSums = zipDirectoryChecksums(zipFile, dirInZip.endsWith("/") ? dirInZip : dirInZip + "/");
        Map<String, String> fsSums = fsDirectoryChecksums(fsDir);
        return !zipSums.equals(fsSums);
    }

    public static boolean areDifferent(ZipInputStream zipIn, String dirInZip, Path fsDir) throws IOException, NoSuchAlgorithmException {
//        ZipInputStream zipIn = new ZipInputStream(in);
        Map<String, String> zipSums = zipDirectoryChecksums(zipIn, dirInZip.endsWith("/") ? dirInZip : dirInZip + "/");
        Map<String, String> fsSums = fsDirectoryChecksums(fsDir);
        return !zipSums.equals(fsSums);
    }
}
