# Build Core BlueJ for Android (Milestone 1)

Tests: python3 scripts/run_junit.py --report {report} {files}

## Goal
Deliver Milestone 1 of BlueJ for Android (`blue-j-android`): a hybrid pure-Java core engine and Kotlin/Jetpack Compose Android application (`minSdk 26`, `compileSdk 36`, `targetSdk 36`) that reads and writes desktop-compatible `package.bluej` projects, renders the BlueJ Class Diagram and Object Bench, edits Java with BlueJ scope colouring, compiles Java 17 offline via ECJ + D8, and executes student code (`main()` and interactive Object Bench instantiation/method calls) inside an isolated `:runner` Android process (`InMemoryDexClassLoader` + PID termination) with Terminal I/O and Reset/Stop VM controls.

## Sources
- README.md | current
- AGENTS.md | current
- docs/context.md | current
- docs/rules.md | current
- docs/principles.md | current
- docs/design.md | current
- prototypes/bluej-android-ui/index.html | current

## Architecture Review
- Reviewer: inherit (Gemini 4 Neon High)
- Blocker: .gitignore omitted Gradle, Kotlin, and Android build artifacts, which would cause bong_build.py to reject T1+ with files outside Touches changed. | Decision: Updated .gitignore in the baseline commit to ignore .gradle/, .kotlin/, build/, */build/, local.properties, *.apk, .idea/, and *.iml.
- Blocker: scripts/run_junit.py omitted routing :app Kotlin unit tests, matching exact classname::name across red/green, and translating Kotlin/Java compile errors for Bong's missing_in_sources() check. | Decision: T1's scripts/run_junit.py will route both :core-engine and :app unit tests, preserve exact JUnit classname::name across red/green, and emit Bong-compatible compile-error diagnostics for Java and Kotlin.
- Blocker: ANDROID_HOME is unset in the process environment and clean_checkout worktrees lack local.properties. | Decision: scripts/verify_gradle.py and scripts/run_junit.py will auto-detect and export ANDROID_HOME/ANDROID_SDK_ROOT (from env, ~/Android/Sdk, or /opt/android-sdk).
- Blocker: On-device ECJ + D8 lacks a Java/Android bootclasspath stub JAR and :core-engine could accidentally use desktop-only javax.tools or javax.lang.model APIs absent from Android ART. | Decision: T4 mandates ECJ's standalone compiler API (forbidding javax.tools/javax.lang.model in :core-engine) with an explicit bootclasspath/library JAR parameter, and T1 generates a stripped java-stdlib-stubs.jar (java/** and javax/** from android-36/android.jar) into :app APK assets at build time.
- Blocker: T7 introduced MainActivity.kt and :app:assembleDebug without AndroidManifest.xml or res/values/ in Touches or a MAIN/LAUNCHER declaration. | Decision: Added AndroidManifest.xml (with exported MAIN/LAUNCHER MainActivity and android:exported="false" IsolatedRunnerService) and res/values/strings.xml + themes.xml to T8 Touches.
- Blocker: Original T7 AC-21 could not be TDD-tested without Robolectric and Compose ui-test-junit4 dependencies and bundled too many screens into one ticket. | Decision: T1 configures Robolectric, Compose ui-test-junit4, and packaging.resources.excludes, and the UI work is split into T7 (Theme, Scope Highlighter, Editor, Terminal) and T8 (Class Diagram, Object Bench, Action Sheets, Projects, Adaptive MainActivity, Manifest/res, and BlueJAdaptiveLayoutTest).

## Tickets
### Ticket T1: Bootstrap Android and Java Gradle skeleton and JUnit bridge
- Labels: ticket, ready-for-agent
- Blocked by: none
- Touches: literal:settings.gradle.kts, literal:build.gradle.kts, literal:gradle.properties, literal:gradlew, literal:gradlew.bat, literal:gradle/wrapper/gradle-wrapper.jar, literal:gradle/wrapper/gradle-wrapper.properties, literal:core-engine/build.gradle.kts, literal:app/build.gradle.kts, literal:app/src/main/AndroidManifest.xml, literal:scripts/run_junit.py, literal:scripts/verify_gradle.py, literal:core-engine/src/test/java/dev/bluej/android/SmokeTest.java
- Method: check
- Verification: python3 scripts/verify_gradle.py :core-engine:test :app:compileDebugKotlin
- Review depth: standard

