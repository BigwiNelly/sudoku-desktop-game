# 1. Getting the System Running

## Environment
- **OS:** macOS 26.3 (Apple Silicon, aarch64)
- **Java:** JDK 21.0.11 (JetBrains Runtime, bundled with IntelliJ) for the terminal `java`/`javac`; Homebrew OpenJDK 25 was also installed and was being used by Maven by default
- **Build tool:** Apache Maven 3.9.11 (Homebrew)
- **IDE:** Visual Studio Code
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
![Build output with tests running](screenshots/Build-Success-1.png)
*Figure 1: `mvn clean install`, tests running*

![Build success for all modules](screenshots/Build-Success-2.png)
*Figure 2: BUILD SUCCESS for all 5 modules*

![Application running](screenshots/Game-Running.png)
*Figure 3: The application running*

# 2. Understanding the System

## What the Project Does
The Sudoku Desktop Game is a single-player desktop application for playing classic 9×9 Sudoku. It generates a new, randomly filled puzzle for each game, hides a number of cells depending on the chosen difficulty, and lets the player fill in the blanks. Games can be saved and resumed later, either as a file on disk or in a local SQLite database.

The problem it solves is simple: it gives a casual player an offline Sudoku game with an unlimited supply of puzzles and a way to pick up where they left off. It's also clearly an educational project, since it demonstrates layered design, persistence through DAOs, and internationalization in a JavaFX application.

## Major Features
- **Puzzle generation:** every new game builds a complete, valid board (using a backtracking solver) and then removes cells. No two games are the same.
- **Difficulty levels:** Easy, Medium and Hard. Higher difficulty means more empty cells.
- **Save and load in two ways:**
  - **File:** the player picks a folder and enters a name, and the board is saved to disk. "Load Game" opens a file chooser to resume it.
  - **Database:** the player enters a name, and the board is saved to SQLite. "Load from DB" lists saved games by name in a drop-down.
- **Two languages:** the interface can switch between English and Polish.

## How a User Interacts With It
1. **Main menu:** the user can change the language, choose a difficulty, start a **New Game**, **Load Game** from a file, **Load from DB**, or **Exit**.
2. **Game screen:** a 9×9 grid where pre-filled cells are given and empty cells accept a digit typed from the keyboard.
3. **Saving:** buttons on the game screen save to a file or to the database. Each one asks for a name for the save.

## Limitations Observed While Playing
- **No feedback on mistakes:** entering a wrong number does nothing. There is no highlighting, error message or "check" button.
- **Minimal win feedback:** when the board is completely and correctly filled, every cell turns green and locks, but there is no message and no option to start another game.
- **Given cells can be overwritten:** the pre-filled clues are ordinary text fields, so the player can change them (`GameController.createTextField` never locks them).
- **No reset or undo.**
- **No way back to the main menu** from the game screen, even after saving. The player has to restart the application.

## Name-in-UI Modification
I changed the main menu heading to include my name. The heading comes from a resource bundle, not from Java code, so the change was in:

- `View/src/main/resources/sudoku/view/bundles/en_EN.properties`
  `MENU_TITLE=Sudoku Main Menu` → `MENU_TITLE=Sudoku Main Menu - by Nelly`
- `View/src/main/resources/sudoku/view/bundles/pl_PL.properties` (same change for the Polish version)

I found it by searching the View module for the word "Sudoku" (`grep -rn "Sudoku" View/src/main/resources View/src/main/java`). This also showed that the UI text is split between `.properties` bundles and hardcoded strings in the Java controllers.

![Main menu showing my name](screenshots/Name-Change.png)
*Figure 4: Main menu title showing my name*

# 3. Architecture Exploration and Reflection

## Architectural Style
The project uses a **layered architecture**. It is split into four Maven modules, and each one builds on the ones below it:

```
View     ->  the JavaFX screens and controllers (what the user sees)
JdbcDao  ->  saving/loading games in a SQLite database
Dao      ->  saving/loading games in files + a common Dao interface
Model    ->  the Sudoku board, the rules, and the solver
```

Inside the View, the code follows a simple **MVC** idea: the `.fxml` files are the views, `MainMenuController` and `GameController` are the controllers, and `SudokuBoard` is the model.

