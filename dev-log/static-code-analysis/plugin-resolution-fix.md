# Static Code Analysis — Plugin Resolution Fix (assemble failure)

## Summary

After merging PR #1, `./gradlew assemble` failed at configuration time:

```
Plugin [id: 'org.springframework.boot', version: '4.2.0'] was not found ...
  Searched in: Gradle Central Plugin Repository, MavenRepo
```

Root cause is not the version (4.2.0 is real and published). `settings.gradle`
listed `gradlePluginPortal()` before `mavenCentral()` in `pluginManagement`, so the
Spring Boot + dependency-management plugins resolved from `plugins.gradle.org` first.
That host is unreachable from this machine (TLS handshake fails with
`CRYPT_E_NO_REVOCATION_CHECK` — certificate revocation check cannot complete). Maven
Central is reachable and hosts both plugin markers plus all implementation jars.

Fix: reorder `pluginManagement.repositories` so `mavenCentral()` is first. The two
Spring plugins are the only external (non-core, non-`baylorgenetics`) plugins in the
repo and are fully resolvable from Maven Central; the portal remains as a fallback.

## Recommended next steps

- None required. `./gradlew assemble` (with JDK 21 on `JAVA_HOME`) should now succeed.
- Environment follow-up (out of repo): unblock CRL/OCSP endpoints or configure the
  corporate proxy so `plugins.gradle.org` is reachable again, in case a future
  portal-only plugin is needed.

## Change log

| File | Date/Time (EST) | Description |
|------|-----------------|-------------|
| `settings.gradle` | 2026-12-28 20:07 | Reordered `pluginManagement.repositories`: `mavenCentral()` before `gradlePluginPortal()` |
| `dev-log/static-code-analysis/plugin-resolution-fix.md` | 2026-12-28 20:07 | This dev-log entry |
