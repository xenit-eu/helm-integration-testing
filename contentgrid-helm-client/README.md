## Helm Client

Java wrapper around the [helm](https://helm.sh/) CLI tool

## Usage

Prerequisites: `helm` should be available in `$PATH`

```java
var helm = Helm.builder()
        .withKubeConfig(kubeconfig)
        .build();

var result = helm.install()
        .chart("nginx", "oci://registry-1.docker.io/bitnamicharts/nginx",
                InstallOption.namespace("my-nginx"),
                InstallOption.createNamespace(),
                InstallOption.version("16.0.6")
        );
```

## Building chart dependencies

For a staged chart, use a separate repository configuration file and cache directory.
`skipRefresh()` skips refreshing repository indexes during the build.

```java
var local = Helm.builder()
        .withWorkingDirectory(workDirectory)
        .withRepositoryConfig(repositoryConfig)
        .withRepositoryCache(repositoryCache)
        .build()
        .withProcessTimeout(Duration.ofMinutes(2));
local.dependency().build(chartPath, DependencyOption.skipRefresh());
```

## Upgrading an existing release

```java
helm.withProcessTimeout(Duration.ofMinutes(10)).upgrade().chart("my-release", chartPath,
        UpgradeOption.namespace("apps"),
        UpgradeOption.values(valuesFile),
        UpgradeOption.timeout("8m"));
```

`withProcessTimeout` returns a copy that retains the working directory and environment, including
`KUBECONFIG`. The positive duration limits process execution and output collection together.
The default client has no process timeout. Helm's `--timeout` limits individual Kubernetes operations.

## Inspecting template failures

Use `template().chart(...)` for normalized output and automatic failure on nonzero exit.
Use `tryChart(...)` to inspect the exit code and both UTF-8 streams, including final newlines.
`arguments(...)` passes additional flags literally, without a shell.

```java
var result = local.template().tryChart("demo", chartPath.toString(),
        TemplateFlag.namespace("apps"),
        TemplateFlag.values(valuesFile),
        TemplateFlag.arguments("--set-string", "message=hello world"));
assertThat(result.exitCode()).isZero();
assertThat(result.stdout()).contains("hello world");
```

`result.requireSuccess()` returns raw stdout or throws `CommandException` with the exit code and
stderr. Process startup and I/O failures throw `UncheckedIOException`. Timeouts and interruption
trigger cleanup and throw `IllegalStateException`.
