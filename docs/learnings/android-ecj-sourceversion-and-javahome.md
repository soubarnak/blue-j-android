# ECJ SourceVersion, java.home, and RunnerEngine compatibility on Android ART

- applies: app/src/main/java/javax/lang/model/SourceVersion.java, core-engine/src/main/java/dev/bluej/android/compiler/**, core-engine/src/main/java/dev/bluej/android/runner/**, app/src/main/java/dev/bluej/android/MainActivity.kt
- status: active
- updated: 2026-12-18
- retire when: Android ART ships javax.lang.model.SourceVersion and minSdk is raised to 33+

## Root cause
Three runtime gaps prevented on-device compilation and execution even when desktop JVM and Robolectric tests passed:
1. `org.eclipse.jdt.internal.compiler.batch.FileSystem.<clinit>()` calls `javax.lang.model.SourceVersion.valueOf("RELEASE_12")`, which throws `NoClassDefFoundError` on Android ART (absent even in `android-36/android.jar`).
2. ECJ's `Main.getJavaHome()` returns `null` when `java.home` is unset or points to a nonexistent directory, causing a `NullPointerException` during compilation setup.
3. `RunnerEngine.java` called API 30+/33+ stdlib overloads (`PrintStream(..., Charset)`, `ByteArrayOutputStream.toString(Charset)`, `Objects.checkFromIndexSize`), and `PhoneWorkspaceLayout` did not display `statusMessage`, hiding on-device compile failures.

## Evidence
- On-device testing of the `main` (`12e2785`) APK showed `Calculator` staying uncompiled when tapping Compile with no visible error on phone.
- Runtime class-load tracing (`java -verbose:class`) cross-checked against `android-36/android.jar` and `dexdump` over all 3,392 loaded classes isolated `Ljavax/lang/model/SourceVersion;` as the sole remaining missing ART class during compile/D8.
- Plan 22 (`22-T1`, commit `a53eea0`) resolved all three issues and passed `:core-engine:test`, `:app:testDebugUnitTest`, `:app:lintDebug`, and `:app:assembleDebug`.

## Fix
- Bundled `app/src/main/java/javax/lang/model/SourceVersion.java` (`RELEASE_0`–`RELEASE_21`, `latest()`, `latestSupported()`) in the `:app` APK DEX.
- Overrode `Main.getJavaHome()` in `EcjJavaCompiler.java` to fall back to a valid existing directory when `super.getJavaHome()` returns `null`.
- Replaced the three API 30+/33+ stdlib calls in `RunnerEngine.java` with API 26-safe equivalents, surfaced `statusMessage` in `PhoneWorkspaceLayout`, and pre-warmed `runnerClient.bind()` in `MainActivity.onCreate()`.

## Prevention
- `core-engine/src/test/java/dev/bluej/android/AndroidCompileCompatTest.java` verifies `SourceVersion.java` constants, ECJ compilation when `java.home` is nonexistent, and absence of API 30+/33+ calls in `RunnerEngine.java`.
- `app/src/test/java/dev/bluej/android/AndroidPhoneCompileUiTest.kt` verifies the phone status bar, top-bar non-clipping, uncompiled `ClassActionSheet` hint, and `AndroidRunnerClient.loadDex` unbound error handling.
