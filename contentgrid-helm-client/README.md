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

## Running arbitrary Helm commands

For Helm commands without a typed wrapper, such as `dependency build --skip-refresh` or `template`, use
`Helm.run(timeout, args...)`. Arguments are passed literally to `helm` without a shell.

```java
CommandResult result = helm.run(Duration.ofSeconds(30), "template", "my-chart");
String manifest = result.requireSuccess(); // unmodified stdout, including final newlines
```

`run` returns a `CommandResult` with the process exit code and both output streams unmodified as UTF-8,
including final newlines and nonzero results; it does not throw on a nonzero exit code.
`CommandResult.requireSuccess()` returns stdout unchanged when the exit code is zero and throws a checked
`CommandException` on failure. The exception carries the exit code and its message is stderr:

```java
var result = helm.run(Duration.ofSeconds(30), "template", "missing-chart");
assertThat(result.exitCode()).isNotZero();
assertThat(result.stderr()).contains("missing-chart");
try {
    result.requireSuccess();
} catch (CommandException e) {
    assertThat(e.exitCode()).isEqualTo(result.exitCode());
    assertThat(e).hasMessage(result.stderr());
}
```

Typed commands use the same result contract internally: they run without a process timeout, throw
`CommandException` on a nonzero exit code, and preserve their line formatting.

Process start or I/O failures, timeouts and interruption are exceptions, not synthetic exit codes.

The `timeout` parameter bounds the process execution and output collection together. When it expires, or
when the calling thread is interrupted, the process is terminated and `IllegalStateException` is thrown.
This process timeout is separate from Helm's own `--timeout` flag, which limits Helm operations.

`withRepositoryConfig(Path)` and `withRepositoryCache(Path)` accept caller-owned paths, such as `@TempDir`
locations. The client passes their absolute paths to Helm and does not create or delete them. Using a
private cache and repository config keeps tests isolated from the user's Helm state:

```java
var helm = Helm.builder()
        .withWorkingDirectory(workingDirectory)
        .withRepositoryConfig(config)
        .withRepositoryCache(cache)
        .build();
```

When `withRepositoryCache` is not set, `HELM_REPOSITORY_CACHE` is not added to the Helm environment and
Helm uses its default cache. `withRepositoryConfigTempFile()` creates a temporary repository config file
that the caller is responsible for cleaning up.
