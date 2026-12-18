package dev.bluej.android.project;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Manages BlueJ projects and Java source files on local storage.
 */
public final class ProjectRepository {

    private static final String PACKAGE_BLUEJ = "package.bluej";
    private static final int DEFAULT_CARD_WIDTH = 120;
    private static final int DEFAULT_CARD_HEIGHT = 70;

    private static final Set<String> RESERVED_KEYWORDS = Set.of(
            "abstract", "assert", "boolean", "break", "byte",
            "case", "catch", "char", "class", "const",
            "continue", "default", "do", "double", "else",
            "enum", "extends", "final", "finally", "float",
            "for", "goto", "if", "implements", "import",
            "instanceof", "int", "interface", "long", "native",
            "new", "package", "private", "protected", "public",
            "return", "short", "static", "strictfp", "super",
            "switch", "synchronized", "this", "throw", "throws",
            "transient", "try", "void", "volatile", "while",
            "_", "true", "false", "null"
    );

    private final Path rootDirectory;

    public ProjectRepository(Path rootDirectory) {
        this.rootDirectory = Objects.requireNonNull(rootDirectory, "rootDirectory must not be null")
                .toAbsolutePath()
                .normalize();
    }

    public BlueJProject createProject(String projectName) {
        Path projectDir = resolveProjectDir(projectName);
        if (Files.exists(projectDir)) {
            throw new IllegalArgumentException("Project already exists: " + projectName);
        }
        try {
            Files.createDirectories(projectDir);
            PackageBluejCodec.PackageFile initial = new PackageBluejCodec.PackageFile(
                    List.of(),
                    Map.of("project.charset", "UTF-8")
            );
            Files.write(
                    projectDir.resolve(PACKAGE_BLUEJ),
                    PackageBluejCodec.serialize(initial).getBytes(StandardCharsets.UTF_8)
            );
            return new BlueJProject(projectName, projectDir, initial.targets(), initial.extraProperties());
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to create project: " + projectName, e);
        }
    }

