package com.contentgrid.helm;

import com.contentgrid.helm.impl.DefaultHelmBuilder;
import java.time.Duration;
import java.util.Map;

public interface Helm {

    HelmListCommand list();

    HelmDependencyCommand dependency();

    HelmRepositoryCommand repository();

    HelmInstallCommand install();

    HelmUpgradeCommand upgrade();

    HelmUninstallCommand uninstall();

    HelmTemplateCommand template();

    /**
     * Return a copy with a positive time limit for process execution and output collection.
     * The original client is unchanged. This is independent of Helm's --timeout flag.
     * Commands throw IllegalStateException on timeout. By default there is no process timeout.
     */
    Helm withProcessTimeout(Duration timeout);

    /**
     * Readonly view of the environment variables
     *
     * @return env vars
     */
    Map<String, String> environment();

    static HelmBuilder builder() {
        return new DefaultHelmBuilder();
    }

}

