package com.contentgrid.helm.impl;

import com.contentgrid.helm.CommandResult;
import com.contentgrid.helm.HelmTemplateCommand;
import com.contentgrid.helm.HelmTemplateCommand.TemplateFlagHandler;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import tools.jackson.databind.json.JsonMapper;

@RequiredArgsConstructor
class DefaultHelmTemplateCommand implements HelmTemplateCommand {

    public static final String CMD_TEMPLATE = "template";
    @NonNull
    private final CommandExecutor executor;

    @NonNull
    private final JsonMapper jsonMapper;

    @Override
    @SneakyThrows
    public TemplateResult chart(String name, String chart, TemplateFlag... options) {
        var stdout = tryChart(name, chart, options).requireSuccess();
        return new TemplateResult(stdout.lines().collect(Collectors.joining(System.lineSeparator())));
    }

    @Override
    public CommandResult tryChart(String name, @NonNull String chart, TemplateFlag... flags) {

        List<String> args = new ArrayList<>();

        // name is optional with --generate-name
        boolean hasName = name != null && !name.isEmpty();
        if (hasName) {
            args.add(name);
        }

        // chart reference is required
        args.add(chart);

        var handler = new DefaultTemplateFlagHandler(args, jsonMapper, hasName);

        for (var flag : flags) {
            flag.apply(handler);
        }

        return this.executor.run(CMD_TEMPLATE, args);
    }
}

class DefaultTemplateFlagHandler extends DefaultInstallOptionsHandler implements TemplateFlagHandler {

    public DefaultTemplateFlagHandler(@NonNull List<String> arguments, @NonNull JsonMapper jsonMapper, boolean hasName) {
        super(arguments, jsonMapper, hasName);
    }

    @Override
    public void repository(String repositoryUrl) {
        arguments.add("--repo");
        arguments.add(repositoryUrl);
    }

    @Override
    public void outputDirectory(Path outputDir) {
        arguments.add("--output-dir");
        arguments.add(outputDir.toAbsolutePath().toString());
    }
}
