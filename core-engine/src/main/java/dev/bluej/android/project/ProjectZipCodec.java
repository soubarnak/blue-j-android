package dev.bluej.android.project;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Exports and imports BlueJ project directories as {@code .zip} archives
 * with zip-slip path traversal protection and bounded entry/byte limits.
 */
public final class ProjectZipCodec {

    public static final int DEFAULT_MAX_ENTRIES = 1024;
    public static final long DEFAULT_MAX_TOTAL_BYTES = 32L * 1024L * 1024L;

    private static final int BUFFER_SIZE = 8192;

    private final int maxEntries;
    private final long maxTotalBytes;

    public ProjectZipCodec() {
        this(DEFAULT_MAX_ENTRIES, DEFAULT_MAX_TOTAL_BYTES);
    }

    public ProjectZipCodec(int maxEntries, long maxTotalBytes) {
        if (maxEntries <= 0) {
            throw new IllegalArgumentException("maxEntries must be positive: " + maxEntries);
        }
        if (maxTotalBytes <= 0) {
            throw new IllegalArgumentException("maxTotalBytes must be positive: " + maxTotalBytes);
        }
        this.maxEntries = maxEntries;
        this.maxTotalBytes = maxTotalBytes;
    }

    public void exportProject(Path projectDir, OutputStream outputStream) throws IOException {
        Objects.requireNonNull(projectDir, "projectDir must not be null");
        Objects.requireNonNull(outputStream, "outputStream must not be null");
        if (!Files.isDirectory(projectDir)) {
            throw new IllegalArgumentException("Project directory does not exist: " + projectDir);
        }

        Path root = projectDir.toAbsolutePath().normalize();
        List<Path> files;
        try (Stream<Path> walk = Files.walk(root)) {
            files = walk.filter(Files::isRegularFile)
                    .sorted(Comparator.comparing(path -> root.relativize(path).toString()))
                    .collect(Collectors.toList());
        }

        try (ZipOutputStream zos = new ZipOutputStream(outputStream)) {
            for (Path file : files) {
                String entryName = root.relativize(file).toString().replace('\\', '/');
                zos.putNextEntry(new ZipEntry(entryName));
                Files.copy(file, zos);
                zos.closeEntry();
            }
            zos.finish();
        }
    }

    public void importProject(InputStream inputStream, Path targetDir) throws IOException {
        Objects.requireNonNull(inputStream, "inputStream must not be null");
        Objects.requireNonNull(targetDir, "targetDir must not be null");

        Path canonicalRoot = targetDir.toAbsolutePath().normalize();
        Files.createDirectories(canonicalRoot);

        int entryCount = 0;
        long totalBytes = 0;
        byte[] buffer = new byte[BUFFER_SIZE];

        try (ZipInputStream zis = new ZipInputStream(inputStream)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                entryCount++;
                if (entryCount > maxEntries) {
                    throw new IOException("Zip archive exceeds maximum entry count of " + maxEntries);
                }

                Path resolved = resolveSafeEntryPath(canonicalRoot, entry.getName(), entry.isDirectory());
                if (entry.isDirectory()) {
                    Files.createDirectories(resolved);
                } else {
                    Path parent = resolved.getParent();
                    if (parent != null) {
                        Files.createDirectories(parent);
                    }
                    totalBytes = copyBounded(zis, resolved, buffer, totalBytes);
                }
                zis.closeEntry();
            }
        }
    }

    private Path resolveSafeEntryPath(Path canonicalRoot, String rawName, boolean isDirectory) throws IOException {
        if (rawName == null || rawName.isEmpty()) {
            throw new IOException("Zip entry has empty name");
        }
        String normalized = rawName.replace('\\', '/');
        if (normalized.startsWith("/") || (normalized.length() >= 2 && normalized.charAt(1) == ':')) {
            throw new IOException("Zip entry uses absolute path: " + rawName);
        }
        Path resolved = canonicalRoot.resolve(normalized).normalize();
        if (!resolved.startsWith(canonicalRoot) || (!isDirectory && resolved.equals(canonicalRoot))) {
            throw new IOException("Zip-slip path traversal detected: " + rawName);
        }
        return resolved;
    }

    private long copyBounded(ZipInputStream zis, Path destination, byte[] buffer, long currentTotalBytes)
            throws IOException {
        long totalBytes = currentTotalBytes;
        try (OutputStream out = Files.newOutputStream(destination)) {
            int read;
            while ((read = zis.read(buffer)) != -1) {
                totalBytes += read;
                if (totalBytes > maxTotalBytes) {
                    throw new IOException("Zip archive exceeds maximum decompressed size of " + maxTotalBytes + " bytes");
                }
                out.write(buffer, 0, read);
            }
        } catch (IOException e) {
            Files.deleteIfExists(destination);
            throw e;
        }
        return totalBytes;
    }
}