## Separation Between UI and Logic
**Good:** the Model, Dao and JdbcDao modules don't use JavaFX at all. For example, `GameController` doesn't check the Sudoku rules itself. It calls `sudokuBoard.checkEndGame()` from the Model and only changes the colours on screen.

**Not so good:** some game logic ended up in the View:
- `DifficultyEnum` (in the View) decides how many cells to empty (30, 50 or 70) and picks them at random. This belongs in the Model.
- `GameController` creates and fills a new board itself, which is also Model work.

## Where Coupling Is High
**Example: the View depends directly on the database class.**
`MainMenuController` and `SaveSudokuBoardToDatabaseStrategy` both import `JdbcSudokuBoardDao` and check `if (!(sudokuBoardDao instanceof JdbcSudokuBoardDao))`. The factory was designed so the View wouldn't need to know about the database class, but these two classes use it anyway, so changing the database code could break the UI.

![Coupling in MainMenuController](screenshots/Coupling-1.png)
*Figure 5: `MainMenuController` importing and checking `JdbcSudokuBoardDao`*

![Coupling in SaveSudokuBoardToDatabaseStrategy](screenshots/Coupling-2.png)
*Figure 6: The same check in `SaveSudokuBoardToDatabaseStrategy`*

The database location, `../JdbcDao/sudoku.db`, is also typed out in **three places** in the View. If the file moves, all three have to be changed, and it only works when the app is started from the `View` folder.

## Where Cohesion Is Strong or Weak
**Strong:** the Model classes are small and do one job each. For example, `SudokuField` just holds one cell's value, and `UniqueChecker` just checks for duplicate numbers.

**Weak:** `MainMenuController` is the biggest class (286 lines) and does too many things: difficulty selection, starting a game, loading from a file, loading from the database, changing the language, and showing the authors' names.

## Other Things I Noticed
- `primary.fxml` points to a controller class (`SudokuController`) that doesn't exist, so it is leftover, unused code.

## Reflection
Overall, the layered structure makes the project easier to maintain. The game rules are separate from the UI, and adding a new way to save games would mostly mean adding a new DAO. The weakest part is the View: it has the messiest code (a big controller, a copied database path, a direct link to the database class) and **no tests**. That makes changes to the UI the riskiest part of the system.

# 4. Testing and Build State

## Are There Tests?
Yes. The project has JUnit 5 tests in three of its four modules:

| Module | Test files | What they test |
|---|---|---|
| **Model** | `SudokuBoardTest`, `SudokuFieldTest`, `SudokuBaseContainerTest`, `UniqueCheckerTest` | The board, cell values, rows/columns/boxes, and the Sudoku rules |
| **Dao** | `FileSudokuBoardDaoTest`, `SudokuBoardDaoFactoryTest` | Saving and loading a board to a file, and the factory (2 tests) |
| **JdbcDao** | `JdbcSudokuBoardDaoTest` | Saving, loading and listing boards in a real SQLite database (5 tests) |
| **View** | *none* | Nothing. The build said "No tests to run" |

They live in the usual Maven location: `<Module>/src/test/java/...`.

## Were They Runnable?
Yes, once the build issues from Section 1 were fixed. Running `mvn clean install` runs every test, and they all passed.

The project also uses **JaCoCo** for code coverage, and the build prints "All coverage checks have been met". But the minimum coverage in `pom.xml` is set to `0.00`, so this check can never fail. Coverage is measured, but it isn't enforced. Also, high coverage only shows that the code *ran* during a test, not that the test checked the right result.

![All tests passing](screenshots/all-tests-passing.png)
*Figure 7: All existing tests passing*

## My Test: `DifficultyEnumTest`
**File location:** `View/src/test/java/sudoku/view/DifficultyEnumTest.java`

### What I tested and why
I tested `DifficultyEnum.clearSudokuFieldsFromSudokuBoardBasedOnDifficulty()`. This is the method that turns a solved board into the puzzle the player sees, by emptying cells.

I chose it because:
- It's important: every new game depends on it.
- It had **no tests**, and neither did anything else in the View module.
- It's plain Java logic, so it can be tested without opening any JavaFX windows.

The test has two parts:
1. **Correct number of empty cells:** EASY empties 30 cells, MEDIUM 50 and HARD 70. I used a `@ParameterizedTest` so one test runs for all three difficulties.
2. **Only empties cells:** every cell that isn't empty still has its original number, so clearing never changes the other numbers.

