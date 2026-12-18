package dev.bluej.android.compiler;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class BuildPipelineTest {

    @Test
    void test_ac10_compilesValidMultiFileJava17SourcesWithZeroDiagnosticsAndNoJavaxTools(@TempDir Path tempDir)
            throws IOException {
        Class<?> pipelineClass = loadClass("dev.bluej.android.compiler.BuildPipeline");
        Object pipeline = newInstance(pipelineClass);

        Path srcDir = tempDir.resolve("src");
        Path classesDir = tempDir.resolve("classes");
        Files.createDirectories(srcDir);
        Files.createDirectories(classesDir);

        Path bootclasspathJar = createBootclasspathJar(tempDir.resolve("bootclasspath.jar"));

        Path modelFile = srcDir.resolve("Greeting.java");
        Files.writeString(modelFile, """
                public record Greeting(String target) {
                    public String format() {
                        return \"\"\"
                                Hello, %s!
                                \"\"\".formatted(target).strip();
                    }
                }
                """, StandardCharsets.UTF_8);

        Path mainFile = srcDir.resolve("Main.java");
        Files.writeString(mainFile, """
                public class Main {
                    public String run(int code) {
                        var greeting = new Greeting("BlueJ");
                        return switch (code) {
                            case 1 -> greeting.format();
                            default -> "unknown";
                        };
                    }
                }
                """, StandardCharsets.UTF_8);

        Object result = invoke(
                pipeline,
                "compile",
                new Class<?>[]{List.class, Path.class, Path.class, List.class},
                List.of(modelFile, mainFile),
                classesDir,
                bootclasspathJar,
                List.of()
        );

        assertEquals(Boolean.TRUE, invoke(result, "success"), "Expected compilation to succeed");
        List<?> diagnostics = (List<?>) invoke(result, "diagnostics");
        assertTrue(diagnostics.isEmpty(), "Expected zero diagnostics, got: " + diagnostics);

        List<?> classFiles = (List<?>) invoke(result, "classFiles");
        assertFalse(classFiles.isEmpty(), "Expected generated .class files");
        assertTrue(Files.exists(classesDir.resolve("Greeting.class")), "Expected Greeting.class");
        assertTrue(Files.exists(classesDir.resolve("Main.class")), "Expected Main.class");

        Path ecjSource = Path.of("src/main/java/dev/bluej/android/compiler/EcjJavaCompiler.java");
        assertTrue(Files.exists(ecjSource), "Expected EcjJavaCompiler.java to exist");
        String ecjCode = Files.readString(ecjSource, StandardCharsets.UTF_8);
        assertFalse(ecjCode.contains("javax.tools"), "EcjJavaCompiler must not use javax.tools");
    }

    @Test
    void test_ac11_returnsStructuredDiagnosticsOnSyntaxAndTypeErrors(@TempDir Path tempDir)
            throws IOException {
        Class<?> pipelineClass = loadClass("dev.bluej.android.compiler.BuildPipeline");
        Object pipeline = newInstance(pipelineClass);

        Path srcDir = tempDir.resolve("src");
        Path classesDir = tempDir.resolve("classes");
        Files.createDirectories(srcDir);
        Files.createDirectories(classesDir);

        Path bootclasspathJar = createBootclasspathJar(tempDir.resolve("bootclasspath.jar"));

        Path brokenFile = srcDir.resolve("Broken.java");
        Files.writeString(brokenFile, String.join("\n",
                "public class Broken {",
                "    public void test() {",
                "        int number = \"not-an-int\";",
                "    }",
                "}"
        ), StandardCharsets.UTF_8);

        Object result = invoke(
                pipeline,
                "compile",
                new Class<?>[]{List.class, Path.class, Path.class, List.class},
                List.of(brokenFile),
                classesDir,
                bootclasspathJar,
                List.of()
        );

        assertEquals(Boolean.FALSE, invoke(result, "success"), "Expected compilation to fail");
        List<?> diagnostics = (List<?>) invoke(result, "diagnostics");
        assertFalse(diagnostics.isEmpty(), "Expected at least one diagnostic");

        Object firstDiag = diagnostics.get(0);
        String filePath = String.valueOf(invoke(firstDiag, "filePath"));
        int line = (Integer) invoke(firstDiag, "line");
        int column = (Integer) invoke(firstDiag, "column");
        String message = (String) invoke(firstDiag, "message");

        assertTrue(filePath.endsWith("Broken.java"), "Expected diagnostic filePath to end with Broken.java, got: " + filePath);
        assertEquals(3, line, "Expected 1-based line number 3");
        assertTrue(column > 0, "Expected positive 1-based column number, got: " + column);
        assertNotNull(message);
        assertFalse(message.isBlank(), "Expected non-blank diagnostic message");
    }

    @Test
    void test_ac12_d8DexConverterProducesValidClassesDexFromCompiledClasses(@TempDir Path tempDir)
            throws IOException {
        Class<?> pipelineClass = loadClass("dev.bluej.android.compiler.BuildPipeline");
        Class<?> converterClass = loadClass("dev.bluej.android.compiler.D8DexConverter");
        Object pipeline = newInstance(pipelineClass);
        Object converter = newInstance(converterClass);

        Path srcDir = tempDir.resolve("src");
        Path classesDir = tempDir.resolve("classes");
        Files.createDirectories(srcDir);
        Files.createDirectories(classesDir);

        Path bootclasspathJar = createBootclasspathJar(tempDir.resolve("bootclasspath.jar"));

        Path sourceFile = srcDir.resolve("Adder.java");
        Files.writeString(sourceFile, """
                public class Adder {
                    public int add(int a, int b) {
                        return a + b;
                    }
                }
                """, StandardCharsets.UTF_8);

        Object compileResult = invoke(
                pipeline,
                "compile",
                new Class<?>[]{List.class, Path.class, Path.class, List.class},
                List.of(sourceFile),
                classesDir,
                bootclasspathJar,
                List.of()
        );
        assertEquals(Boolean.TRUE, invoke(compileResult, "success"), "Expected compilation to succeed");

        @SuppressWarnings("unchecked")
        List<Path> classFiles = (List<Path>) invoke(compileResult, "classFiles");
        assertFalse(classFiles.isEmpty(), "Expected compiled .class files");

        byte[] dexBytes = (byte[]) invoke(
                converter,
                "convert",
                new Class<?>[]{List.class, Path.class},
                classFiles,
                bootclasspathJar
        );

        assertNotNull(dexBytes, "Expected non-null classes.dex byte array");
        assertTrue(dexBytes.length > 8, "Expected non-empty classes.dex bytes");
        byte[] magic = new byte[]{dexBytes[0], dexBytes[1], dexBytes[2], dexBytes[3]};
        assertArrayEquals(new byte[]{'d', 'e', 'x', '\n'}, magic, "Expected dex\\n magic header");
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

    private static Object newInstance(Class<?> type, Class<?>... paramTypes) {
        try {
            Constructor<?> ctor = type.getConstructor(paramTypes);
            return ctor.newInstance();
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
