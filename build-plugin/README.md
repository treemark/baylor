# build-plugin

Gradle convention plugins and code generators for the Java and Arduino subprojects in this repo.

| Plugin id | Class | Purpose |
|---|---|---|
| `baylorgenetics.build` | `BaylorGeneticsBuildPlugin` | Registers the `showBuildInfo` task |
| `baylorgenetics.core-dagger-conventions` | `CoreDaggerConventionsPlugin` | Java 21 bytecode, Dagger/Lombok/SLF4J/Logback/JUnit defaults, `jarTest`, `countLines` |
| `baylorgenetics.repackage` | `RepackageConventionsPlugin` | Spring-Boot-style nested executable jar (BOOT-INF/classes + BOOT-INF/lib + loader) for `java -jar` distribution |
| `baylorgenetics.arduino-conventions` | `ArduinoConventionsPlugin` | PlatformIO sketch conventions |
| `baylorgenetics.arduino-protocol` | `ArduinoProtocolPlugin` | Generates firmware protocol headers from a Java protocol model (`messages_h.vm`) |

## Consuming

Root `settings.gradle` wires this build in with `pluginManagement { includeBuild 'build-plugin' }`, so subprojects apply the ids without a version (see `core-dagger/build.gradle`).

Published coordinates: `com.baylorgenetics.gradle:build-plugin:current-SNAPSHOT`.

## Notes

- `arduino-protocol` expects an included source project `:arduino:protocol:java`; no such subproject exists in this repo yet.
- `build-plugin` builds with its own `settings.gradle`, which reads `../gradle.properties` when present.
- `XstartOnFirstThread` is passed to test JVMs (macOS-only).