The cells are chosen randomly, so the test doesn't check *which* cells are emptied, only *how many*, and that the rest are unchanged. That way it gives the same result every time it runs.

### Unit test or integration test?
It's a **unit test**. It tests one method on its own, entirely in memory, with no files, no database and no UI. It does use the real `SudokuBoard` and `BacktrackingSudokuSolver` to make a solved board, but those are simple in-memory objects from the Model, so the test stays fast and isolated.

(For comparison, `JdbcSudokuBoardDaoTest` is an **integration test**, because it uses a real SQLite database.)

### Was refactoring needed?
No. `DifficultyEnum` doesn't use any JavaFX code, so I could test it as it is. I only had to create the `View/src/test/java` folder, because the View module didn't have one.

However, the fact that it was so easy to test shows that this logic doesn't really belong in the View. In a refactor, I would move it into the Model module (as mentioned in Section 3).

### Result
After adding the test, the View module went from "No tests to run" to **4 tests passing** (3 for the difficulty levels + 1 for the unchanged numbers).

![My test passing](screenshots/my-test-passing.png)
*Figure 8: `DifficultyEnumTest` passing (4 tests)*

# 5. Maintenance Opportunity: Bug

## The Problem
When a game starts, some cells are already filled in (the "given" numbers, or clues). In a real Sudoku these can't be changed. In this game, **the player can click a given number and type over it**, or delete it.

This breaks the game. A player can change the clues to make the puzzle easier, or delete one by accident and not know what it was.

**Cause:** in `GameController.createTextField()`, every cell becomes a normal `TextField`. Nothing marks the given cells as read-only.

![Given cell before editing](screenshots/Before-Edit.png)
*Figure 9: A given cell (9) before editing*

![Given cell after editing](screenshots/After-Edit.png)
*Figure 10: The same given cell changed to 8, which shouldn't be allowed*

## Affected Classes and Modules
A proper fix touches **all four modules**, because the program doesn't keep track of which cells were given:

| Module | File | Why it's affected |
|---|---|---|
| View | `GameController.java` | Has to lock the given cells (and could style them differently) |
| View | `DifficultyEnum.java` | This is where cells get emptied, so it knows which cells stay as clues |
| Model | `SudokuField.java` | Only stores a `value`. It has no way to say "this is a clue" |
| Dao | `FileSudokuBoardDao.java` | Saves the board using Java serialization. A new field changes the saved format |
| JdbcDao | `JdbcSudokuBoardDao.java`, `src/main/database/schema.sql` | The `SUDOKU_FIELDS` table only has `board_id, row, column, value`. There's no column for "given" |

## Why It's Risky (Architectural Risk)
- **Saved games:** if we only lock the cells that are non-empty when the screen opens, it works for new games. But when a saved game is loaded, the cells the *player* filled in are also non-empty, so they would get locked too. To do it properly, "is this a clue?" has to be saved with the board.
- **Old save files could break:** `SudokuField` and `SudokuBoard` implement `Serializable` but don't define a `serialVersionUID`. Adding a new field changes the class, so **files saved before the change would fail to load**.
- **Database change:** adding a column to `SUDOKU_FIELDS` means updating `schema.sql` and regenerating the jOOQ code. As Section 1 showed, the jOOQ code generation is easy to break.
- **No UI tests:** the View module only has my `DifficultyEnumTest`, so nothing automatically checks how `GameController` behaves.

**What needs protection by tests before changing anything:**
- The existing save/load tests (`FileSudokuBoardDaoTest`, `JdbcSudokuBoardDaoTest`), plus new checks that a "given" cell is still given after saving and loading
- A Model test that a given field stays marked as given
- `DifficultyEnumTest`, extended to check that the remaining cells get marked as given

## Where I Would Add a Seam
A seam is a place where you can change behaviour without editing a lot of code around it.

**Seam 1, in the Model (the main one):** add a `given` (fixed) flag to `SudokuField`, with an `isGiven()` method. `DifficultyEnum` marks the cells it doesn't clear as given. Then `GameController` just asks each field:
```java
if (sudokuField.isGiven()) {
    textField.setEditable(false);
}
```
Because the decision lives in the Model, it can be unit-tested without JavaFX, and the View only displays it.