**Scope**
- Create the multi-module Gradle `8.13` Kotlin DSL project with pinned versions: AGP `8.9.1`, Kotlin `2.1.20`, Compose BOM `2025.04.00`, ECJ `org.eclipse.jdt:ecj:3.41.0`, D8/R8 `com.android.tools:r8:8.9.35`, JUnit 5 `5.11.4`, Robolectric `4.14.1`, and `androidx.compose.ui:ui-test-junit4`.
- Configure `:core-engine` (pure Java 17 library) and `:app` (Android Kotlin + Jetpack Compose, `minSdk 26`, `compileSdk 36`, `targetSdk 36`), including `packaging.resources.excludes` for ECJ/R8 META-INF collisions and a Gradle task that extracts `java/**` and `javax/**` from `$ANDROID_HOME/platforms/android-36/android.jar` into `:app` asset `java-stdlib-stubs.jar`.
- Add Gradle wrapper (`8.13`) and `scripts/verify_gradle.py` + `scripts/run_junit.py` that auto-detect `ANDROID_HOME` (`~/Android/Sdk`, `/opt/android-sdk`), route `:core-engine` and `:app` unit test files to `:core-engine:test` / `:app:testDebugUnitTest`, preserve exact JUnit `classname::name` across red/green, and emit synthetic `<error type="CompileError">` XML with Bong-compatible missing-symbol/file diagnostics on compilation failure.
- Add `SmokeTest.java` verifying the `:core-engine` JUnit 5 runner.

**Acceptance Criteria**
- [ ] AC-1: Gradle `8.13` multi-module `:core-engine` (Java 17) and `:app` (`minSdk 26`, `compileSdk 36`, `targetSdk 36`, Robolectric + Compose UI test deps, META-INF excludes, and `java-stdlib-stubs.jar` asset task) builds cleanly.
- [ ] AC-2: `scripts/run_junit.py` auto-detects `ANDROID_HOME`, routes `:core-engine` and `:app` tests into `{report}` with matching red/green test IDs, and emits Bong-compatible compile-error XML when compilation fails.
- [ ] AC-3: `SmokeTest` passes under `:core-engine:test`.

### Ticket T2: Desktop-compatible BlueJ project repository and package.bluej codec
- Labels: ticket, ready-for-agent
- Blocked by: T1
- Touches: literal:core-engine/src/main/java/dev/bluej/android/project/BlueJProject.java, literal:core-engine/src/main/java/dev/bluej/android/project/ClassCardModel.java, literal:core-engine/src/main/java/dev/bluej/android/project/PackageBluejCodec.java, literal:core-engine/src/main/java/dev/bluej/android/project/ProjectRepository.java, literal:core-engine/src/main/java/dev/bluej/android/project/ProjectZipCodec.java, literal:core-engine/src/test/java/dev/bluej/android/project/ProjectRepositoryTest.java
- Method: tdd
- Verification: python3 scripts/verify_gradle.py :core-engine:test
- Review depth: standard

**Scope**
- Implement `PackageBluejCodec` to parse and serialize desktop BlueJ `package.bluej` property files (target names, types, `x`/`y` coordinates, width/height, `README.TXT`, while preserving unknown desktop keys on round-trip).
- Implement `ProjectRepository` for creating, listing, opening, and deleting projects and Java classes, validating Java identifiers and reserved keywords without `javax.lang.model.SourceVersion`.
- Implement `ProjectZipCodec` for SAF-compatible `.zip` export and import with zip-slip path traversal protection and bounded entry count / decompressed byte limits.

**Acceptance Criteria**
- [ ] AC-4: `PackageBluejCodec` round-trips desktop `package.bluej` target names, types, `x`/`y` coordinates, and unknown desktop properties without data loss.
- [ ] AC-5: `ProjectRepository` creates, lists, opens, and deletes projects and Java classes, rejecting invalid Java identifiers and reserved keywords.
- [ ] AC-6: `ProjectZipCodec` exports and imports `package.bluej` and `.java` files while rejecting zip-slip path traversal and oversized zip-bomb archives.

### Ticket T3: Java source structure and dependency parser for Class Diagram and Object Bench
- Labels: ticket, ready-for-agent
- Blocked by: T2
- Touches: literal:core-engine/src/main/java/dev/bluej/android/parser/ClassMetadata.java, literal:core-engine/src/main/java/dev/bluej/android/parser/MemberSignature.java, literal:core-engine/src/main/java/dev/bluej/android/parser/DependencyEdge.java, literal:core-engine/src/main/java/dev/bluej/android/parser/JavaStructureParser.java, literal:core-engine/src/test/java/dev/bluej/android/parser/JavaStructureParserTest.java
- Method: tdd
- Verification: python3 scripts/verify_gradle.py :core-engine:test
- Review depth: standard

