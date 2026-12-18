package dev.bluej.android.parser;

import java.util.List;
import java.util.Objects;

/**
 * Structural metadata for a single Java type declaration used by the Class Diagram and Object Bench.
 */
public record ClassMetadata(
        String name,
        String kind,
        List<DependencyEdge> dependencies,
        List<MemberSignature> constructors,
        List<MemberSignature> methods,
        boolean hasMainMethod
) {
    public ClassMetadata {
        Objects.requireNonNull(name, "name must not be null");
        Objects.requireNonNull(kind, "kind must not be null");
        dependencies = dependencies == null ? List.of() : List.copyOf(dependencies);
        constructors = constructors == null ? List.of() : List.copyOf(constructors);
        methods = methods == null ? List.of() : List.copyOf(methods);
    }
}
