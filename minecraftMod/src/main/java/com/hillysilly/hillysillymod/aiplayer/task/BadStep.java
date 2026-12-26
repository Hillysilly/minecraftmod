package com.hillysilly.hillysillymod.aiplayer.task;

/** An order that makes no sense as given. The message goes back to Claude, so it says what would. */
public final class BadStep extends RuntimeException {
    public BadStep(String message) {
        super(message);
    }
}