    public List<BlueJProject> listProjects() {
        if (!Files.isDirectory(rootDirectory)) {
            return List.of();
        }
        List<BlueJProject> projects = new ArrayList<>();
        try (Stream<Path> entries = Files.list(rootDirectory)) {
            List<Path> dirs = entries
                    .filter(Files::isDirectory)
                    .filter(dir -> Files.isRegularFile(dir.resolve(PACKAGE_BLUEJ)))
                    .sorted(Comparator.comparing(path -> path.getFileName().toString()))
                    .collect(Collectors.toList());
            for (Path dir : dirs) {
                projects.add(openProject(dir.getFileName().toString()));
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to list projects under: " + rootDirectory, e);
        }
        return List.copyOf(projects);
    }

    public BlueJProject openProject(String projectName) {
        Path projectDir = resolveProjectDir(projectName);
        Path packageFile = projectDir.resolve(PACKAGE_BLUEJ);
        if (!Files.isRegularFile(packageFile)) {
            throw new IllegalArgumentException("Project not found: " + projectName);
        }
        try {
            String content = new String(Files.readAllBytes(packageFile), StandardCharsets.UTF_8);
            PackageBluejCodec.PackageFile parsed = PackageBluejCodec.parse(content);
            return new BlueJProject(projectName, projectDir, parsed.targets(), parsed.extraProperties());
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to open project: " + projectName, e);
        }
    }

    public ClassCardModel createClass(String projectName, String className, String targetType) {
        if (!isValidJavaIdentifier(className)) {
            throw new IllegalArgumentException("Invalid Java identifier: " + className);
        }
        if (targetType == null || targetType.isBlank()) {
            throw new IllegalArgumentException("targetType must not be blank");
        }

        BlueJProject project = openProject(projectName);
        for (ClassCardModel existing : project.targets()) {
            if (existing.name().equals(className)) {
                throw new IllegalArgumentException("Class already exists in project: " + className);
            }
        }

        int index = project.targets().size();
        int x = 50 + (index % 4) * 150;
        int y = 50 + (index / 4) * 100;
        ClassCardModel card = new ClassCardModel(
                className,
                targetType,
                x,
                y,
                DEFAULT_CARD_WIDTH,
                DEFAULT_CARD_HEIGHT
        );

        List<ClassCardModel> updatedTargets = new ArrayList<>(project.targets());
        updatedTargets.add(card);

        Path javaFile = project.rootDir().resolve(className + ".java");
        try {
            Files.write(javaFile, renderStarterSource(className, targetType).getBytes(StandardCharsets.UTF_8));
            writePackageFile(project.rootDir(), updatedTargets, project.extraProperties());
            return card;
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to create class " + className + " in project " + projectName, e);
        }
    }

    public void deleteClass(String projectName, String className) {
        if (!isValidJavaIdentifier(className)) {
            throw new IllegalArgumentException("Invalid Java identifier: " + className);
        }
        BlueJProject project = openProject(projectName);
        List<ClassCardModel> updatedTargets = new ArrayList<>(project.targets().size());
        boolean removed = false;
        for (ClassCardModel target : project.targets()) {
            if (target.name().equals(className)) {
                removed = true;
            } else {
                updatedTargets.add(target);
            }
        }
        if (!removed) {
            throw new IllegalArgumentException("Class not found in project " + projectName + ": " + className);
        }

        try {
            Files.deleteIfExists(project.rootDir().resolve(className + ".java"));
            writePackageFile(project.rootDir(), updatedTargets, project.extraProperties());
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to delete class " + className + " in project " + projectName, e);
        }
    }

    public void deleteProject(String projectName) {
        Path projectDir = resolveProjectDir(projectName);
        if (!Files.exists(projectDir)) {
            throw new IllegalArgumentException("Project not found: " + projectName);
        }
        try (Stream<Path> walk = Files.walk(projectDir)) {
            List<Path> paths = walk.sorted(Comparator.reverseOrder()).collect(Collectors.toList());
            for (Path path : paths) {
                Files.deleteIfExists(path);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to delete project: " + projectName, e);
        }
    }

    public static boolean isValidJavaIdentifier(String name) {
        if (name == null || name.isEmpty()) {
            return false;
        }
        if (RESERVED_KEYWORDS.contains(name)) {
            return false;
        }
        int first = name.codePointAt(0);
        if (!Character.isJavaIdentifierStart(first)) {
            return false;
        }
        for (int i = Character.charCount(first); i < name.length(); ) {
            int cp = name.codePointAt(i);
            if (!Character.isJavaIdentifierPart(cp)) {
                return false;
            }
            i += Character.charCount(cp);
        }
        return true;
    }

    private Path resolveProjectDir(String projectName) {
        if (projectName == null || projectName.isBlank()) {
            throw new IllegalArgumentException("Project name must not be blank");
        }
        if (projectName.contains("/") || projectName.contains("\\") || projectName.indexOf('\0') >= 0
                || ".".equals(projectName) || "..".equals(projectName)) {
            throw new IllegalArgumentException("Invalid project name: " + projectName);
        }
        Path resolved = rootDirectory.resolve(projectName).normalize();
        if (!resolved.getParent().equals(rootDirectory)) {
            throw new IllegalArgumentException("Invalid project name: " + projectName);
        }
        return resolved;
    }

    private static void writePackageFile(
            Path projectDir,
            List<ClassCardModel> targets,
            Map<String, String> extraProperties
    ) throws IOException {
        PackageBluejCodec.PackageFile updated = new PackageBluejCodec.PackageFile(targets, extraProperties);
        Files.write(
                projectDir.resolve(PACKAGE_BLUEJ),
                PackageBluejCodec.serialize(updated).getBytes(StandardCharsets.UTF_8)
        );
    }

    private static String renderStarterSource(String className, String targetType) {
        if ("InterfaceTarget".equals(targetType)) {
            return "public interface " + className + " {\n}\n";
        }
        if ("EnumTarget".equals(targetType)) {
            return "public enum " + className + " {\n}\n";
        }
        return "public class " + className + " {\n}\n";
    }
}
