package com.contentgrid.helm;

/**
 * Captured result of a Helm command process.
 *
 * @param exitCode process exit code
 * @param stdout complete standard output decoded as UTF-8, including final newlines
 * @param stderr complete standard error decoded as UTF-8, including final newlines
 */
public record HelmResult(int exitCode, String stdout, String stderr) {
}
