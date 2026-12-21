package com.contentgrid.helm.impl;

import com.contentgrid.helm.HelmDependencyCommand;
import com.contentgrid.helm.HelmDependencyCommand.HelmDependency;
import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;

@RequiredArgsConstructor
class DefaultHelmDependencyCommand implements HelmDependencyCommand {

    private static final String CMD_DEPENDENCY = "dependency";

    @NonNull
    private final CommandExecutor executor;

    @Override
    @SneakyThrows
    public List<HelmDependency> list(String chart) {
        var stdout = this.executor.run(CMD_DEPENDENCY, "list", chart).requireSuccess();
        var normalized = stdout.lines().collect(Collectors.joining(System.lineSeparator()));
        return Arrays.stream(normalized.split(System.lineSeparator()))
                .skip(1) // skip header
                .map(line -> {
                    String[] parts = line.split("\\s+", 4);
                    if (parts.length == 4) {
                        parts[3] = parts[3].trim(); // Trim the last part
                    } else {
                        throw new IllegalStateException("Unexpected dependency list line: " + line);
                    }
                    return parts;
                })
                .map(parts -> createHelmDependency(parts[0], parts[1], parts[2], parts[3]))
                .toList();
    }

    @Override
    public void build(@NonNull String chart) {
        build(chart, new DependencyOption[0]);
    }

    @Override
    @SneakyThrows
    public void build(String chart, DependencyOption... options) {
        var args = new ArrayList<>(List.of("build", chart));
        for (var option : options) {
            option.apply(flags -> args.addAll(List.of(flags)));
        }
        this.executor.run(CMD_DEPENDENCY, args).requireSuccess();
    }

    private static HelmDependency createHelmDependency(String name, String version, String repository, String status) {
        return new DefaultHelmDependency(name, version, URI.create(repository), status);
    }

}

record DefaultHelmDependency(String name, String version, URI repository, String status) implements HelmDependency {

}
