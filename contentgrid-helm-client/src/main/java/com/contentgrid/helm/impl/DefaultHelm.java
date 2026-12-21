package com.contentgrid.helm.impl;

import com.contentgrid.helm.CommandResult;
import com.contentgrid.helm.Helm;
import com.contentgrid.helm.HelmDependencyCommand;
import com.contentgrid.helm.HelmInstallCommand;
import com.contentgrid.helm.HelmListCommand;
import com.contentgrid.helm.HelmRepositoryCommand;
import com.contentgrid.helm.HelmTemplateCommand;
import com.contentgrid.helm.HelmUninstallCommand;
import java.time.Duration;
import java.util.Map;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.json.JsonMapper;

@Slf4j
@RequiredArgsConstructor
class DefaultHelm implements Helm {


    @NonNull
    private final CommandExecutor executor;

    @NonNull
    private final JsonMapper jsonMapper;


    @Override
    public HelmListCommand list() {
        return new DefaultHelmListCommand(this.executor, this.jsonMapper);
    }

    @Override
    public HelmDependencyCommand dependency() {
        return new DefaultHelmDependencyCommand(this.executor);
    }

    @Override
    public HelmRepositoryCommand repository() {
        return new DefaultHelmRepositoryCommand(this.executor, this.jsonMapper);
    }

    @Override
    public HelmInstallCommand install() {
        return new DefaultHelmInstallCommand(this.executor, this.jsonMapper);
    }

    @Override
    public HelmUninstallCommand uninstall() {
        return new DefaultHelmUninstallCommand(this.executor);
    }

    @Override
    public HelmTemplateCommand template() {
        return new DefaultHelmTemplateCommand(this.executor, this.jsonMapper);
    }

    @Override
    public CommandResult run(Duration timeout, String... args) {
        return this.executor.run(timeout, args);
    }

    @Override
    public Map<String, String> environment() {
        return this.executor.environment();
    }

}
