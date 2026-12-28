package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;

/** Goes somewhere. */
public final class GotoTask extends Task {
    private final PathFollower path;
    private final String where;

    public GotoTask(AiPlayer bot, Goal goal, PathOptions options, String where) {
        super(bot);
        this.path = new PathFollower(bot, goal, options);
        this.where = where;
    }

    @Override
    public Status tick() {
        return switch (this.path.tick()) {
            case MOVING -> Status.RUNNING;
            case ARRIVED -> this.done("arrived");
            case FAILED -> this.failed(this.path.problem() + "; stopped at "
                + this.bot.blockPosition().toShortString());
        };
    }

    @Override
    public PathFollower travel() {
        return this.path;
    }

    @Override
    public void resume() {
        this.path.restart();
    }

    @Override
    public String describe() {
        String progress = this.path.progress();
        return "going to " + this.where + (progress.isEmpty() ? "" : " (" + progress + ")");
    }
}
