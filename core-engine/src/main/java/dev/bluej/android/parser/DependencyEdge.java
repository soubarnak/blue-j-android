package dev.bluej.android.parser;

import java.util.Objects;

/**
 * Directed dependency edge between two Java types extracted from source structure.
 */
public record DependencyEdge(
        String from,
        String to,
        String kind
) {
    public DependencyEdge {
        Objects.requireNonNull(from, "from must not be null");
        Objects.requireNonNull(to, "to must not be null");
        Objects.requireNonNull(kind, "kind must not be null");
    }
}
