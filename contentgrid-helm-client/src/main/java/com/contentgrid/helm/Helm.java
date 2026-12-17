package com.contentgrid.helm;

import com.contentgrid.helm.impl.DefaultHelmBuilder;
import java.time.Duration;
import java.util.Map;

public interface Helm {

    HelmListCommand list();

    HelmDependencyCommand dependency();

    HelmRepositoryCommand repository();

    HelmInstallCommand install();

    HelmUninstallCommand uninstall();

    HelmTemplateCommand template();

    /**
     * Run a Helm command with a process timeout and capture both output streams.
     * Arguments are passed literally, without a shell or the Helm executable name.
     * The timeout bounds the process execution and output collection together, and is
     * separate from Helm's own {@code --timeout} flag.
     *
     * @param timeout maximum time to wait for the process and its output collection; must be positive
     * @param args command and arguments passed to Helm
     * @return process exit code and unmodified UTF-8 stdout and stderr; call {@link CommandResult#requireSuccess()}
     *         to obtain stdout or throw {@link CommandException} on a nonzero exit code
     * @throws IllegalArgumentException if timeout is not positive or no command argument is given
     * @throws IllegalStateException if the process times out or is interrupted
     */
    CommandResult run(Duration timeout, String... args);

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

