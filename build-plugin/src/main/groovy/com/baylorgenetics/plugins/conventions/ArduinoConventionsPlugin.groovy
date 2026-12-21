package com.baylorgenetics.plugins.conventions

import com.baylorgenetics.plugins.shell.ShellUtils
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.Exec
import org.gradle.api.tasks.bundling.Zip

/**
 * PlatformIO-based Arduino sketch conventions for Arduino subprojects in this repo.
 *
 * <p>Provides standard tasks:
 * <ul>
 *   <li>assemble — runs `pio run`</li>
 *   <li>deploy — runs `pio run --target upload`</li>
 *   <li>zipProject — zips the sketch directory</li>
 * </ul>
 */
class ArduinoConventionsPlugin implements Plugin<Project> {

    @Override
    void apply(Project project) {
//        project.plugins.apply('base')

        project.tasks.register('clean') {
            doLast {
                def builddir= project.file("${project.projectDir}/.pio/build")
                builddir.deleteDir();
            }
        }
        // assemble task — runs PlatformIO build
        project.tasks.register('assemble') {
            // Generic PlatformIO inputs — valid for any Arduino sketch project
            inputs.files(project.fileTree('src')     { include '**/*.cpp', '**/*.c', '**/*.h', '**/*.ino' })
            inputs.files(project.fileTree('include') { include '**/*.h' })
            inputs.file("${project.projectDir}/platformio.ini")

            // Generic PlatformIO output
            outputs.dir("${project.projectDir}/.pio/build")
            doLast {
                def pio = ShellUtils.getExecutableOnPath('pio')
                ShellUtils.execute([pio, 'run'] as String[], project.projectDir)
            }
//            workingDir "$project.projectDir"
//            commandLine 'pio', 'run'
//            standardOutput = System.out
//            errorOutput = System.err


        }

        // deploy task — runs PlatformIO upload
        project.tasks.register('deploy') {
            doLast {
                def pio = ShellUtils.getExecutableOnPath('pio')
                ShellUtils.execute([pio, 'run','--target', 'upload'] as String[], project.projectDir)
            }
//            workingDir "$project.projectDir"
//            commandLine 'pio', 'run', '--target', 'upload'
//            standardOutput = System.out
//            errorOutput = System.err
        }

        // zipProject task — creates zip of sketch directory
        project.tasks.register('zipProject', Zip) {
            archiveFileName = "${project.name}.zip"
            destinationDirectory = project.file("${project.rootProject.buildDir}/subprojects/arduino/")
            from project.projectDir
            exclude 'build/**'
            exclude '.git/**'
        }

        if (!project.tasks.findByName('countLines')) {
            project.task('countLines', type: Exec) {
                workingDir "${project.projectDir}/src"
                commandLine 'sh', '-c', "find . -type f \\( -name '*.h' -o -name '*.cpp' \\) | xargs wc -l | tail -n 1"
                standardOutput = System.out
                errorOutput = System.err
                onlyIf {
                    new File("${project.projectDir}/src").exists()
                }
            }
        }

        // Wire dependencies: assemble -> zipProject
        project.tasks.assemble.finalizedBy(project.tasks.zipProject)
        project.tasks.zipProject.dependsOn(project.tasks.assemble)
    }
}