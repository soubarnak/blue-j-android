package dev.bluej.android.runner;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.io.UnsupportedEncodingException;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

/**
 * Executes compiled student classes via reflection using an injected {@link ClassLoader}.
 *
 * <p>Supports Object Bench instantiation and method invocation, {@code main(String[] args)}
 * execution with live stream capture and stack-frame extraction, and VM reset/timeout enforcement.
 */
public final class RunnerEngine {

    private static final long DEFAULT_TIMEOUT_MILLIS = 10_000L;
    private static final Object SYSTEM_STREAM_LOCK = new Object();
    private static final Object COERCE_FAILED = new Object();

    private final ClassLoader classLoader;
    private final ObjectBenchStore benchStore;
    private final long timeoutMillis;

    private volatile Future<?> activeFuture;
    private volatile QueueInputStream activeStdin;
    private volatile Consumer<TerminalEvent> activeListener;

    public RunnerEngine(ClassLoader classLoader, ObjectBenchStore benchStore) {
        this(classLoader, benchStore, DEFAULT_TIMEOUT_MILLIS);
    }

    public RunnerEngine(ClassLoader classLoader, ObjectBenchStore benchStore, long timeoutMillis) {
        this.classLoader = Objects.requireNonNull(classLoader, "classLoader must not be null");
        this.benchStore = Objects.requireNonNull(benchStore, "benchStore must not be null");
        if (timeoutMillis <= 0) {
            throw new IllegalArgumentException("timeoutMillis must be positive: " + timeoutMillis);
        }
        this.timeoutMillis = timeoutMillis;
    }

    /**
     * Instantiates {@code className} with coerced {@code rawArgs} and stores it on the Object Bench.
     */
    public InvocationResult instantiate(String className, String instanceName, List<String> rawArgs) {
        if (className == null || className.isBlank()) {
            return InvocationResult.failure("Class name must not be blank");
        }
        if (instanceName == null || instanceName.isBlank()) {
            return InvocationResult.failure("Instance name must not be blank");
        }
        List<String> args = rawArgs == null ? List.of() : rawArgs;

        Class<?> targetClass;
        try {
            targetClass = Class.forName(className, true, classLoader);
        } catch (ClassNotFoundException | LinkageError e) {
            return InvocationResult.failure("Failed to load class " + className + ": " + e.getMessage());
        }

        ConstructorMatch match = findMatchingConstructor(targetClass, args);
        if (match == null) {
            return InvocationResult.failure(
                    "No matching constructor on " + className + " for " + args.size() + " argument(s)"
            );
        }

        try {
            Object instance = runWithTimeout(() -> {
                match.constructor().setAccessible(true);
                return match.constructor().newInstance(match.coercedArgs());
            });
            benchStore.put(instanceName, instance);
            return InvocationResult.successValue(targetClass.getName(), instance);
        } catch (TimeoutException e) {
            return InvocationResult.failure("Constructor timed out after " + timeoutMillis + " ms");
        } catch (CancellationException e) {
            return InvocationResult.failure("Constructor execution cancelled");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return InvocationResult.failure("Constructor execution interrupted");
        } catch (ExecutionException e) {
            return InvocationResult.failure(formatThrowable(unwrapCause(e.getCause())));
        }
    }

    /**
     * Invokes {@code methodName} on the Object Bench instance named {@code instanceName}.
     */
    public InvocationResult invokeMethod(String instanceName, String methodName, List<String> rawArgs) {
        if (instanceName == null || instanceName.isBlank()) {
            return InvocationResult.failure("Instance name must not be blank");
        }
        if (methodName == null || methodName.isBlank()) {
            return InvocationResult.failure("Method name must not be blank");
        }
        Object instance = benchStore.get(instanceName);
        if (instance == null) {
            return InvocationResult.failure("No Object Bench instance named '" + instanceName + "'");
        }
        List<String> args = rawArgs == null ? List.of() : rawArgs;

        MethodMatch match = findMatchingMethod(instance.getClass(), methodName, args);
        if (match == null) {
            return InvocationResult.failure(
                    "No matching method '" + methodName + "' on " + instance.getClass().getName()
                            + " for " + args.size() + " argument(s)"
            );
        }

        try {
            Object result = runWithTimeout(() -> {
                match.method().setAccessible(true);
                return match.method().invoke(instance, match.coercedArgs());
            });
            Class<?> returnType = match.method().getReturnType();
            if (returnType == void.class) {
                return InvocationResult.successVoid();
            }
            return InvocationResult.successValue(returnType.getName(), result);
        } catch (TimeoutException e) {
            return InvocationResult.failure("Method '" + methodName + "' timed out after " + timeoutMillis + " ms");
        } catch (CancellationException e) {
            return InvocationResult.failure("Method '" + methodName + "' execution cancelled");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return InvocationResult.failure("Method execution interrupted");
        } catch (ExecutionException e) {
            return InvocationResult.failure(formatThrowable(unwrapCause(e.getCause())));
        }
    }

