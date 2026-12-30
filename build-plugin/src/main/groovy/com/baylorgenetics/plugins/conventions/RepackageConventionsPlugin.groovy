package com.baylorgenetics.plugins.conventions

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.file.DuplicatesStrategy
import org.gradle.api.tasks.bundling.Jar
import org.gradle.api.tasks.bundling.ZipEntryCompression

/**
 * Spring-Boot-style executable jar conventions: assembles a single runnable jar whose
 * application classes live under {@code BOOT-INF/classes} and whose dependency jars stay
 * intact under {@code BOOT-INF/lib}, with the Spring Boot loader classes unpacked at the
 * jar root so {@code java -jar} launches {@code JarLauncher}. Nothing is flattened, so
 * per-jar resources ({@code META-INF/services}, {@code logback.xml}, ...) keep their own
 * namespace and resolve in deterministic classpath order.
 *
 * <p>Requires {@code spring-boot-loader} (zero transitive dependencies) to be resolvable,
 * i.e. the consuming project needs Maven Central on its repositories (provided by
 * {@code baylorgenetics.core-dagger-conventions}).
 */
class RepackageConventionsPlugin implements Plugin<Project> {

    static final String LOADER_VERSION = '3.5.16'

    @Override
    void apply(Project project) {
        RepackageExtension ext = project.extensions.create('repackage', RepackageExtension)

        def loader = project.configurations.create('loader') {
            canBeConsumed = false
            canBeResolved = true
            description = 'Spring Boot loader classes unpacked into the executable jar root'
        }
        project.dependencies.add('loader', "org.springframework.boot:spring-boot-loader:${LOADER_VERSION}")

        project.tasks.register('repackage', Jar) { jar ->
            jar.group = 'build'
            jar.description = 'Assembles the self-contained executable jar (nested layout).'
            jar.duplicatesStrategy = DuplicatesStrategy.EXCLUDE
            // Spring Boot's loader requires nested jars (BOOT-INF/lib/*.jar) to be stored
            // uncompressed (ZipContent: "must not be compressed"). Storing the whole jar
            // STORED is fine: the nested jars are already-compressed files, and the only
            // other content (loader + app classes) is small.
            jar.entryCompression = ZipEntryCompression.STORED
            jar.archiveClassifier.set('')
            if (ext.archiveFileName) {
                jar.archiveFileName.set(ext.archiveFileName)
            }
            if (ext.mainClass) {
                jar.manifest {
                    attributes(
                            'Main-Class': 'org.springframework.boot.loader.launch.JarLauncher',
                            'Start-Class': ext.mainClass
                    )
                }
            }
            jar.from(project.sourceSets.main.output) { into 'BOOT-INF/classes' }
            jar.from(project.configurations.runtimeClasspath) { into 'BOOT-INF/lib' }
            jar.from(loader.collect { project.zipTree(it) })
        }

        project.tasks.named('assemble') { it.dependsOn('repackage') }
    }
}
