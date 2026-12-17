package com.contentgrid.helm.impl;

import com.contentgrid.helm.CommandResult;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

final class ProcessRunner {

    private ProcessRunner() {
    }

    static CommandResult run(CommandExecutor executor, String command, List<String> args, Duration timeout) {
        if (command == null || command.isEmpty()) {
            throw new IllegalArgumentException("command is required");
        }
        if (args == null) {
            throw new IllegalArgumentException("args must not be null");
        }
        var process = executor.exec(command, args);
        var stdoutStream = process.getInputStream();
        var stderrStream = process.getErrorStream();
        FutureTask<String> stdoutTask = new FutureTask<>(() -> readUtf8(stdoutStream));
        FutureTask<String> stderrTask = new FutureTask<>(() -> readUtf8(stderrStream));
        var stdoutThread = new Thread(stdoutTask, "stdout-reader");
        var stderrThread = new Thread(stderrTask, "stderr-reader");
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
                throw new IllegalStateException("Timed out waiting for process");
            }
            var stdout = awaitOutput(stdoutTask, timeout, deadlineNanos);
            var stderr = awaitOutput(stderrTask, timeout, deadlineNanos);

            completed = true;
            return new CommandResult(process.exitValue(), stdout, stderr);
        } catch (InterruptedException e) {
            interrupted = true;
            throw new IllegalStateException("Interrupted while waiting for process", e);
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
            throw new IllegalStateException("Timed out collecting process output");
        } catch (ExecutionException e) {
            var cause = e.getCause();
            if (cause instanceof IOException io) {
                throw new UncheckedIOException(io);
            }
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new IllegalStateException("Failed to collect process output", cause);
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
}
