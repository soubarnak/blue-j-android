package dev.bluej.android.compiler;

import com.android.tools.r8.ByteDataView;
import com.android.tools.r8.CompilationFailedException;
import com.android.tools.r8.D8;
import com.android.tools.r8.D8Command;
import com.android.tools.r8.DexIndexedConsumer;
import com.android.tools.r8.DiagnosticsHandler;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Converts compiled JVM {@code .class} files into in-memory Dalvik {@code classes.dex} bytes using Android D8.
 */
public final class D8DexConverter {

    private static final int MIN_API_LEVEL = 26;

    /**
     * Converts the given {@code .class} files to a {@code classes.dex} byte array.
     *
     * @param classFiles compiled {@code .class} files
     * @param libraryJar platform/bootclasspath JAR used for desugaring and resolution
     * @return {@code classes.dex} bytes suitable for {@code InMemoryDexClassLoader}
     */
    public byte[] convert(List<Path> classFiles, Path libraryJar) {
        Objects.requireNonNull(classFiles, "classFiles must not be null");
        Objects.requireNonNull(libraryJar, "libraryJar must not be null");
        if (classFiles.isEmpty()) {
            throw new IllegalArgumentException("classFiles must not be empty");
        }
        if (!Files.exists(libraryJar)) {
            throw new IllegalArgumentException("libraryJar does not exist: " + libraryJar);
        }

        AtomicReference<byte[]> primaryDex = new AtomicReference<>();

        DexIndexedConsumer consumer = new DexIndexedConsumer() {
            @Override
            public void accept(
                    int fileIndex,
                    ByteDataView data,
                    Set<String> descriptors,
                    DiagnosticsHandler handler
            ) {
                if (fileIndex == 0) {
                    primaryDex.set(data.copyByteData());
                }
            }

            @Override
            public void finished(DiagnosticsHandler handler) {
                // No-op: bytes are already copied in accept().
            }
        };

        try {
            D8Command command = D8Command.builder()
                    .setMinApiLevel(MIN_API_LEVEL)
                    .addLibraryFiles(libraryJar)
                    .addProgramFiles(classFiles)
                    .setProgramConsumer(consumer)
                    .build();
            D8.run(command);
        } catch (CompilationFailedException e) {
            throw new IllegalStateException("D8 conversion failed", e);
        }

        byte[] dexBytes = primaryDex.get();
        if (dexBytes == null || dexBytes.length == 0) {
            throw new IllegalStateException("D8 produced no classes.dex output");
        }
        return dexBytes;
    }
}
