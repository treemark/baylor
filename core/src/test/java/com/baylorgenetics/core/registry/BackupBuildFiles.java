package com.baylorgenetics.core.registry;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;

import com.baylorgenetics.core.util.FileUtil;

public class BackupBuildFiles {

	public static void main(String[] args) throws IOException {
		File root = new File("..");
		for (File f : root.listFiles()) {
			System.out.println(f.getCanonicalPath());
			File build = new File(f, "build.gradle");
			if (build.exists()) {
				File buildBak = new File(f, "build.gradle.backup");
				OutputStream out = new FileOutputStream(buildBak);
				FileUtil.readInWriteOut(new FileInputStream(build), out);
				out.close();
			}
		}
	}
}
