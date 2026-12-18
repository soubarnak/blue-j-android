# BlueJ Android

**BlueJ Android** lets you write, test, and run **Java programs right on your Android phone or tablet** — no laptop or internet needed!

If you are learning Java in school or just want to try coding on your own, this app gives you the same colorful boxes and object buttons as desktop [BlueJ](https://www.bluej.org/), made to fit your phone screen.

---

## How to Get the App on Your Phone

1. Go to the [Releases page](https://github.com/soubarnak/blue-j-android/releases/tag/v1.0) and tap **`bluej-android-v1.0.apk`** to download it.
2. Open the downloaded file on your Android phone or tablet (Android 8.0 or newer).
3. If your phone asks permission to install apps from your browser or Files app, tap **Allow**, then tap **Install**.

---

## What You Can Do Inside the App

- **See your classes as boxes (`Diagram`):** Each Java file shows up as a tan box (just like cards on a board) with arrows showing how they connect.
- **Write code (`Editor`):** Edit your Java code with helpful colors for different code blocks, plus a quick-tap button bar (`{ } ( ) ; . " =`) so typing symbols on a phone keyboard is easy.
- **Check your code (`Compile`):** The app checks your code for spelling or grammar mistakes and gets it ready to run — all offline on your phone.
- **Play with objects (`Object Bench`):** Create objects from your classes (appearing as red pills at the bottom) and call their methods one by one to see what answers they give back.
- **See what your program prints (`Terminal`):** Watch text printed by `System.out.println(...)` and even type input back to your program.
- **Save & share (`Projects`):** Keep multiple Java projects on your phone, or export and import them as `.zip` files.

---

## Step-by-Step: Run Your First Program!

When you open **BlueJ Android** for the first time, a starter project called **`HelloBlueJ`** with a **`Calculator`** class is already waiting for you:

1. **Check the code:** Tap **Compile** at the top of the screen.
   - Wait a second until the diagonal stripes on the **`Calculator`** box disappear. (Stripes mean *"not checked yet"* or *"needs fixing"*!)
2. **Run the whole program:**
   - Tap the **`Calculator`** box.
   - Tap **`void main(String[] args)`**.
   - Tap the **Terminal** tab at the bottom to see it print `2 + 3 = 5`!
3. **Or try creating an Object (the BlueJ way!):**
   - Tap the **`Calculator`** box.
   - Tap **`new Calculator()`**, then tap **Ok**.
   - A red pill named **`calculator1`** appears in the **Object Bench** at the bottom.
   - Tap that red **`calculator1`** pill, choose **`int add(int, int)`**, type two numbers like `4` and `7`, and tap **Call** — the app pops up the answer `11`!

> **Tip:** Whenever you change code in the **Editor**, tap **Compile** again before running it. If a program ever gets stuck, tap **`↻`** at the top right (or **STOP** in the Terminal) to reset it.

---

## For Developers: Project Layout & Building from Source

<details>
<summary>Click here for module architecture and Gradle build commands</summary>

- [core-engine/](core-engine) — Pure Java 17 library (`dev.bluej.android.*`) handling ECJ (`3.41.0`) compilation, Android D8 (`8.9.35`) DEX conversion, AST diagram parsing (`JavaStructureParser`), `package.bluej`/`.zip` storage, and the reflection runner (`RunnerEngine`).
- [app/](app) — Android Jetpack Compose app (`dev.bluej.android`, `minSdk 26`, `targetSdk 36`) with adaptive phone (`< 600dp`) and tablet (`>= 600dp`) UIs, Binder IPC to `IsolatedRunnerService` (`:runner` process), bundled `javax.lang.model.SourceVersion`, `java-stdlib-stubs.jar` asset packaging, and BlueJ launcher icons.
- [docs/](docs) — Context, rules, principles, [UI design contract](docs/design.md), plans, and engineering lessons (`docs/learnings/`).
- [prototypes/bluej-android-ui/](prototypes/bluej-android-ui/index.html) — Approved mobile/tablet UI prototype.
- [scripts/](scripts) — Gradle and JUnit verification helpers (`verify_gradle.py`, `run_junit.py`).

### Build & Test (Requires JDK 17+ and Android SDK 36)

```bash
python3 scripts/verify_gradle.py :core-engine:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

Output APK: `app/build/outputs/apk/debug/app-debug.apk`.

</details>

---

## Credits

UI colors, card styles, scope highlighting palette, and launcher icons (`bluej-icon-512-embossed.png`, copyright Michael Kölling, GPLv2 with Classpath Exception) are based on [BlueJ](https://github.com/k-pet-group/BlueJ-Greenfoot).
