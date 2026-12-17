package com.contentgrid.helm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class CommandResultTest {

    @Test
    void requireSuccessReturnsRawStdoutIncludingFinalNewline() throws Exception {
        var result = new CommandResult(0, "line\n\n", "ignored");

        assertThat(result.requireSuccess()).isEqualTo("line\n\n");
    }

    @Test
    void requireSuccessThrowsCommandExceptionWithExitCodeAndStderr() {
        var result = new CommandResult(7, "ignored\n", "failure\n");

        assertThatThrownBy(result::requireSuccess)
                .isInstanceOf(CommandException.class)
                .hasMessage("failure\n")
                .satisfies(e -> assertThat(((CommandException) e).exitCode()).isEqualTo(7));
    }
}
