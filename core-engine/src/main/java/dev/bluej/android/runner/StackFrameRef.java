package dev.bluej.android.runner;

/**
 * Reference to a student stack frame emitted during execution.
 *
 * @param className  fully qualified class name
 * @param methodName method name
 * @param fileName   source file name, if available
 * @param lineNumber 1-based source line number, or non-positive if unavailable
 */
public record StackFrameRef(
        String className,
        String methodName,
        String fileName,
        int lineNumber
) {
    public StackFrameRef {
        className = className == null ? "" : className;
        methodName = methodName == null ? "" : methodName;
        fileName = fileName == null ? "" : fileName;
    }

    /**
     * Formats this frame in standard Java stack-trace style.
     */
    public String format() {
        String location = fileName.isEmpty()
                ? "Unknown Source"
                : (lineNumber > 0 ? fileName + ":" + lineNumber : fileName);
        return "at " + className + "." + methodName + "(" + location + ")";
    }
}
