package dev.bluej.android.project;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class ProjectRepositoryTest {

    @Test
    void test_ac4_packageBluejRoundTripPreservesTargetsCoordinatesAndUnknownProperties() {
        Class<?> codecClass = loadClass("dev.bluej.android.project.PackageBluejCodec");
        String desktopPackageBluej = String.join("\n",
                "#BlueJ package file",
                "editor.fx.1.height=722",
                "editor.fx.1.width=800",
                "package.divider.horizontal=0.6",
                "package.numDependencies=0",
                "package.numTargets=2",
                "project.charset=UTF-8",
                "readme.height=58",
                "readme.name=@README",
                "readme.width=47",
                "readme.x=10",
                "readme.y=10",
                "target1.height=50",
                "target1.name=Cat",
                "target1.showInterface=false",
                "target1.type=ClassTarget",
                "target1.width=80",
                "target1.x=110",
                "target1.y=100",
                "target2.height=50",
                "target2.name=CatTest",
                "target2.type=UnitTestTarget",
                "target2.width=100",
                "target2.x=390",
                "target2.y=210",
                "project.invoke.thread=FX"
        );

        Object parsed = invokeStatic(codecClass, "parse", new Class<?>[]{String.class}, desktopPackageBluej);
        List<?> targets = (List<?>) invoke(parsed, "targets");
        assertEquals(2, targets.size());

        Object first = targets.get(0);
        assertEquals("Cat", invoke(first, "name"));
        assertEquals("ClassTarget", invoke(first, "type"));
        assertEquals(110, invoke(first, "x"));
        assertEquals(100, invoke(first, "y"));
        assertEquals(80, invoke(first, "width"));
        assertEquals(50, invoke(first, "height"));

        Object second = targets.get(1);
        assertEquals("CatTest", invoke(second, "name"));
        assertEquals("UnitTestTarget", invoke(second, "type"));
        assertEquals(390, invoke(second, "x"));
        assertEquals(210, invoke(second, "y"));

        String serialized = (String) invokeStatic(codecClass, "serialize", new Class<?>[]{parsed.getClass()}, parsed);
        Object roundTripped = invokeStatic(codecClass, "parse", new Class<?>[]{String.class}, serialized);

        assertEquals(targets, invoke(roundTripped, "targets"));
        Map<?, ?> extra = (Map<?, ?>) invoke(roundTripped, "extraProperties");
        assertEquals("0.6", extra.get("package.divider.horizontal"));
        assertEquals("800", extra.get("editor.fx.1.width"));
        assertEquals("UTF-8", extra.get("project.charset"));
        assertEquals("@README", extra.get("readme.name"));
        assertEquals("FX", extra.get("project.invoke.thread"));
    }

    @Test
    void test_ac5_projectRepositoryCrudAndJavaIdentifierValidation(@TempDir Path tempDir) {
        Class<?> repoClass = loadClass("dev.bluej.android.project.ProjectRepository");
        Object repo = newInstance(repoClass, new Class<?>[]{Path.class}, tempDir);

        Object created = invoke(repo, "createProject", new Class<?>[]{String.class}, "Shapes");
        assertEquals("Shapes", invoke(created, "name"));
        Path rootDir = (Path) invoke(created, "rootDir");
        assertTrue(Files.exists(rootDir.resolve("package.bluej")));
        List<?> projects = (List<?>) invoke(repo, "listProjects");
        assertEquals(1, projects.size());
        assertEquals("Shapes", invoke(projects.get(0), "name"));

        Object circle = invoke(repo, "createClass", new Class<?>[]{String.class, String.class, String.class}, "Shapes", "Circle", "ClassTarget");
        Object drawable = invoke(repo, "createClass", new Class<?>[]{String.class, String.class, String.class}, "Shapes", "Drawable", "InterfaceTarget");
        assertEquals("Circle", invoke(circle, "name"));
        assertEquals("InterfaceTarget", invoke(drawable, "type"));
        assertTrue(Files.exists(rootDir.resolve("Circle.java")));
        assertTrue(Files.exists(rootDir.resolve("Drawable.java")));

        Object reopened = invoke(repo, "openProject", new Class<?>[]{String.class}, "Shapes");
        assertEquals(2, ((List<?>) invoke(reopened, "targets")).size());

        assertTrue((Boolean) invokeStatic(repoClass, "isValidJavaIdentifier", new Class<?>[]{String.class}, "Circle"));
        assertFalse((Boolean) invokeStatic(repoClass, "isValidJavaIdentifier", new Class<?>[]{String.class}, "class"));
        assertFalse((Boolean) invokeStatic(repoClass, "isValidJavaIdentifier", new Class<?>[]{String.class}, "123Bad"));
        assertFalse((Boolean) invokeStatic(repoClass, "isValidJavaIdentifier", new Class<?>[]{String.class}, "my-class"));
        assertFalse((Boolean) invokeStatic(repoClass, "isValidJavaIdentifier", new Class<?>[]{String.class}, ""));

        assertThrows(IllegalArgumentException.class,
                () -> invoke(repo, "createClass", new Class<?>[]{String.class, String.class, String.class}, "Shapes", "class", "ClassTarget"));
        assertThrows(IllegalArgumentException.class,
                () -> invoke(repo, "createClass", new Class<?>[]{String.class, String.class, String.class}, "Shapes", "int", "ClassTarget"));
        assertThrows(IllegalArgumentException.class,
                () -> invoke(repo, "createClass", new Class<?>[]{String.class, String.class, String.class}, "Shapes", "123Invalid", "ClassTarget"));
        assertThrows(IllegalArgumentException.class,
                () -> invoke(repo, "createClass", new Class<?>[]{String.class, String.class, String.class}, "Shapes", "bad-name", "ClassTarget"));

        invoke(repo, "deleteClass", new Class<?>[]{String.class, String.class}, "Shapes", "Drawable");
        assertFalse(Files.exists(rootDir.resolve("Drawable.java")));
        List<?> remainingTargets = (List<?>) invoke(
                invoke(repo, "openProject", new Class<?>[]{String.class}, "Shapes"),
                "targets"
        );
        assertEquals(1, remainingTargets.size());
        assertEquals("Circle", invoke(remainingTargets.get(0), "name"));

        invoke(repo, "deleteProject", new Class<?>[]{String.class}, "Shapes");
        assertTrue(((List<?>) invoke(repo, "listProjects")).isEmpty());
        assertFalse(Files.exists(rootDir));
    }

    @Test
    void test_ac6_zipExportImportAndSecurityRejections(@TempDir Path tempDir) throws IOException {
        Class<?> zipCodecClass = loadClass("dev.bluej.android.project.ProjectZipCodec");
        Path sourceProject = tempDir.resolve("source-project");
        Files.createDirectories(sourceProject);
        String packageContent = "#BlueJ package file\npackage.numTargets=1\ntarget1.name=Main\ntarget1.type=ClassTarget\ntarget1.x=20\ntarget1.y=30\ntarget1.width=80\ntarget1.height=50\n";
        String mainJava = "public class Main {\n    public static void main(String[] args) {}\n}\n";
        Files.writeString(sourceProject.resolve("package.bluej"), packageContent, StandardCharsets.UTF_8);
        Files.writeString(sourceProject.resolve("Main.java"), mainJava, StandardCharsets.UTF_8);

        Object codec = newInstance(zipCodecClass, new Class<?>[0]);
        ByteArrayOutputStream exportedBytes = new ByteArrayOutputStream();
        invoke(codec, "exportProject", new Class<?>[]{Path.class, OutputStream.class}, sourceProject, exportedBytes);

        Path importedProject = tempDir.resolve("imported-project");
        invoke(codec, "importProject", new Class<?>[]{InputStream.class, Path.class},
                new ByteArrayInputStream(exportedBytes.toByteArray()), importedProject);
        assertEquals(packageContent, Files.readString(importedProject.resolve("package.bluej"), StandardCharsets.UTF_8));
        assertEquals(mainJava, Files.readString(importedProject.resolve("Main.java"), StandardCharsets.UTF_8));

        // Zip-slip path traversal rejection
        ByteArrayOutputStream zipSlipBytes = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(zipSlipBytes)) {
            zos.putNextEntry(new ZipEntry("../../evil.txt"));
            zos.write("pwned".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        Path slipTarget = tempDir.resolve("slip-target");
        assertThrows(Exception.class, () -> invoke(codec, "importProject", new Class<?>[]{InputStream.class, Path.class},
                new ByteArrayInputStream(zipSlipBytes.toByteArray()), slipTarget));
        assertFalse(Files.exists(tempDir.resolve("evil.txt")));

        // Zip-bomb byte limit rejection
        Object strictByteCodec = newInstance(zipCodecClass, new Class<?>[]{int.class, long.class}, 100, 512L);
        ByteArrayOutputStream bombBytes = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(bombBytes)) {
            zos.putNextEntry(new ZipEntry("Huge.java"));
            zos.write(new byte[2048]);
            zos.closeEntry();
        }
        Path bombTarget = tempDir.resolve("bomb-target");
        assertThrows(Exception.class, () -> invoke(strictByteCodec, "importProject", new Class<?>[]{InputStream.class, Path.class},
                new ByteArrayInputStream(bombBytes.toByteArray()), bombTarget));

        // Zip-bomb entry count rejection
        Object strictCountCodec = newInstance(zipCodecClass, new Class<?>[]{int.class, long.class}, 3, 1024L * 1024L);
        ByteArrayOutputStream manyEntriesBytes = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(manyEntriesBytes)) {
            for (int i = 0; i < 5; i++) {
                zos.putNextEntry(new ZipEntry("File" + i + ".java"));
                zos.write("class A {}".getBytes(StandardCharsets.UTF_8));
                zos.closeEntry();
            }
        }
        Path countTarget = tempDir.resolve("count-target");
        assertThrows(Exception.class, () -> invoke(strictCountCodec, "importProject", new Class<?>[]{InputStream.class, Path.class},
                new ByteArrayInputStream(manyEntriesBytes.toByteArray()), countTarget));
    }

    private static Class<?> loadClass(String fqcn) {
        try {
            return Class.forName(fqcn);
        } catch (ClassNotFoundException e) {
            return fail("Missing implementation class: " + fqcn, e);
        }
    }

    private static Object newInstance(Class<?> type, Class<?>[] paramTypes, Object... args) {
        try {
            Constructor<?> ctor = type.getConstructor(paramTypes);
            return ctor.newInstance(args);
        } catch (InvocationTargetException e) {
            throw unwrap(e);
        } catch (ReflectiveOperationException e) {
            return fail("Failed to instantiate " + type.getName(), e);
        }
    }

    private static Object invokeStatic(Class<?> type, String methodName, Class<?>[] paramTypes, Object... args) {
        try {
            Method method = type.getMethod(methodName, paramTypes);
            return method.invoke(null, args);
        } catch (InvocationTargetException e) {
            throw unwrap(e);
        } catch (ReflectiveOperationException e) {
            return fail("Failed to invoke " + type.getName() + "." + methodName, e);
        }
    }

    private static Object invoke(Object target, String methodName) {
        return invoke(target, methodName, new Class<?>[0]);
    }

    private static Object invoke(Object target, String methodName, Class<?>[] paramTypes, Object... args) {
        try {
            Method method = target.getClass().getMethod(methodName, paramTypes);
            return method.invoke(target, args);
        } catch (InvocationTargetException e) {
            throw unwrap(e);
        } catch (ReflectiveOperationException e) {
            return fail("Failed to invoke " + target.getClass().getName() + "." + methodName, e);
        }
    }

    private static RuntimeException unwrap(InvocationTargetException e) {
        Throwable cause = e.getCause();
        if (cause instanceof RuntimeException runtime) {
            return runtime;
        }
        if (cause instanceof Error err) {
            throw err;
        }
        return new RuntimeException(cause);
    }
}
