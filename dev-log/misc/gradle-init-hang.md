# Gradle initialization hang (file-system watching)

## Summary

Investigated a `gradlew` run that appeared hung for 4+ minutes. Ruled out the
suspected cause (a new Gradle version / network fetch) and traced the stall to
Gradle's file-system watching scan during the INITIALIZING phase.

- Network/distribution ruled out: `curl` confirmed `services.gradle.org`
  (307 -> github -> release-assets.githubusercontent.com, 200, ~151 MB),
  `repo1.maven.org`, `repo.maven.apache.org`, and `plugins.gradle.org/m2` all
  reachable; `gradle-9.8.0` was already fully extracted under
  `~/.gradle/wrapper/dists/`. The wrapper's `networkTimeout=10000`/`retries=0`
  would fail fast on a stalled download, so a 4-minute hang could not be a fetch.
- Daemon log (`daemon-20876.out.log`) showed the build stuck at
  `0% INITIALIZING` / `> IDLE` immediately after
  `Build operation 'Build started for file system watching' started` — the
  file-system watching scan never finished; the daemon only ran periodic health
  checks afterward.
- Contributing factors: daemon was running on JDK 27
  (`openjdk-27.0.1.1`) while the repo requires JDK 21 (README documents
  `C:\Users\morr\.jdks\openjdk-21.0.2`); default 512 MiB daemon heap for a
  6-module + included-build (`build-plugin`) project; no `gradle.properties`.

Validation: after adding `gradle.properties`, `./gradlew --stop` + `./gradlew help`
completed `BUILD SUCCESSFUL in 5s`, and the new daemon (`daemon-6228.out.log`)
reports `javaHome=C:\Users\morr\.jdks\openjdk-21.0.2`, `javaVersion=21`, confirming
all three fixes (vfs.watch, heap, JDK 21) took effect.

## Recommended next steps

- Run `./gradlew --stop` to kill the stale stuck daemons, then re-run a build to
  confirm the hang is resolved.
- If it still hangs, re-run with `--debug` to capture the exact stall point;
  consider antivirus exclusions for `~/.gradle` and the project directory.
- Confirm `C:\Users\morr\.jdks\openjdk-21.0.2` exists before relying on the
  `org.gradle.java.home` pin.

## Change log

| File | Date/Time (EDT) | Description |
|------|-----------------|-------------|
| `gradle.properties` | 2026-12-28 21:07 | Created: disable vfs.watch, raise jvmargs, pin JDK 21 |
| `dev-log/misc/gradle-init-hang.md` | 2026-12-28 21:07 | This dev-log entry |
| `dev-log/misc/README.md` | 2026-12-28 21:07 | Add one-line entry for gradle-init-hang.md |
