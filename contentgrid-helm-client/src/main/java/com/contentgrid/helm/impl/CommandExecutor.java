package com.contentgrid.helm.impl;

import com.contentgrid.helm.CommandResult;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

public interface CommandExecutor {

    /**
     * Readonly view of the environment variables
     *
     * @return env vars
     */
    Map<String, String> environment();

    Process exec(String command, List<String> args);

    /**
     * Varargs convenience overload of {@link #run(String, List)}.
     *
     * @param command command to execute
     * @param args arguments passed literally to the command
     * @return process exit code and captured output
     */
    default CommandResult run(String command, String... args) {
        return run(command, List.of(args));
    }

    /**
     * Execute a command without a process timeout and capture its stdout and stderr separately as UTF-8.
     *
     * @param command command to execute
     * @param args arguments passed literally to the command
     * @return process exit code and captured output
     * @throws IllegalArgumentException if command is missing or args is null
     * @throws IllegalStateException if the command is interrupted
     */
    default CommandResult run(String command, List<String> args) {
        return ProcessRunner.run(startProcess(command, args), null);
    }

    /**
     * Varargs convenience overload of {@link #run(Duration, String, List)}.
     *
     * @param timeout maximum time for the process and output collection; must be positive
     * @param args command followed by its literal arguments
     * @return process exit code and captured output
     * @throws IllegalArgumentException if the timeout is not positive or the command is missing
     */
    default CommandResult run(Duration timeout, String... args) {
        if (args == null || args.length == 0) {
            throw new IllegalArgumentException("command is required");
        }
        return run(timeout, args[0], Arrays.asList(args).subList(1, args.length));
    }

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
    default CommandResult run(Duration timeout, String command, List<String> args) {
        if (timeout == null || timeout.isZero() || timeout.isNegative()) {
            throw new IllegalArgumentException("timeout must be positive");
        }
        return ProcessRunner.run(startProcess(command, args), timeout);
    }

    private Process startProcess(String command, List<String> args) {
        if (command == null || command.isEmpty()) {
            throw new IllegalArgumentException("command is required");
        }
        if (args == null) {
            throw new IllegalArgumentException("args must not be null");
        }
        return exec(command, args);
    }
}
