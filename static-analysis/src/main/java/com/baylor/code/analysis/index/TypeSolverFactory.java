package com.baylor.code.analysis.index;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.symbolsolver.JavaSymbolSolver;
import com.github.javaparser.symbolsolver.resolution.typesolvers.ClassLoaderTypeSolver;
import com.github.javaparser.symbolsolver.resolution.typesolvers.CombinedTypeSolver;
import com.github.javaparser.symbolsolver.resolution.typesolvers.JavaParserTypeSolver;
import com.github.javaparser.symbolsolver.resolution.typesolvers.ReflectionTypeSolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * Builds a per-project {@link JavaParser} wired with a {@link JavaSymbolSolver} over the JDK
 * ({@link ReflectionTypeSolver}), the project's sources ({@link JavaParserTypeSolver}), and its
 * compiled classpath — external JARs plus sibling/upstream project output directories — via a
 * {@link ClassLoaderTypeSolver} over a {@link URLClassLoader}. A fresh solver/parser is built per
 * project and never shared across worker threads (see the parallel AST design).
 */
@Component
public class TypeSolverFactory {

    private static final Logger log = LoggerFactory.getLogger(TypeSolverFactory.class);

    /** Builds a solver-backed parser for one project. {@code sourceRoot} is its {@code src/main/java};
     *  {@code classpath} is the full compile classpath (external jars + sibling output dirs). */
    public JavaParser newParser(Path sourceRoot, List<Path> classpath) {
        CombinedTypeSolver solver = new CombinedTypeSolver(new ReflectionTypeSolver(false));
        if (sourceRoot != null && Files.isDirectory(sourceRoot)) {
            solver.add(new JavaParserTypeSolver(sourceRoot));
        }
        URL[] urls = classpath.stream()
                .filter(Files::exists)
                .map(TypeSolverFactory::toUrl)
                .filter(Objects::nonNull)
                .toArray(URL[]::new);
        if (urls.length > 0) {
            // Not closed: the indexer is a short-lived batch process; the loader lives for the run.
            solver.add(new ClassLoaderTypeSolver(new URLClassLoader(urls, getClass().getClassLoader())));
        }
        return new JavaParser(new ParserConfiguration()
                .setLanguageLevel(ParserConfiguration.LanguageLevel.CURRENT)
                .setSymbolResolver(new JavaSymbolSolver(solver)));
    }

    private static URL toUrl(Path path) {
        try {
            return path.toUri().toURL();
        } catch (MalformedURLException e) {
            log.warn("Skipping malformed classpath URL {}: {}", path, e.getMessage());
            return null;
        }
    }
}
