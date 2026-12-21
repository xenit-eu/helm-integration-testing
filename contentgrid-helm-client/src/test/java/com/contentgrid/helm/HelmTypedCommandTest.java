package com.contentgrid.helm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.contentgrid.helm.HelmDependencyCommand.DependencyOption;
import com.contentgrid.helm.HelmTemplateCommand.TemplateFlag;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

@Timeout(30)
class HelmTypedCommandTest {

    @Test
    void buildsLocalDependency(@TempDir Path workingDirectory) throws Exception {
        var child = Files.createDirectory(workingDirectory.resolve("child"));
        Files.writeString(child.resolve("Chart.yaml"), "apiVersion: v2\nname: child\nversion: 1.0.0\n");
        Files.writeString(workingDirectory.resolve("Chart.yaml"), """
                apiVersion: v2
                name: test
                type: application
                version: 1.2.3
                appVersion: "5.6.7"
                dependencies:
                  - name: child
                    version: 1.0.0
                    repository: file://child
                """);
        var helm = Helm.builder()
                .withWorkingDirectory(workingDirectory)
                .build();

        helm.withProcessTimeout(Duration.ofMinutes(2)).dependency()
                .build(workingDirectory, DependencyOption.skipRefresh());
        assertThat(workingDirectory.resolve("charts/child-1.0.0.tgz")).exists();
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
                  name: {{ .Values.name }}
                data:
                  message: {{ .Values.message | quote }}
                """);
        var values = Files.writeString(workingDirectory.resolve("base values.yaml"), "name: test\n");
        var helm = Helm.builder()
                .withWorkingDirectory(workingDirectory)
                .build();

        CommandResult result = helm.withProcessTimeout(Duration.ofMinutes(2)).template().tryChart("release", ".",
                TemplateFlag.values(values), TemplateFlag.arguments("--set-string", "message=hello world"));

        var expected = """
                ---
                # Source: test/templates/configmap.yaml
                apiVersion: v1
                kind: ConfigMap
                metadata:
                  name: test
                data:
                  message: "hello world"
                """;
        assertThat(result).isEqualTo(new CommandResult(0, expected, ""));
        assertThat(result.requireSuccess()).isEqualTo(expected);
    }

    @Test
    void failedTemplate(@TempDir Path workingDirectory) {
        var helm = Helm.builder()
                .withWorkingDirectory(workingDirectory)
                .build();

        var result = helm.template().tryChart("release", "missing-chart");

        assertThat(result.exitCode()).isNotZero();
        assertThat(result.stderr()).contains("missing-chart");
        assertThatThrownBy(result::requireSuccess)
                .isInstanceOf(CommandException.class)
                .hasMessage(result.stderr())
                .satisfies(e -> assertThat(((CommandException) e).exitCode()).isEqualTo(result.exitCode()));
    }

    @Test
    void rejectsInvalidTimeouts() {
        var helm = Helm.builder().build();

        assertThatIllegalArgumentException().isThrownBy(() -> helm.withProcessTimeout(Duration.ZERO));
        assertThatIllegalArgumentException().isThrownBy(() -> helm.withProcessTimeout(Duration.ofSeconds(-1)));
        assertThatIllegalArgumentException().isThrownBy(() -> helm.withProcessTimeout(null));
    }

    @Test
    void usesRepositoryConfig(@TempDir Path tempDirectory) throws Exception {
        var workingDirectory = Files.createDirectory(tempDirectory.resolve("work"));
        var config = Files.createFile(tempDirectory.resolve("repositories.yaml"));
        var cache = Files.createDirectory(tempDirectory.resolve("cache"));

        var helm = Helm.builder()
                .withWorkingDirectory(workingDirectory)
                .withRepositoryConfig(config)
                .withRepositoryCache(cache)
                .build();

        var timed = helm.withProcessTimeout(Duration.ofNanos(1));
        assertThat(timed.environment()).containsEntry("HELM_REPOSITORY_CONFIG", config.toString())
                .containsEntry("HELM_REPOSITORY_CACHE", cache.toString());
        assertThatThrownBy(() -> timed.dependency().build())
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("Timed out");
        assertThatThrownBy(() -> helm.dependency().build()).isInstanceOf(CommandException.class);
    }
}
