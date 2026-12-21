package com.contentgrid.helm;

import com.contentgrid.helm.HelmInstallCommand.InstallOptionsHandler;
import java.nio.file.Path;

public interface HelmUpgradeCommand {

    /** Upgrade an existing named release using a chart reference or path. */
    void chart(String name, String chart, UpgradeOption... options);

    default void chart(String name, Path chart, UpgradeOption... options) {
        chart(name, chart.toAbsolutePath().normalize().toString(), options);
    }

    interface UpgradeOption {
        void apply(InstallOptionsHandler handler);

        static UpgradeOption namespace(String namespace) {
            return handler -> handler.namespace(namespace);
        }

        static UpgradeOption values(Path file) {
            return handler -> handler.values(file);
        }

        /** Set Helm's timeout for individual Kubernetes operations. */
        static UpgradeOption timeout(String duration) {
            return handler -> handler.timeout(duration);
        }

        /** Append literal arguments for additional upgrade flags. */
        static UpgradeOption arguments(String... args) {
            return handler -> handler.arguments(args);
        }
    }
}
