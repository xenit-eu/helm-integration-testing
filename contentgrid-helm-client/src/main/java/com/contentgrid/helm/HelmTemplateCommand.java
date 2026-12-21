package com.contentgrid.helm;

import com.contentgrid.helm.HelmInstallCommand.InstallOptionsHandler;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.Map;
import lombok.Value;

public interface HelmTemplateCommand {

    TemplateResult chart(String name, String chart, TemplateFlag... flags);

    /**
     * Render a chart and return its exit code and unmodified output streams, including on nonzero exit.
     * @throws UncheckedIOException if the process cannot start or its streams cannot be read
     * @throws IllegalStateException on timeout or interruption
     */
    CommandResult tryChart(String name, String chart, TemplateFlag... flags);

    interface TemplateFlag {

        void apply(TemplateFlagHandler handler);

        static TemplateFlag namespace(String namespace) {
            return handler -> handler.namespace(namespace);
        }

        static TemplateFlag values(Map<String, Object> values) {
            return handler -> handler.values(values);
        }

        static TemplateFlag values(Path file) {
            return handler -> handler.values(file);
        }

        /** Append literal arguments for additional template flags. */
        static TemplateFlag arguments(String... args) {
            return handler -> handler.arguments(args);
        }

        static TemplateFlag version(String version) {
            return handler -> handler.version(version);
        }

        static TemplateFlag repo(String repositoryUrl) {
            return handler -> handler.repository(repositoryUrl);
        }

        static TemplateFlag outputDir(Path outputDir) {
            return handler -> handler.outputDirectory(outputDir);
        }
    }

    interface TemplateFlagHandler extends InstallOptionsHandler {

        void repository(String repositoryUrl);

        void outputDirectory(Path outputDir);
    }

    @Value
    class TemplateResult {
        String output;
    }
}

