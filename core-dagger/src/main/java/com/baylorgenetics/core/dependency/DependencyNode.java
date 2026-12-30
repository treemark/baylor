package com.baylorgenetics.core.dependency;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import org.objectweb.asm.ClassReader;

public class DependencyNode {
	private String name;
	private File classFile;

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public File getClassFile() {
		return classFile;
	}

	public void setClassFile(File classFile) {
		this.classFile = classFile;
	}

	public DependencyNode(File classFile) throws IOException {
		FileInputStream in = new FileInputStream(classFile);
		ClassReader clsReader = new ClassReader(in);
		in.close();
		this.jClass = clsReader;
		this.name = jClass.getClassName();
		this.classFile = classFile;
	}

	// DependencyClassVisitor visitor = new DependencyClassVisitor();

	ClassReader jClass;
	private Set<DependencyNode> refersTo = Collections.synchronizedSet(new HashSet<DependencyNode>());
	private Set<DependencyNode> referedFrom = Collections.synchronizedSet(new HashSet<DependencyNode>());
	private Set<DependencyNode> interfaces = Collections.synchronizedSet(new HashSet<DependencyNode>());

	public synchronized Set<DependencyNode> getRefersTo() {

		return refersTo;
	}

	public Set<DependencyNode> getReferedFrom() {
		return referedFrom;
	}

	public Set<DependencyNode> getInterfaces() {
		return interfaces;
	}

	public String toString() {
		return name;
	}

	@Override
	public int hashCode() {
		final int prime = 31;
		int result = 1;
		result = prime * result + ((name == null) ? 0 : name.hashCode());
		return result;
	}

	@Override
	public boolean equals(Object obj) {
		if (this == obj)
			return true;
		if (obj == null)
			return false;
		if (getClass() != obj.getClass())
			return false;
		DependencyNode other = (DependencyNode) obj;

		if (name == null) {
			if (other.name != null)
				return false;
		} else if (!name.equals(other.name))
			return false;
		return true;
	}

}