package com.baylorgenetics.core.util;

import java.io.*;
import java.net.SocketException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import lombok.SneakyThrows;
import org.apache.commons.compress.archivers.ArchiveEntry;
import org.apache.commons.compress.archivers.ArchiveException;
import org.apache.commons.compress.archivers.ArchiveInputStream;
import org.apache.commons.compress.archivers.ArchiveStreamFactory;
import org.apache.commons.io.IOUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


public class FileUtil {

    private FileUtil() {
    }

    public static String getStringFromFile(File file) throws IOException {
        StringWriter sw = new StringWriter();
        InputStream in = new FileInputStream(file);
        Reader reader = new InputStreamReader(in, encodingString);
        char buff[] = new char[1024];
        for (int i = 0; (i = reader.read(buff)) > 0; )
            sw.write(buff, 0, i);

        sw.flush();
        reader.close();
        return sw.toString();
    }

    public static void putStringToFile(File file, String string) throws IOException {
        file.delete();
        OutputStream out = new FileOutputStream(file);
        Writer writer = new OutputStreamWriter(out, encodingString);
        StringReader reader = new StringReader(string);
        char buff[] = new char[1024];
        for (int i = 0; (i = reader.read(buff)) > 0; )
            writer.write(buff, 0, i);

        writer.flush();
        reader.close();
    }

    public static void appendStringToFile(File file, String string) throws IOException {
        OutputStream out = new FileOutputStream(file, true);
        Writer writer = new OutputStreamWriter(out, encodingString);
        StringReader reader = new StringReader(string);
        char buff[] = new char[1024];
        for (; (reader.read(buff)) > 0; )
            writer.write(buff);

        writer.flush();
        reader.close();
    }

    public static void streamToFile(InputStream in, File dest, boolean append)
            throws SocketException, IOException {
        dest.getParentFile().mkdirs();
        dest.createNewFile();
        FileOutputStream out = new FileOutputStream(dest, append);
        readInWriteOut(in, out);
        in.close();
        out.close();
    }

    public static void readInWriteOut(InputStream in, OutputStream out)
            throws SocketException, IOException {
        // BufferedInputStream fileBufferdData = new BufferedInputStream(in);
        byte buf[] = new byte[4096];
        int len;
        while ((len = in.read(buf, 0, buf.length)) != -1)
            out.write(buf, 0, len);
    }

    public static File getTmpFileFromInputStream(InputStream in) {
        OutputStream out = null;
        if (logger.isDebugEnabled())
            logger.debug("converting inputstream. ");
        try {
            File tempFile = File.createTempFile("tmp", null);
            tempFile.deleteOnExit();
            out = new FileOutputStream(tempFile);
            byte buff[] = new byte[1024];
            int count = 0;
            for (int i = 0; (i = in.read(buff)) > 0; ) {
                count += i;
                out.write(buff, 0, i);
            }

            out.flush();
            in.close();
            in = null;
            out.close();
            out = null;
            if (logger.isDebugEnabled())
                logger.debug("Converted input stream. Bytes read: " + count + " tempfile: "
                        + tempFile.getAbsolutePath() + " temp file size: " + tempFile.length());
            File file = tempFile;
            return file;
        } catch (IOException e) {
            throw new RuntimeException(e);
        } finally {
            if (in != null)
                try {
                    in.close();
                } catch (Exception exception1) {
                }
            if (out != null)
                try {
                    out.close();
                } catch (Exception e) {
                }
        }
    }

    static Logger logger = LoggerFactory.getLogger(FileUtil.class);
    private static String encodingString = "UTF-8";

    public static void deleteDir(File dest) {
        if (dest.exists() && dest.isDirectory()) {
            for (File child : dest.listFiles()) {
                if (child.isDirectory()) {
                    deleteDir(child);
                } else {
                    child.delete();
                }
            }
        }
    }

    public static void streamToGzipFile(InputStream in, File dest) throws IOException {
        dest.getParentFile().mkdirs();
        dest.createNewFile();
        OutputStream out = new FileOutputStream(dest, false);
        out = new GZIPOutputStream(out);
        readInWriteOut(in, out);
        in.close();
        out.close();
    }



    @SneakyThrows
    public static void extractZip(InputStream in, File destDir) throws IOException {

        if (!destDir.exists()) {
            destDir.mkdirs();
        }

        try (ArchiveInputStream i = new ArchiveStreamFactory()
                .createArchiveInputStream("zip", in)) {
            ArchiveEntry entry;
            while ((entry = i.getNextEntry()) != null) {
                File outFile = new File(destDir, entry.getName());
                if (logger.isDebugEnabled())
                    logger.debug("unzipping {} to {} ", entry.getName(), outFile.getCanonicalPath());
                if (entry.isDirectory()) {
                    outFile.mkdirs();
                } else {
                    // Ensure parent directory exists
                    outFile.getParentFile().mkdirs();
                    try (FileOutputStream o = new FileOutputStream(outFile)) {
                        IOUtils.copy(i, o);
                    }
                    if (!outFile.exists()) {
                        throw new IOException("Failed to extract zip entry: " + entry.getName());
                    }
                }
            }
        }
    }
//
//	public static void extractZip(InputStream zipStream, File outputPath) throws IOException {
//		try (ZipInputStream zis = new ZipInputStream(zipStream)) {
//			ZipEntry entry;
//			byte[] buffer = new byte[8192]; // 8KB buffer for better performance
//			while ((entry = zis.getNextEntry()) != null) {
//				File destFile = new File(outputPath, entry.getName());
//
//				// Create parent directories if they don't exist
//				File parent = destFile.getParentFile();
//				if (parent != null && !parent.exists()) {
//					parent.mkdirs();
//				}
//
//				// If the entry is a directory, just create it and continue
//				if (entry.isDirectory()) {
//					destFile.mkdirs();
//					continue;
//				}
//
//				logger.info("unzipping {} to {} ",entry.getName(),destFile.getCanonicalPath());
//
//				FileOutputStream fos =null;
//				BufferedOutputStream bos=null;
//				try {
//					 fos = new FileOutputStream(destFile);
//					 bos = new BufferedOutputStream(fos);
//					int len;
//					while ((len = zis.read(buffer)) > 0) {
//						bos.write(buffer, 0, len);
//					}
//				} catch (Exception e) {
//					logger.error("Error extracting zip file {}",entry.getName(), e);
//				} finally {
//					bos.flush();
//					fos.close();
//					bos.close();
//					fos.close();
//				}
//
//				// Close the current entry
//				zis.closeEntry();
//			}
//		}
//	}

    @SneakyThrows
    public static Path createDirDeleteIfExists(String path) {
        Path dirPath = Paths.get(path);
        // If directory exists, delete it and its contents recursively
        if (Files.exists(dirPath)) {
            Files.walkFileTree(dirPath, new SimpleFileVisitor<Path>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                    Files.delete(file);
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path dir, IOException exc) throws IOException {
                    if (!dir.equals(dirPath))
                        Files.delete(dir);
                    return FileVisitResult.CONTINUE;
                }
            });
        }
        // (Re)Create the directory
        Files.createDirectories(dirPath);
        return dirPath.toAbsolutePath();
//		logger.info("Directory is ready: " + dirPath.toAbsolutePath());
    }


}
