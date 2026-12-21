# core + build-plugin port

## Summary

`core` and `build-plugin` were already present as verbatim copies of `appliedvillainy.mk2`.
This session stripped Applied Villainy branding, repackaged everything to `com.baylorgenetics`,
and wired both modules into a Gradle build so `:core` compiles.

Namespace decision: packages `com.baylorgenetics.core.*` / `com.baylorgenetics.plugins.*`,
plugin ids `baylorgenetics.*`, publish group `com.baylorgenetics.gradle`.

Phase 1 (namespace move): moved the five `com/appliedvillainy` package roots to
`com/baylorgenetics`, deleted the dead `.dep` files (`LogEventQueue.java.dep`,
`VillainousAppender.java.dep`), renamed `AppliedVillainyBuildPlugin.groovy` →
`BaylorGeneticsBuildPlugin.groovy` and `VillainousSessiond.java` → `BeanShellSessiond.java`,
and rewrote `com.appliedvillainy` / `com/appliedvillainy` in 112 files (covers `StackAwareStopWatch`
stack prefix, `telnetd.properties` `shell.dummy.class`, the Velocity template path, and the
`countLines` grep pattern).

Phase 2 (brand symbols): `VillainousConverter` → `CoreCallerDataConverter`, `VillainousSessiond`
→ `BeanShellSessiond` (+ logger, ctors, field, imports), plugin ids `baylorgenetics.*`,
build-plugin task `showBuildInfo` (group `baylorgenetics`), pom rename.
Legacy `Drone*` names left alone — `core/README.md` documents them as aliases for `Core*`.

Phase 3 (Gradle): root `settings.gradle` (was empty) now has
`pluginManagement { includeBuild 'build-plugin' }`, `rootProject.name = 'baylor'`, `include 'core'`.
Added `build-plugin/README.md`.

Phase 4 (docs): root `README.md` reframed around the foundational Java modules; `AGENTS.md` §6
added; `core/README.md` + `core/DESIGN.md` de-branded (also neutralised the
`Lumenarium`/`Asteroids` examples to `ExampleApp`/`AlphaMode` etc.); `docs/README.md` and
`dev-log/README.md` updated.

Phase 5 (validation): `:core:compileJava` and `:core:compileTestJava` BUILD SUCCESSFUL on
Gradle 9.8.0 / JDK 21 (`.jdks/openjdk-21.0.2`). Note: the JDK truststore fails PKIX here, so
resolution needs `-Djavax.net.ssl.trustStoreType=WINDOWS-ROOT -Djavax.net.ssl.trustStore=NUL`
(not committed to the repo). Tests were not executed (`-XstartOnFirstThread` is macOS-only).

## Recommended next steps

