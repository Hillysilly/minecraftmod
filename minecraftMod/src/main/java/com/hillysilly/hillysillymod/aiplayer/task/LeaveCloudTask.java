package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Out of a cloud of dragon's breath or poison. A reflex: standing in one kills in seconds. */
public final class LeaveCloudTask extends Task {
    private static final int LIMIT = 100;

    private final PathFollower path;
    private int ticks;

    public LeaveCloudTask(AiPlayer bot) {
        super(bot);
        this.path = new PathFollower(bot, Goal.away(clouds(bot), 7.0), PathOptions.WALK_ONLY);
    }

    /** The clouds it is in or about to be in, unless they are its own. */
    static List<Vec3> clouds(AiPlayer bot) {
        return bot.level().getEntitiesOfClass(AreaEffectCloud.class, bot.getBoundingBox().inflate(8.0),
                cloud -> cloud.getOwner() != bot && Math.abs(cloud.getY() - bot.getY()) < 3.0
                    && Math.hypot(cloud.getX() - bot.getX(), cloud.getZ() - bot.getZ()) < cloud.getRadius() + 1.0F)
            .stream().map(Entity::position).toList();
    }

    public static boolean needed(AiPlayer bot) {
        return !clouds(bot).isEmpty();
    }

    @Override
    public Status tick() {
        if (++this.ticks > LIMIT) {
            return this.failed("it is still in it");
        }
        return switch (this.path.tick()) {
            case MOVING -> Status.RUNNING;
            case ARRIVED -> this.done("out of it");
            case FAILED -> this.failed(this.path.problem());
        };
    }

    @Override
    public void stop() {
        this.path.halt();
        super.stop();
    }

    @Override
    public String describe() {
        return "getting out of a harmful cloud";
    }
}
