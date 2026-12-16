package com.contentgrid.helm;

import java.nio.file.Path;

public interface HelmBuilder {

    Helm build();

    HelmBuilder withRepositoryConfigTempFile();

    HelmBuilder withWorkingDirectory(Path workingDirectory);

    HelmBuilder withKubeConfig(Path kubeConfig);

    HelmBuilder withNamespace(String namespace);

    HelmBuilder withDataHome(Path dataHome);

    HelmBuilder withRepositoryConfig(Path repositoryConfig);

    /**
     * Set a caller-owned directory for Helm's cached chart repositories.
     * When set, the absolute path is passed to Helm as {@code HELM_REPOSITORY_CACHE};
     * the client neither creates nor removes the directory. When unset, Helm uses its default.
     *
     * @param repositoryCache repository cache directory, or {@code null} to use Helm's default
     * @return a builder with the repository cache configured
     */
    HelmBuilder withRepositoryCache(Path repositoryCache);
}
