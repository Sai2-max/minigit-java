package com.minigit;

import com.minigit.cli.Cli;

/**
 * Entry point for the MiniGit command line interface.
 */
public final class Main {

    private Main() {
    }

    public static void main(String[] args) {
        int exitCode = new Cli(System.out, System.err).run(args);
        if (exitCode != 0) {
            System.exit(exitCode);
        }
    }
}
