package com.baylorgenetics.core.dependency;

import java.io.File;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

public class FileScanner {
	public FileScanner() {

	}

	public Set<File> findFilesMatching(Pattern p, File... dirs) {
		Set<File> files = new HashSet<File>();
		for (File dir : dirs) {
			collectFiles(dir, p, files);
		}
		return files;
	}

	public Set<File> findFilesMatching(Set<File> dirs, Pattern p) {
		Set<File> files = new HashSet<File>();
		for (File dir : dirs) {
			collectFiles(dir, p, files);
		}
		return files;
	}

	private void collectFiles(File f, Pattern p, Set<File> files) {
		if (f.isDirectory())
			for (File child : f.listFiles())
				collectFiles(child, p, files);

		if (p.matcher(f.getName()).find()) {
			files.add(f);
		}
	}
}
