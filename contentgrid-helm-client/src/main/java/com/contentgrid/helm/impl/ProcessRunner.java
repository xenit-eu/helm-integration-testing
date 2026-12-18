package com.contentgrid.helm.impl;

import com.contentgrid.helm.CommandResult;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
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
        var readers = Executors.newFixedThreadPool(2, task -> {
            var thread = new Thread(task, "process-reader");
            thread.setDaemon(true);
            return thread;
        });
        var completed = false;
        var interrupted = false;
        try {
            try {
                process.getOutputStream().close();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            var stdout = CompletableFuture.supplyAsync(() -> readUtf8(stdoutStream), readers);
            var stderr = CompletableFuture.supplyAsync(() -> readUtf8(stderrStream), readers);
            try {
                var allDone = CompletableFuture.allOf(process.onExit(), stdout, stderr);
                if (timeout == null) {
                    allDone.get();
                } else {
                    allDone.get(TimeUnit.NANOSECONDS.convert(timeout), TimeUnit.NANOSECONDS);
                }
            } catch (TimeoutException e) {
                throw new IllegalStateException("Timed out waiting for process", e);
            } catch (InterruptedException e) {
                interrupted = true;
                throw new IllegalStateException("Interrupted while waiting for process", e);
            } catch (ExecutionException e) {
                throw propagate(e.getCause());
            }
            completed = true;
            return new CommandResult(process.exitValue(), stdout.join(), stderr.join());
        } finally {
            try {
                if (!completed) {
                    terminate(process);
                    closeQuietly(stdoutStream);
                    closeQuietly(stderrStream);
                }
            } finally {
                readers.shutdownNow();
                if (interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
        }
    }

    private static RuntimeException propagate(Throwable failure) {
        var cause = failure;
        while ((cause instanceof CompletionException || cause instanceof ExecutionException)
                && cause.getCause() != null) {
            cause = cause.getCause();
        }
        if (cause instanceof IOException io) {
            return new UncheckedIOException(io);
        }
        if (cause instanceof RuntimeException runtime) {
            return runtime;
        }
        return new IllegalStateException("Failed to collect process output", cause);
    }

    private static String readUtf8(InputStream stream) {
        try (stream) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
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

    private static void closeQuietly(InputStream stream) {
        try {
            stream.close();
        } catch (IOException ignored) {
            // The stream is being abandoned after the process was stopped.
        }
    }
}
