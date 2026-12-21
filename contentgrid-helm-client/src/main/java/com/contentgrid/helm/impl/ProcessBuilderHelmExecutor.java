package com.contentgrid.helm.impl;

import com.contentgrid.helm.CommandResult;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.Getter;
import lombok.experimental.Accessors;
import lombok.extern.slf4j.Slf4j;

@Slf4j
class ProcessBuilderHelmExecutor implements CommandExecutor {

    @Getter
    @Accessors(fluent = true)
    private final Map<String, String> environment;

    private final File workingDirectory;

    private final Duration processTimeout;

    ProcessBuilderHelmExecutor(Map<String, String> environment, File workingDirectory) {
        this(environment, workingDirectory, null);
    }

    private ProcessBuilderHelmExecutor(Map<String, String> environment, File workingDirectory, Duration processTimeout) {
        this.environment = Map.copyOf(environment);
        this.workingDirectory = workingDirectory;
        this.processTimeout = processTimeout;
    }

    ProcessBuilderHelmExecutor withProcessTimeout(Duration timeout) {
        if (timeout == null || timeout.isZero() || timeout.isNegative()) {
            throw new IllegalArgumentException("timeout must be positive");
        }
        return new ProcessBuilderHelmExecutor(environment, workingDirectory, timeout);
    }

    @Override
    public Process exec(String command, List<String> args) {

        ProcessBuilder builder = new ProcessBuilder();
        builder.command("helm");
        builder.command().add(command);
        builder.command().addAll(args);

        builder.environment().putAll(this.environment);
        builder.directory(this.workingDirectory);

        log.debug("$ {} {}",
                this.environment.entrySet().stream()
                        .map(entry -> entry.getKey() + "=" + entry.getValue())
                        .collect(Collectors.joining(" ")),
                String.join(" ", builder.command())
        );

        try {
            return builder.start();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public CommandResult run(String command, List<String> args) {
        var result = processTimeout == null
                ? CommandExecutor.super.run(command, args)
                : CommandExecutor.super.run(processTimeout, command, args);

        if (result.exitCode() == 0) {
            log.debug("{}", result.stdout().lines().collect(Collectors.joining(System.lineSeparator())));
        }

        return result;
    }
}
