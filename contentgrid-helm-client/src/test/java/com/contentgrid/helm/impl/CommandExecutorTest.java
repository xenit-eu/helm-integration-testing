package com.contentgrid.helm.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.contentgrid.helm.HelmResult;
import java.io.IOException;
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

@Timeout(10)
class CommandExecutorTest {

    @Test
    void capturesBothStreams() {
        var executor = new FixtureExecutor();

        var result = executor.run(Duration.ofSeconds(10), "capture", List.of());

        assertThat(result).isEqualTo(new HelmResult(7, "café\n", "e".repeat(262144)));
    }

    @Test
    void typedCallPreservesContract() throws Exception {
        var executor = new FixtureExecutor();

        assertThat(executor.call("ok")).isEqualTo("ok");
        assertThatThrownBy(() -> executor.call("fail"))
                .isInstanceOf(CommandExecutor.CommandException.class)
                .hasMessage("failure");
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

    private static final class FixtureExecutor implements CommandExecutor {

        private Process process;

        @Override
        public Map<String, String> environment() {
            return Map.of();
        }

        @Override
        public Process exec(String command, List<String> args) {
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
