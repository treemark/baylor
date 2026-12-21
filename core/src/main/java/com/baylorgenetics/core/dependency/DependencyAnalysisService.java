package com.baylorgenetics.core.dependency;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import javax.inject.Inject;
import javax.inject.Singleton;

import javax.inject.Singleton;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


@Singleton
public class DependencyAnalysisService {

	Logger logger = LoggerFactory.getLogger(this.getClass());

	@Inject
	public DependencyAnalysisService() {

	}

	public Map<String, DependencyNode> buildNodeGraph(File... files) throws FileNotFoundException, IOException {
		FileScanner scanner = new FileScanner();
		Set<File> classFiles = scanner.findFilesMatching(Pattern.compile(".*?\\.class$"), files);
		Map<String, DependencyNode> nodes = this.initDependencyNodes(classFiles);
		return nodes;
	}

	public Collection<DependencyNode> findNodesInPackage(String packageName, Map<String, DependencyNode> nodes) {
		packageName = packageName.replaceAll("\\.", "/");
		Collection<DependencyNode> results = new ArrayList<DependencyNode>();
		for (DependencyNode node : nodes.values()) {
			if (node.getName().startsWith(packageName))
				results.add(node);
		}
		return results;
	}

	public void collectDependencies(Set<DependencyNode> dependencies, DependencyNode node) {
		if (dependencies.add(node)) {
			for (DependencyNode referent : node.getRefersTo())
				collectDependencies(dependencies, referent);
		}
	}

	public void collectDependencies(Set<DependencyNode> dependencies, DependencyNode node, DependencyNode... excluded) {
		if (dependencies.add(node)) {
			for (DependencyNode referent : node.getRefersTo()) {
				boolean badLink = false;
				for (DependencyNode dontFollow : excluded)
					if (referent.equals(dontFollow))
						badLink = true;
				if (!badLink)
					collectDependencies(dependencies, referent, excluded);
			}

		}
	}

	public void collectDependencies(Set<DependencyNode> dependencies, DependencyNode node, String... excludedPackages) {
		if (dependencies.add(node)) {
			for (DependencyNode referent : node.getRefersTo()) {
				boolean badLink = false;
				for (String dontFollow : excludedPackages)
					if (referent.getName().startsWith(dontFollow))
						badLink = true;
				if (!badLink)
					collectDependencies(dependencies, referent, excludedPackages);
			}

		}
	}

	public void collectReferers(Set<DependencyNode> referers, DependencyNode node) {
		if (referers.add(node)) {
			for (DependencyNode referer : node.getReferedFrom())
				collectReferers(referers, referer);
		}
	}

	public Map<String, DependencyNode> initDependencyNodes(Set<File> classFiles)
			throws FileNotFoundException, IOException {
		Map<String, DependencyNode> byClassName = new HashMap<String, DependencyNode>();

		for (File f : classFiles) {
			// System.out.println(f.getAbsolutePath());
			// DependencyVisitor visitor = new DependencyVisitor();

			DependencyNode node = new DependencyNode(f);
			DependencyNode existingNode = byClassName.put(node.getName(), node);
			// System.out.println("Adding node: " + node.getName());
			if (existingNode != null) {
				logger.warn("Duplicate class defnition found: " + f.getAbsolutePath() + " "
						+ existingNode.getClassFile().getAbsolutePath());
			}
		}
		populateDependencyGraph(byClassName);
		return byClassName;
	}

	private void populateDependencyGraph(Map<String, DependencyNode> nodes) {
		for (DependencyNode node : nodes.values()) {
			DependencyVisitor visitor = new DependencyVisitor();
			node.jClass.accept(visitor, 0);
			for (String clsName : visitor.getPackages()) {
				DependencyNode referent = nodes.get(clsName);
				if (referent != null) {
					referent.getReferedFrom().add(node);
					node.getRefersTo().add(referent);
				} else if (clsName.startsWith("com/rez1")) {
					logger.info("missing ref" + clsName);

				}
			}

			for (String interfaceName : visitor.getInterfaceNames()) {
				DependencyNode referent = nodes.get(interfaceName);
				if (referent != null) {
					node.getInterfaces().add(referent);
				} else if (interfaceName.startsWith("com/rez1")) {
					logger.info("missing ref" + interfaceName);
				}
			}

		}
	}

	public String findPathTo(DependencyNode depSought, DependencyNode node) {
		List<DependencyNode> pathToDependency = new ArrayList<DependencyNode>();
		Set<DependencyNode> visited = new HashSet<DependencyNode>();
		findPathTo(depSought, node, pathToDependency, visited);
		StringBuffer sb = new StringBuffer();
		pathToDependency.remove(0);
		for (DependencyNode pathElement : pathToDependency) {
			sb.append(" -> ");
			String path = pathElement.toString();
			sb.append(path.substring(path.lastIndexOf("/")));
		}
		return sb.toString();
	}

	public boolean findPathTo(DependencyNode depSought, DependencyNode node, List<DependencyNode> pathToDependency,
			Set<DependencyNode> visited) {
		if (depSought.equals(node)) {
			pathToDependency.add(0, node);
			return true;
		} else
			for (DependencyNode child : node.getRefersTo()) {
				if (child != node && visited.add(child) && findPathTo(depSought, child, pathToDependency, visited)) {
					pathToDependency.add(0, node);
					return true;
				}
			}
		return false;
	}

}
