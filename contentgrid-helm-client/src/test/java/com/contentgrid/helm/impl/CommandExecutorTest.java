package com.contentgrid.helm.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.contentgrid.helm.CommandException;
import com.contentgrid.helm.CommandResult;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

@Timeout(10)
class CommandExecutorTest {

    @Test
    void rejectsInvalidArgumentsBeforeStartingProcess() {
        var executor = new FixtureExecutor();
        var timeout = Duration.ofSeconds(1);

        assertThatThrownBy(() -> executor.run(timeout)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> executor.run(timeout, (String[]) null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> executor.run("", List.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> executor.run(timeout, null, List.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> executor.run("ok", (List<String>) null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> executor.run(timeout, "ok", null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> executor.run(Duration.ZERO, "ok", List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(executor.lastProcess()).isNull();
    }

    @Test
    void capturesBothStreams() {
        var executor = new FixtureExecutor();

        var result = executor.run(Duration.ofSeconds(10), "capture", List.of());

        assertThat(result).isEqualTo(new CommandResult(7, "café\n", "e".repeat(262144)));
    }

    @Test
    void varargsPreserveArgumentBoundaries() throws CommandException {
        var executor = new FixtureExecutor();

        var result = executor.run("echo", "--name", "my chart", "");

        assertThat(result.requireSuccess()).isEqualTo("echo\n--name\nmy chart\n");
    }

    @Test
    void timedVarargsPreserveArgumentBoundaries() throws CommandException {
        var executor = new FixtureExecutor();

        var result = executor.run(Duration.ofSeconds(5), "echo", "--name", "my chart", "");

        assertThat(result.requireSuccess()).isEqualTo("echo\n--name\nmy chart\n");
    }

    @Test
    void runWithoutTimeoutReturnsRawStdout() throws Exception {
        var executor = new FixtureExecutor();

        var result = executor.run("ok", List.of());

        assertThat(result).isEqualTo(new CommandResult(0, "ok\n", ""));
        assertThat(result.requireSuccess()).isEqualTo("ok\n");
    }

    @Test
    void requireSuccessThrowsCommandExceptionOnFailure() {
        var executor = new FixtureExecutor();

        var result = executor.run("fail");

        assertThatThrownBy(result::requireSuccess)
                .isInstanceOf(CommandException.class)
                .hasMessage("failure")
                .satisfies(e -> assertThat(((CommandException) e).exitCode()).isEqualTo(7));
    }

    @Test
    void saturatesPathologicallyLargeTimeouts() {
        var executor = new FixtureExecutor();

        assertThat(executor.run(Duration.ofDays(365L * 300), "ok", List.of()))
                .isEqualTo(new CommandResult(0, "ok\n", ""));
        assertThat(executor.run(Duration.ofNanos(Long.MAX_VALUE), "ok", List.of()))
                .isEqualTo(new CommandResult(0, "ok\n", ""));
    }

    @Test
    void closesStreamsWhenClosingStdinFails() {
        var stdout = new TrackingInputStream();
        var stderr = new TrackingInputStream();
        var process = new FixedProcess(stdout, stderr, new OutputStream() {
            @Override
            public void write(int b) {
                // Unused: the fixture never writes to stdin.
            }

            @Override
            public void close() throws IOException {
                throw new IOException("stdin close failed");
            }
        });
        var executor = new FixtureExecutor(process);

        assertThatThrownBy(() -> executor.run(Duration.ofSeconds(1), "capture", List.of()))
                .isInstanceOf(UncheckedIOException.class);

        assertThat(stdout.isClosed()).isTrue();
        assertThat(stderr.isClosed()).isTrue();
    }

    @Test
    void timesOutCollectingOutputAfterExit() throws Exception {
        try (var stdoutWriter = new PipedOutputStream()) {
            var process = new FixedProcess(new PipedInputStream(stdoutWriter), new TrackingInputStream());
            var executor = new FixtureExecutor(process);

            assertThatThrownBy(() -> executor.run(Duration.ofMillis(200), "capture", List.of()))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Timed out");
        }
    }

    @Test
    void propagatesOutputReadFailure() {
        var failure = new IOException("stdout read failed");
        var process = new FixedProcess(new FailingInputStream(failure), new TrackingInputStream());
        var executor = new FixtureExecutor(process);

        assertThatThrownBy(() -> executor.run("capture"))
                .isInstanceOf(UncheckedIOException.class)
                .hasCause(failure);
    }

    @Test
    void stopsLiveProcessOnReadFailureWithoutTimeout() throws IOException {
        var executor = new FixtureExecutor();
        var process = executor.exec("sleep", List.of());
        try {
            process.getInputStream().close();
            assertThatThrownBy(() -> new FixtureExecutor(process).run("sleep"))
                    .isInstanceOf(UncheckedIOException.class);
            assertThat(process.isAlive()).isFalse();
        } finally {
            process.destroyForcibly();
        }
    }

    @Test
    void reportsReadFailureWhileOtherStreamIsBlocked() throws IOException {
        var failure = new IOException("stderr read failed");
        try (var writer = new PipedOutputStream()) {
            var process = new FixedProcess(new PipedInputStream(writer), new FailingInputStream(failure));
            var executor = new FixtureExecutor(process);

            assertThatThrownBy(() -> executor.run(Duration.ofSeconds(1), "capture", List.of()))
                    .isInstanceOf(UncheckedIOException.class)
                    .hasCause(failure);
        }
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    void killsChildIgnoringTerminationEvenWhenParentExits() throws Exception {
        assertChildTerminated("wait", Duration.ofMillis(200));
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    void killsChildHoldingOutputOpenAfterParentExit() throws Exception {
        assertChildTerminated("read line; sleep 1", Duration.ofSeconds(2));
    }

    private void assertChildTerminated(String parentAction, Duration timeout) throws Exception {
        var parent = new ProcessBuilder("sh", "-c",
                "sh -c 'trap \"\" TERM; echo $$; exec sleep 30' & " + parentAction).start();
        try {
            var child = ProcessHandle.of(Long.parseLong(parent.inputReader().readLine())).orElseThrow();
            try {
                var executor = new FixtureExecutor(parent);
                assertThatThrownBy(() -> executor.run(timeout, "sleep", List.of()))
                        .isInstanceOf(IllegalStateException.class).hasMessageContaining("Timed out");
                assertThat(parent.isAlive()).isFalse();
                assertThat(child.isAlive()).isFalse();
            } finally {
                child.destroyForcibly();
            }
        } finally {
            parent.destroyForcibly();
        }
    }

    @Test
    void timesOut() throws Exception {
        var executor = new FixtureExecutor();

        assertThatThrownBy(() -> executor.run(Duration.ofMillis(200), "sleep", List.of()))
                .isInstanceOf(IllegalStateException.class);
        assertThat(executor.lastProcess().waitFor(5, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void interrupted() throws Exception {
        var executor = new FixtureExecutor();
        var caller = Thread.currentThread();
        var scheduler = Executors.newSingleThreadScheduledExecutor();
        try {
            scheduler.schedule(caller::interrupt, 200, TimeUnit.MILLISECONDS);
            assertThatThrownBy(() -> executor.run(Duration.ofSeconds(5), "sleep", List.of()))
                    .isInstanceOf(IllegalStateException.class);
        } finally {
            scheduler.shutdownNow();
        }

        assertThat(Thread.interrupted()).isTrue();
        assertThat(executor.lastProcess().waitFor(5, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void interruptedWithoutTimeout() throws Exception {
        var executor = new FixtureExecutor();
        var caller = Thread.currentThread();
        var scheduler = Executors.newSingleThreadScheduledExecutor();
        try {
            scheduler.schedule(caller::interrupt, 200, TimeUnit.MILLISECONDS);
            assertThatThrownBy(() -> executor.run("sleep"))
                    .isInstanceOf(IllegalStateException.class);
        } finally {
            scheduler.shutdownNow();
        }

        assertThat(Thread.interrupted()).isTrue();
        assertThat(executor.lastProcess().waitFor(5, TimeUnit.SECONDS)).isTrue();
    }

    private static final class FixtureExecutor implements CommandExecutor {

        private final Process fixedProcess;
        private Process process;

        FixtureExecutor() {
            this(null);
        }

        FixtureExecutor(Process fixedProcess) {
            this.fixedProcess = fixedProcess;
        }

        @Override
        public Map<String, String> environment() {
            return Map.of();
        }

        @Override
        public Process exec(String command, List<String> args) {
            if (this.fixedProcess != null) {
                this.process = this.fixedProcess;
                return this.fixedProcess;
            }
            var commandLine = new ArrayList<String>();
            commandLine.add(Path.of(System.getProperty("java.home"), "bin", "java").toString());
            commandLine.add("-cp");
            commandLine.add(System.getProperty("java.class.path"));
            commandLine.add(Fixture.class.getName());
            commandLine.add(command);
            commandLine.addAll(args);

            try {
                this.process = new ProcessBuilder(commandLine).start();
                return this.process;
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        Process lastProcess() {
            return this.process;
        }
    }

    private static final class FixedProcess extends Process {

        private final InputStream stdout;
        private final InputStream stderr;
        private final OutputStream stdin;

        FixedProcess(InputStream stdout, InputStream stderr) {
            this(stdout, stderr, OutputStream.nullOutputStream());
        }

        FixedProcess(InputStream stdout, InputStream stderr, OutputStream stdin) {
            this.stdout = stdout;
            this.stderr = stderr;
            this.stdin = stdin;
        }

        @Override
        public OutputStream getOutputStream() {
            return this.stdin;
        }

        @Override
        public InputStream getInputStream() {
            return this.stdout;
        }

        @Override
        public InputStream getErrorStream() {
            return this.stderr;
        }

        @Override
        public int waitFor() {
            return 0;
        }

        @Override
        public int exitValue() {
            return 0;
        }

        @Override
        public void destroy() {
            // Nothing to terminate: the fixture has no child process.
        }

        @Override
        public boolean isAlive() {
            return false;
        }
    }

    private static final class FailingInputStream extends InputStream {

        private final IOException failure;

        FailingInputStream(IOException failure) {
            this.failure = failure;
        }

        @Override
        public int read() throws IOException {
            throw this.failure;
        }
    }

    private static final class TrackingInputStream extends InputStream {

        private boolean closed;

        @Override
        public int read() {
            return -1;
        }

        @Override
        public void close() {
            this.closed = true;
        }

        boolean isClosed() {
            return this.closed;
        }
    }

    public static final class Fixture {

        public static void main(String[] args) throws Exception {
            switch (args[0]) {
                case "capture" -> {
                    System.err.write("e".repeat(262144).getBytes(StandardCharsets.UTF_8));
                    System.err.flush();
                    System.out.write("café\n".getBytes(StandardCharsets.UTF_8));
                    System.out.flush();
                    System.in.readAllBytes();
                    System.exit(7);
                }
                case "echo" -> System.out.print(String.join("\n", args));
                case "ok" -> {
                    System.out.write("ok\n".getBytes(StandardCharsets.UTF_8));
                    System.out.flush();
                }
                case "fail" -> {
                    System.err.write("failure".getBytes(StandardCharsets.UTF_8));
                    System.err.flush();
                    System.exit(7);
                }
                case "sleep" -> Thread.sleep(Long.MAX_VALUE);
                default -> throw new IllegalArgumentException("unknown fixture mode");
            }
        }
    }
}
