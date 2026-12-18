package dev.bluej.android.project;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Metadata and class diagram targets for a BlueJ project directory.
 */
public record BlueJProject(
        String name,
        Path rootDir,
        List<ClassCardModel> targets,
        Map<String, String> extraProperties
) {
    public BlueJProject {
        Objects.requireNonNull(name, "name must not be null");
        Objects.requireNonNull(rootDir, "rootDir must not be null");
        targets = targets == null ? List.of() : List.copyOf(targets);
        extraProperties = extraProperties == null ? Map.of() : Map.copyOf(extraProperties);
    }
}