**Seam 2, persistence:** the `Dao` interface is already a seam. The file and database DAOs can each be updated to save the new flag *without changing the `Dao` interface* or any code that calls it.

# 6. Overall Maintainability Assessment

## Is the System Actively Maintained?
**No.** The Git history shows 92 commits between **March 26 and June 23, 2024**, by two developers. The last change was a merged pull request on June 23, 2024 that cleaned up the main menu and added screenshots to the README ("prep for publication"). After that there were no commits for about 2.5 years, until my own changes. The authors' names and student number appear in the app itself, so it looks like a **finished university project** that was published and then left alone.

Other signs that nobody has been maintaining it:
- The build no longer worked "out of the box". An unpinned plugin version (`jooq-codegen-maven`) let a newer release in, and it broke compilation (Section 1).
- JaCoCo 0.8.11 can't handle newer Java versions like Java 25.

## Is Technical Debt Visible?
Yes. Examples I found:
- **Build debt:** the missing plugin version, test libraries (JUnit, Checkstyle) declared in `compile` scope instead of `test`, and `logback.xml` copied into every module.
- **Copy-paste code:** the database path `../JdbcDao/sudoku.db` appears 3 times, the `instanceof JdbcSudokuBoardDao` check twice, and the "open the game screen" code 3 times.
- **Leftovers:** `primary.fxml` points to a class that doesn't exist, there's a `// TODO - think about the size of the board` in `DifficultyEnum`, and the board size `9` is hardcoded there even though `SudokuBoard` has a `BOARD_SIZE` constant.
- **Tests that don't enforce anything:** the JaCoCo minimum coverage is `0.00`, and the View module had no tests at all before mine.

## Are SOLID Principles Respected or Violated?
| Principle | Respected | Violated |
|---|---|---|
| **S** (Single Responsibility) | Model classes like `SudokuField` and `UniqueChecker` each do one job | `MainMenuController` (286 lines) handles difficulty, loading, the database, language and authors |
| **O** (Open/Closed) | A new way of saving can be added as a new `SaveSudokuBoardStrategy` without changing `GameController` | Adding a difficulty means editing the `switch` inside `DifficultyEnum` |
| **L** (Liskov Substitution) | `FileSudokuBoardDao` and `JdbcSudokuBoardDao` both implement `Dao<SudokuBoard>` | The View checks `instanceof JdbcSudokuBoardDao`, which means it doesn't trust that any `Dao` will work |
| **I** (Interface Segregation) | `Dao<T>` is small: only `read`, `write`, `names`, `close` | (no clear violation found) |
| **D** (Dependency Inversion) | `SudokuBoard` receives a `SudokuSolver` interface in its constructor | `GameController` creates `new BacktrackingSudokuSolver()` itself, and the View imports the concrete `JdbcSudokuBoardDao` |

Overall, the **Model and Dao layers follow SOLID quite well**, while the **View layer breaks it the most**.

## How Hard Would It Be to Extend Long-Term?
- **Hard:** anything in the UI, for example a "back to menu" button, a timer, or locking given cells (Section 5). The View has big controllers, copied code, no real tests, and direct links to the database class.
- **Fragile setup:** a new developer has to fix the build and use the right Java version first (Section 1), and the database only works if the app is started from the `View` folder.

## Incremental Improvement or Major Refactor?
**I recommend incremental improvement.** A major rewrite isn't needed:
- The overall design (layers, DAO, Strategy, Factory) is good.
- The codebase is small.
- The Model and data layers already have tests.

The problems are concentrated in a few places, so they can be fixed one step at a time, adding tests before each change (as we learned with seams and characterization tests):
1. **Fix the build:** pin all plugin versions, move test libraries to `test` scope, and update old dependencies.
2. **Remove duplication:** put the database path and the "open game screen" code in one place each.
3. **Use the abstractions properly:** remove the `instanceof JdbcSudokuBoardDao` checks and depend only on `Dao`.
4. **Move logic out of the View:** move `DifficultyEnum`'s clearing logic and the board setup into the Model.
5. **Split `MainMenuController`** into smaller pieces, and add tests as the logic moves out of the UI.

A big refactor would carry more risk than it's worth. The View has almost no tests to catch mistakes, so rewriting it all at once could easily break features that work today. Small, tested steps keep the game working the whole time.