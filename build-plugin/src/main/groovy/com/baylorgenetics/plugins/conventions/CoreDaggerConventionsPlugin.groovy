package com.baylorgenetics.plugins.conventions

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.Exec
import org.gradle.api.tasks.bundling.Jar
import org.gradle.api.tasks.compile.JavaCompile
import org.gradle.api.tasks.testing.Test

/**
 * Standard Java library conventions for all Java subprojects in this repo.
 *
 * <p>Applies the full Java convention stack:
 * <ul>
 *   <li>java + java-library plugins</li>
 *   <li>Java 21 bytecode target</li>
 *   <li>Standard repositories (Maven Central, OSGeo, etc.)</li>
 *   <li>Standard dependencies (Dagger 2, Lombok, SLF4J, Logback, JUnit)</li>
 *   <li>Test configuration with JVM args</li>
 *   <li>testOutput jar for test utilities</li>
 *   <li>countLines task</li>
 * </ul>
 */
class CoreDaggerConventionsPlugin implements Plugin<Project> {

    @Override
    void apply(Project project) {
        // Apply Java plugins
        project.plugins.apply('java')
        project.plugins.apply('java-library')

        // Configure Java 21 bytecode target
        project.tasks.withType(JavaCompile).configureEach {
            options.release = 21
        }

        // Standard repositories
        project.repositories {
            mavenCentral()
            mavenLocal()
            maven { url "https://jcenter.bintray.com/" }
            maven { url "https://download.osgeo.org/webdav/geotools/" }
            maven { url "https://repo.osgeo.org/repository/release/" }
            maven { url "https://repository.apache.org/content/repositories/snapshots/" }
            maven { url "https://mvnrepository.com/artifact/com.simsilica/lemur-props" }
            maven { url "https://mvnrepository.com/artifact/uk.co.electronstudio.sdl2gdx/sdl2gdx" }
        }

        // Standard dependencies
        project.dependencies {
            annotationProcessor 'com.google.dagger:dagger-compiler:2.15'
            testAnnotationProcessor 'com.google.dagger:dagger-compiler:2.15'

            compileOnly 'org.projectlombok:lombok:1.18.38'
            annotationProcessor 'org.projectlombok:lombok:1.18.38'
            testCompileOnly 'org.projectlombok:lombok:1.18.38'
            testAnnotationProcessor 'org.projectlombok:lombok:1.18.38'

            testImplementation group: 'junit', name: 'junit', version: '4.12'

            api 'org.slf4j:slf4j-api:1.7.36'
            api 'ch.qos.logback:logback-classic:1.2.10'
            api 'ch.qos.logback:logback-core:1.2.10'
        }

        // Configure test task
        project.tasks.withType(Test).configureEach {
            // -XstartOnFirstThread is macOS-only; passing it on Windows/Linux fails the test JVM.
            if (System.getProperty('os.name').toLowerCase().contains('mac')) {
                jvmArgs('-XstartOnFirstThread')
            }
            jvmArgs('--add-opens', 'java.base/java.util=ALL-UNNAMED')
        }

        project.tasks.assemble.dependsOn(project.tasks.compileTestJava)
        // Configure exclusions
        project.configurations.configureEach {
            exclude group: 'log4j', module: 'log4j'
            exclude group: 'javax.media', module: 'jai_core'
        }

        // testOutput configuration
        if (!project.configurations.findByName('testOutput')) {
            project.configurations {
                testOutput.extendsFrom(project.configurations.testImplementation)
            }
        }

        // jarTest task (skip if already exists from root subprojects block)
        if (!project.tasks.findByName('jarTest')) {
            project.task('jarTest', type: org.gradle.api.tasks.bundling.Jar) {
                dependsOn project.tasks.testClasses
                from project.sourceSets.test.output
                archiveClassifier = 'test'
            }
        }

        // Register testOutput artifact
        project.artifacts {
            testOutput project.tasks.jarTest
        }

        // countLines task (skip if already exists)
        if (!project.tasks.findByName('countLines')) {
            project.task('countLines', type: Exec) {
                workingDir "${project.projectDir}/src"
                commandLine 'sh', '-c', "find . -name '*.java' -exec grep -lE '^\\s*package\\s+com\\.baylorgenetics' {} \\; | xargs wc -l | tail -n 1"
                standardOutput = System.out
                errorOutput = System.err
                onlyIf {
                    new File("${project.projectDir}/src").exists()
                }
            }
        }
    }
}
