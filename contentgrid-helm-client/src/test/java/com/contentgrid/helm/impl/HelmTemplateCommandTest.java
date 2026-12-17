package com.contentgrid.helm.impl;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.contentgrid.helm.CommandException;
import com.contentgrid.helm.Helm;
import com.contentgrid.helm.HelmTemplateCommand.TemplateFlag;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class HelmTemplateCommandTest {

    @Test
    void localChartOutputIsNormalized(@TempDir Path workingDirectory) throws Exception {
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

        var result = helm.template().chart("release", ".");

        var expected = String.join(System.lineSeparator(),
                "---",
                "# Source: test/templates/configmap.yaml",
                "apiVersion: v1",
                "kind: ConfigMap",
                "metadata:",
                "  name: test");
        Assertions.assertThat(result.getOutput()).isEqualTo(expected);
    }

    @Test
    void missingChartThrowsCommandException(@TempDir Path workingDirectory) {
        var helm = Helm.builder()
                .withWorkingDirectory(workingDirectory)
                .build();

        assertThatThrownBy(() -> helm.template().chart("release", "missing-chart"))
                .isInstanceOf(CommandException.class)
                .hasMessageContaining("missing-chart")
                .satisfies(e -> Assertions.assertThat(((CommandException) e).exitCode()).isNotZero());
    }

    @Test
    void cilium() {

        var helm = Helm.builder().build();

        var result = helm.template()
                .chart("cilium", "cilium",
                        TemplateFlag.repo("https://helm.cilium.io/"),
                        TemplateFlag.namespace("cilium"),
                        TemplateFlag.values(Map.of(
                                "operator.replicas", 1
                        )),
                        TemplateFlag.version("1.14.6")
                );

        Assertions.assertThat(result).isNotNull();
        Assertions.assertThat(result.getOutput()).isNotEmpty();
        Assertions.assertThat(result.getOutput()).contains("""
                # Source: cilium/templates/cilium-operator/deployment.yaml
                apiVersion: apps/v1
                kind: Deployment
                metadata:
                  name: cilium-operator
                  namespace: cilium
                """);
    }
}