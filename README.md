# BlueJ Android

**BlueJ Android** (`dev.bluej.android`) is an offline educational Java 17 IDE for Android phones and tablets, modeled after the desktop [BlueJ](https://www.bluej.org/) environment.

## Purpose

Desktop BlueJ helps students and educators learn object-oriented programming by visualizing class relationships, creating objects interactively on an Object Bench, and calling methods without needing complex project tooling. **BlueJ Android** brings that workflow to Android (`minSdk 26` / Android 8.0+, `targetSdk 36`) with an adaptive layout for both phones and tablets, compiling and running Java code entirely on-device without a remote server or desktop JDK.

---

## What the Application Does

### 1. Interactive Class Diagram & Object Bench
- Displays project classes, interfaces, enums, abstract classes, and unit tests as tactile cards on a pannable canvas, with `extends`, `implements`, and `uses` dependency arrows derived via `JavaStructureParser`.
- Shows BlueJ's signature compile state indicators (diagonal grey/brown hatch stripes for uncompiled classes, red stripes and error badges for compile errors).
- Lets you instantiate compiled classes interactively via `new ClassName(...)`, inspect instances as red pills on the **Object Bench**, invoke public methods with typed arguments, inspect return values, or run `public static void main(String[] args)` directly.

### 2. On-Device Java 17 Compilation & DEX Conversion
- Compiles Java 17 source files directly on Android using **Eclipse JDT Core (`ecj:3.41.0`)** against a packaged `java-stdlib-stubs.jar` asset (`android.jar` `java/**`/`javax/**` stubs + Java 17 `invokedynamic` bootstrap classes and bundled `javax.lang.model.SourceVersion`).
- Converts compiled JVM `.class` bytecode into Dalvik `classes.dex` bytes using **Android D8 (`com.android.tools:r8:8.9.35`)** at `minSdk 26`.

### 3. Isolated Execution VM (`:runner` Process)
- Loads compiled `classes.dex` bytes via `InMemoryDexClassLoader` inside a dedicated background service (`IsolatedRunnerService` running in `android:process=":runner"`).
- Enforces an execution timeout (10s default in `RunnerEngine`) and supports hard VM termination/restart via **Reset VM** (`↻`) / **STOP** so infinite loops or runtime crashes in user code do not crash the IDE UI.

### 4. Scope-Highlighted Java Editor & Mobile Symbol Bar
- Highlights nested Java scopes (class, method, conditional, and loop blocks) alongside syntax colouring, line numbers, inline compile diagnostics, and stack-trace jump targets.
- Provides a quick-symbol toolbar on phone viewports for typing Java syntax comfortably on a mobile keyboard.

### 5. Live Terminal Workspace
- Streams `stdout`, `stderr`, method call records, and interactive `stdin` input lines.
- Renders clickable stack-trace frames in runtime exceptions that navigate directly to the corresponding `.java` file and line in the Editor.

### 6. BlueJ Projects (`package.bluej`) & Zip Import/Export
- Automatically creates a starter `HelloBlueJ` project containing `Calculator.java` on first launch.
- Persists projects in BlueJ's `package.bluej` format and supports creating/switching projects as well as importing and exporting `.zip` project archives via Android's Storage Access Framework (with zip-slip path traversal protection).

### 7. Adaptive Phone & Tablet UI
- **Phone (`< 600dp` width):** Persistent 4-tab bottom navigation (`Diagram`, `Editor`, `Terminal`, `Projects`), compact top action bar (`Project`, `+ Class`, `Compile`, VM activity bar, `↻` Reset VM), collapsible Object Bench tray, and bottom status bar.
- **Tablet (`>= 600dp` width):** Split-pane workspace mirroring desktop BlueJ with a left tool rail, central Class Diagram + Object Bench, and docked right-hand `Editor` / `Terminal` / `Projects` pane.

---

## Using the App (Compile & Run Workflow)

1. Open the app — it initializes the `HelloBlueJ` project with `Calculator.java` (you can inspect or edit it in the **Editor** tab, or add classes with **+ Class** / **New Class...**).
2. Tap **Compile** in the top bar (or inside a class's action sheet). Once compilation succeeds, the diagonal hatch stripes clear from the class cards.
3. Tap a compiled class card (e.g., **`Calculator`**) to:
   - Run **`void main(String[] args)`** and view output in the **Terminal** tab, or
   - Choose **`new Calculator()`** to place an object instance on the **Object Bench**, then tap the red object pill to call its methods interactively.

---

## Project Structure

- [core-engine/](core-engine) — Pure Java 17 library module containing the ECJ/D8 build pipeline (`dev.bluej.android.compiler`), AST structure parser (`dev.bluej.android.parser`), `package.bluej`/ZIP project management (`dev.bluej.android.project`), and reflection runner engine (`dev.bluej.android.runner`).
- [app/](app) — Android Jetpack Compose application (`dev.bluej.android`) providing the adaptive UI, ViewModel state, isolated `:runner` Binder IPC service, bundled `SourceVersion` & stdlib stub asset extraction, and launcher icons.
- [docs/](docs) — Project context, rules, principles, [UI design contract](docs/design.md), implementation plans, and engineering lessons under `docs/learnings/`.
- [prototypes/bluej-android-ui/](prototypes/bluej-android-ui/index.html) — Approved mobile/tablet UI HTML prototype.
- [scripts/](scripts) — Test and verification helpers (`verify_gradle.py`, `run_junit.py`).

---

## Building & Testing

**Requirements:** JDK 17+ and Android SDK (platform `android-36`, `minSdk 26`).

```bash
# Run core-engine tests, Android unit/Compose tests (Robolectric), lint, and build the debug APK
python3 scripts/verify_gradle.py :core-engine:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

Or directly via Gradle (with `ANDROID_HOME` configured):

```bash
./gradlew :core-engine:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

---

## Attribution

- UI colours, card layout, scope highlighting palette, and launcher icons (`bluej-icon-512-embossed.png`, copyright Michael Kölling, GPLv2 with Classpath Exception) are based on [BlueJ](https://github.com/k-pet-group/BlueJ-Greenfoot).
