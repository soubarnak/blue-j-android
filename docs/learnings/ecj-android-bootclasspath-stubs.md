# ECJ Java 17 bootclasspath stubs on Android and Linux JDKs

- applies: app/build.gradle.kts, core-engine/src/main/java/dev/bluej/android/compiler/**, core-engine/src/test/java/dev/bluej/android/compiler/**
- status: active
- updated: 2026-12-18
- retire when: ECJ is replaced or Android SDK android.jar ships Java 17 invokedynamic bootstrap classes

## Root cause
Android's `android-36/android.jar` omits Java 17 `invokedynamic` bootstrap classes (`java.lang.invoke.StringConcatFactory`, `LambdaMetafactory`, `java.lang.runtime.ObjectMethods`, `java.lang.Record`) because D8 desugars them at DEX time, yet standalone ECJ at `-17` requires them on the bootclasspath to compile string concatenation, lambdas, and records. Separately, Void Linux OpenJDK builds omit `$JAVA_HOME/jmods/java.base.jmod`, so tests must read stdlib `.class` files from `jrt:/modules/java.base` rather than `jmods/`.

## Evidence
- Plan 10 Final Review (`5096675`) blocked because compiling starter `Calculator.java` (`"2 + 3 = " + calc.add(2, 3)`) against `java-stdlib-stubs.jar` failed with `The type java.lang.invoke.StringConcatFactory cannot be resolved`.
- Ticket `10-T4` (`10-T4-a1`) failed in `BuildPipelineTest.createBootclasspathJar` with `Expected java.base.jmod at /usr/lib/jvm/openjdk17/jmods/java.base.jmod`, and ECJ `3.41.0` rejected `-bootclasspath` at compliance level `-17` (requiring `Main.handleBootclasspath` override instead).

## Fix
- In `app/build.gradle.kts`, added `extractJrtBootstrapStubs` to extract `StringConcatFactory`, `StringConcatException`, `LambdaMetafactory`, `LambdaConversionException`, `ObjectMethods`, and `Record` from `jrt:/modules/java.base` into `java-stdlib-stubs.jar` alongside `android.jar`'s `java/**` and `javax/**` (`DuplicatesStrategy.EXCLUDE`).
- Overrode `Main.handleBootclasspath` in `EcjJavaCompiler.java` and updated `BuildPipelineTest` to read from `FileSystems.getFileSystem(URI.create("jrt:/")).getPath("/modules/java.base")`.

## Prevention
- `app/src/test/java/dev/bluej/android/IntegrationFixesTest.kt` (`test_ac1_java17StringConcatLambdaAndRecordCompileAndDexWithStdlibStubs`) compiles string concatenation, a lambda, and a record against the generated `java-stdlib-stubs.jar` and converts the result to DEX on every `:app:testDebugUnitTest` run.
