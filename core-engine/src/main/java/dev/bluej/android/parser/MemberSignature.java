package dev.bluej.android.parser;

import java.util.List;
import java.util.Objects;

/**
 * Public constructor or method signature extracted from a Java type declaration.
 */
public record MemberSignature(
        String name,
        String returnType,
        List<String> parameterTypes,
        boolean isStatic
) {
    public MemberSignature {
        Objects.requireNonNull(name, "name must not be null");
        returnType = returnType == null ? "" : returnType;
        parameterTypes = parameterTypes == null ? List.of() : List.copyOf(parameterTypes);
    }
}
