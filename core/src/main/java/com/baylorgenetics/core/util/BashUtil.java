package com.baylorgenetics.core.util;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;

public class BashUtil {

   static Logger logger = LoggerFactory.getLogger(BashUtil.class);

    public enum OSType { WINDOWS, MAC, LINUX, OTHER }

    public static OSType getOSType() {
        String os = System.getProperty("os.name", "generic").toLowerCase();
        if (os.contains("win")) return OSType.WINDOWS;
        if (os.contains("mac") || os.contains("darwin")) return OSType.MAC;
        if (os.contains("nux")) return OSType.LINUX;
        return OSType.OTHER;
    }

    public static File getExecutableOnPath(String exeName) {
        String[] pathExt = getOSType().equals(OSType.WINDOWS) ? System.getenv("PATHEXT").split(";") : new String[]{""};
        String[] paths = System.getenv("PATH").split(getOSType().equals(OSType.WINDOWS)? ";" : ":") ;
        for (String dir : paths) {
            for (String ext : pathExt) {
                File file = new File(dir, exeName + ext);
                if (file.exists() && file.canExecute()) {
                    return file;
                }
            }
        }
        return null;
    }

    public  static void execute(Path workingDir, String... command) {
        try {
            ProcessBuilder processBuilder = new ProcessBuilder(command);
            processBuilder.directory(workingDir.toFile());

            // Merge error stream with input stream
            processBuilder.redirectErrorStream(true);

            logger.info("Executing command in directory:{} {}", Arrays.asList(command), workingDir);
            Process process = processBuilder.start();

            // Read the output stream in a separate thread to prevent blocking
            Thread outputThread = new Thread(() -> {
                try (java.io.BufferedReader reader = new java.io.BufferedReader(
                        new java.io.InputStreamReader(process.getInputStream()))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        logger.info("PlatformIO: {}", line);
                    }
                } catch (IOException e) {
                    logger.error("Error reading command output", e);
                }
            });
            outputThread.start();

            // Wait for the process to complete
            int exitCode = process.waitFor();
            outputThread.join(); // Wait for output thread to complete

            if (exitCode == 0) {
                logger.info("Command completed successfully");
            } else {
                logger.error("Command failed with exit code: {}", exitCode);
                throw new RuntimeException("Command failed with exit code: " + exitCode);
            }

        } catch (IOException | InterruptedException e) {
//            logger.error("Error executing PlatformIO upload command", e);
            throw new RuntimeException("Failed command", e);
        }
    }
}