**Scope**
- Implement `JavaStructureParser` reusing ECJ's standalone `ASTParser` (zero `javax.tools` or `javax.lang.model` imports) to extract Java 17 class kinds (`class`, `interface`, `abstract`, `enum`, `unit_test`), `extends` and `implements` inheritance edges, and class-reference `uses` edges.
- Extract public constructors, public method signatures, and `public static void main(String[] args)` detection for Class Diagram action sheets.
- Handle incomplete or syntax-broken Java source gracefully without throwing uncaught exceptions.

**Acceptance Criteria**
- [ ] AC-7: `JavaStructureParser` extracts class/interface/abstract/enum/unit-test kinds, `extends`/`implements` edges, and `uses` dependency edges using ECJ's standalone AST parser.
- [ ] AC-8: `JavaStructureParser` extracts public constructors, public method signatures, and detects `public static void main(String[] args)`.
- [ ] AC-9: `JavaStructureParser` handles incomplete or syntax-broken Java source gracefully without throwing uncaught exceptions.

### Ticket T4: On-device ECJ Java 17 compiler and D8 DEX converter
- Labels: ticket, ready-for-agent
- Blocked by: T2
- Touches: literal:core-engine/src/main/java/dev/bluej/android/compiler/CompileDiagnostic.java, literal:core-engine/src/main/java/dev/bluej/android/compiler/CompileResult.java, literal:core-engine/src/main/java/dev/bluej/android/compiler/EcjJavaCompiler.java, literal:core-engine/src/main/java/dev/bluej/android/compiler/D8DexConverter.java, literal:core-engine/src/main/java/dev/bluej/android/compiler/BuildPipeline.java, literal:core-engine/src/test/java/dev/bluej/android/compiler/BuildPipelineTest.java
- Method: tdd
- Verification: python3 scripts/verify_gradle.py :core-engine:test
- Review depth: standard

**Scope**
- Implement `EcjJavaCompiler` using ECJ's standalone `org.eclipse.jdt.internal.compiler.batch.Main` / `Compiler` API (explicitly forbidding `javax.tools.*`) at Java 17 source/target level with an explicit bootclasspath JAR parameter, emitting structured `CompileDiagnostic` records (file, 1-based line, column, message).
- Implement `D8DexConverter` using Android D8 `DexIndexedConsumer` (`minApi 26`, explicit library JAR parameter) to produce in-memory `classes.dex` byte arrays (`dex\n` magic header) for `InMemoryDexClassLoader`.

**Acceptance Criteria**
- [ ] AC-10: `BuildPipeline` compiles valid multi-file Java 17 sources via standalone ECJ (zero `javax.tools` usage) into `.class` files with zero diagnostics.
- [ ] AC-11: `BuildPipeline` returns structured `CompileDiagnostic` entries (file path, 1-based line, column, message) on syntax or type errors.
- [ ] AC-12: `D8DexConverter` produces valid non-empty `classes.dex` bytes bearing the `dex\n` magic header from compiled `.class` files with explicit library JAR support.

### Ticket T5: Reflection Object Bench and Terminal execution engine
- Labels: ticket, ready-for-agent
- Blocked by: T4
- Touches: literal:core-engine/src/main/java/dev/bluej/android/runner/TerminalEvent.java, literal:core-engine/src/main/java/dev/bluej/android/runner/StackFrameRef.java, literal:core-engine/src/main/java/dev/bluej/android/runner/InvocationResult.java, literal:core-engine/src/main/java/dev/bluej/android/runner/ObjectBenchStore.java, literal:core-engine/src/main/java/dev/bluej/android/runner/RunnerEngine.java, literal:core-engine/src/test/java/dev/bluej/android/runner/RunnerEngineTest.java
- Method: tdd
- Verification: python3 scripts/verify_gradle.py :core-engine:test
- Review depth: standard

**Scope**
- Implement `ObjectBenchStore` and `RunnerEngine` accepting an injected `ClassLoader` (so JVM tests use `URLClassLoader` while Android injects `InMemoryDexClassLoader`), using reflection to instantiate compiled student classes, coerce primitive/`String` parameters, invoke instance methods, and return formatted `InvocationResult` values.
- Execute `main(String[] args)` while capturing `stdout`, `stderr`, live piped `stdin` lines, method call records, and clickable student `StackFrameRef` frames, restoring `System.out`/`System.err`/`System.in` in `finally` blocks.
- Enforce execution timeout/cancellation and clear all Object Bench instances on VM reset.

