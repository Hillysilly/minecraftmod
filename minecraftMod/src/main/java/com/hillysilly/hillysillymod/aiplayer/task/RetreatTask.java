package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import net.minecraft.tags.FluidTags;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Runs from everything that is after it, until all of it is far enough away. */
public final class RetreatTask extends Task {
    /** Ticks between looking again at where they all are. */
    private static final int LOOK = 40;
    private static final int LIMIT = 600;

    private final double distance;
    private PathFollower path;
    private int ticks;
    /** Whether it digs and builds its way out, there being no other. */
    private boolean digging;
    /** There is no outrunning an enderman; up on a pillar it is out of reach. */
    private AttackTask stand;

    /** How far blazes and ghasts are looked for, and how near one may be to where it hides. */
    private static final double SIGHT = 40.0;
    private static final double APART = 5.0;
    private boolean hides;
    private boolean exposed;
    /** Whether out of sight for the moment will have to do. */
    private boolean anywhere;

    public RetreatTask(AiPlayer bot, double distance) {
        super(bot);
        this.distance = distance;
    }

    @Override
    public Status tick() {
        if (this.stand == null && EndermanFight.suits(this.bot, this.bot.threat())) {
            this.stand = AttackTask.against(this.bot, this.bot.threat());
        }
        if (this.stand != null) {
            Status status = this.stand.tick();
            return status == Status.RUNNING ? status : this.done("fought it from a pillar instead: " + this.stand.result());
        }
        if (this.ticks++ % LOOK == 0) {
            List<Vec3> threats = this.threats();
            Goal away = this.goal(threats);
            if (threats.isEmpty() && !this.hides) {
                return this.done("nothing is after it any more");
            }
            if (this.path == null) {
                this.path = new PathFollower(this.bot, away, PathOptions.WALK_ONLY);
            } else {
                this.path.redirect(away);
            }
        }
        if (this.ticks > LIMIT) {
            return this.failed("it could not shake them off");
        }
        Status status = this.run();
        if (status == Status.RUNNING && !this.hides && this.path.leadsIntoOne()) {
            // Past them is no way to get away. With its back to the wall it had better fight.
            this.path.halt();
            return this.failed("cornered: " + this.path.blocker().getDisplayName().getString() + " is between it and the way out");
        }
        this.strike();
        return status;
    }

    /** What stands in its way or hangs on gets hit in passing; that knocks it back, too. */
    private void strike() {
        if (this.bot.getAttackStrengthScale(0.5F) < 1.0F || this.bot.isUsingItem()) {
            return;
        }
        Vec3 eyes = this.bot.getEyePosition();
        double reach = this.bot.entityInteractionRange();
        this.bot.level().getEntitiesOfClass(Mob.class, this.bot.getBoundingBox().inflate(reach),
                mob -> mob instanceof Enemy && mob.isAlive() && mob.getTarget() == this.bot
                    && mob.getBoundingBox().distanceToSqr(eyes) < reach * reach && this.bot.hasLineOfSight(mob))
            .stream().min(Comparator.comparingDouble(this.bot::distanceToSqr)).ifPresent(mob -> {
                DragonFight.holdSword(this.bot);
                this.bot.actions.lookAt(mob.getBoundingBox().getCenter());
                this.bot.actions.hit(mob);
            });
    }

    private Status run() {
        return switch (this.path.tick()) {
            case MOVING -> Status.RUNNING;
            case ARRIVED -> {
                if (this.hides) {
                    // Going back out while it burns, or while they are still waiting for it, is what kills it.
                    this.bot.actions.setForward(0.0F);
                    yield !this.bot.isOnFire() && this.bot.threat() == null ? this.done("got behind cover") : Status.RUNNING;
                }
                // Far from where they were when it last looked, that is. They have been coming after it since.
                List<Vec3> threats = this.threats();
                if (threats.stream().allMatch(threat -> threat.distanceTo(this.bot.position()) > this.distance - 1.0)) {
                    yield this.done("got away");
                }
                this.path.redirect(this.away(threats));
                yield Status.RUNNING;
            }
            case FAILED -> {
                if (this.hides) {
                    this.exposed = this.anywhere; // no cover about: far away is the next best thing
                    this.anywhere = true;
                    this.path = new PathFollower(this.bot, this.goal(this.threats()), PathOptions.WALK_ONLY);
                    yield Status.RUNNING;
                }
                if (this.digging) {
                    yield this.failed("cornered: " + this.path.problem());
                }
                this.digging = true;
                this.path = new PathFollower(this.bot, this.away(this.threats()), PathOptions.ANYTHING);
                yield Status.RUNNING;
            }
        };
    }

    /** Distance is no help against what throws fire, or a trident, as far as it can see: from those it hides. */
    private Goal goal(List<Vec3> threats) {
        List<Vec3> eyes = this.exposed ? List.of() : this.bot.level().getEntitiesOfClass(Mob.class,
                this.bot.getBoundingBox().inflate(SIGHT),
                mob -> (FlyerFight.suits(mob) || Danger.throwsTridents(mob)) && mob.isAlive() && mob.getTarget() == this.bot)
            .stream().map(Mob::getEyePosition).toList();
        this.hides = !eyes.isEmpty();
        // Under water is no place to hide, least of all from a drowned.
        return this.hides ? Goal.dry(this.bot.level(), Goal.hidden(this.bot.level(),
            this.anywhere ? eyes : Goal.drifting(this.bot.level(), eyes), APART)) : this.away(threats);
    }

    /** Far off; and on land, if one of them is in the water. */
    private Goal away(List<Vec3> threats) {
        Goal away = Goal.away(threats, this.distance);
        boolean swim = threats.stream().anyMatch(threat -> this.bot.level().getFluidState(BlockPos.containing(threat)).is(FluidTags.WATER));
        return swim ? Goal.dry(this.bot.level(), away) : away;
    }

    private List<Vec3> threats() {
        List<Vec3> threats = new ArrayList<>();
        LivingEntity threat = this.bot.threat();
        if (threat != null) {
            threats.add(threat.position());
        }
        for (Mob mob : this.bot.level().getEntitiesOfClass(Mob.class,
                this.bot.getBoundingBox().inflate(this.distance),
                mob -> mob instanceof Enemy && mob.isAlive() && mob.getTarget() == this.bot
                    && (!this.bot.ignored().has(mob) || Danger.ranged(mob)))) {
            threats.add(mob.position());
        }
        return threats;
    }

    @Override
    public void stop() {
        if (this.stand != null) {
            this.stand.stop();
        }
        super.stop();
    }

    @Override
    public String describe() {
        return this.stand != null ? "out of an enderman's reach on a pillar, " + this.stand.describe() : "retreating";
    }
}
