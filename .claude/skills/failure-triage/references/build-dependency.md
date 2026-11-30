# Dependency / build failures (Maven, Gradle)
- `Could not resolve` / `Could not find artifact`: typo in coordinates or version; private repo credentials missing (env) → check `settings.xml`/`gradle.properties` presence, not their content.
- Version conflicts: `./mvnw dependency:tree -Dincludes=<group>` / `./gradlew dependencies --configuration runtimeClasspath | grep <lib>`; fix via BOM/`dependencyManagement`/`constraints`.
- `NoSuchMethodError`/`ClassNotFoundException` at test time = transitive version mismatch.
- Compile errors in files NOT in the diff = upstream change or stale build → one `clean`, then escalate.
- Java/Kotlin version mismatch (`release version X not supported`): toolchain/JDK on runner differs.
- Never "fix" by deleting tests or pinning to random versions; propose the minimal constraint.