**Acceptance Criteria**
- [ ] AC-13: `RunnerEngine` instantiates compiled classes via an injected `ClassLoader` onto `ObjectBenchStore` with primitive/`String` coercion and invokes instance methods returning formatted results.
- [ ] AC-14: `RunnerEngine` executes `main(String[] args)` capturing stdout, stderr, live piped stdin lines, method call records, and clickable student stack-trace frames while restoring standard streams in `finally`.
- [ ] AC-15: `RunnerEngine` enforces execution timeout/cancellation and clears all Object Bench state on Reset VM.

### Ticket T6: Isolated Android :runner process service and ViewModel orchestration
- Labels: ticket, ready-for-agent
- Blocked by: T3, T5
- Touches: literal:app/src/main/AndroidManifest.xml, literal:app/src/main/java/dev/bluej/android/runner/RunnerProtocol.kt, literal:app/src/main/java/dev/bluej/android/runner/IsolatedRunnerService.kt, literal:app/src/main/java/dev/bluej/android/runner/RunnerClient.kt, literal:app/src/main/java/dev/bluej/android/ui/state/BlueJUiState.kt, literal:app/src/main/java/dev/bluej/android/ui/state/BlueJViewModel.kt, literal:app/src/test/java/dev/bluej/android/ui/state/BlueJViewModelTest.kt
- Method: tdd
- Verification: python3 scripts/verify_gradle.py :core-engine:test :app:testDebugUnitTest
- Review depth: standard

**Scope**
- Declare `IsolatedRunnerService` in `AndroidManifest.xml` under `android:process=":runner"` and `android:exported="false"`, loading DEX bytes via `InMemoryDexClassLoader` (API 26+) and reporting `Process.myPid()` on handshake so `RunnerClient` (behind a testable client interface) can terminate hung infinite loops via `Process.killProcess(runnerPid)` before rebinding.
- Implement `BlueJUiState` and `BlueJViewModel` covering all UI flows in `docs/design.md`: `Normal`/`Empty`/`Compiling`/`CompileError`/`RuntimeError` state transitions, saving edited `.java` source & marking cards uncompiled, persisting dragged card `x`/`y` positions to `package.bluej`, creating Class/Interface/Unit Test templates, removing Object Bench instances, streaming live stdin & clearing Terminal, jumping to `(file, line)` from clickable `#FF6060` stack-trace links, SAF `.zip` import/export stream hooks, and inline input validation.

**Acceptance Criteria**
- [ ] AC-16: `AndroidManifest.xml` isolates `IsolatedRunnerService` (`android:exported="false"`, `android:process=":runner"`), uses `InMemoryDexClassLoader`, and `RunnerClient` supports PID-based Reset/Stop VM process termination and rebind.
- [ ] AC-17: `BlueJViewModel` transitions cleanly across `Normal`, `Empty`, `Compiling`, `CompileError`, and `RuntimeError` states while syncing diagram cards (including drag `x`/`y` persistence and uncompiled status), Object Bench pills (add/remove), Terminal logs (live stdin/clear), and clickable stack-link jumps.
- [ ] AC-18: `BlueJViewModel` handles SAF `.zip` import/export streams and validates new class, constructor, and method inputs before execution, exposing inline validation errors without crashing.

### Ticket T7: BlueJ Theme, Scope Highlighter, Java Editor, and Terminal
- Labels: ticket, ready-for-agent
- Blocked by: T6
- Touches: literal:app/src/main/java/dev/bluej/android/ui/theme/BlueJColors.kt, literal:app/src/main/java/dev/bluej/android/ui/theme/BlueJTheme.kt, literal:app/src/main/java/dev/bluej/android/ui/editor/JavaScopeHighlighter.kt, literal:app/src/main/java/dev/bluej/android/ui/editor/JavaSymbolBar.kt, literal:app/src/main/java/dev/bluej/android/ui/editor/JavaEditorScreen.kt, literal:app/src/main/java/dev/bluej/android/ui/terminal/TerminalScreen.kt, literal:app/src/test/java/dev/bluej/android/ui/BlueJDesignTokensTest.kt, literal:app/src/test/java/dev/bluej/android/ui/JavaScopeHighlighterTest.kt
- Method: tdd
- Verification: python3 scripts/verify_gradle.py :core-engine:test :app:testDebugUnitTest
- Review depth: standard

