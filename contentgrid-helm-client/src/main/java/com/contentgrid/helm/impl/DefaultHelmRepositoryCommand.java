package com.contentgrid.helm.impl;

import com.contentgrid.helm.HelmRepositoryCommand;
import com.contentgrid.helm.HelmRepositoryCommand.HelmRepository;
import java.net.URI;
import java.util.List;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@RequiredArgsConstructor
class DefaultHelmRepositoryCommand implements HelmRepositoryCommand {


    private static final String CMD_REPOSITORY = "repo";
    private static final TypeReference<List<DefaultHelmRepository>> TYPEREF_REPOSITORIES = new TypeReference<>() {
    };

    @NonNull
    private final CommandExecutor executor;

    @NonNull
    private final JsonMapper jsonMapper;

    @Override
    @SneakyThrows
    public List<HelmRepository> list() {
        var stdout = this.executor.run(CMD_REPOSITORY, List.of("list", "--output", "json")).requireSuccess();

        return this.jsonMapper.readValue(stdout, TYPEREF_REPOSITORIES)
                .stream().map(HelmRepository.class::cast).toList();
    }

    @Override
    @SneakyThrows
    public void add(@NonNull String name, @NonNull URI repository) {
        this.executor.run(CMD_REPOSITORY, List.of("add", name, repository.toString())).requireSuccess();
    }
}

record DefaultHelmRepository(String name, String url) implements HelmRepository {

}
