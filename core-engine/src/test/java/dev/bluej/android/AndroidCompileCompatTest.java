package dev.bluej.android;

import dev.bluej.android.compiler.CompileResult;
import dev.bluej.android.compiler.EcjJavaCompiler;
import dev.bluej.android.runner.InvocationResult;
import dev.bluej.android.runner.ObjectBenchStore;
import dev.bluej.android.runner.RunnerEngine;
import dev.bluej.android.runner.TerminalEvent;
import org.eclipse.jdt.internal.compiler.util.Util;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AndroidCompileCompatTest {

    @Test
    void test_ac1_sourceVersionBundledAndEcjCompilesWhenJavaHomeMissing(@TempDir Path tempDir) throws IOException {
        Path repoRoot = locateRepoRoot();
        Path sourceVersionFile = repoRoot.resolve("app/src/main/java/javax/lang/model/SourceVersion.java");
        assertTrue(
                Files.isRegularFile(sourceVersionFile),
                "Expected bundled SourceVersion.java at " + sourceVersionFile
        );
        String sourceVersionText = new String(Files.readAllBytes(sourceVersionFile), StandardCharsets.UTF_8);
        assertTrue(sourceVersionText.contains("enum SourceVersion"), "SourceVersion.java must declare enum SourceVersion");
        for (int ver = 12; ver <= 21; ver++) {
            assertTrue(
                    sourceVersionText.contains("RELEASE_" + ver),
                    "SourceVersion.java must define RELEASE_" + ver
            );
        }
        assertTrue(sourceVersionText.contains("latest()"), "SourceVersion.java must define latest()");
        assertTrue(sourceVersionText.contains("latestSupported()"), "SourceVersion.java must define latestSupported()");

        Path srcDir = tempDir.resolve("src");
        Path outDir = tempDir.resolve("out");
        Files.createDirectories(srcDir);
        Files.createDirectories(outDir);
        Path bootclasspathJar = createBootclasspathJar(tempDir.resolve("bootclasspath.jar"));

        Path javaFile = srcDir.resolve("HelloCompat.java");
        Files.write(
                javaFile,
                """
                public class HelloCompat {
                    public String greet() {
                        return "hello-compat";
                    }
                }
                """.getBytes(StandardCharsets.UTF_8)
        );

        String originalJavaHome = System.getProperty("java.home");
        try {
            System.setProperty("java.home", tempDir.resolve("nonexistent-java-home").toAbsolutePath().toString());
            assertNull(Util.getJavaHome(), "Util.getJavaHome() should return null for nonexistent java.home");

            EcjJavaCompiler compiler = new EcjJavaCompiler();
            CompileResult result = compiler.compile(List.of(javaFile), outDir, bootclasspathJar, List.of());
            assertTrue(result.success(), "EcjJavaCompiler.compile() must succeed even when java.home is nonexistent: " + result.diagnostics());
            assertTrue(result.diagnostics().isEmpty(), "Expected no diagnostics, got: " + result.diagnostics());
            assertFalse(result.classFiles().isEmpty(), "Expected compiled .class files");
        } finally {
            if (originalJavaHome != null) {
                System.setProperty("java.home", originalJavaHome);
            } else {
                System.clearProperty("java.home");
            }
        }
    }

    @Test
    void test_ac2_runnerEngineUsesApi26SafeCallsAndPreservesStreamBehavior(@TempDir Path tempDir) throws Exception {
        Path repoRoot = locateRepoRoot();
        Path runnerEngineFile = repoRoot.resolve("core-engine/src/main/java/dev/bluej/android/runner/RunnerEngine.java");
        String runnerSource = new String(Files.readAllBytes(runnerEngineFile), StandardCharsets.UTF_8);

        assertFalse(
                runnerSource.contains("new PrintStream(outBuffer, true, StandardCharsets.UTF_8)")
                        || runnerSource.contains("new PrintStream(errBuffer, true, StandardCharsets.UTF_8)"),
                "RunnerEngine.java must not use API 33+ PrintStream(OutputStream, boolean, Charset)"
        );
        assertFalse(
                runnerSource.contains(".toString(StandardCharsets."),
                "RunnerEngine.java must not use API 33+ ByteArrayOutputStream.toString(Charset)"
        );
        assertFalse(
                runnerSource.contains("Objects.checkFromIndexSize("),
                "RunnerEngine.java must not use API 30+ Objects.checkFromIndexSize"
        );

        Path srcDir = tempDir.resolve("src");
        Path outDir = tempDir.resolve("out");
        Files.createDirectories(srcDir);
        Files.createDirectories(outDir);
        Path bootclasspathJar = createBootclasspathJar(tempDir.resolve("bootclasspath.jar"));

        Path javaFile = srcDir.resolve("StreamGreeter.java");
        Files.write(
                javaFile,
                """
                import java.io.BufferedReader;
                import java.io.InputStreamReader;

                public class StreamGreeter {
                    private final String prefix;

                    public StreamGreeter(String prefix) {
                        this.prefix = prefix;
                    }

                    public String format(String target) {
                        return prefix + ":" + target;
                    }

                    public static void main(String[] args) throws Exception {
                        System.out.println("PROMPT");
                        BufferedReader reader = new BufferedReader(new InputStreamReader(System.in));
                        String line = reader.readLine();
                        System.out.println("OUT:" + line);
                        System.err.println("ERR:" + (args.length > 0 ? args[0] : "none"));
                    }
                }
                """.getBytes(StandardCharsets.UTF_8)
        );

        CompileResult compileResult = new EcjJavaCompiler().compile(List.of(javaFile), outDir, bootclasspathJar, List.of());
        assertTrue(compileResult.success(), "StreamGreeter compilation failed: " + compileResult.diagnostics());

        try (URLClassLoader loader = new URLClassLoader(new URL[]{outDir.toUri().toURL()}, getClass().getClassLoader())) {
            RunnerEngine engine = new RunnerEngine(loader, new ObjectBenchStore());

            InvocationResult instResult = engine.instantiate("StreamGreeter", "g1", List.of("hi"));
            assertTrue(instResult.success(), "instantiate should succeed: " + instResult.errorMessage());

            InvocationResult invokeResult = engine.invokeMethod("g1", "format", List.of("world"));
            assertTrue(invokeResult.success(), "invokeMethod should succeed: " + invokeResult.errorMessage());
            assertEquals("\"hi:world\"", invokeResult.formattedValue());

            List<TerminalEvent> events = new ArrayList<>();
            InvocationResult mainResult = engine.runMain("StreamGreeter", new String[]{"arg1"}, event -> {
                events.add(event);
                if (event.kind() == TerminalEvent.Kind.STDOUT && "PROMPT".equals(event.text())) {
                    engine.writeStdinLine("alice");
                }
            });
            assertTrue(mainResult.success(), "runMain should succeed: " + mainResult.errorMessage());

            assertTrue(
                    events.stream().anyMatch(e -> e.kind() == TerminalEvent.Kind.STDOUT && "OUT:alice".equals(e.text())),
                    "Expected STDOUT event 'OUT:alice', got: " + events
            );
            assertTrue(
                    events.stream().anyMatch(e -> e.kind() == TerminalEvent.Kind.STDERR && "ERR:arg1".equals(e.text())),
                    "Expected STDERR event 'ERR:arg1', got: " + events
            );
        }
    }

    private static Path locateRepoRoot() {
        Path current = Path.of("").toAbsolutePath();
        while (current != null) {
            if (Files.isRegularFile(current.resolve("settings.gradle.kts"))
                    && Files.isDirectory(current.resolve("core-engine"))
                    && Files.isDirectory(current.resolve("app"))) {
                return current;
            }
            current = current.getParent();
        }
        return Path.of("").toAbsolutePath();
    }

    private static Path createBootclasspathJar(Path outputJar) throws IOException {
        var jrtFs = FileSystems.getFileSystem(URI.create("jrt:/"));
        Path javaBase = jrtFs.getPath("/modules/java.base");
        try (Stream<Path> walk = Files.walk(javaBase);
             ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(outputJar))) {
            List<Path> classFiles = walk
                    .filter(Files::isRegularFile)
                    .filter(p -> p.toString().endsWith(".class"))
                    .filter(p -> {
                        String rel = javaBase.relativize(p).toString();
                        return rel.startsWith("java/") || rel.startsWith("javax/");
                    })
                    .collect(Collectors.toList());
            for (Path classFile : classFiles) {
                String entryName = javaBase.relativize(classFile).toString().replace('\\', '/');
                zos.putNextEntry(new ZipEntry(entryName));
                zos.write(Files.readAllBytes(classFile));
                zos.closeEntry();
            }
        }
        return outputJar;
    }
}
