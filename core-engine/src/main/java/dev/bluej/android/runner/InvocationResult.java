package dev.bluej.android.runner;

/**
 * Outcome of instantiating a class, invoking a method, or running {@code main}.
 *
 * @param success        whether execution completed without uncaught exceptions or timeout
 * @param returnType     returned Java type name (or {@code "void"} / class name), or {@code null} on failure
 * @param formattedValue BlueJ-formatted representation of the returned value, or {@code null}
 * @param errorMessage   actionable error details when {@code success} is {@code false}
 */
public record InvocationResult(
        boolean success,
        String returnType,
        String formattedValue,
        String errorMessage
) {
    /**
     * Creates a successful result for a void method or {@code main}.
     */
    public static InvocationResult successVoid() {
        return new InvocationResult(true, "void", "", null);
    }

    /**
     * Creates a successful result with a typed return value.
     */
    public static InvocationResult successValue(String returnType, Object value) {
        return new InvocationResult(true, returnType, formatValue(value), null);
    }

    /**
     * Creates a failed result with an error message.
     */
    public static InvocationResult failure(String errorMessage) {
        String message = (errorMessage == null || errorMessage.isBlank())
                ? "Execution failed"
                : errorMessage;
        return new InvocationResult(false, null, null, message);
    }

    /**
     * Formats a Java value for display in the Object Bench result dialog.
     */
    public static String formatValue(Object value) {
        if (value == null) {
            return "null";
        }
        if (value instanceof String str) {
            return "\"" + str + "\"";
        }
        if (value instanceof Character ch) {
            return "'" + ch + "'";
        }
        return String.valueOf(value);
    }
}
