package dev.bluej.android.parser;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class JavaStructureParserTest {

    @Test
    void test_ac7_extractsClassKindsInheritanceAndUsesDependencies() {
        Class<?> parserClass = loadClass("dev.bluej.android.parser.JavaStructureParser");
        Object parser = newInstance(parserClass);

        String source = """
                import org.junit.jupiter.api.Test;

                public class Dog extends Animal implements Runnable, Drawable {
                    private Collar collar;

                    public void eat(Bowl bowl) {
                        Toy toy = new Toy();
                        String label = \"\"\"
                                Java 17 text block
                                \"\"\";
                    }

                    @Override
                    public void run() {}
                }

                public interface Drawable {
                    void draw();
                }

                public abstract class Shape {
                    public abstract double area();
                }

                public enum Color {
                    RED, GREEN, BLUE
                }

                public class DogTest {
                    @Test
                    public void testBark() {}
                }
                """;

        List<?> classes = (List<?>) invoke(parser, "parse", new Class<?>[]{String.class}, source);
        assertEquals(5, classes.size());

        Object dog = findByName(classes, "Dog");
        assertEquals("class", invoke(dog, "kind"));

        List<?> dogDeps = (List<?>) invoke(dog, "dependencies");
        assertTrue(hasEdge(dogDeps, "Dog", "Animal", "extends"));
        assertTrue(hasEdge(dogDeps, "Dog", "Runnable", "implements"));
        assertTrue(hasEdge(dogDeps, "Dog", "Drawable", "implements"));
        assertTrue(hasEdge(dogDeps, "Dog", "Collar", "uses"));
        assertTrue(hasEdge(dogDeps, "Dog", "Bowl", "uses"));
        assertTrue(hasEdge(dogDeps, "Dog", "Toy", "uses"));

        Object drawable = findByName(classes, "Drawable");
        assertEquals("interface", invoke(drawable, "kind"));

        Object shape = findByName(classes, "Shape");
        assertEquals("abstract", invoke(shape, "kind"));

        Object color = findByName(classes, "Color");
        assertEquals("enum", invoke(color, "kind"));

        Object dogTest = findByName(classes, "DogTest");
        assertEquals("unit_test", invoke(dogTest, "kind"));
    }

    @Test
    void test_ac8_extractsPublicConstructorsMethodsAndMainDetection() {
        Class<?> parserClass = loadClass("dev.bluej.android.parser.JavaStructureParser");
        Object parser = newInstance(parserClass);

        String source = """
                public class Cat {
                    private Cat() {}

                    public Cat(String name, int age) {}

                    public String getName() {
                        return "";
                    }

                    public void setAge(int age) {}

                    protected void groom() {}

                    private void secret() {}

                    public static void main(String[] args) {}
                }

                class Helper {
                    public void main(String[] args) {}
                }
                """;

        List<?> classes = (List<?>) invoke(parser, "parse", new Class<?>[]{String.class}, source);
        assertEquals(2, classes.size());

        Object cat = findByName(classes, "Cat");
        assertTrue((Boolean) invoke(cat, "hasMainMethod"));

        List<?> constructors = (List<?>) invoke(cat, "constructors");
        assertEquals(1, constructors.size());
        Object ctor = constructors.get(0);
        assertEquals("Cat", invoke(ctor, "name"));
        assertEquals(List.of("String", "int"), invoke(ctor, "parameterTypes"));

        List<?> methods = (List<?>) invoke(cat, "methods");
        assertTrue(hasMethod(methods, "getName", "String", List.of(), false));
        assertTrue(hasMethod(methods, "setAge", "void", List.of("int"), false));
        assertTrue(hasMethod(methods, "main", "void", List.of("String[]"), true));
        assertFalse(hasMethodNamed(methods, "groom"));
        assertFalse(hasMethodNamed(methods, "secret"));

        Object helper = findByName(classes, "Helper");
        assertFalse((Boolean) invoke(helper, "hasMainMethod"));
    }

    @Test
    void test_ac9_handlesIncompleteAndBrokenJavaSourceGracefully() {
        Class<?> parserClass = loadClass("dev.bluej.android.parser.JavaStructureParser");
        Object parser = newInstance(parserClass);

        List<?> emptyResult = assertDoesNotThrow(() ->
                (List<?>) invoke(parser, "parse", new Class<?>[]{String.class}, ""));
        assertNotNull(emptyResult);
        assertTrue(emptyResult.isEmpty());

        List<?> whitespaceResult = assertDoesNotThrow(() ->
                (List<?>) invoke(parser, "parse", new Class<?>[]{String.class}, "   \n\t  "));
        assertNotNull(whitespaceResult);
        assertTrue(whitespaceResult.isEmpty());

        List<?> garbageResult = assertDoesNotThrow(() ->
                (List<?>) invoke(parser, "parse", new Class<?>[]{String.class}, "class {{{ broken ??? @@@"));
        assertNotNull(garbageResult);

        List<?> incompleteResult = assertDoesNotThrow(() ->
                (List<?>) invoke(parser, "parse", new Class<?>[]{String.class}, """
                        public class Incomplete {
                            private int count
                            public Incomplete(String label) {
                            public void run(
                        """));
        assertNotNull(incompleteResult);
    }

    private static Object findByName(List<?> classes, String name) {
        for (Object item : classes) {
            if (name.equals(invoke(item, "name"))) {
                return item;
            }
        }
        return fail("Expected ClassMetadata with name " + name + " in " + classes);
    }

    private static boolean hasEdge(List<?> edges, String from, String to, String kind) {
        for (Object edge : edges) {
            if (from.equals(invoke(edge, "from"))
                    && to.equals(invoke(edge, "to"))
                    && kind.equals(invoke(edge, "kind"))) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasMethod(
            List<?> methods,
            String name,
            String returnType,
            List<String> parameterTypes,
            boolean isStatic
    ) {
        for (Object method : methods) {
            if (name.equals(invoke(method, "name"))
                    && returnType.equals(invoke(method, "returnType"))
                    && parameterTypes.equals(invoke(method, "parameterTypes"))
                    && Boolean.valueOf(isStatic).equals(invoke(method, "isStatic"))) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasMethodNamed(List<?> methods, String name) {
        for (Object method : methods) {
            if (name.equals(invoke(method, "name"))) {
                return true;
            }
        }
        return false;
    }

    private static Class<?> loadClass(String fqcn) {
        try {
            return Class.forName(fqcn);
        } catch (ClassNotFoundException e) {
            return fail("Missing implementation class: " + fqcn, e);
        }
    }

    private static Object newInstance(Class<?> type, Class<?>... paramTypes) {
        try {
            Constructor<?> ctor = type.getConstructor(paramTypes);
            return ctor.newInstance();
        } catch (InvocationTargetException e) {
            throw unwrap(e);
        } catch (ReflectiveOperationException e) {
            return fail("Failed to instantiate " + type.getName(), e);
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
