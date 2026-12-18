# Fix Milestone 1 Final Review Integration Findings

Tests: python3 scripts/run_junit.py --report {report} {files}

## Goal
Fix the two cross-ticket integration findings from Plan 10's final review so (1) Java 17 string concatenation, lambdas, and records compile cleanly via ECJ + D8 against the packaged `java-stdlib-stubs.jar` asset, and (2) `MainActivity` renders `JavaEditorScreen` (with `JavaScopeHighlighter` syntax colouring & nested scope bands) and `TerminalScreen`, clears Object Bench instances on recompile, and scrolls/highlights the target line when clicking a Terminal stack-trace link.

## Sources
- README.md | current
- AGENTS.md | current
- docs/context.md | current
- docs/rules.md | current
- docs/principles.md | current
- docs/design.md | current
- prototypes/bluej-android-ui/index.html | current

## Tickets
### Ticket T1: Bundle Java 17 bootstrap stubs in stdlib asset and wire MainActivity to JavaEditorScreen and TerminalScreen
- Labels: ticket, ready-for-agent
- Blocked by: none
- Touches: literal:app/build.gradle.kts, literal:app/src/main/java/dev/bluej/android/MainActivity.kt, literal:app/src/test/java/dev/bluej/android/IntegrationFixesTest.kt
- Method: tdd
- Verification: python3 scripts/verify_gradle.py :core-engine:test :app:testDebugUnitTest :app:assembleDebug
- Review depth: standard

**Scope**
- Update `extractJavaStdlibStubs` in `app/build.gradle.kts` to include missing Java 17 bootstrap classes (`java/lang/invoke/StringConcatFactory.class`, `java/lang/invoke/StringConcatException.class`, `java/lang/invoke/LambdaMetafactory.class`, `java/lang/invoke/LambdaConversionException.class`, `java/lang/runtime/ObjectMethods.class`, and `java/lang/Record.class`) from `jrt:/modules/java.base` (with `DuplicatesStrategy.EXCLUDE` so `android.jar` classes take precedence) inside `java-stdlib-stubs.jar`.
- Refactor `MainActivity.kt` to render `JavaEditorScreen` (with `JavaScopeHighlighter` syntax colouring & nested bordered scope bands + target line highlight) and `TerminalScreen` (removing the duplicated inline `EditorPane` and `TerminalPane`), clear `benchInstances` in `compileActiveProject()` when loading newly compiled DEX bytes, and pass `frame.lineNumber()` into `JavaEditorScreen` on stack-trace clicks.

**Acceptance Criteria**
- [ ] AC-1: Compiling a Java 17 class with string concatenation (including starter Calculator.java), a lambda, and a record against the generated `app/build/generated/assets/stdlib/java-stdlib-stubs.jar` via `BuildPipeline` succeeds with zero diagnostics and produces valid `classes.dex` via `D8DexConverter`.
- [ ] AC-2: `MainActivity` renders `JavaEditorScreen` (with `JavaScopeHighlighter` syntax colouring and nested scope bands) and `TerminalScreen`, clears Object Bench pills on recompile, and passes the clicked stack-frame `lineNumber` to `JavaEditorScreen` while keeping Phone and Tablet layouts compliant with `docs/design.md`.