    /**
     * Executes {@code className.main(String[] args)} while capturing standard streams and stack frames.
     */
    public InvocationResult runMain(String className, String[] args, Consumer<TerminalEvent> listener) {
        if (className == null || className.isBlank()) {
            return InvocationResult.failure("Class name must not be blank");
        }
        String[] safeArgs = args == null ? new String[0] : args;
        Consumer<TerminalEvent> safeListener = listener == null ? event -> {} : listener;

        Class<?> targetClass;
        Method mainMethod;
        try {
            targetClass = Class.forName(className, true, classLoader);
            mainMethod = targetClass.getMethod("main", String[].class);
            if (!Modifier.isStatic(mainMethod.getModifiers())) {
                return InvocationResult.failure(className + ".main(String[]) must be static");
            }
        } catch (ClassNotFoundException | LinkageError e) {
            return InvocationResult.failure("Failed to load class " + className + ": " + e.getMessage());
        } catch (NoSuchMethodException e) {
            return InvocationResult.failure("No main(String[]) method found on " + className);
        }

        safeListener.accept(TerminalEvent.methodCall(className + ".main(" + Arrays.toString(safeArgs) + ")"));

        synchronized (SYSTEM_STREAM_LOCK) {
            PrintStream originalOut = System.out;
            PrintStream originalErr = System.err;
            InputStream originalIn = System.in;

            QueueInputStream stdinStream = new QueueInputStream();
            EventBufferStream outBuffer = new EventBufferStream(TerminalEvent.Kind.STDOUT, safeListener);
            EventBufferStream errBuffer = new EventBufferStream(TerminalEvent.Kind.STDERR, safeListener);
            PrintStream capturedOut;
            PrintStream capturedErr;
            try {
                String utf8 = StandardCharsets.UTF_8.name();
                capturedOut = new PrintStream(outBuffer, true, utf8);
                capturedErr = new PrintStream(errBuffer, true, utf8);
            } catch (UnsupportedEncodingException e) {
                throw new AssertionError("UTF-8 encoding is required", e);
            }

            this.activeStdin = stdinStream;
            this.activeListener = safeListener;

            System.setOut(capturedOut);
            System.setErr(capturedErr);
            System.setIn(stdinStream);

            ExecutorService executor = newDaemonExecutor();
            Future<?> future = null;
            try {
                future = executor.submit(() -> {
                    mainMethod.setAccessible(true);
                    mainMethod.invoke(null, (Object) safeArgs);
                    return null;
                });
                this.activeFuture = future;
                future.get(timeoutMillis, TimeUnit.MILLISECONDS);
                capturedOut.flush();
                capturedErr.flush();
                outBuffer.flushRemaining();
                errBuffer.flushRemaining();
                return InvocationResult.successVoid();
            } catch (TimeoutException e) {
                if (future != null) {
                    future.cancel(true);
                }
                stdinStream.close();
                return InvocationResult.failure("Execution timed out after " + timeoutMillis + " ms");
            } catch (CancellationException e) {
                if (future != null) {
                    future.cancel(true);
                }
                stdinStream.close();
                return InvocationResult.failure("Execution cancelled");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                if (future != null) {
                    future.cancel(true);
                }
                stdinStream.close();
                return InvocationResult.failure("Execution interrupted");
            } catch (ExecutionException e) {
                capturedOut.flush();
                capturedErr.flush();
                outBuffer.flushRemaining();
                errBuffer.flushRemaining();
                Throwable cause = unwrapCause(e.getCause());
                String formatted = formatThrowable(cause);
                safeListener.accept(TerminalEvent.stderr(formatted));
                emitStudentStackFrames(cause, safeListener);
                return InvocationResult.failure(formatted);
            } finally {
                stdinStream.close();
                System.setOut(originalOut);
                System.setErr(originalErr);
                System.setIn(originalIn);
                this.activeFuture = null;
                this.activeStdin = null;
                this.activeListener = null;
                executor.shutdownNow();
            }
        }
    }

