package com.baylorgenetics.plugins.arduino

import com.baylorgenetics.plugins.protocol.generator.TemplateGenerator
import com.baylorgenetics.plugins.protocol.model.ProtocolModel
import com.baylorgenetics.plugins.protocol.parser.ProtocolParser
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.PathSensitivity

/**
 * Gradle plugin for generating Arduino protocol artifacts from Java source definitions.
 */
class ArduinoProtocolPlugin implements Plugin<Project> {

    static final String EXTENSION_NAME = 'arduinoProtocol'

    private static final String MSG_ANNOTATION = 'ArduinoMessageType'
    private static final String FIELD_ANNOTATION = 'ArduinoMessageField'

    private static final String TMPL_H = 'com/baylorgenetics/plugins/protocol/templates/messages_h.vm'

    // Always included project path for common Arduino protocol annotations
    private static final String ARDUINO_PROTO_JAVA = ':arduino:protocol:java'

    @Override
    void apply(Project project) {
        def extension = project.extensions.create(EXTENSION_NAME, ArduinoProtocolExtension)

        project.tasks.register('generateArduinoProtocol') {
            group = 'arduino'
            description = 'Generates C/C++ protocol sources from annotated Java protocol definitions.'

            // The applying project's Java sources
            inputs.files(project.fileTree('src/main/java') { include '**/*.java' })
                  .withPathSensitivity(PathSensitivity.RELATIVE)

            // Always include arduino:protocol:java sources
            def protoJavaProj = project.rootProject.findProject(ARDUINO_PROTO_JAVA)
            if (protoJavaProj != null) {
                inputs.files(protoJavaProj.fileTree('src/main/java') { include '**/*.java' })
                      .withPathSensitivity(PathSensitivity.RELATIVE)
            }

            // Additional source projects from extension
            inputs.files(extension.additionalSourceProjects.collect { projPath ->
                def foundProj = project.rootProject.findProject(projPath)
                if (foundProj == null) {
                    project.logger.warn("ArduinoProtocol: project not found: ${projPath}")
                    return null
                }
                return foundProj.fileTree('src/main/java') { include '**/*.java' }
            }.findAll { it != null })
                 .withPathSensitivity(PathSensitivity.RELATIVE)

            // Extension properties that affect output
            inputs.property('cppNamespace',    { extension.cppNamespace })
            inputs.property('cppGuardName',    { extension.cppGuardName })

            // Output directory
            outputs.dir({ project.rootProject.file(extension.cppHeaderOutputDir) })

            doLast {
                def logger = project.logger

                // Validate required extension fields
                if (!extension.cppHeaderOutputDir) {
                    throw new GradleException("arduinoProtocol.cppHeaderOutputDir must be configured")
                }
                if (!extension.cppNamespace) {
                    throw new GradleException("arduinoProtocol.cppNamespace must be configured")
                }
                if (!extension.cppGuardName) {
                    throw new GradleException("arduinoProtocol.cppGuardName must be configured")
                }

                File headerOutDir = project.rootProject.file(extension.cppHeaderOutputDir)
                headerOutDir.mkdirs()

                // Collect all source roots to scan
                List<File> srcRoots = [project.file('src/main/java')]

                // Always include arduino:protocol:java
                def protoJavaFound = project.rootProject.findProject(ARDUINO_PROTO_JAVA)
                if (protoJavaFound != null) {
                    srcRoots.add(protoJavaFound.file('src/main/java'))
                }

                // Add configured additional source projects
                extension.additionalSourceProjects.each { addProjPath ->
                    def foundAddProj = project.rootProject.findProject(addProjPath)
                    if (foundAddProj != null) {
                        srcRoots.add(foundAddProj.file('src/main/java'))
                    }
                }

                logger.lifecycle("Generating Arduino protocol from source roots: {}", srcRoots)

                def parser = new ProtocolParser(MSG_ANNOTATION, FIELD_ANNOTATION)
                def protocol = new ProtocolModel()

                // Parse each source root and merge messages
                srcRoots.each { srcRootDir ->
                    if (srcRootDir.exists()) {
                        logger.lifecycle("Scanning: {}", srcRootDir)
                        try {
                            def parsed = parser.parse(srcRootDir)
                            protocol.messages.addAll(parsed.messages)
                        } catch (Exception e) {
                            logger.warn("Skipping {}: {}", srcRootDir, e.message)
                        }
                    }
                }

                // Populate configurable model fields from extension
                protocol.namespace = extension.cppNamespace
                protocol.guardName = extension.cppGuardName

                logger.lifecycle("Parsed {} Arduino message definition(s)", protocol.messages.size())
                protocol.messages.each { msg ->
                    logger.lifecycle(" - {} -> id={} struct={} fields={}",
                            msg.messageName, msg.id, msg.cppStructName, msg.fields.size())
                }

                if (protocol.messages.isEmpty()) {
                    throw new GradleException("No @${MSG_ANNOTATION}-annotated protocol classes were found")
                }

                def gen = new TemplateGenerator()

                // Derive output filename from guard name
                String headerFileName = "${extension.cppGuardName.toLowerCase()}_messages.h"
                gen.generate(protocol, TMPL_H, new File(headerOutDir, headerFileName))

                logger.lifecycle("Wrote {}{}", headerOutDir, headerFileName)
            }
        }
    }
}