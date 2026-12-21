package com.contentgrid.helm.impl;

import com.contentgrid.helm.CommandResult;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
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
        var descendants = ConcurrentHashMap.<ProcessHandle>newKeySet();
        var workers = Executors.newScheduledThreadPool(3, task -> {
            var thread = new Thread(task, "process-runner");
            thread.setDaemon(true);
            return thread;
        });
        var completed = false;
        var interrupted = false;
        try {
            // Once the parent exits, children holding its pipes open are no longer discoverable.
            if (process.isAlive()) {
                workers.scheduleWithFixedDelay(() -> {
                    descendants.removeIf(handle -> !handle.isAlive());
                    if (process.isAlive()) {
                        process.descendants().forEach(descendants::add);
                    }
                }, 0, 250, TimeUnit.MILLISECONDS);
            }
            try {
                process.getOutputStream().close();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            var stdout = CompletableFuture.supplyAsync(() -> readUtf8(stdoutStream), workers);
            var stderr = CompletableFuture.supplyAsync(() -> readUtf8(stderrStream), workers);
            try {
                var allDone = failFastAllOf(process.onExit(), stdout, stderr);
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
                    terminate(process, descendants);
                }
            } finally {
                workers.shutdownNow();
                if (!completed) {
                    closeQuietly(stdoutStream);
                    closeQuietly(stderrStream);
                }
                if (interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
        }
    }

    private static CompletableFuture<Void> failFastAllOf(CompletableFuture<?>... tasks) {
        var allDone = CompletableFuture.allOf(tasks);
        // allOf alone delays a reader failure until the process and the other reader finish.
        for (var task : tasks) {
            task.whenComplete((result, failure) -> {
                if (failure != null) {
                    allDone.completeExceptionally(failure);
                }
            });
        }
        return allDone;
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

    private static void terminate(Process process, Set<ProcessHandle> descendants) {
        if (!process.isAlive() && descendants.isEmpty()) {
            return;
        }
        if (process.isAlive()) {
            process.descendants().forEach(descendants::add);
        }
        descendants.forEach(ProcessHandle::destroy);
        if (process.isAlive()) {
            process.destroy();
        }
        try {
            if (!awaitExit(process, descendants)) {
                forceStop(process, descendants);
                awaitExit(process, descendants);
            }
        } catch (InterruptedException e) {
            forceStop(process, descendants);
            Thread.currentThread().interrupt();
        }
    }

    private static void forceStop(Process process, Set<ProcessHandle> descendants) {
        descendants.stream().filter(ProcessHandle::isAlive).forEach(ProcessHandle::destroyForcibly);
        if (process.isAlive()) {
            process.destroyForcibly();
        }
    }

    private static boolean awaitExit(Process process, Set<ProcessHandle> descendants) throws InterruptedException {
        var exits = descendants.stream().filter(ProcessHandle::isAlive)
                .map(ProcessHandle::onExit).toArray(CompletableFuture<?>[]::new);
        try {
            CompletableFuture.allOf(process.onExit(), CompletableFuture.allOf(exits)).get(1, TimeUnit.SECONDS);
            return true;
        } catch (TimeoutException | ExecutionException e) {
            return false;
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
