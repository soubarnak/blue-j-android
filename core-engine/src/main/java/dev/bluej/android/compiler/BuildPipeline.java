package dev.bluej.android.compiler;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * Coordinates on-device Java 17 compilation via ECJ and DEX conversion via D8.
 */
public final class BuildPipeline {

    private final EcjJavaCompiler compiler;
    private final D8DexConverter dexConverter;

    public BuildPipeline() {
        this(new EcjJavaCompiler(), new D8DexConverter());
    }

    public BuildPipeline(EcjJavaCompiler compiler, D8DexConverter dexConverter) {
        this.compiler = Objects.requireNonNull(compiler, "compiler must not be null");
        this.dexConverter = Objects.requireNonNull(dexConverter, "dexConverter must not be null");
    }

    /**
     * Compiles Java 17 source files into {@code .class} files under {@code outputDir}.
     *
     * @param sourceFiles      Java source files to compile
     * @param outputDir        directory where {@code .class} files are written
     * @param bootclasspathJar JAR containing platform classes
     * @param classpathJars    additional classpath JARs
     * @return compilation result with diagnostics and generated {@code .class} files
     */
    public CompileResult compile(
            List<Path> sourceFiles,
            Path outputDir,
            Path bootclasspathJar,
            List<Path> classpathJars
    ) {
        return compiler.compile(sourceFiles, outputDir, bootclasspathJar, classpathJars);
    }

    /**
     * Converts compiled {@code .class} files into in-memory {@code classes.dex} bytes.
     *
     * @param classFiles compiled {@code .class} files
     * @param libraryJar platform/bootclasspath JAR
     * @return {@code classes.dex} bytes
     */
    public byte[] toDex(List<Path> classFiles, Path libraryJar) {
        return dexConverter.convert(classFiles, libraryJar);
    }
}
