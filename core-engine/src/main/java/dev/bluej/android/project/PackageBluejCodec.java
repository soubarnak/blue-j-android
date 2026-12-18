package dev.bluej.android.project;

import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses and serializes desktop BlueJ {@code package.bluej} property files
 * while preserving unknown desktop properties across round-trips.
 */
public final class PackageBluejCodec {

    private static final Pattern TARGET_KEY_PATTERN = Pattern.compile("^target(\\d+)\\.(.+)$");
    private static final String NUM_TARGETS_KEY = "package.numTargets";

    private PackageBluejCodec() {
    }

    /**
     * Parsed representation of a {@code package.bluej} file.
     */
    public record PackageFile(
            List<ClassCardModel> targets,
            Map<String, String> extraProperties
    ) {
        public PackageFile {
            targets = targets == null ? List.of() : List.copyOf(targets);
            extraProperties = extraProperties == null ? Map.of() : Map.copyOf(extraProperties);
        }
    }

    public static PackageFile parse(String content) {
        Objects.requireNonNull(content, "content must not be null");
        Properties props = new Properties();
        try {
            props.load(new StringReader(content));
        } catch (IOException e) {
            throw new IllegalArgumentException("Failed to parse package.bluej content", e);
        }

        Map<Integer, Map<String, String>> groupedTargets = new TreeMap<>();
        Map<String, String> extraProperties = new TreeMap<>();

        for (String key : props.stringPropertyNames()) {
            String value = props.getProperty(key);
            if (NUM_TARGETS_KEY.equals(key)) {
                continue;
            }
            Matcher matcher = TARGET_KEY_PATTERN.matcher(key);
            if (matcher.matches()) {
                int index = Integer.parseInt(matcher.group(1));
                String propName = matcher.group(2);
                groupedTargets.computeIfAbsent(index, ignored -> new TreeMap<>()).put(propName, value);
            } else {
                extraProperties.put(key, value);
            }
        }

        List<ClassCardModel> targets = new ArrayList<>(groupedTargets.size());
        for (Map<String, String> targetProps : groupedTargets.values()) {
            String name = targetProps.getOrDefault("name", "");
            String type = targetProps.getOrDefault("type", "ClassTarget");
            int x = parseIntOrDefault(targetProps.get("x"), 0);
            int y = parseIntOrDefault(targetProps.get("y"), 0);
            int width = parseIntOrDefault(targetProps.get("width"), 80);
            int height = parseIntOrDefault(targetProps.get("height"), 50);

            Map<String, String> targetExtra = new TreeMap<>();
            for (Map.Entry<String, String> entry : targetProps.entrySet()) {
                String k = entry.getKey();
                if (!isCoreTargetProperty(k)) {
                    targetExtra.put(k, entry.getValue());
                }
            }
            targets.add(new ClassCardModel(name, type, x, y, width, height, targetExtra));
        }

        return new PackageFile(targets, Collections.unmodifiableMap(extraProperties));
    }

    public static String serialize(PackageFile packageFile) {
        Objects.requireNonNull(packageFile, "packageFile must not be null");
        StringBuilder sb = new StringBuilder();
        sb.append("#BlueJ package file\n");

        Map<String, String> sortedExtra = new TreeMap<>(packageFile.extraProperties());
        for (Map.Entry<String, String> entry : sortedExtra.entrySet()) {
            String key = entry.getKey();
            if (NUM_TARGETS_KEY.equals(key) || TARGET_KEY_PATTERN.matcher(key).matches()) {
                continue;
            }
            appendProperty(sb, key, entry.getValue());
        }

        List<ClassCardModel> targets = packageFile.targets();
        appendProperty(sb, NUM_TARGETS_KEY, Integer.toString(targets.size()));

        for (int i = 0; i < targets.size(); i++) {
            ClassCardModel target = targets.get(i);
            String prefix = "target" + (i + 1) + ".";
            appendProperty(sb, prefix + "height", Integer.toString(target.height()));
            appendProperty(sb, prefix + "name", target.name());
            appendProperty(sb, prefix + "type", target.type());
            appendProperty(sb, prefix + "width", Integer.toString(target.width()));
            appendProperty(sb, prefix + "x", Integer.toString(target.x()));
            appendProperty(sb, prefix + "y", Integer.toString(target.y()));

            Map<String, String> targetExtra = new TreeMap<>(target.extraProperties());
            for (Map.Entry<String, String> entry : targetExtra.entrySet()) {
                if (!isCoreTargetProperty(entry.getKey())) {
                    appendProperty(sb, prefix + entry.getKey(), entry.getValue());
                }
            }
        }

        return sb.toString();
    }

    private static boolean isCoreTargetProperty(String key) {
        return "name".equals(key)
                || "type".equals(key)
                || "x".equals(key)
                || "y".equals(key)
                || "width".equals(key)
                || "height".equals(key);
    }

    private static int parseIntOrDefault(String value, int defaultValue) {
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid integer property value in package.bluej: " + value, e);
        }
    }

    private static void appendProperty(StringBuilder sb, String key, String value) {
        sb.append(escapeProperty(key, true))
                .append('=')
                .append(escapeProperty(value == null ? "" : value, false))
                .append('\n');
    }

    private static String escapeProperty(String input, boolean escapeSpace) {
        StringBuilder out = new StringBuilder(input.length());
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            switch (c) {
                case '\\' -> out.append("\\\\");
                case '\t' -> out.append("\\t");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\f' -> out.append("\\f");
                case ' ' -> {
                    if (i == 0 || escapeSpace) {
                        out.append("\\ ");
                    } else {
                        out.append(' ');
                    }
                }
                case '=', ':', '#', '!' -> {
                    if (escapeSpace) {
                        out.append('\\');
                    }
                    out.append(c);
                }
                default -> out.append(c);
            }
        }
        return out.toString();
    }
}
