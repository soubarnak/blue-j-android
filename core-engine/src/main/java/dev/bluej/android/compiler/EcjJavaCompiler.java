package dev.bluej.android.compiler;

import org.eclipse.jdt.core.compiler.CategorizedProblem;
import org.eclipse.jdt.internal.compiler.CompilationResult;
import org.eclipse.jdt.internal.compiler.ICompilerRequestor;
import org.eclipse.jdt.internal.compiler.IErrorHandlingPolicy;
import org.eclipse.jdt.internal.compiler.batch.FileSystem;
import org.eclipse.jdt.internal.compiler.batch.Main;
import org.eclipse.jdt.internal.compiler.util.Util;

import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Standalone Java 17 compiler backed by Eclipse JDT Core (ECJ) batch compiler.
 */
public final class EcjJavaCompiler {

    /**
     * Compiles the given Java source files into {@code outputDir} using ECJ at Java 17 level.
     *
     * @param sourceFiles      Java source files to compile
     * @param outputDir        destination directory for generated {@code .class} files
     * @param bootclasspathJar JAR providing bootstrap JDK/Android platform classes
     * @param classpathJars    additional classpath JARs (may be empty)
     * @return compilation result with diagnostics and generated {@code .class} files
     */
    public CompileResult compile(
            List<Path> sourceFiles,
            Path outputDir,
            Path bootclasspathJar,
            List<Path> classpathJars
    ) {
        Objects.requireNonNull(sourceFiles, "sourceFiles must not be null");
        Objects.requireNonNull(outputDir, "outputDir must not be null");
        Objects.requireNonNull(bootclasspathJar, "bootclasspathJar must not be null");
        if (sourceFiles.isEmpty()) {
            throw new IllegalArgumentException("sourceFiles must not be empty");
        }
        if (!Files.exists(bootclasspathJar)) {
            throw new IllegalArgumentException("bootclasspathJar does not exist: " + bootclasspathJar);
        }

        try {
            Files.createDirectories(outputDir);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to create output directory: " + outputDir, e);
        }

        List<String> args = buildCompilerArgs(sourceFiles, outputDir, classpathJars);
        List<CompileDiagnostic> diagnostics = new ArrayList<>();

        StringWriter stdoutBuffer = new StringWriter();
        StringWriter stderrBuffer = new StringWriter();
        PrintWriter out = new PrintWriter(stdoutBuffer);
        PrintWriter err = new PrintWriter(stderrBuffer);

        String bootclasspathPath = bootclasspathJar.toAbsolutePath().toString();
        Main main = createBatchMain(out, err, bootclasspathPath, diagnostics);

        boolean compiled = main.compile(args.toArray(String[]::new));
        if (!compiled && diagnostics.isEmpty()) {
            String stderrText = stderrBuffer.toString().trim();
            String message = stderrText.isEmpty() ? "ECJ compilation failed" : stderrText;
            diagnostics.add(new CompileDiagnostic(sourceFiles.get(0).toString(), 1, 1, message));
        }

        boolean success = compiled && diagnostics.isEmpty();
        List<Path> classFiles = success ? collectClassFiles(outputDir) : List.of();
        return new CompileResult(success, diagnostics, classFiles);
    }

    Main createBatchMain(
            PrintWriter out,
            PrintWriter err,
            String bootclasspathPath,
            List<CompileDiagnostic> diagnostics
    ) {
        return new Main(out, err, false) {
            @Override
            public File getJavaHome() {
                File home = super.getJavaHome();
                if (home != null) {
                    return home;
                }
                if (bootclasspathPath != null) {
                    File parent = new File(bootclasspathPath).getParentFile();
                    if (parent != null && parent.isDirectory()) {
                        return parent;
                    }
                }
                return new File(".");
            }

            @Override
            public IErrorHandlingPolicy getHandlingPolicy() {
                if (this.compilerOptions != null) {
                    this.compilerOptions.requestedSourceVersion = null;
                }
                return super.getHandlingPolicy();
            }

            @Override
            protected ArrayList<FileSystem.Classpath> handleBootclasspath(
                    ArrayList<String> bootclasspaths,
                    String customEncoding
            ) {
                // ECJ rejects -bootclasspath at -17 compliance; supply the explicit bootclasspath JAR directly
                // so compilation works without a host JDK jrt-fs.jar (including on Android).
                ArrayList<FileSystem.Classpath> result = new ArrayList<>();
                FileSystem.Classpath entry = FileSystem.getClasspath(bootclasspathPath, customEncoding, null);
                if (entry != null) {
                    result.add(entry);
                }
                return result;
            }

            @Override
            public ICompilerRequestor getBatchRequestor() {
                ICompilerRequestor delegate = super.getBatchRequestor();
                return new ICompilerRequestor() {
                    @Override
                    public void acceptResult(CompilationResult result) {
                        delegate.acceptResult(result);
                        collectErrors(result, diagnostics);
                    }

                    @Override
                    public void startBatch() {
                        delegate.startBatch();
                    }

                    @Override
                    public void flushBatch() {
                        delegate.flushBatch();
                    }

                    @Override
                    public void endBatch() {
                        delegate.endBatch();
                    }
                };
            }
        };
    }

    private static List<String> buildCompilerArgs(
            List<Path> sourceFiles,
            Path outputDir,
            List<Path> classpathJars
    ) {
        List<String> args = new ArrayList<>();
        args.add("-17");
        args.add("-proc:none");
        args.add("-nowarn");
        args.add("-encoding");
        args.add("UTF-8");

        if (classpathJars != null && !classpathJars.isEmpty()) {
            String cp = classpathJars.stream()
                    .map(p -> p.toAbsolutePath().toString())
                    .collect(Collectors.joining(java.io.File.pathSeparator));
            args.add("-classpath");
            args.add(cp);
        }

        args.add("-d");
        args.add(outputDir.toAbsolutePath().toString());

        for (Path sourceFile : sourceFiles) {
            args.add(sourceFile.toAbsolutePath().toString());
        }
        return args;
    }

    private static void collectErrors(CompilationResult result, List<CompileDiagnostic> diagnostics) {
        CategorizedProblem[] errors = result.getErrors();
        if (errors == null || errors.length == 0) {
            return;
        }
        int[] lineSeparators = result.getLineSeparatorPositions();
        for (CategorizedProblem problem : errors) {
            if (problem == null) {
                continue;
            }
            char[] originatingFile = problem.getOriginatingFileName();
            String filePath = originatingFile != null ? new String(originatingFile) : "<unknown>";
            int line = Math.max(1, problem.getSourceLineNumber());
            int column = 1;
            if (lineSeparators != null && problem.getSourceStart() >= 0) {
                int computed = Util.searchColumnNumber(lineSeparators, line, problem.getSourceStart());
                if (computed > 0) {
                    column = computed;
                }
            }
            String message = problem.getMessage() != null ? problem.getMessage() : "Compilation error";
            diagnostics.add(new CompileDiagnostic(filePath, line, column, message));
        }
    }

    private static List<Path> collectClassFiles(Path outputDir) {
        try (Stream<Path> walk = Files.walk(outputDir)) {
            return walk
                    .filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(".class"))
                    .sorted(Comparator.comparing(Path::toString))
                    .collect(Collectors.toList());
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to list compiled .class files in " + outputDir, e);
        }
    }
}
