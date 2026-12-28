package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.mojang.logging.LogUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * One thing an AI player has been told to do, played out tick by tick on its
 * keys and mouse. Tasks are what Claude's orders become: "go there", "mine
 * that", "kill those".
 */
public abstract class Task {
    public enum Status {
        RUNNING, DONE, FAILED
    }

    private static final Logger LOGGER = LogUtils.getLogger();

    protected final AiPlayer bot;
    private String result = "";

    protected Task(AiPlayer bot) {
        this.bot = bot;
    }

    /** One tick, before the player's own. Not called again once it answers DONE or FAILED. */
    public abstract Status tick();

    /** The same, except that a bug in it fails this order rather than stopping the whole game. */
    public final Status step() {
        try {
            return this.tick();
        } catch (RuntimeException e) {
            LOGGER.error("{} broke {}", this.bot.getScoreboardName(), this.getClass().getSimpleName(), e);
            return this.failed("that broke, by a bug in the game rather than anything you did (" + e.getMessage()
                + "); go about it another way");
        }
    }

    /** What it is doing, with progress, in a few words. */
    public abstract String describe();

    /** The way it is walking, when all it is doing is getting somewhere; null otherwise. */
    public @Nullable PathFollower travel() {
        return null;
    }

    /** How it went, once it is over. */
    public final String result() {
        return this.result;
    }

    /** Lets go of everything. Called however it ends. */
    public void stop() {
        this.bot.stopFighting();
    }

    /** A reflex takes over for a while. */
    public void pause() {
        this.stop();
    }

    /** The reflex is over, and the player may be somewhere else now. */
    public void resume() {
    }

    protected final Status done(String result) {
        this.result = result;
        return Status.DONE;
    }

    protected final Status failed(String why) {
        this.result = why;
        return Status.FAILED;
    }
}
