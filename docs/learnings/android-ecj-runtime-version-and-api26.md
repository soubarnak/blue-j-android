# ECJ Runtime.Version crash and API 34+ stdlib calls on Android

- applies: core-engine/src/main/java/dev/bluej/android/**, app/src/main/java/dev/bluej/android/**
- status: active
- updated: 2026-12-18
- retire when: Android ART ships java.lang.Runtime$Version and minSdk is raised to 34+ (or core library desugaring covers java.nio.file / Stream.toList)

## Root cause
Two Android runtime incompatibilities caused an immediate crash on app launch even though desktop JVM and Robolectric tests passed:
1. ECJ 3.41.0's `Parser.parse()` invokes `java.lang.Runtime$Version.parse(options.requestedSourceVersion)` whenever `CompilerOptions.requestedSourceVersion` is non-blank. `java.lang.Runtime$Version` does not exist on Android ART (even on API 36), throwing `NoClassDefFoundError` during startup diagram parsing (`JavaStructureParser`) and in-app compilation (`EcjJavaCompiler`).
2. `minSdk = 26` builds using `sourceCompatibility = JavaVersion.VERSION_17` allowed six API 34+ calls (`Files.readString`, `Files.writeString`, `Stream.toList`, `Path.of`) that D8 does not backport, failing on Android 8–13 (`API 26–33`).

## Evidence
- Installing and launching `app-debug.apk` from `main` (`0eb650f`) crashed immediately on open.
- `dexdump` + `javap` against `android-36/android.jar` and `android-26/android.jar` confirmed `Parser.parse()` references `java/lang/Runtime$Version` when `requestedSourceVersion` is set, and `:app:lintDebug` + DEX bytecode scan flagged the six API 34+ calls in `ProjectRepository`, `ProjectZipCodec`, `EcjJavaCompiler`, and `BlueJViewModel`.
- Plan 20 (`20-T1`, commit `2a6d6584fa8d53eb2200d67cf5afac4fff198bcb`) fixed all call sites and added BlueJ launcher icons.

## Fix
- Cleared `compilerOptions.requestedSourceVersion = null` after `CompilerOptions` setup in `JavaStructureParser.java` and in `EcjJavaCompiler.java`'s `Main.getHandlingPolicy()` override (keeping `sourceLevel`/`complianceLevel`/`targetJDK` at Java 17).
- Replaced `Files.readString`, `Files.writeString`, `Stream.toList()`, and `Path.of` with API 26-safe `Files.readAllBytes`, `Files.write`, `Collectors.toList()`, and `Paths.get`.

## Prevention
- `core-engine/src/test/java/dev/bluej/android/AndroidCompatibilityTest.java` asserts `requestedSourceVersion` is cleared in both `JavaStructureParser` and `EcjJavaCompiler` and scans production sources for `Files.readString`, `Files.writeString`, `Path.of`, and `Stream.toList()`.
- `:app:lintDebug` is included in verification alongside `:core-engine:test`, `:app:testDebugUnitTest`, and `:app:assembleDebug`.
