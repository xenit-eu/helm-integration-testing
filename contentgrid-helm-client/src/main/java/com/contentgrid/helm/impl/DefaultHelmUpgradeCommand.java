package com.contentgrid.helm.impl;

import com.contentgrid.helm.HelmUpgradeCommand;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import tools.jackson.databind.json.JsonMapper;

@RequiredArgsConstructor
class DefaultHelmUpgradeCommand implements HelmUpgradeCommand {

    private final CommandExecutor executor;
    private final JsonMapper jsonMapper;

    @Override
    @SneakyThrows
    public void chart(String name, String chart, UpgradeOption... options) {
        var args = new ArrayList<>(List.of(name, chart));
        var handler = new DefaultInstallOptionsHandler(args, jsonMapper, true);
        for (var option : options) {
            option.apply(handler);
        }
        executor.run("upgrade", args).requireSuccess();
    }
}
