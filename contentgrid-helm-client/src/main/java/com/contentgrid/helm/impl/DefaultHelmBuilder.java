package com.contentgrid.helm.impl;

import com.contentgrid.helm.Helm;
import com.contentgrid.helm.HelmBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;
import lombok.SneakyThrows;
import lombok.With;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.json.JsonMapper;

@Slf4j
@NoArgsConstructor
@AllArgsConstructor
public class DefaultHelmBuilder implements HelmBuilder {

    @With
    private Path workingDirectory;

    @With
    private Path kubeConfig;

    @With
    private String namespace;

    /**
     * The path to set an alternative location for storing Helm data.
     */
    @With
    private Path dataHome;

    /**
     * The path to the repositories configuration file.
     */
    @With
    private Path repositoryConfig;

    /**
     * The path to a directory for storing cached chart repositories.
     */
    @With
    private Path repositoryCache;

    /**
     * Create a builder with the given Helm settings and no repository cache.
     *
     * @param workingDirectory working directory for Helm commands, or {@code null}
     * @param kubeConfig path to the kubeconfig file, or {@code null}
     * @param namespace Kubernetes namespace, or {@code null}
     * @param dataHome Helm data directory, or {@code null}
     * @param repositoryConfig path to the repositories configuration file, or {@code null}
     */
    public DefaultHelmBuilder(Path workingDirectory, Path kubeConfig, String namespace, Path dataHome,
            Path repositoryConfig) {
        this(workingDirectory, kubeConfig, namespace, dataHome, repositoryConfig, null);
    }

    @Override
    @SneakyThrows
    public DefaultHelmBuilder withRepositoryConfigTempFile() {
        return this.withRepositoryConfig(Files.createTempFile("helm-", "-repositories.yaml"));
    }

    @Override
    public Helm build() {

        var env = createEnv();
        var exec = new ProcessBuilderHelmExecutor(env, workingDirectory != null ? workingDirectory.toFile() : null);

        var jsonMapper = JsonMapper.builder().build();

        return new DefaultHelm(exec, jsonMapper);
    }

    private Map<String, String> createEnv() {
        var env = new HashMap<String, String>();
        if (this.kubeConfig != null) {
            env.put("KUBECONFIG", this.kubeConfig.toAbsolutePath().toString());
            if (!Files.exists(this.kubeConfig)) {
                log.warn("KUBECONFIG={} - but file not found", this.kubeConfig.toAbsolutePath());
            }
        }

        if (this.namespace != null) {
            env.put("HELM_NAMESPACE", this.namespace);
        }

        if (this.dataHome != null) {
            env.put("HELM_DATA_HOME", this.dataHome.toAbsolutePath().toString());
        }

        if (this.repositoryConfig != null) {
            env.put("HELM_REPOSITORY_CONFIG", this.repositoryConfig.toAbsolutePath().toString());
        }

        if (this.repositoryCache != null) {
            env.put("HELM_REPOSITORY_CACHE", this.repositoryCache.toAbsolutePath().toString());
        }

        return env;
    }

}
