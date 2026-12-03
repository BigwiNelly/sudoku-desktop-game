# 1. Getting the System Running

## Environment
- **OS:** macOS 26.3 (Apple Silicon, aarch64)
- **Java:** JDK 21.0.11 (JetBrains Runtime, bundled with IntelliJ) for the terminal `java`/`javac`; Homebrew OpenJDK 25 was also installed and was being used by Maven by default
- **Build tool:** Apache Maven 3.9.11 (Homebrew)
- **IDE:** IntelliJ IDEA
- **Project:** Sudoku Desktop Game, forked and cloned from GitHub

## Steps Taken
1. Checked the toolchain against the stated requirements (Java/JDK ≥21, JavaFX ≥22, Maven ≥3.9, jOOQ, SQLite, SLF4J/Logback) using `java -version`, `javac -version` and `mvn -v`.
2. Ran `mvn dependency:tree` from the root to confirm that Maven could resolve every library. All of them resolved: JavaFX 22 (mac-aarch64), jOOQ 3.19.9, sqlite-jdbc 3.36.0.3, SLF4J 1.7.16 and Logback 1.2.6.
3. Ran `mvn clean install`, which failed in the JdbcDao module (Issue 1).
4. Ran the UI with `mvn -pl View javafx:run`. The window opened, but loading saved games from the database failed (Issue 3).
5. Fixed the issues below, deleted the stale local artifacts, rebuilt and re-ran.
6. Final result: `mvn clean install` gives BUILD SUCCESS for all 5 modules, all tests pass, and the application runs.

## Issues Encountered and Resolutions

### Issue 1: jOOQ code generator version mismatch (18 compile errors)
- **Symptom:** JdbcDao failed to compile with errors such as `cannot find symbol: class ForeignKeyRule`, `VERSION_3_21` and `resetTouchedOnNotNull()`, all of them in generated sources under `target/generated-sources/jooq`.
- **Diagnosis:** Maven warned that `'build.plugins.plugin.version' for org.jooq:jooq-codegen-maven is missing` (JdbcDao/pom.xml, line 88). The build log's jOOQ banner showed the generator running as **3.21.10**, while the jOOQ runtime library was **3.19.9**. Because the plugin version wasn't pinned, Maven pulled in the latest generator, which produced code that uses APIs the older runtime doesn't have.
- **Fix:** Pinned the plugin version to match the runtime:
  `<version>3.19.9</version>` under `jooq-codegen-maven` in `JdbcDao/pom.xml`.

### Issue 2: JaCoCo incompatible with Java 25
- **Symptom:** During tests: `Error while instrumenting ... with JaCoCo 0.8.11` caused by `Unsupported class file major version 69`.
- **Diagnosis:** Class file version 69 is Java 25. `mvn -v` showed Maven running on Homebrew's JDK 25, not JDK 21. JaCoCo 0.8.11 predates Java 25 support. Maven was also printing `sun.misc.Unsafe` deprecation warnings for the same reason.
- **Fix:** Pointed Maven at JDK 21 for the session:
  `export JAVA_HOME=$(/usr/libexec/java_home -v 21)`
  and confirmed it with `mvn -v`.

### Issue 3: App ran, but database loading failed (stale artifact)
- **Symptom:** The GUI launched, but logged `[E90236] Not able to load available sudoku games from database`, caused by `NullPointerException: Cannot read field "NAME" because "Tables.SUDOKU_BOARDS" is null`.
- **Diagnosis:** JdbcDao had failed to build (Issue 1), but `mvn -pl View javafx:run` resolves sibling modules from the local repository (`~/.m2`), so it picked up an old, broken JdbcDao jar.
- **Fix:** Removed the project's local artifacts with `rm -rf ~/.m2/repository/sudoku` and rebuilt everything with `mvn clean install`.

### Minor: commands concatenated in terminal
- Pasting several commands at once merged them into one line (`mvn -pl View/usr/libexec/java_home`). Running commands one at a time solved it.

## Warnings Reviewed and Judged Harmless
- `logback.xml occurs multiple times on the classpath`: every module ships its own logback.xml.
- `6 problems ... for org.openjfx:javafx-controls:jar:22`: these come from JavaFX's own published metadata.
- `--enable-native-access` warnings from JavaFX and sqlite-jdbc: newer JDKs flag native library loading.
- jOOQ: `Database version is older than what dialect SQLDialect.SQLITE supports: 3.36.0`: sqlite-jdbc is old but works.

## Approach
I worked mainly by reading the build output instead of by trial and error: I checked tool versions first, then used `mvn dependency:tree` to confirm what Maven resolved, then read warnings and stack traces from the bottom up to find root causes. Comparing the version in the jOOQ banner with the dependency tree is what pointed to the mismatch, and `mvn -v` showed the JDK mismatch.

## What I Learned About the Codebase
- It is a **multi-module Maven project** with a clear build order: `Model → Dao → JdbcDao → View`. This already suggests a layered design (domain model, persistence abstraction, JDBC implementation, UI).
- **JdbcDao generates code from the SQLite database** at build time (jOOQ codegen against `JdbcDao/sudoku.db`), so the build depends on that database file existing.
- The project has **automated tests and coverage checks** (JUnit 5 + JaCoCo) in Model, Dao and JdbcDao, but **View has no tests**.
- Logging is set to **DEBUG**, so every SQL statement gets printed, which makes the build output very noisy.
- Build hygiene issues point to technical debt: an unpinned plugin version, test libraries (JUnit, Checkstyle) declared in `compile` scope, and dependencies that are several years old.

## Reflection
The most important lesson was that "it works on my machine" depends heavily on things that aren't pinned. One missing `<version>` tag let the build drift to a newer jOOQ release and break compilation, and the result looked like a code problem when it was really a configuration problem. Having two JDKs installed added a second, quieter layer of confusion: the terminal and Maven were using different Java versions. Reading warnings carefully, especially the ones that seemed like noise, turned out to be the fastest way to the root causes. In future I would check `mvn -v`, pin versions, and do a clean rebuild before assuming the code itself is broken.

## Evidence
![Build success](screenshots/Build-Success-1.png)
![Build success](screenshots/Build-Success-2.png)
- Screenshot 1 & 2: `mvn clean install`, all modules SUCCESS, tests passing
![Build success](screenshots/Game-Running.png) 
- Screenshot 2: application running