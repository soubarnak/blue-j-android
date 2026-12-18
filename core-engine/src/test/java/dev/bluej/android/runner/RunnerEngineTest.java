package dev.bluej.android.runner;

import dev.bluej.android.compiler.BuildPipeline;
import dev.bluej.android.compiler.CompileResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URI;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class RunnerEngineTest {

    @Test
    void test_ac13_instantiatesClassOntoObjectBenchWithCoercionAndInvokesInstanceMethod(@TempDir Path tempDir)
            throws Exception {
        Path classesDir = compileSources(tempDir, "Greeter.java", """
                public class Greeter {
                    private final String prefix;
                    private int count;
                    private final boolean excited;

                    public Greeter(String prefix, int count, boolean excited) {
                        this.prefix = prefix;
                        this.count = count;
                        this.excited = excited;
                    }

                    public String greet(String name, double multiplier) {
                        double total = count * multiplier;
                        String mark = excited ? "!" : ".";
                        return prefix + " " + name + " (" + total + ")" + mark;
                    }

                    public void increment(int delta) {
                        this.count += delta;
                    }

                    public int getCount() {
                        return count;
                    }
                }
                """);

        try (URLClassLoader classLoader = new URLClassLoader(new URL[]{classesDir.toUri().toURL()})) {
            Class<?> benchStoreClass = loadClass("dev.bluej.android.runner.ObjectBenchStore");
            Class<?> runnerEngineClass = loadClass("dev.bluej.android.runner.RunnerEngine");

            Object benchStore = newInstance(benchStoreClass);
            Object engine = newInstance(
                    runnerEngineClass,
                    new Class<?>[]{ClassLoader.class, benchStoreClass},
                    classLoader,
                    benchStore
            );

            Object ctorResult = invoke(
                    engine,
                    "instantiate",
                    new Class<?>[]{String.class, String.class, List.class},
                    "Greeter",
                    "greeter1",
                    List.of("Hello", "3", "true")
            );
            assertEquals(Boolean.TRUE, invoke(ctorResult, "success"), "Expected constructor invocation to succeed");
            assertEquals(1, invoke(benchStore, "size"), "Expected 1 instance on ObjectBenchStore");
            assertEquals(Boolean.TRUE, invoke(benchStore, "contains", new Class<?>[]{String.class}, "greeter1"));

            Object greetResult = invoke(
                    engine,
                    "invokeMethod",
                    new Class<?>[]{String.class, String.class, List.class},
                    "greeter1",
                    "greet",
                    List.of("BlueJ", "2.5")
            );
            assertEquals(Boolean.TRUE, invoke(greetResult, "success"), "Expected greet() to succeed");
            assertEquals("java.lang.String", invoke(greetResult, "returnType"));
            assertEquals("\"Hello BlueJ (7.5)!\"", invoke(greetResult, "formattedValue"));

            Object incResult = invoke(
                    engine,
                    "invokeMethod",
                    new Class<?>[]{String.class, String.class, List.class},
                    "greeter1",
                    "increment",
                    List.of("4")
            );
            assertEquals(Boolean.TRUE, invoke(incResult, "success"), "Expected increment() to succeed");
            assertEquals("void", invoke(incResult, "returnType"));

            Object countResult = invoke(
                    engine,
                    "invokeMethod",
                    new Class<?>[]{String.class, String.class, List.class},
                    "greeter1",
                    "getCount",
                    List.of()
            );
            assertEquals(Boolean.TRUE, invoke(countResult, "success"));
            assertEquals("int", invoke(countResult, "returnType"));
            assertEquals("7", invoke(countResult, "formattedValue"));
        }
    }

    @Test
    void test_ac14_executesMainCapturingStreamsLiveStdinMethodRecordsAndStackFrames(@TempDir Path tempDir)
            throws Exception {
        Path classesDir = compileSources(tempDir, "InteractiveApp.java", """
                import java.io.BufferedReader;
                import java.io.InputStreamReader;

                public class InteractiveApp {
                    public static void main(String[] args) throws Exception {
                        System.out.println("PROMPT:" + (args.length > 0 ? args[0] : "none"));
                        System.out.flush();
                        BufferedReader reader = new BufferedReader(new InputStreamReader(System.in));
                        String line = reader.readLine();
                        System.out.println("ECHO:" + line);
                        System.err.println("ERR:sample");
                        helperCrash();
                    }

                    private static void helperCrash() {
                        throw new IllegalStateException("boom");
                    }
                }
                """);

        PrintStream originalOut = System.out;
        PrintStream originalErr = System.err;
        InputStream originalIn = System.in;

        try (URLClassLoader classLoader = new URLClassLoader(new URL[]{classesDir.toUri().toURL()})) {
            Class<?> benchStoreClass = loadClass("dev.bluej.android.runner.ObjectBenchStore");
            Class<?> runnerEngineClass = loadClass("dev.bluej.android.runner.RunnerEngine");

            Object benchStore = newInstance(benchStoreClass);
            Object engine = newInstance(
                    runnerEngineClass,
                    new Class<?>[]{ClassLoader.class, benchStoreClass},
                    classLoader,
                    benchStore
            );

            List<Object> capturedEvents = new CopyOnWriteArrayList<>();
            CountDownLatch promptSeen = new CountDownLatch(1);
            Consumer<Object> listener = event -> {
                capturedEvents.add(event);
                String text = String.valueOf(invoke(event, "text"));
                if (text.contains("PROMPT:arg1")) {
                    promptSeen.countDown();
                }
            };

            ExecutorService executor = Executors.newSingleThreadExecutor();
            try {
                Future<Object> future = executor.submit(() -> invoke(
                        engine,
                        "runMain",
                        new Class<?>[]{String.class, String[].class, Consumer.class},
                        "InteractiveApp",
                        new String[]{"arg1"},
                        listener
                ));

                assertTrue(promptSeen.await(5, TimeUnit.SECONDS), "Expected stdout prompt before sending live stdin");
                invoke(engine, "writeStdinLine", new Class<?>[]{String.class}, "BlueJUser");

                Object result = future.get(5, TimeUnit.SECONDS);
                assertEquals(Boolean.FALSE, invoke(result, "success"), "Expected uncaught exception to mark result failed");
                String errorMessage = String.valueOf(invoke(result, "errorMessage"));
                assertTrue(errorMessage.contains("IllegalStateException") && errorMessage.contains("boom"),
                        "Expected exception details in errorMessage, got: " + errorMessage);

                assertTrue(hasEvent(capturedEvents, "METHOD_CALL", "InteractiveApp.main"),
                        "Expected METHOD_CALL record for InteractiveApp.main");
                assertTrue(hasEvent(capturedEvents, "STDOUT", "PROMPT:arg1"),
                        "Expected STDOUT event for prompt");
                assertTrue(hasEvent(capturedEvents, "STDIN_ECHO", "BlueJUser"),
                        "Expected STDIN_ECHO event for live stdin line");
                assertTrue(hasEvent(capturedEvents, "STDOUT", "ECHO:BlueJUser"),
                        "Expected STDOUT event for echoed input");
                assertTrue(hasEvent(capturedEvents, "STDERR", "ERR:sample"),
                        "Expected STDERR event");

                List<Object> stackEvents = capturedEvents.stream()
                        .filter(e -> "STACK_FRAME".equals(String.valueOf(invoke(e, "kind"))))
                        .toList();
                assertFalse(stackEvents.isEmpty(), "Expected clickable student STACK_FRAME events");

                boolean foundHelperFrame = stackEvents.stream().anyMatch(e -> {
                    Object frame = invoke(e, "stackFrame");
                    if (frame == null) {
                        return false;
                    }
                    String className = String.valueOf(invoke(frame, "className"));
                    String methodName = String.valueOf(invoke(frame, "methodName"));
                    String fileName = String.valueOf(invoke(frame, "fileName"));
                    int lineNumber = (Integer) invoke(frame, "lineNumber");
                    return "InteractiveApp".equals(className)
                            && "helperCrash".equals(methodName)
                            && "InteractiveApp.java".equals(fileName)
                            && lineNumber > 0;
                });
                assertTrue(foundHelperFrame, "Expected StackFrameRef pointing to InteractiveApp.helperCrash");
            } finally {
                executor.shutdownNow();
            }
        } finally {
            assertSame(originalOut, System.out, "System.out must be restored in finally");
            assertSame(originalErr, System.err, "System.err must be restored in finally");
            assertSame(originalIn, System.in, "System.in must be restored in finally");
        }
    }

    @Test
    void test_ac15_enforcesExecutionTimeoutAndClearsObjectBenchOnResetVm(@TempDir Path tempDir)
            throws Exception {
        Path classesDir = compileSources(tempDir, "LoopAndHold.java", """
                public class LoopAndHold {
                    public LoopAndHold() {}

                    public static void main(String[] args) {
                        while (!Thread.currentThread().isInterrupted()) {
                            // Busy loop until timeout/cancellation
                        }
                    }
                }
                """);

        try (URLClassLoader classLoader = new URLClassLoader(new URL[]{classesDir.toUri().toURL()})) {
            Class<?> benchStoreClass = loadClass("dev.bluej.android.runner.ObjectBenchStore");
            Class<?> runnerEngineClass = loadClass("dev.bluej.android.runner.RunnerEngine");

            Object benchStore = newInstance(benchStoreClass);
            Object engine = newInstance(
                    runnerEngineClass,
                    new Class<?>[]{ClassLoader.class, benchStoreClass, long.class},
                    classLoader,
                    benchStore,
                    200L
            );

            Object ctorResult = invoke(
                    engine,
                    "instantiate",
                    new Class<?>[]{String.class, String.class, List.class},
                    "LoopAndHold",
                    "holder1",
                    List.of()
            );
            assertEquals(Boolean.TRUE, invoke(ctorResult, "success"));
            assertEquals(1, invoke(benchStore, "size"));

            Object mainResult = invoke(
                    engine,
                    "runMain",
                    new Class<?>[]{String.class, String[].class, Consumer.class},
                    "LoopAndHold",
                    new String[0],
                    (Consumer<Object>) event -> {}
            );
            assertEquals(Boolean.FALSE, invoke(mainResult, "success"), "Expected infinite loop to fail on timeout");
            String errorMessage = String.valueOf(invoke(mainResult, "errorMessage")).toLowerCase();
            assertTrue(errorMessage.contains("timed out") || errorMessage.contains("timeout"),
                    "Expected timeout error message, got: " + errorMessage);

            invoke(engine, "resetVm");
            assertEquals(0, invoke(benchStore, "size"), "Expected ObjectBenchStore to be cleared on resetVm()");
            assertEquals(Boolean.FALSE, invoke(benchStore, "contains", new Class<?>[]{String.class}, "holder1"));
        }
    }

    @Test
    void test_ac15_cancelsActiveExecutionAndClearsObjectBenchOnResetVm(@TempDir Path tempDir)
            throws Exception {
        Path classesDir = compileSources(tempDir, "ActiveWaiter.java", """
                public class ActiveWaiter {
                    public ActiveWaiter() {}

                    public String blockUntilInterrupted() {
                        System.out.println("METHOD_STARTED");
                        System.out.flush();
                        while (!Thread.currentThread().isInterrupted()) {
                            try {
                                Thread.sleep(25);
                            } catch (InterruptedException e) {
                                Thread.currentThread().interrupt();
                                return "interrupted";
                            }
                        }
                        return "done";
                    }

                    public static void main(String[] args) {
                        System.out.println("MAIN_STARTED");
                        System.out.flush();
                        while (!Thread.currentThread().isInterrupted()) {
                            try {
                                Thread.sleep(25);
                            } catch (InterruptedException e) {
                                Thread.currentThread().interrupt();
                                return;
                            }
                        }
                    }
                }
                """);

        try (URLClassLoader classLoader = new URLClassLoader(new URL[]{classesDir.toUri().toURL()})) {
            Class<?> benchStoreClass = loadClass("dev.bluej.android.runner.ObjectBenchStore");
            Class<?> runnerEngineClass = loadClass("dev.bluej.android.runner.RunnerEngine");

            Object benchStore = newInstance(benchStoreClass);
            Object engine = newInstance(
                    runnerEngineClass,
                    new Class<?>[]{ClassLoader.class, benchStoreClass, long.class},
                    classLoader,
                    benchStore,
                    10_000L
            );

            Object ctorResult = invoke(
                    engine,
                    "instantiate",
                    new Class<?>[]{String.class, String.class, List.class},
                    "ActiveWaiter",
                    "waiter1",
                    List.of()
            );
            assertEquals(Boolean.TRUE, invoke(ctorResult, "success"));
            assertEquals(1, invoke(benchStore, "size"));

            CountDownLatch mainStarted = new CountDownLatch(1);
            Consumer<Object> listener = event -> {
                if (String.valueOf(invoke(event, "text")).contains("MAIN_STARTED")) {
                    mainStarted.countDown();
                }
            };

            ExecutorService executor = Executors.newSingleThreadExecutor();
            try {
                Future<Object> mainFuture = executor.submit(() -> invoke(
                        engine,
                        "runMain",
                        new Class<?>[]{String.class, String[].class, Consumer.class},
                        "ActiveWaiter",
                        new String[0],
                        listener
                ));

                assertTrue(mainStarted.await(5, TimeUnit.SECONDS), "Expected main() to start before resetVm()");
                invoke(engine, "resetVm");

                Object mainResult = mainFuture.get(5, TimeUnit.SECONDS);
                assertEquals(Boolean.FALSE, invoke(mainResult, "success"),
                        "Expected cancelled main() to return failed InvocationResult");
                String mainError = String.valueOf(invoke(mainResult, "errorMessage")).toLowerCase();
                assertTrue(mainError.contains("cancel"),
                        "Expected cancellation error message, got: " + mainError);
                assertEquals(0, invoke(benchStore, "size"), "Expected ObjectBenchStore to be cleared on resetVm()");
            } finally {
                executor.shutdownNow();
            }
        }
    }

    @Test
    void test_ac15_rejectsNonPositiveTimeoutMillis(@TempDir Path tempDir) throws Exception {
        try (URLClassLoader classLoader = new URLClassLoader(new URL[]{tempDir.toUri().toURL()})) {
            Class<?> benchStoreClass = loadClass("dev.bluej.android.runner.ObjectBenchStore");
            Class<?> runnerEngineClass = loadClass("dev.bluej.android.runner.RunnerEngine");
            Object benchStore = newInstance(benchStoreClass);

            assertThrows(IllegalArgumentException.class, () -> newInstance(
                    runnerEngineClass,
                    new Class<?>[]{ClassLoader.class, benchStoreClass, long.class},
                    classLoader,
                    benchStore,
                    0L
            ));
            assertThrows(IllegalArgumentException.class, () -> newInstance(
                    runnerEngineClass,
                    new Class<?>[]{ClassLoader.class, benchStoreClass, long.class},
                    classLoader,
                    benchStore,
                    -100L
            ));
        }
    }

    private static boolean hasEvent(List<Object> events, String expectedKind, String expectedSubstring) {
        return events.stream().anyMatch(event ->
                expectedKind.equals(String.valueOf(invoke(event, "kind")))
                        && String.valueOf(invoke(event, "text")).contains(expectedSubstring)
        );
    }

    private static Path compileSources(Path tempDir, String fileName, String source) throws IOException {
        Path srcDir = tempDir.resolve("src");
        Path classesDir = tempDir.resolve("classes");
        Files.createDirectories(srcDir);
        Files.createDirectories(classesDir);

        Path sourceFile = srcDir.resolve(fileName);
        Files.writeString(sourceFile, source, StandardCharsets.UTF_8);

        Path bootclasspathJar = createBootclasspathJar(tempDir.resolve("bootclasspath.jar"));
        BuildPipeline pipeline = new BuildPipeline();
        CompileResult result = pipeline.compile(List.of(sourceFile), classesDir, bootclasspathJar, List.of());
        assertTrue(result.success(), "Expected fixture compilation to succeed: " + result.diagnostics());
        return classesDir;
    }

    private static Path createBootclasspathJar(Path targetJar) throws IOException {
        Path javaBaseRoot = FileSystems.getFileSystem(URI.create("jrt:/")).getPath("/modules/java.base");
        assertTrue(Files.exists(javaBaseRoot), "Expected jrt:/modules/java.base to exist");

        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(targetJar));
             Stream<Path> paths = Files.walk(javaBaseRoot)) {
            List<Path> classFiles = paths
                    .filter(Files::isRegularFile)
                    .filter(p -> p.toString().endsWith(".class"))
                    .toList();
            for (Path classFile : classFiles) {
                String entryName = javaBaseRoot.relativize(classFile).toString().replace('\\', '/');
                out.putNextEntry(new ZipEntry(entryName));
                Files.copy(classFile, out);
                out.closeEntry();
            }
        }
        return targetJar;
    }

    private static Class<?> loadClass(String fqcn) {
        try {
            return Class.forName(fqcn);
        } catch (ClassNotFoundException e) {
            return fail("Missing implementation class: " + fqcn, e);
        }
    }

    private static Object newInstance(Class<?> type) {
        return newInstance(type, new Class<?>[0]);
    }

    private static Object newInstance(Class<?> type, Class<?>[] paramTypes, Object... args) {
        try {
            Constructor<?> ctor = type.getConstructor(paramTypes);
            return ctor.newInstance(args);
        } catch (InvocationTargetException e) {
            throw unwrap(e);
        } catch (ReflectiveOperationException e) {
            return fail("Failed to instantiate " + type.getName(), e);
        }
    }

    private static Object invoke(Object target, String methodName) {
        return invoke(target, methodName, new Class<?>[0]);
    }

    private static Object invoke(Object target, String methodName, Class<?>[] paramTypes, Object... args) {
        assertNotNull(target, "Target must not be null when invoking " + methodName);
        try {
            Method method = target.getClass().getMethod(methodName, paramTypes);
            return method.invoke(target, args);
        } catch (InvocationTargetException e) {
            throw unwrap(e);
        } catch (ReflectiveOperationException e) {
            return fail("Failed to invoke " + target.getClass().getName() + "." + methodName, e);
        }
    }

    private static RuntimeException unwrap(InvocationTargetException e) {
        Throwable cause = e.getCause();
        if (cause instanceof RuntimeException runtime) {
            return runtime;
        }
        if (cause instanceof Error err) {
            throw err;
        }
        return new RuntimeException(cause);
    }
}
