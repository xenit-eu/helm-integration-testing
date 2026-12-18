# Running Helm commands without a typed wrapper

Tests need to run commands such as `package`, `upgrade` and `dependency build --skip-refresh` with the same configuration as typed calls, and inspect expected failures of `template` without managing their own processes.

## Approaches

Use a shared runner: one small API covers these uses and future Helm flags. Typed methods would be easier to discover, but would need separate APIs for each command and expected failures. Adding both at once would duplicate that effort. No downstream changes or new typed commands in this PR.

For process execution, use Java 17 futures instead of tracking a deadline across three separate waits. This removes the time arithmetic without introducing a library such as zt-exec, whose stream error and interruption handling differs from the client contract.

## Process execution

- Drain stdout and stderr concurrently on two dedicated readers per invocation. Combine their futures with `Process.onExit()` using `CompletableFuture.allOf()`. Wait once with interruptible `get()`, passing `TimeUnit.NANOSECONDS.convert(timeout)` for timed calls. This conversion saturates for very large durations.
- Keep cleanup explicit: close stdin, stop unfinished processes and their descendants on failure, close streams, shut down readers and restore the caller's interrupt flag after interruption. Preserve I/O failures. No changes to the public API or Helm command construction.
- Verify that a process exit alone does not complete the call while output is pending, and that the same timeout bounds that wait. Keep existing coverage for both streams, interruption, cleanup, large durations and typed commands.

## Contract

- Add public `CommandResult(int exitCode, String stdout, String stderr)` and checked `CommandException` in `com.contentgrid.helm`, and `Helm.run(Duration timeout, String... args)` returning `CommandResult`. Pass arguments literally, without a shell or the executable name. Reuse the client's configured directory and environment.
- Return both UTF-8 streams unmodified on all normal exits, including nonzero. `CommandResult.requireSuccess()` returns stdout unchanged on a zero exit code; on nonzero it throws `CommandException`, carrying the exit code and using stderr as its message. Reject nonpositive timeouts and missing commands. Process start, I/O, timeout and interruption are exceptions, not synthetic exit codes. Stop unfinished processes and preserve interruption.
- Keep the generic command executor and package-private process runner free of Helm assumptions. Share concurrent stream draining, cleanup and the single deadline with typed commands. Typed commands run without a process timeout and call `requireSuccess()`, preserving their existing failure behavior and required stdout line handling. A process timeout is distinct from Helm's own `--timeout`.
- Java 17, no new dependencies. Verify with a local process fixture and local Helm charts; no cluster required for new tests.
