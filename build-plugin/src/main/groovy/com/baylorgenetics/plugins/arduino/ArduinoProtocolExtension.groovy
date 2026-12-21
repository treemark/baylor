package com.baylorgenetics.plugins.arduino

/**
 * Extension for the Arduino protocol generation plugin.
 *
 * All fields are empty by default — consuming projects must configure them
 * to match their desired output directories and naming conventions.
 */
class ArduinoProtocolExtension {

    /** Directory for generated C++ header files. */
    String cppHeaderOutputDir = ''

    /** C++ namespace for generated code, e.g. "baylorgenetics". */
    String cppNamespace = ''

    /** C++ header guard prefix, e.g. "BAYLORGENETICS". */
    String cppGuardName = ''

    /**
     * Additional source directories to scan for annotated message classes.
     * Each entry is a Gradle project path (e.g., ':arduino:protocol:java').
     * The project applying this plugin is always included.
     */
    List<String> additionalSourceProjects = []

}
