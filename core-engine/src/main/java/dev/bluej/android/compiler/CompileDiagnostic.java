package dev.bluej.android.compiler;

/**
 * Structured compiler diagnostic emitted by {@link EcjJavaCompiler}.
 *
 * @param filePath source file path reported by the compiler
 * @param line     1-based line number
 * @param column   1-based column number
 * @param message  human-readable diagnostic message
 */
public record CompileDiagnostic(
        String filePath,
        int line,
        int column,
        String message
) {
}
