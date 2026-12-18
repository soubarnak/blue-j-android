package dev.bluej.android.runner;

import java.util.Objects;

/**
 * Structured event emitted to the terminal listener during execution.
 *
 * @param kind       event category
 * @param text       display text for the event
 * @param stackFrame optional clickable stack frame reference for {@link Kind#STACK_FRAME}
 */
public record TerminalEvent(
        Kind kind,
        String text,
        StackFrameRef stackFrame
) {
    /**
     * Terminal event categories matching BlueJ terminal styling.
     */
    public enum Kind {
        METHOD_CALL,
        STDOUT,
        STDIN_ECHO,
        STDERR,
        STACK_FRAME
    }

    public TerminalEvent {
        Objects.requireNonNull(kind, "kind must not be null");
        text = text == null ? "" : text;
    }

    public TerminalEvent(Kind kind, String text) {
        this(kind, text, null);
    }

    public static TerminalEvent methodCall(String text) {
        return new TerminalEvent(Kind.METHOD_CALL, text, null);
    }

    public static TerminalEvent stdout(String text) {
        return new TerminalEvent(Kind.STDOUT, text, null);
    }

    public static TerminalEvent stdinEcho(String text) {
        return new TerminalEvent(Kind.STDIN_ECHO, text, null);
    }

    public static TerminalEvent stderr(String text) {
        return new TerminalEvent(Kind.STDERR, text, null);
    }

    public static TerminalEvent stackFrame(StackFrameRef frame) {
        Objects.requireNonNull(frame, "frame must not be null");
        return new TerminalEvent(Kind.STACK_FRAME, frame.format(), frame);
    }
}
