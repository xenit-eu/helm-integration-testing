package com.contentgrid.helm;

/**
 * Thrown when a command exits with a nonzero exit code.
 */
public class CommandException extends Exception {

    private final int exitCode;

    /**
     * @param exitCode process exit code
     * @param stderr standard error output, used as the exception message
     */
    public CommandException(int exitCode, String stderr) {
        super(stderr);
        this.exitCode = exitCode;
    }

    /**
     * @return process exit code
     */
    public int exitCode() {
        return this.exitCode;
    }
}