**Scope**
- Implement `BlueJColors` and `BlueJTheme` encoding every exact colour, typography, border, and corner-radius token in `docs/design.md`.
- Implement `JavaScopeHighlighter` (class/method/selection/loop scope bands and BlueJ syntax token styles), `JavaSymbolBar` (`{ } ( ) ; . " = Tab Undo`), `JavaEditorScreen` (using `BasicTextField` + `TextLayoutResult` line bounds synced with scroll state for nested bordered scope rectangles, plus inline compile-error banner), and `TerminalScreen` (`#FBFBFB`, Clear, STOP `#8B0000`, live stdin bar, clickable `#FF6060` stack-trace links).

**Acceptance Criteria**
- [ ] AC-19: `BlueJColors` encodes every exact hex colour token specified in `docs/design.md` for chrome, cards, stripes, Object Bench `#E34747`, editor scopes/syntax, terminal, and VM bar.
- [ ] AC-20: `JavaScopeHighlighter` assigns class, method, selection, and loop scope bands and BlueJ syntax token styles accurately.
- [ ] AC-21: `JavaEditorScreen` and `TerminalScreen` render BlueJ scope bands, quick-symbol bar, compile-error banner, STOP button, live stdin input, and clickable `#FF6060` stack-trace links per `docs/design.md`.

### Ticket T8: Adaptive Class Diagram, Object Bench, Projects, MainActivity, and Manifest
- Labels: ticket, ready-for-agent
- Blocked by: T7
- Touches: literal:app/src/main/AndroidManifest.xml, literal:app/src/main/res/values/strings.xml, literal:app/src/main/res/values/themes.xml, literal:app/src/main/java/dev/bluej/android/ui/diagram/ClassDiagramScreen.kt, literal:app/src/main/java/dev/bluej/android/ui/diagram/ObjectBenchTray.kt, literal:app/src/main/java/dev/bluej/android/ui/diagram/ClassActionSheets.kt, literal:app/src/main/java/dev/bluej/android/ui/projects/ProjectsScreen.kt, literal:app/src/main/java/dev/bluej/android/MainActivity.kt, literal:app/src/test/java/dev/bluej/android/ui/BlueJAdaptiveLayoutTest.kt
- Method: tdd
- Verification: python3 scripts/verify_gradle.py :core-engine:test :app:testDebugUnitTest :app:assembleDebug
- Review depth: standard

**Scope**
- Implement `ClassDiagramScreen` (pannable `#F9F7F2` canvas, `#EFCC95`/`#A6BF89`/`#BD85AA`/`#C5CDCE` cards, `#9E8B74`/`#AA503C` diagonal stripes, SVG/Canvas `extends`/`implements`/`uses` arrows, empty-project overlay), `ObjectBenchTray` (`#EFEDE8` surface, `#E34747` pills, collapsible on phone), `ClassActionSheets` (Class Action Sheet, Constructor Dialog, Object Method Sheet + Result Dialog, New Class Dialog with inline validation), and `ProjectsScreen` (`package.bluej` list + SAF `.zip` import/export).
- Implement adaptive `MainActivity` (Phone `< 600dp` bottom navigation + compact top bar vs. Tablet `>= 600dp` left tool rail + split pane + persistent Object Bench + bottom status bar) with accessibility semantics (`>= 48dp` touch targets, content descriptions), plus `AndroidManifest.xml` (`MAIN/LAUNCHER` `MainActivity` and `android:exported="false"` `IsolatedRunnerService`) and `res/values/strings.xml` + `themes.xml`.
- Add Robolectric + Compose `ui-test-junit4` tests in `BlueJAdaptiveLayoutTest.kt` verifying Phone `< 600dp` and Tablet `>= 600dp` layouts, required states, and accessibility labels.

**Acceptance Criteria**
- [ ] AC-22: Phone `< 600dp` renders bottom navigation, collapsible Object Bench tray, and Java Quick-Symbol Bar per `docs/design.md` and `prototypes/bluej-android-ui/index.html`.
- [ ] AC-23: Android Tablet `>= 600dp` renders left tool rail, split pane, persistent Object Bench, and bottom status bar with accessibility content descriptions per `docs/design.md`.
- [ ] AC-24: `AndroidManifest.xml` declares an exported `MAIN/LAUNCHER` `MainActivity` and `android:exported="false"` `IsolatedRunnerService`, and `:app:assembleDebug` produces a valid debug APK.
