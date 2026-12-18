package dev.bluej.android.project;

import java.util.Map;
import java.util.Objects;

/**
 * Immutable representation of a class or unit-test card on the BlueJ package diagram.
 */
public record ClassCardModel(
        String name,
        String type,
        int x,
        int y,
        int width,
        int height,
        Map<String, String> extraProperties
) {
    public ClassCardModel {
        Objects.requireNonNull(name, "name must not be null");
        Objects.requireNonNull(type, "type must not be null");
        extraProperties = extraProperties == null ? Map.of() : Map.copyOf(extraProperties);
    }

    public ClassCardModel(String name, String type, int x, int y, int width, int height) {
        this(name, type, x, y, width, height, Map.of());
    }
}
