package com.contentgrid.helm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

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
    void failedTemplate(@TempDir Path workingDirectory) {
        var helm = Helm.builder()
                .withWorkingDirectory(workingDirectory)
                .build();

        var result = helm.run(Duration.ofSeconds(30), "template", "missing-chart");

        assertThat(result.exitCode()).isNotZero();
        assertThat(result.stderr()).contains("missing-chart");
    }

    @Test
    void rejectsInvalidCalls() {
        var helm = Helm.builder().build();

        assertThatIllegalArgumentException().isThrownBy(() -> helm.run(Duration.ZERO, "version"));
        assertThatIllegalArgumentException().isThrownBy(() -> helm.run(Duration.ofSeconds(-1), "version"));
        assertThatIllegalArgumentException().isThrownBy(() -> helm.run(Duration.ofSeconds(1)));
    }
}
