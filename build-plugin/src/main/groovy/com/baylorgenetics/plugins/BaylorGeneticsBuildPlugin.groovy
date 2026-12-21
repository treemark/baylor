package com.baylorgenetics.plugins

import org.gradle.api.Plugin
import org.gradle.api.Project

class BaylorGeneticsBuildPlugin implements Plugin<Project> {

    @Override
    void apply(Project project) {
        project.tasks.register('showBuildInfo') {
            group = 'baylorgenetics'
            description = 'Displays basic baylorgenetics build-plugin information.'
            doLast {
                println '=============================================='
                println ' Baylor Genetics Build Plugins'
                println '=============================================='
                println " Project: ${project.path}"
                println " Name:    ${project.name}"
                println " Version: ${project.version}"
                println '=============================================='
            }
        }
    }
}
