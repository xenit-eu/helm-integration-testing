package com.contentgrid.helm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

@Timeout(30)
class HelmRunTest {

    @Test
    void runsLocalChart(@TempDir Path workingDirectory) throws Exception {
        Files.writeString(workingDirectory.resolve("Chart.yaml"), """
                apiVersion: v2
                name: test
                type: application
                version: 1.2.3
                appVersion: "5.6.7"
                """);
        var helm = Helm.builder()
                .withWorkingDirectory(workingDirectory)
                .build();

        var dependencyResult = helm.run(Duration.ofSeconds(30), "dependency", "build", "--skip-refresh");
        assertThat(dependencyResult.exitCode()).isZero();

        var packageResult = helm.run(Duration.ofSeconds(30), "package", ".");
        assertThat(packageResult.exitCode()).isZero();
        assertThat(workingDirectory.resolve("test-1.2.3.tgz")).exists();
    }

    @Test
    void templateReturnsRawOutput(@TempDir Path workingDirectory) throws Exception {
        Files.writeString(workingDirectory.resolve("Chart.yaml"), """
                apiVersion: v2
                name: test
                type: application
                version: 1.2.3
                appVersion: "5.6.7"
                """);
        var templates = Files.createDirectories(workingDirectory.resolve("templates"));
        Files.writeString(templates.resolve("configmap.yaml"), """
                apiVersion: v1
                kind: ConfigMap
                metadata:
                  name: test
                """);
        var helm = Helm.builder()
                .withWorkingDirectory(workingDirectory)
                .build();

        CommandResult result = helm.run(Duration.ofSeconds(30), "template", "release", ".");

        var expected = """
                ---
                # Source: test/templates/configmap.yaml
                apiVersion: v1
                kind: ConfigMap
                metadata:
                  name: test
                """;
        assertThat(result).isEqualTo(new CommandResult(0, expected, ""));
        assertThat(result.requireSuccess()).isEqualTo(expected);
    }

    @Test
    void failedTemplate(@TempDir Path workingDirectory) {
        var helm = Helm.builder()
                .withWorkingDirectory(workingDirectory)
                .build();

        var result = helm.run(Duration.ofSeconds(30), "template", "missing-chart");

        assertThat(result.exitCode()).isNotZero();
        assertThat(result.stderr()).contains("missing-chart");
        assertThatThrownBy(result::requireSuccess)
                .isInstanceOf(CommandException.class)
                .hasMessage(result.stderr())
                .satisfies(e -> assertThat(((CommandException) e).exitCode()).isEqualTo(result.exitCode()));
    }

    @Test
    void rejectsInvalidCalls() {
        var helm = Helm.builder().build();

        assertThatIllegalArgumentException().isThrownBy(() -> helm.run(Duration.ZERO, "version"));
        assertThatIllegalArgumentException().isThrownBy(() -> helm.run(Duration.ofSeconds(-1), "version"));
        assertThatIllegalArgumentException().isThrownBy(() -> helm.run(null, "version"));
        assertThatIllegalArgumentException().isThrownBy(() -> helm.run(Duration.ofSeconds(1)));
    }

    @Test
    void usesPrivateRepositories(@TempDir Path tempDirectory) throws Exception {
        var workingDirectory = Files.createDirectory(tempDirectory.resolve("work"));
        var cache = Files.createDirectory(tempDirectory.resolve("cache"));
        var config = Files.createFile(tempDirectory.resolve("repositories.yaml"));

        var helm = Helm.builder()
                .withWorkingDirectory(workingDirectory)
                .withRepositoryConfig(config)
                .withRepositoryCache(cache)
                .build();

        var result = helm.run(Duration.ofSeconds(10), "env");

        assertThat(result.exitCode()).isZero();
        assertThat(result.stdout()).contains(cache.toAbsolutePath().toString(), config.toAbsolutePath().toString());
        assertThat(result.stdout()).contains("HELM_REPOSITORY_CONFIG=\"" + config.toAbsolutePath() + "\"");
        assertThat(result.stdout()).contains("HELM_REPOSITORY_CACHE=\"" + cache.toAbsolutePath() + "\"");
        assertThat(Helm.builder().build().environment()).doesNotContainKey("HELM_REPOSITORY_CACHE");
    }
}
