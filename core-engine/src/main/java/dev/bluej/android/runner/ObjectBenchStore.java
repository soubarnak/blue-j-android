package dev.bluej.android.runner;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Thread-safe store of named object instances placed on the BlueJ Object Bench.
 */
public final class ObjectBenchStore {

    private final Map<String, Object> instances = new LinkedHashMap<>();

    /**
     * Adds or replaces an instance on the Object Bench under {@code name}.
     */
    public synchronized void put(String name, Object instance) {
        String validName = requireValidName(name);
        Objects.requireNonNull(instance, "instance must not be null");
        instances.put(validName, instance);
    }

    /**
     * Returns the instance registered under {@code name}, or {@code null} if absent.
     */
    public synchronized Object get(String name) {
        if (name == null) {
            return null;
        }
        return instances.get(name);
    }

    /**
     * Returns whether an instance with {@code name} exists on the Object Bench.
     */
    public synchronized boolean contains(String name) {
        return name != null && instances.containsKey(name);
    }

    /**
     * Removes the instance registered under {@code name}, if present.
     */
    public synchronized Object remove(String name) {
        if (name == null) {
            return null;
        }
        return instances.remove(name);
    }

    /**
     * Returns the number of instances currently on the Object Bench.
     */
    public synchronized int size() {
        return instances.size();
    }

    /**
     * Removes all instances from the Object Bench.
     */
    public synchronized void clear() {
        instances.clear();
    }

    /**
     * Returns an unmodifiable ordered snapshot of all bench instances.
     */
    public synchronized Map<String, Object> snapshot() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(instances));
    }

    private static String requireValidName(String name) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Instance name must not be blank");
        }
        return name;
    }
}
