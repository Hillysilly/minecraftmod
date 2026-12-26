package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Fights through a list of targets. The pathfinder gets it to each one, and
 * close up the {@link com.hillysilly.hillysillymod.fakeplayer.FightBrain}
 * takes over with the player's current tactics.
 */
public final class AttackTask extends Task {
    /** Near enough, and in sight, for the fight brain. */
    private static final double ENGAGE = 7.0;
    /** Further than this, and the pathfinder gets it back. */
    private static final double DISENGAGE = 11.0;
    /** Ticks in a fight without either side being hurt before trying another way in. */
    private static final int STALEMATE = 200;

    private final List<Targets> targets;
    private final double radius;
    /** How many to kill; 0 is all there are. */
    private final int count;
    private final Set<Integer> given = new HashSet<>();
    private @Nullable LivingEntity target;
    private @Nullable PathFollower path;
    private BlockPos aimed = BlockPos.ZERO;
    private boolean fighting;
    private int quiet;
    private float lastHealth;
    private int killed;

    public AttackTask(AiPlayer bot, List<Targets> targets, double radius, int count) {
        super(bot);
        this.targets = targets;
        this.radius = radius;
        this.count = count;
    }

    /** Just this one. */
    public static AttackTask against(AiPlayer bot, LivingEntity target) {
        AttackTask task = new AttackTask(bot, List.of(Targets.only(target)), 32.0, 1);
        task.target = target;
        return task;
    }

    @Override
    public Status tick() {
        if (this.target != null && !this.target.isAlive()) {
            this.killed++;
            this.drop();
        } else if (this.target != null && (this.target.isRemoved() || this.target.level() != this.bot.level()
            || this.bot.distanceTo(this.target) > this.radius * 1.5 + 8.0)) {
            this.given.add(this.target.getId());
            this.drop();
        }
        if (this.count > 0 && this.killed >= this.count) {
            return this.done("killed " + this.killed);
        }
        if (this.target == null) {
            this.target = this.next();
            if (this.target == null) {
                String none = "no " + this.names() + " left within " + (int) this.radius + " blocks";
                return this.killed > 0 ? this.done("killed " + this.killed + "; " + none)
                    : this.failed(this.given.isEmpty() ? none : "could not get to any " + this.names());
            }
        }
        if (this.path == null) {
            Kit.readyForFight(this.bot);
            this.aimed = this.target.blockPosition();
            this.path = new PathFollower(this.bot, Goal.near(this.aimed, 2.0), PathOptions.ANYTHING);
            this.lastHealth = this.target.getHealth();
        }
        return this.fighting ? this.fight() : this.approach();
    }

    private Status approach() {
        double distance = this.bot.distanceTo(this.target);
        if (distance < ENGAGE && Math.abs(this.target.getY() - this.bot.getY()) < 3.0
            && this.bot.hasLineOfSight(this.target) && this.bot.onGround()) {
            this.path.halt();
            this.bot.fight(this.target, this.bot.tactics());
            this.fighting = true;
            this.quiet = 0;
            return Status.RUNNING;
        }
        // The further off it is, the more it may move before the path is wrong.
        double drift = Math.max(2.0, distance * 0.25);
        if (this.target.blockPosition().distSqr(this.aimed) > drift * drift) {
            this.aimed = this.target.blockPosition();
            this.path.retarget(Goal.near(this.aimed, 2.0));
        }
        PathFollower.Status status = this.path.tick();
        if (status == PathFollower.Status.FAILED) {
            this.given.add(this.target.getId());
            this.drop();
        } else if (status == PathFollower.Status.ARRIVED) {
            // Beside it but it can't be seen: let the brain sort out the last step.
            this.bot.fight(this.target, this.bot.tactics());
            this.fighting = true;
            this.quiet = 0;
        }
        return Status.RUNNING;
    }

    private Status fight() {
        if (this.target.getHealth() != this.lastHealth || this.bot.hurtTime > 0) {
            this.lastHealth = this.target.getHealth();
            this.quiet = 0;
        }
        if (this.bot.brain() == null || this.bot.distanceTo(this.target) > DISENGAGE || ++this.quiet > STALEMATE) {
            this.bot.stopFighting();
            this.fighting = false;
            this.path.replan();
        }
        return Status.RUNNING;
    }

    private void drop() {
        this.bot.stopFighting();
        this.target = null;
        this.path = null;
        this.fighting = false;
    }

    /** The nearest of the first kind on the list that has any: the list is in order of importance. */
    private @Nullable LivingEntity next() {
        for (Targets wanted : this.targets) {
            LivingEntity best = null;
            for (LivingEntity entity : this.bot.level().getEntitiesOfClass(LivingEntity.class,
                    this.bot.getBoundingBox().inflate(this.radius), entity -> wanted.matches(this.bot, entity)
                        && !this.given.contains(entity.getId()) && this.bot.agent().mayFight(entity))) {
                if (best == null || this.bot.distanceToSqr(entity) < this.bot.distanceToSqr(best)) {
                    best = entity;
                }
            }
            if (best != null) {
                return best;
            }
        }
        return null;
    }

    private String names() {
        List<String> names = new ArrayList<>();
        this.targets.forEach(target -> names.add(target.name()));
        return String.join(" or ", names);
    }

    @Override
    public void resume() {
        this.fighting = false;
        this.path = null;
    }

    @Override
    public String describe() {
        return "attacking " + this.names() + (this.target == null ? "" : String.format(java.util.Locale.ROOT,
            " (now %s, %.0f health, %.0f blocks away)", this.target.getDisplayName().getString(),
            this.target.getHealth(), this.bot.distanceTo(this.target)))
            + (this.killed > 0 ? ", " + this.killed + " killed" : "");
    }
}
