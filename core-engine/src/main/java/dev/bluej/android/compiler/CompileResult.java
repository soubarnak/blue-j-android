package dev.bluej.android.compiler;

import java.nio.file.Path;
import java.util.List;

/**
 * Result of compiling Java sources with {@link BuildPipeline}.
 *
 * @param success     whether compilation succeeded without errors
 * @param diagnostics structured compiler diagnostics
 * @param classFiles  generated {@code .class} files when compilation succeeds
 */
public record CompileResult(
        boolean success,
        List<CompileDiagnostic> diagnostics,
        List<Path> classFiles
) {
    public CompileResult {
        diagnostics = diagnostics == null ? List.of() : List.copyOf(diagnostics);
        classFiles = classFiles == null ? List.of() : List.copyOf(classFiles);
    }
}
