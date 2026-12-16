package com.contentgrid.helm.impl;

import com.contentgrid.helm.HelmResult;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;

public interface CommandExecutor {

    /**
     * Readonly view of the environment variables
     *
     * @return env vars
     */
    Map<String, String> environment();

    Process exec(String command, List<String> args);

    /**
     * Execute a command and capture its stdout and stderr separately as UTF-8.
     *
     * @param timeout maximum time for the process to finish and its output to be collected; must be positive
     * @param command command to execute
     * @param args arguments passed literally to the command
     * @return process exit code and captured output
     * @throws IllegalArgumentException if timeout is not positive, command is missing or args is null
     * @throws IllegalStateException if the command times out or is interrupted
     */
    default HelmResult run(Duration timeout, String command, List<String> args) {
        if (timeout == null || timeout.isZero() || timeout.isNegative()) {
            throw new IllegalArgumentException("timeout must be positive");
        }
        if (command == null || command.isEmpty()) {
            throw new IllegalArgumentException("command is required");
        }
        if (args == null) {
            throw new IllegalArgumentException("args must not be null");
        }
        return capture(this, command, args, timeout);
    }

    default String call(String command, String ... args) throws CommandException {
        return call(command, List.of(args));
    }

    default String call(String command, List<String> args) throws CommandException {
        var result = capture(this, command, args, null);
        if (result.exitCode() != 0) {
            throw new CommandException(result.exitCode(), result.stderr());
        }
        return result.stdout().lines().collect(Collectors.joining(System.lineSeparator()));
    }

    private static HelmResult capture(CommandExecutor executor, String command, List<String> args, Duration timeout) {
        var process = executor.exec(command, args);
        var stdoutStream = process.getInputStream();
        var stderrStream = process.getErrorStream();
        FutureTask<String> stdoutTask = new FutureTask<>(() -> readUtf8(stdoutStream));
        FutureTask<String> stderrTask = new FutureTask<>(() -> readUtf8(stderrStream));
        var stdoutThread = new Thread(stdoutTask, "helm-stdout-reader");
        var stderrThread = new Thread(stderrTask, "helm-stderr-reader");
        stdoutThread.setDaemon(true);
        stderrThread.setDaemon(true);
        var completed = false;
        var interrupted = false;
        try {
            try {
                process.getOutputStream().close();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            stdoutThread.start();
            stderrThread.start();

            var deadlineNanos = timeout == null ? Long.MAX_VALUE : saturatedDeadlineNanos(timeout);
            if (!awaitProcess(process, timeout, deadlineNanos)) {
                throw new IllegalStateException("Timed out waiting for Helm process");
            }
            var stdout = awaitOutput(stdoutTask, timeout, deadlineNanos);
            var stderr = awaitOutput(stderrTask, timeout, deadlineNanos);

            completed = true;
            return new HelmResult(process.exitValue(), stdout, stderr);
        } catch (InterruptedException e) {
            interrupted = true;
            throw new IllegalStateException("Interrupted while waiting for Helm process", e);
        } finally {
            if (!completed) {
                cleanup(process, stdoutTask, stderrTask, stdoutThread, stderrThread, stdoutStream, stderrStream);
            }
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private static long saturatedDeadlineNanos(Duration timeout) {
        try {
            return Math.addExact(System.nanoTime(), timeout.toNanos());
        } catch (ArithmeticException overflow) {
            return Long.MAX_VALUE;
        }
    }

    private static long remainingNanos(long deadlineNanos) {
        if (deadlineNanos == Long.MAX_VALUE) {
            return Long.MAX_VALUE;
        }
        return deadlineNanos - System.nanoTime();
    }

    private static boolean awaitProcess(Process process, Duration timeout, long deadlineNanos) throws InterruptedException {
        if (timeout == null) {
            process.waitFor();
            return true;
        }
        var remaining = remainingNanos(deadlineNanos);
        if (remaining <= 0) {
            return !process.isAlive();
        }
        return process.waitFor(remaining, TimeUnit.NANOSECONDS);
    }

    private static String awaitOutput(FutureTask<String> output, Duration timeout, long deadlineNanos)
            throws InterruptedException {
        try {
            if (timeout == null) {
                return output.get();
            }
            var remaining = Math.max(0, remainingNanos(deadlineNanos));
            return output.get(remaining, TimeUnit.NANOSECONDS);
        } catch (TimeoutException e) {
            throw new IllegalStateException("Timed out collecting Helm process output");
        } catch (ExecutionException e) {
            var cause = e.getCause();
            if (cause instanceof IOException io) {
                throw new UncheckedIOException(io);
            }
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new IllegalStateException("Failed to collect Helm process output", cause);
        }
    }

    private static String readUtf8(InputStream stream) throws IOException {
        try (stream) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static void cleanup(Process process, FutureTask<String> stdoutTask, FutureTask<String> stderrTask,
            Thread stdoutThread, Thread stderrThread, InputStream stdoutStream, InputStream stderrStream) {
        terminate(process);
        stdoutTask.cancel(true);
        stderrTask.cancel(true);
        if (!awaitThread(stdoutThread, 1, TimeUnit.SECONDS)) {
            closeQuietly(stdoutStream);
            awaitThread(stdoutThread, 1, TimeUnit.SECONDS);
        }
        if (!awaitThread(stderrThread, 1, TimeUnit.SECONDS)) {
            closeQuietly(stderrStream);
            awaitThread(stderrThread, 1, TimeUnit.SECONDS);
        }
        closeQuietly(stdoutStream);
        closeQuietly(stderrStream);
    }

    private static void terminate(Process process) {
        if (!process.isAlive()) {
            return;
        }
        process.descendants().forEach(ProcessHandle::destroy);
        process.destroy();
        try {
            if (!process.waitFor(1, TimeUnit.SECONDS)) {
                process.descendants().forEach(ProcessHandle::destroyForcibly);
                process.destroyForcibly();
                process.waitFor(1, TimeUnit.SECONDS);
            }
        } catch (InterruptedException e) {
            process.descendants().forEach(ProcessHandle::destroyForcibly);
            process.destroyForcibly();
            Thread.currentThread().interrupt();
        }
    }

    private static boolean awaitThread(Thread thread, long timeout, TimeUnit unit) {
        try {
            thread.join(unit.toMillis(timeout));
            return !thread.isAlive();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return !thread.isAlive();
        }
    }

    private static void closeQuietly(InputStream stream) {
        try {
            stream.close();
        } catch (IOException ignored) {
            // The stream is being abandoned after the process was stopped.
        }
    }

    class CommandException extends Exception {

        private final long exitCode;

        public CommandException(long exitCode, String reason) {
            super(reason);
            this.exitCode = exitCode;
        }
    }
}
