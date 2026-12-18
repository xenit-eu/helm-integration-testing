package com.contentgrid.helm;

/**
 * Captured result of a command process.
 *
 * @param exitCode process exit code
 * @param stdout complete standard output decoded as UTF-8, including final newlines
 * @param stderr complete standard error decoded as UTF-8, including final newlines
 */
public record CommandResult(int exitCode, String stdout, String stderr) {

    /**
     * Return the unmodified standard output when the command succeeded.
     *
     * @return the original standard output
     * @throws CommandException when the exit code is nonzero, carrying the exit code and standard error
     */
    public String requireSuccess() throws CommandException {
        if (this.exitCode != 0) {
            throw new CommandException(this.exitCode, this.stderr);
        }
        return this.stdout;
    }
}
