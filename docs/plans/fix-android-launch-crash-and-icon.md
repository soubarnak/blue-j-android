# Fix Android Launch Crash and Add BlueJ Launcher Icon

Tests: python3 scripts/run_junit.py --report {report} {files}

## Goal
Fix the immediate launch crash on Android devices (both the universal ECJ `java.lang.Runtime$Version` `NoClassDefFoundError` and the API 34+ stdlib calls on `minSdk = 26`), apply safe-drawing insets for Android 15+/16 edge-to-edge layouts, and bundle the official BlueJ logo as the Android APK launcher icon (legacy mipmaps + API 26+ adaptive icon).

## Sources
- README.md | current
- AGENTS.md | current
- docs/context.md | current
- docs/rules.md | current
- docs/principles.md | current
- docs/design.md | current
- prototypes/bluej-android-ui/index.html | current

## Tickets
### Ticket T1: Fix ECJ Runtime.Version crash, replace API 34+ stdlib calls for minSdk 26, and add BlueJ launcher icons
- Labels: ticket, ready-for-agent
- Blocked by: none
- Touches: literal:core-engine/src/main/java/dev/bluej/android/parser/JavaStructureParser.java, literal:core-engine/src/main/java/dev/bluej/android/compiler/EcjJavaCompiler.java, literal:core-engine/src/main/java/dev/bluej/android/project/ProjectRepository.java, literal:core-engine/src/main/java/dev/bluej/android/project/ProjectZipCodec.java, literal:core-engine/src/test/java/dev/bluej/android/AndroidCompatibilityTest.java, literal:app/src/main/java/dev/bluej/android/ui/state/BlueJViewModel.kt, literal:app/src/main/java/dev/bluej/android/MainActivity.kt, literal:app/src/main/AndroidManifest.xml, literal:app/src/main/res/drawable/ic_launcher_background.xml, literal:app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml, literal:app/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml, literal:app/src/main/res/mipmap-mdpi/ic_launcher.png, literal:app/src/main/res/mipmap-mdpi/ic_launcher_round.png, literal:app/src/main/res/mipmap-mdpi/ic_launcher_foreground.png, literal:app/src/main/res/mipmap-hdpi/ic_launcher.png, literal:app/src/main/res/mipmap-hdpi/ic_launcher_round.png, literal:app/src/main/res/mipmap-hdpi/ic_launcher_foreground.png, literal:app/src/main/res/mipmap-xhdpi/ic_launcher.png, literal:app/src/main/res/mipmap-xhdpi/ic_launcher_round.png, literal:app/src/main/res/mipmap-xhdpi/ic_launcher_foreground.png, literal:app/src/main/res/mipmap-xxhdpi/ic_launcher.png, literal:app/src/main/res/mipmap-xxhdpi/ic_launcher_round.png, literal:app/src/main/res/mipmap-xxhdpi/ic_launcher_foreground.png, literal:app/src/main/res/mipmap-xxxhdpi/ic_launcher.png, literal:app/src/main/res/mipmap-xxxhdpi/ic_launcher_round.png, literal:app/src/main/res/mipmap-xxxhdpi/ic_launcher_foreground.png, literal:app/src/test/java/dev/bluej/android/AndroidLaunchAndIconTest.kt
- Method: tdd
- Verification: python3 scripts/verify_gradle.py :core-engine:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
- Review depth: standard

**Scope**
- In `JavaStructureParser.java`, clear `this.compilerOptions.requestedSourceVersion = null;` right after constructing `CompilerOptions` so ECJ `Parser.parse()` skips the `java.lang.Runtime$Version` check (absent on all Android ART versions) while keeping `sourceLevel`, `complianceLevel`, and `targetJDK` at Java 17.
- In `EcjJavaCompiler.java`, extract a package-private `createBatchMain(...)` factory for the ECJ `Main` subclass and override `getHandlingPolicy()` to clear `this.compilerOptions.requestedSourceVersion = null;` before `Compiler` / `Parser.parse()` runs, preventing the same `Runtime$Version` `NoClassDefFoundError` during in-app compilation.
- Replace all non-backported API 34+ stdlib calls in `:core-engine` and `:app` with API 26-safe equivalents:
  - `ProjectRepository.java`: replace `Files.readString(...)` with `new String(Files.readAllBytes(...), StandardCharsets.UTF_8)`, replace all `Files.writeString(...)` calls with `Files.write(..., content.getBytes(StandardCharsets.UTF_8))`, and replace `Stream.toList()` calls with `.collect(Collectors.toList())`.
  - `ProjectZipCodec.java`: replace `Stream.toList()` with `.collect(Collectors.toList())`.
  - `EcjJavaCompiler.java`: replace `Stream.toList()` with `.collect(Collectors.toList())`.
  - `BlueJViewModel.kt`: replace `Path.of(...)` with `Paths.get(...)`.
- In `MainActivity.kt`, add `Modifier.safeDrawingPadding()` on the root `BoxWithConstraints` container so the BlueJ workspace does not overlap system status/navigation bars on Android 15+/16 edge-to-edge displays.
- Generate Android launcher icons from the official BlueJ icon `/media/Toto/Documents/bongbetic/bluej-apk/BlueJ-Greenfoot/bluej/icons/bluej-icon-512-embossed.png` (using Pillow):
  - Legacy `ic_launcher.png` and circular-framed `ic_launcher_round.png` at `mdpi` (48px), `hdpi` (72px), `xhdpi` (96px), `xxhdpi` (144px), `xxxhdpi` (192px).
  - Adaptive icon foreground `ic_launcher_foreground.png` at `108/162/216/324/432` px with the BlueJ jay scaled to fit cleanly inside the 66–72dp safe zone, paired with solid `#FFFFFF` `drawable/ic_launcher_background.xml` and `mipmap-anydpi-v26/ic_launcher.xml` + `ic_launcher_round.xml`.
  - Set `android:icon="@mipmap/ic_launcher"` and `android:roundIcon="@mipmap/ic_launcher_round"` in `app/src/main/AndroidManifest.xml`.

**Acceptance Criteria**
- [ ] AC-1: `JavaStructureParser` and `EcjJavaCompiler` both clear `CompilerOptions.requestedSourceVersion` (null/blank) so ECJ's `Parser.parse()` never reaches `java.lang.Runtime$Version`, while still parsing and compiling Java 17 source (including records, lambdas, and string concatenation).
- [ ] AC-2: Production bytecode/sources in `:core-engine` and `:app` contain zero calls to non-API-26 stdlib methods (`Files.readString`, `Files.writeString`, `Stream.toList`, `Path.of`), `:app:lintDebug` passes with 0 errors, and existing project/zip/compile/ViewModel flows continue to pass.
- [ ] AC-3: `AndroidManifest.xml` sets `android:icon="@mipmap/ic_launcher"` and `android:roundIcon="@mipmap/ic_launcher_round"`, all five density mipmap sets (`mdpi`–`xxxhdpi`) plus API 26+ adaptive icon XMLs derived from `bluej-icon-512-embossed.png` are present and bundled in the debug APK, and `MainActivity` launches cleanly with a non-zero launcher icon resource and edge-to-edge `safeDrawingPadding()`.
