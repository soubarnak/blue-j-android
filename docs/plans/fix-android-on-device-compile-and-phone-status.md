# Fix On-Device Android Compilation and Phone Status Bar

Tests: python3 scripts/run_junit.py --report {report} {files}

## Goal
Fix on-device Android compilation so tapping Compile succeeds cleanly on real Android phones (bundling `javax.lang.model.SourceVersion` required by ECJ `FileSystem.<clinit>()`, making ECJ `Main.getJavaHome()` safe when `java.home` is null/inaccessible, removing API 30/33-only calls from `RunnerEngine`, and pre-binding `IsolatedRunnerService`), and improve the phone UI by displaying the bottom status/error bar, preventing top-bar clipping of the Reset VM button, and showing a clear hint in `ClassActionSheet` before a class is compiled.

## Sources
- README.md | current
- AGENTS.md | current
- docs/context.md | current
- docs/rules.md | current
- docs/principles.md | current
- docs/design.md | current
- prototypes/bluej-android-ui/index.html | current

## Tickets
### Ticket T1: Bundle javax.lang.model.SourceVersion for ECJ, harden EcjJavaCompiler/RunnerEngine for Android ART, and show phone status bar
- Labels: ticket, ready-for-agent
- Blocked by: none
- Touches: literal:app/src/main/java/javax/lang/model/SourceVersion.java, literal:core-engine/src/main/java/dev/bluej/android/compiler/EcjJavaCompiler.java, literal:core-engine/src/main/java/dev/bluej/android/runner/RunnerEngine.java, literal:core-engine/src/test/java/dev/bluej/android/AndroidCompileCompatTest.java, literal:app/src/main/java/dev/bluej/android/runner/RunnerClient.kt, literal:app/src/main/java/dev/bluej/android/MainActivity.kt, literal:app/src/main/java/dev/bluej/android/ui/diagram/ClassActionSheets.kt, literal:app/src/test/java/dev/bluej/android/AndroidPhoneCompileUiTest.kt
- Method: tdd
- Verification: python3 scripts/verify_gradle.py :core-engine:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
- Review depth: standard

**Scope**
- Add `app/src/main/java/javax/lang/model/SourceVersion.java` providing the standard `javax.lang.model.SourceVersion` enum (`RELEASE_0` through `RELEASE_21`, `latest()`, `latestSupported()`) so Android ART resolves `javax.lang.model.SourceVersion.valueOf("RELEASE_12")` called in `org.eclipse.jdt.internal.compiler.batch.FileSystem.<clinit>()` instead of throwing `NoClassDefFoundError` when compiling on-device.
- In `EcjJavaCompiler.java`, override `getJavaHome()` on the ECJ `Main` subclass in `createBatchMain(...)` so that if `super.getJavaHome()` returns `null` (when `java.home` is unset or nonexistent on an Android device), it falls back to a valid existing directory (`bootclasspathJar`'s parent or `outputDir`) instead of throwing `NullPointerException`.
- In `RunnerEngine.java`, replace API 30+/33+ calls with API 26-safe equivalents:
  - Replace `new PrintStream(outBuffer, true, StandardCharsets.UTF_8)` and `new PrintStream(errBuffer, true, StandardCharsets.UTF_8)` with `new PrintStream(outBuffer, true, StandardCharsets.UTF_8.name())` / `StandardCharsets.UTF_8.name()` (handling `UnsupportedEncodingException` with `AssertionError`).
  - Replace `buffer.toString(StandardCharsets.UTF_8)` with `new String(buffer.toByteArray(), StandardCharsets.UTF_8)`.
  - Replace `Objects.checkFromIndexSize(off, len, b.length)` with explicit bounds validation (`if (off < 0 || len < 0 || off > b.length - len) throw new IndexOutOfBoundsException()`).
- In `RunnerClient.kt` (`AndroidRunnerClient`), make `loadDex` throw `IllegalStateException("Runner service did not connect")` if `ensureBoundBinder()` returns `null` instead of silently dropping the DEX, and in `MainActivity.onCreate()`, pre-warm `runnerClient.bind()` so the `:runner` process connects eagerly.
- In `MainActivity.kt` (`PhoneWorkspaceLayout`):
  - Add a compact status bar above the bottom navigation tabs displaying `statusMessage` (and class/object count) so compile progress, success, and any error messages are always visible on phone screens.
  - Tighten `BlueJChromeButton` horizontal `contentPadding` (`PaddingValues(horizontal = 8.dp, vertical = 4.dp)`) and give the project button `Modifier.weight(1f, fill = false)` in the phone top bar so `HelloBlueJ`, `+ Class`, `Compile`, the VM indicator, and `↻` fit cleanly without clipping on narrow screens.
- In `ClassActionSheets.kt`, when `card.compileStatus != CompileStatus.COMPILED`, show a concise hint `"Compile first to create objects or run main()."` above the action buttons.

**Acceptance Criteria**
- [ ] AC-1: `app/src/main/java/javax/lang/model/SourceVersion.java` defines `javax.lang.model.SourceVersion` including `RELEASE_12` through `RELEASE_21` (`latest()`, `latestSupported()`), and `EcjJavaCompiler.compile()` succeeds cleanly even when `java.home` points to a nonexistent path (forcing `Util.getJavaHome()` to return `null`).
- [ ] AC-2: `RunnerEngine.java` contains zero API 30+/33+ stdlib calls (`PrintStream(..., Charset)`, `ByteArrayOutputStream.toString(Charset)`, `Objects.checkFromIndexSize`) while preserving `instantiate`, `invokeMethod`, and `runMain` stdout/stderr/stdin behavior, and `AndroidRunnerClient.loadDex` throws `IllegalStateException` if the runner binder is unavailable.
- [ ] AC-3: `PhoneWorkspaceLayout` displays `statusMessage` in a visible status bar on phone viewports, fits all top-bar buttons (`HelloBlueJ`, `+ Class`, `Compile`, `↻`) without clipping, and `ClassActionSheet` shows `"Compile first to create objects or run main()."` when a class is uncompiled.
