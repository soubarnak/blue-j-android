package dev.bluej.android;

import dev.bluej.android.compiler.CompileDiagnostic;
import dev.bluej.android.compiler.CompileResult;
import dev.bluej.android.compiler.EcjJavaCompiler;
import dev.bluej.android.parser.ClassMetadata;
import dev.bluej.android.parser.JavaStructureParser;
import dev.bluej.android.project.BlueJProject;
import dev.bluej.android.project.ProjectRepository;
import dev.bluej.android.project.ProjectZipCodec;
import org.eclipse.jdt.internal.compiler.batch.Main;
import org.eclipse.jdt.internal.compiler.impl.CompilerOptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AndroidCompatibilityTest {

    @Test
    void test_ac1_javaStructureParserClearsRequestedSourceVersionAndParsesJava17() throws Exception {
        JavaStructureParser parser = new JavaStructureParser();
        Field optionsField = JavaStructureParser.class.getDeclaredField("compilerOptions");
        optionsField.setAccessible(true);
        CompilerOptions options = (CompilerOptions) optionsField.get(parser);
        assertNotNull(options, "JavaStructureParser.compilerOptions must not be null");
        assertTrue(
                options.requestedSourceVersion == null || options.requestedSourceVersion.isBlank(),
                "JavaStructureParser must clear CompilerOptions.requestedSourceVersion so ECJ skips Runtime$Version, but was: "
                        + options.requestedSourceVersion
        );

        String java17Source = """
                import java.util.function.IntUnaryOperator;

                public class Java17Sample {
                    public record Point(int x, int y) {}

                    public String format(Point p) {
                        IntUnaryOperator doubler = n -> n * 2;
                        return "pt=" + p.x() + "," + doubler.applyAsInt(p.y());
                    }
                }
                """;
        List<ClassMetadata> parsed = parser.parse(java17Source);
        assertEquals(1, parsed.size());
        assertEquals("Java17Sample", parsed.get(0).name());
    }

    @Test
    void test_ac1_ecjJavaCompilerClearsRequestedSourceVersionAndCompilesJava17(@TempDir Path tempDir)
            throws Exception {
        Method createBatchMain = null;
        for (Method m : EcjJavaCompiler.class.getDeclaredMethods()) {
            if ("createBatchMain".equals(m.getName())) {
                createBatchMain = m;
                break;
            }
        }
        assertNotNull(
                createBatchMain,
                "EcjJavaCompiler must declare package-private createBatchMain(...) factory to clear requestedSourceVersion"
        );

        createBatchMain.setAccessible(true);
        EcjJavaCompiler compiler = new EcjJavaCompiler();
        Path bootclasspathJar = createBootclasspathJar(tempDir.resolve("bootclasspath.jar"));

        StringWriter stdout = new StringWriter();
        StringWriter stderr = new StringWriter();
        PrintWriter out = new PrintWriter(stdout);
        PrintWriter err = new PrintWriter(stderr);
        List<CompileDiagnostic> diagnostics = new ArrayList<>();

        Class<?>[] paramTypes = createBatchMain.getParameterTypes();
        Object[] args = new Object[paramTypes.length];
        int writerIdx = 0;
        for (int i = 0; i < paramTypes.length; i++) {
            Class<?> pt = paramTypes[i];
            if (PrintWriter.class.isAssignableFrom(pt)) {
                args[i] = (writerIdx++ == 0) ? out : err;
            } else if (String.class.equals(pt)) {
                args[i] = bootclasspathJar.toAbsolutePath().toString();
            } else if (Path.class.isAssignableFrom(pt)) {
                args[i] = bootclasspathJar;
            } else if (List.class.isAssignableFrom(pt)) {
                args[i] = diagnostics;
            } else if (boolean.class.equals(pt) || Boolean.class.equals(pt)) {
                args[i] = Boolean.FALSE;
            }
        }

        Object mainObj = java.lang.reflect.Modifier.isStatic(createBatchMain.getModifiers())
                ? createBatchMain.invoke(null, args)
                : createBatchMain.invoke(compiler, args);
        assertTrue(mainObj instanceof Main, "createBatchMain must return an ECJ Main instance");
        Main batchMain = (Main) mainObj;

        Path srcDir = tempDir.resolve("src");
        Path outDir = tempDir.resolve("out");
        Files.createDirectories(srcDir);
        Files.createDirectories(outDir);
        Path javaFile = srcDir.resolve("Java17Features.java");
        Files.write(
                javaFile,
                """
                import java.util.function.IntUnaryOperator;

                public class Java17Features {
                    public record Point(int x, int y) {}

                    public String describe(Point p) {
                        IntUnaryOperator doubler = n -> n * 2;
                        return "pt=" + p.x() + "," + doubler.applyAsInt(p.y());
                    }
                }
                """.getBytes(StandardCharsets.UTF_8)
        );

        batchMain.configure(new String[]{
                "-17", "-proc:none", "-nowarn", "-encoding", "UTF-8",
                "-d", outDir.toAbsolutePath().toString(),
                javaFile.toAbsolutePath().toString()
        });
        batchMain.compilerOptions = new CompilerOptions(
                Map.of(CompilerOptions.OPTION_Source, CompilerOptions.VERSION_17)
        );
        batchMain.getHandlingPolicy();

        assertNotNull(batchMain.compilerOptions, "ECJ Main.compilerOptions must not be null");
        assertTrue(
                batchMain.compilerOptions.requestedSourceVersion == null
                        || batchMain.compilerOptions.requestedSourceVersion.isBlank(),
                "EcjJavaCompiler Main.getHandlingPolicy() must clear compilerOptions.requestedSourceVersion, but was: "
                        + batchMain.compilerOptions.requestedSourceVersion
        );

        CompileResult result = compiler.compile(List.of(javaFile), outDir, bootclasspathJar, List.of());
        assertTrue(result.success(), "Java 17 compilation should succeed");
        assertEquals(0, result.diagnostics().size());
        assertFalse(result.classFiles().isEmpty());
    }

    @Test
    void test_ac2_noApi34StdlibCallsInCoreEngineAndAppSources(@TempDir Path tempDir) throws IOException {
        Path repoRoot = locateRepoRoot();
        List<Path> sourceRoots = List.of(
                repoRoot.resolve("core-engine/src/main"),
                repoRoot.resolve("app/src/main")
        );

        Pattern streamToListPattern = Pattern.compile("(?<!Collectors)\\.toList\\(\\)");
        List<String> violations = new ArrayList<>();
        for (Path root : sourceRoots) {
            if (!Files.isDirectory(root)) {
                continue;
            }
            List<Path> files;
            try (Stream<Path> walk = Files.walk(root)) {
                files = walk.filter(Files::isRegularFile)
                        .filter(p -> {
                            String name = p.getFileName().toString();
                            return name.endsWith(".java") || name.endsWith(".kt");
                        })
                        .collect(Collectors.toList());
            }
            for (Path file : files) {
                String content = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
                String rel = repoRoot.relativize(file).toString();
                boolean isJava = file.getFileName().toString().endsWith(".java");

                if (content.contains("Files.readString(")) {
                    violations.add(rel + ": Files.readString(");
                }
                if (content.contains("Files.writeString(")) {
                    violations.add(rel + ": Files.writeString(");
                }
                if (content.contains("Path.of(")) {
                    violations.add(rel + ": Path.of(");
                }
                if (isJava && streamToListPattern.matcher(content).find()) {
                    violations.add(rel + ": Stream.toList()");
                }
            }
        }

        assertTrue(
                violations.isEmpty(),
                "Found non-API-26 stdlib calls in production sources:\n" + String.join("\n", violations)
        );

        // Verify existing ProjectRepository and ProjectZipCodec flows
        ProjectRepository repo = new ProjectRepository(tempDir.resolve("workspace"));
        BlueJProject created = repo.createProject("SampleProj");
        repo.createClass("SampleProj", "Greeter", "class");
        assertTrue(repo.listProjects().stream().anyMatch(p -> "SampleProj".equals(p.name())));
        assertEquals("SampleProj", repo.openProject("SampleProj").name());

        Path zipPath = tempDir.resolve("sample.zip");
        ProjectZipCodec codec = new ProjectZipCodec();
        try (var out = Files.newOutputStream(zipPath)) {
            codec.exportProject(created.rootDir(), out);
        }
        assertTrue(Files.isRegularFile(zipPath));
        Path importedDir = tempDir.resolve("imported");
        try (var in = Files.newInputStream(zipPath)) {
            codec.importProject(in, importedDir);
        }
        assertTrue(Files.isRegularFile(importedDir.resolve("Greeter.java")));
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