    /**
     * Sends a live line of input to the currently running {@code main} execution's {@code System.in}.
     */
    public void writeStdinLine(String line) {
        String text = line == null ? "" : line;
        QueueInputStream stdin = this.activeStdin;
        Consumer<TerminalEvent> listener = this.activeListener;
        if (listener != null) {
            listener.accept(TerminalEvent.stdinEcho(text));
        }
        if (stdin != null) {
            stdin.offerLine(text);
        }
    }

    /**
     * Cancels any active execution and clears all instances from the {@link ObjectBenchStore}.
     */
    public void resetVm() {
        Future<?> future = this.activeFuture;
        if (future != null) {
            future.cancel(true);
        }
        QueueInputStream stdin = this.activeStdin;
        if (stdin != null) {
            stdin.close();
        }
        benchStore.clear();
    }

    private <T> T runWithTimeout(Callable<T> task)
            throws ExecutionException, InterruptedException, TimeoutException {
        ExecutorService executor = newDaemonExecutor();
        Future<T> future = executor.submit(task);
        this.activeFuture = future;
        try {
            return future.get(timeoutMillis, TimeUnit.MILLISECONDS);
        } catch (TimeoutException | InterruptedException e) {
            future.cancel(true);
            throw e;
        } finally {
            this.activeFuture = null;
            executor.shutdownNow();
        }
    }