- Run `:core:test` (needs `-XstartOnFirstThread` gated to macOS in `JavaConventionsPlugin`).
- Decide on `.idea` JDK/language level (IDE auto-synced composite build; `misc.xml` still `JDK_1_6`).
- Optional: rename legacy `DroneCoreApp` / `DroneCoreModule` / `DroneLogConfigurator` to `Core*`.
- Optional: drop the dead `jcenter` repo from `JavaConventionsPlugin`.
- Pre-existing `lumenarium/app/...` example paths in `AGENTS.md` §3 left untouched.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `core/src/main/java/com/baylorgenetics/**` | 2026-12-21 16:24 | Package dir moved from `com/appliedvillainy`; `com.appliedvillainy` → `com.baylorgenetics` (84 files) |
| `core/src/test/java/com/baylorgenetics/**` | 2026-12-21 16:24 | Same package move/rename for tests |
| `build-plugin/src/main/{groovy,java,resources}/com/baylorgenetics/**` | 2026-12-21 16:25 | Same package move/rename for build-plugin (12 files) |
| `core/src/main/java/com/baylorgenetics/core/logger/LogEventQueue.java.dep` | 2026-12-21 16:25 | Deleted (dead log4j artifact) |
| `core/src/main/java/com/baylorgenetics/core/logger/VillainousAppender.java.dep` | 2026-12-21 16:25 | Deleted (dead log4j artifact) |
| `core/src/main/java/com/baylorgenetics/core/logger/DroneLogConfigurator.java` | 2026-12-21 16:33 | `VillainousConverter` → `CoreCallerDataConverter` |
| `core/src/main/java/com/baylorgenetics/core/shell/BeanShellSessiond.java` | 2026-12-21 16:33 | Renamed from `VillainousSessiond.java`; class/logger/ctor renames |
| `core/src/main/java/com/baylorgenetics/core/shell/BeanShellService.java` | 2026-12-21 16:33 | Field type → `BeanShellSessiond` |
| `core/src/main/java/com/baylorgenetics/core/shell/ShellOut.java` | 2026-12-21 16:33 | Import → `BeanShellSessiond.SessiondConnection` |
| `core/src/main/java/com/baylorgenetics/core/DroneCoreModule.java` | 2026-12-21 16:33 | Import → `BeanShellSessiond.SessiondConnection` |
| `core/build.gradle` | 2026-12-21 16:33 | Plugin id → `baylorgenetics.java-conventions` |
| `build-plugin/build.gradle` | 2026-12-21 16:33 | Plugin ids/names/implementationClass → `baylorgenetics.*`; pom name/description |
| `build-plugin/src/main/groovy/com/baylorgenetics/plugins/BaylorGeneticsBuildPlugin.groovy` | 2026-12-21 16:33 | Renamed from `AppliedVillainyBuildPlugin.groovy`; class/task `showBuildInfo`/group/banner |
| `build-plugin/src/main/groovy/com/baylorgenetics/plugins/conventions/JavaConventionsPlugin.groovy` | 2026-12-21 16:33 | Javadoc repo name; `countLines` package pattern → `com\\.baylorgenetics` |
| `build-plugin/src/main/groovy/com/baylorgenetics/plugins/conventions/ArduinoConventionsPlugin.groovy` | 2026-12-21 16:33 | Javadoc repo name |
| `build-plugin/src/main/groovy/com/baylorgenetics/plugins/arduino/ArduinoProtocolExtension.groovy` | 2026-12-21 16:45 | Javadoc examples → `baylorgenetics` / `BAYLORGENETICS` |
| `build-plugin/src/main/java/com/baylorgenetics/plugins/protocol/model/ProtocolModel.java` | 2026-12-21 16:45 | Javadoc examples → `baylorgenetics` / `BAYLORGENETICS` |
| `build-plugin/src/main/resources/com/baylorgenetics/plugins/protocol/templates/messages_h.vm` | 2026-12-21 16:38 | Header comment de-branded |
| `core/README.md` | 2026-12-21 16:37 | Module framing, `BeanShellSessiond`, examples neutralised, dangling graphics ref removed |
| `core/DESIGN.md` | 2026-12-21 16:38 | Examples neutralised; `graphics/README.md` link removed |
| `build-plugin/README.md` | 2026-12-21 16:33 | New: plugin ids, consumption, caveats |
| `settings.gradle` | 2026-12-21 16:30 | Filled in: `includeBuild 'build-plugin'`, `rootProject.name`, `include 'core'` |
| `README.md` | 2026-12-21 16:34 | Reframed around `core/` + `build-plugin/`; build section |
| `AGENTS.md` | 2026-12-21 16:34 | Added §6 foundational Java module conventions |
| `docs/README.md` | 2026-12-21 16:34 | Added pointer to `core/README.md` + `core/DESIGN.md` |
| `dev-log/README.md` | 2026-12-21 16:34 | Added `core/` subfolder bullet |
| `dev-log/core/README.md` | 2026-12-21 16:24 | New subfolder index |
| `.gitignore` | 2026-12-21 16:44 | Ignore Gradle `build/` output |
| `dev-log/core/core-build-plugin-port.md` | 2026-12-21 16:46 | This file |
