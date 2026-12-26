package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Runs from everything that is after it, until all of it is far enough away. */
public final class RetreatTask extends Task {
    /** Ticks between looking again at where they all are. */
    private static final int LOOK = 40;
    private static final int LIMIT = 600;

    private final double distance;
    private PathFollower path;
    private int ticks;

    public RetreatTask(AiPlayer bot, double distance) {
        super(bot);
        this.distance = distance;
    }

    @Override
    public Status tick() {
        if (this.ticks++ % LOOK == 0) {
            List<Vec3> threats = this.threats();
            if (threats.isEmpty()) {
                return this.done("nothing is after it any more");
            }
            Goal away = Goal.away(threats, this.distance);
            if (this.path == null) {
                this.path = new PathFollower(this.bot, away, PathOptions.WALK_ONLY);
            } else {
                this.path.retarget(away);
            }
        }
        if (this.ticks > LIMIT) {
            return this.failed("it could not shake them off");
        }
        return switch (this.path.tick()) {
            case MOVING -> Status.RUNNING;
            case ARRIVED -> this.done("got away");
            case FAILED -> this.failed("cornered: " + this.path.problem());
        };
    }

    private List<Vec3> threats() {
        List<Vec3> threats = new ArrayList<>();
        LivingEntity threat = this.bot.threat();
        if (threat != null) {
            threats.add(threat.position());
        }
        for (Mob mob : this.bot.level().getEntitiesOfClass(Mob.class,
                this.bot.getBoundingBox().inflate(this.distance),
                mob -> mob instanceof Enemy && mob.isAlive() && mob.getTarget() == this.bot)) {
            threats.add(mob.position());
        }
        return threats;
    }

    @Override
    public String describe() {
        return "retreating";
    }
}
