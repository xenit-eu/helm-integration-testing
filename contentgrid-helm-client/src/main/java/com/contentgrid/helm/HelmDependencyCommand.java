package com.contentgrid.helm;

import java.net.URI;
import java.nio.file.Path;
import java.util.List;

public interface HelmDependencyCommand {

    List<HelmDependency> list(String chart);

    default List<HelmDependency> list(Path chartPath) {
        return list(chartPath.toAbsolutePath().normalize().toString());
    }

    default List<HelmDependency> list() {
        return list(".");
    }

    void build(String chart);

    void build(String chart, DependencyOption... options);

    default void build(Path chartPath, DependencyOption... options) {
        build(chartPath.toAbsolutePath().normalize().toString(), options);
    }

    interface DependencyOption {
        void apply(DependencyOptionsHandler handler);

        static DependencyOption skipRefresh() {
            return arguments("--skip-refresh");
        }

        static DependencyOption arguments(String... args) {
            return handler -> handler.arguments(args);
        }
    }

    interface DependencyOptionsHandler {
        void arguments(String... args);
    }

    default void build() {
        build(".");
    }

    default void build(Path chartPath) {
        this.build(chartPath.toAbsolutePath().normalize().toString());
    }

    interface HelmDependency {

        String name();

        String version();

        URI repository();

        String status();
    }
}

