package com.minigit;

/**
 * A recoverable MiniGit error that should be shown to the user without a stack trace.
 */
public class MinigitException extends RuntimeException {

    public MinigitException(String message) {
        super(message);
    }

    public MinigitException(String message, Throwable cause) {
        super(message, cause);
    }
}
