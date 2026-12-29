package com.baylorgenetics.plugins.conventions

/** Configuration for {@link RepackageConventionsPlugin}. */
class RepackageExtension {
    /** Application main class written as the executable jar's {@code Start-Class} (required). */
    String mainClass

    /** Output file name (e.g. {@code baylor-agentic-tools.jar}). */
    String archiveFileName
}