    private static ExecutorService newDaemonExecutor() {
        return Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "bluej-runner-exec");
            thread.setDaemon(true);
            return thread;
        });
    }

    private static void emitStudentStackFrames(Throwable cause, Consumer<TerminalEvent> listener) {
        for (StackTraceElement element : cause.getStackTrace()) {
            if (isStudentFrame(element)) {
                StackFrameRef frame = new StackFrameRef(
                        element.getClassName(),
                        element.getMethodName(),
                        element.getFileName(),
                        element.getLineNumber()
                );
                listener.accept(TerminalEvent.stackFrame(frame));
            }
        }
    }

    private static boolean isStudentFrame(StackTraceElement element) {
        String className = element.getClassName();
        return !className.startsWith("java.")
                && !className.startsWith("javax.")
                && !className.startsWith("jdk.")
                && !className.startsWith("sun.")
                && !className.startsWith("dev.bluej.android.runner.");
    }

    private static Throwable unwrapCause(Throwable throwable) {
        Throwable current = throwable;
        while (current instanceof InvocationTargetException && current.getCause() != null) {
            current = current.getCause();
        }
        return current;
    }

    private static String formatThrowable(Throwable throwable) {
        if (throwable == null) {
            return "Unknown error";
        }
        String message = throwable.getMessage();
        return message == null || message.isBlank()
                ? throwable.getClass().getName()
                : throwable.getClass().getName() + ": " + message;
    }

    private static ConstructorMatch findMatchingConstructor(Class<?> targetClass, List<String> rawArgs) {
        for (Constructor<?> ctor : targetClass.getConstructors()) {
            Object[] coerced = coerceArgs(ctor.getParameterTypes(), rawArgs);
            if (coerced != null) {
                return new ConstructorMatch(ctor, coerced);
            }
        }
        return null;
    }

    private static MethodMatch findMatchingMethod(Class<?> targetClass, String methodName, List<String> rawArgs) {
        for (Method method : targetClass.getMethods()) {
            if (!method.getName().equals(methodName)) {
                continue;
            }
            Object[] coerced = coerceArgs(method.getParameterTypes(), rawArgs);
            if (coerced != null) {
                return new MethodMatch(method, coerced);
            }
        }
        return null;
    }

    private static Object[] coerceArgs(Class<?>[] paramTypes, List<String> rawArgs) {
        if (paramTypes.length != rawArgs.size()) {
            return null;
        }
        Object[] result = new Object[paramTypes.length];
        for (int i = 0; i < paramTypes.length; i++) {
            Object coerced = coerceValue(rawArgs.get(i), paramTypes[i]);
            if (coerced == COERCE_FAILED) {
                return null;
            }
            result[i] = coerced;
        }
        return result;
    }

    private static Object coerceValue(String raw, Class<?> targetType) {
        if (targetType == String.class) {
            return raw;
        }
        if (raw == null) {
            return targetType.isPrimitive() ? COERCE_FAILED : null;
        }
        String trimmed = raw.trim();
        try {
            if (targetType == int.class || targetType == Integer.class) {
                return Integer.parseInt(trimmed);
            }
            if (targetType == long.class || targetType == Long.class) {
                return Long.parseLong(trimmed);
            }
            if (targetType == double.class || targetType == Double.class) {
                return Double.parseDouble(trimmed);
            }
            if (targetType == float.class || targetType == Float.class) {
                return Float.parseFloat(trimmed);
            }
            if (targetType == short.class || targetType == Short.class) {
                return Short.parseShort(trimmed);
            }
            if (targetType == byte.class || targetType == Byte.class) {
                return Byte.parseByte(trimmed);
            }
            if (targetType == boolean.class || targetType == Boolean.class) {
                if ("true".equalsIgnoreCase(trimmed)) {
                    return Boolean.TRUE;
                }
                if ("false".equalsIgnoreCase(trimmed)) {
                    return Boolean.FALSE;
                }
                return COERCE_FAILED;
            }
            if (targetType == char.class || targetType == Character.class) {
                return raw.length() == 1 ? raw.charAt(0) : COERCE_FAILED;
            }
        } catch (NumberFormatException ignored) {
            return COERCE_FAILED;
        }
        return COERCE_FAILED;
    }

    private record ConstructorMatch(Constructor<?> constructor, Object[] coercedArgs) {
    }

    private record MethodMatch(Method method, Object[] coercedArgs) {
    }

    private static void checkBounds(byte[] b, int off, int len) {
        if (b == null) {
            throw new NullPointerException("Buffer must not be null");
        }
        if (off < 0 || len < 0 || off > b.length - len) {
            throw new IndexOutOfBoundsException();
        }
    }

    /**
     * OutputStream that emits {@link TerminalEvent}s per line or explicit flush.
     */
    private static final class EventBufferStream extends OutputStream {
        private final TerminalEvent.Kind kind;
        private final Consumer<TerminalEvent> listener;
        private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();

        EventBufferStream(TerminalEvent.Kind kind, Consumer<TerminalEvent> listener) {
            this.kind = kind;
            this.listener = listener;
        }

        @Override
        public synchronized void write(int b) {
            if (b == '\n') {
                emitBuffer();
            } else if (b != '\r') {
                buffer.write(b);
            }
        }

        @Override
        public synchronized void write(byte[] b, int off, int len) {
            checkBounds(b, off, len);
            for (int i = 0; i < len; i++) {
                write(b[off + i]);
            }
        }

        @Override
        public synchronized void flush() {
            flushRemaining();
        }

        synchronized void flushRemaining() {
            if (buffer.size() > 0) {
                emitBuffer();
            }
        }

        private void emitBuffer() {
            String text = new String(buffer.toByteArray(), StandardCharsets.UTF_8);
            buffer.reset();
            listener.accept(new TerminalEvent(kind, text));
        }
    }

    /**
     * Blocking queue-backed InputStream for feeding live stdin lines across threads.
     */
    private static final class QueueInputStream extends InputStream {
        private final BlockingQueue<Integer> queue = new LinkedBlockingQueue<>();
        private volatile boolean closed = false;

        void offerLine(String line) {
            if (closed) {
                return;
            }
            byte[] bytes = (line + "\n").getBytes(StandardCharsets.UTF_8);
            for (byte b : bytes) {
                queue.offer(b & 0xFF);
            }
        }

        @Override
        public int read() throws IOException {
            if (closed && queue.isEmpty()) {
                return -1;
            }
            try {
                Integer next = queue.take();
                return next == null ? -1 : next;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return -1;
            }
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            checkBounds(b, off, len);
            if (len == 0) {
                return 0;
            }
            int first = read();
            if (first == -1) {
                return -1;
            }
            b[off] = (byte) first;
            int count = 1;
            while (count < len) {
                Integer next = queue.poll();
                if (next == null) {
                    break;
                }
                if (next == -1) {
                    queue.offer(-1);
                    break;
                }
                b[off + count] = next.byteValue();
                count++;
            }
            return count;
        }

        @Override
        public void close() {
            if (!closed) {
                closed = true;
                queue.offer(-1);
            }
        }
    }
}
