package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import com.hillysilly.hillysillymod.aiplayer.path.Footing;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import com.hillysilly.hillysillymod.aiplayer.path.Terrain;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Ravager;
import net.minecraft.world.entity.monster.hoglin.HoglinBase;
import net.minecraft.world.entity.player.Player;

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
    /** Ticks without hurting it, or getting any nearer, before it is out of reach: by reflex, and when ordered. */
    private static final int VAIN_REFLEX = 160;
    private static final int VAIN = 500;

    private final List<Targets> targets;
    private final double radius;
    /** How many to kill; 0 is all there are. */
    private final int count;
    private final Set<Integer> given = new HashSet<>();
    private @Nullable LivingEntity target;
    private @Nullable PathFollower path;
    private BlockPos aimed = BlockPos.ZERO;
    private @Nullable PathFollower firm;
    private int firmUntil;
    private int nextFooting;
    private boolean fighting;
    private int quiet;
    private float lastHealth;
    private int killed;
    /** How near it has been to the target, how healthy that was, and for how long neither has changed. */
    private double nearest = Double.MAX_VALUE;
    private float weakest = Float.MAX_VALUE;
    private int vain;
    private String outOfReach = "";
    private boolean reflex;
    private @Nullable CollectTask collecting;
    private int picked;
    /** Picking up what one left, before the next. */
    private @Nullable CollectTask picking;
    private @Nullable DragonFight dragon;
    private @Nullable FlyerFight flyer;
    private @Nullable MobFight mobs;
    private @Nullable EndermanFight pillar;
    private int nextPillar;
    private String ending = "";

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
        task.reflex = true;
        return task;
    }

    @Override
    public Status tick() {
        if (this.collecting != null) {
            return this.collecting.tick() == Status.RUNNING ? Status.RUNNING
                : this.done(this.ending + "; " + this.collecting.result());
        }
        if (this.mobs != null) {
            for (LivingEntity mob : this.mobs.takeFallen()) {
                if (mob != this.target && this.targets.stream().anyMatch(wanted -> wanted.test().test(this.bot, mob))) {
                    this.killed++;
                }
            }
        }
        if (this.flyer != null) {
            this.killed += (int) this.flyer.takeFallen().stream()
                .filter(mob -> this.targets.stream().anyMatch(wanted -> wanted.test().test(this.bot, mob))).count();
        }
        if (this.picking != null) {
            if (this.bot.threat() == null && this.picking.tick() == Status.RUNNING) {
                return Status.RUNNING;
            }
            this.picked += this.picking.collected();
            this.picking = null;
            this.path = null;
        }
        if (this.target != null && !this.target.isAlive()
            && !(this.target instanceof Player player && !this.bot.agent().killed(player))) { // that one only left the game
            this.killed++;
            boolean boss = this.target instanceof EnderDragon;
            this.drop();
            // The last one's are left to the end, unless this is a reflex, which has no such end.
            if (!boss && this.pillar == null && this.bot.threat() == null
                && (this.reflex || this.count <= 0 || this.killed < this.count)) {
                this.picking = new CollectTask(this.bot, this.reflex ? 8.0 : 12.0, PathOptions.WALK_ONLY)
                    .atMost(this.reflex ? 100 : 200);
                return Status.RUNNING;
            }
        } else if (this.target != null && (this.target.isRemoved() || this.target.level() != this.bot.level()
            || !this.bot.agent().mayFight(this.target) // they made up
            || !(this.target instanceof EnderDragon)
                && this.bot.distanceTo(this.target) > this.radius * 1.5 + 8.0)) {

            this.given.add(this.target.getId());
            this.drop();
        }
        if (this.count > 0 && this.killed >= this.count) {
            return this.spoils("killed " + this.killed);
        }
        if (this.target == null) {
            this.target = this.next();
            if (this.target == null) {
                String none = "no " + this.names() + " left within " + (int) this.radius + " blocks";
                return this.killed > 0 ? this.spoils("killed " + this.killed + "; " + none)
                    : this.failed(this.given.isEmpty() ? none : "could not get to any " + this.names() + this.outOfReach);
            }
            this.nearest = Double.MAX_VALUE;
            this.weakest = Float.MAX_VALUE;
            this.vain = 0;
            if (!this.reflex) {
                this.bot.ignored().heed(this.target);
            }
        }
        if (!(this.target instanceof EnderMan)) {
            this.endPillar(); // the next enderman can be called over to the same one
        }
        if (this.target instanceof EnderDragon boss) {
            if (this.dragon == null) {
                Kit.readyForFight(this.bot);
                this.dragon = new DragonFight(this.bot, boss);
            }
            this.dragon.tick();
            return Status.RUNNING;
        }
        if (FlyerFight.suits(this.target)) {
            if (this.flyer == null) {
                Kit.readyForFight(this.bot);
                this.flyer = new FlyerFight(this.bot, this.target);
            }
            if (!this.flyer.tick()) {
                this.given.add(this.target.getId());
                this.drop();
            }
            return Status.RUNNING;
        }
        if (!(this.target instanceof EnderMan) && this.inVain()) {
            this.giveUpOn(this.target);
            return Status.RUNNING;
        }
        if (this.findFooting()) {
            return Status.RUNNING;
        }
        if (this.fightEnderman()) {
            this.path = null;
            this.fighting = false;
            return Status.RUNNING;
        }
        if (this.fightMobs()) {
            this.path = null;
            this.fighting = false;
            return Status.RUNNING;
        }
        if (this.path == null) {
            Kit.readyForFight(this.bot);
            this.aimed = this.target.blockPosition();
            // Hitting back is no reason to dig or build: if it can't be walked to, it can't walk here either.
            this.path = new PathFollower(this.bot, Goal.near(this.aimed, 2.0),
                this.reflex ? PathOptions.WALK_ONLY : PathOptions.ANYTHING).bold();
            this.lastHealth = this.target.getHealth();
        }
        return this.fighting ? this.fight() : this.approach();
    }

    /** Whether the fight is getting anywhere: something in between may let them see each other and no more. */
    private boolean inVain() {
        double distance = this.bot.distanceTo(this.target);
        if (distance < this.nearest - 1.0 || this.target.getHealth() < this.weakest - 0.01F) {
            this.nearest = Math.min(this.nearest, distance);
            this.weakest = Math.min(this.weakest, this.target.getHealth());
            this.vain = 0;
        }
        return ++this.vain > (this.reflex ? VAIN_REFLEX : VAIN);
    }

    private void giveUpOn(LivingEntity target) {
        this.given.add(target.getId());
        this.outOfReach = ". It is out of reach, so it is ignored for a while, unless it comes close";
        this.bot.ignored().unreachable(target);
        this.drop();
    }

    /** Whether this one is on its list. */
    public boolean wants(LivingEntity entity) {
        return this.targets.stream().anyMatch(wanted -> wanted.matches(this.bot, entity));
    }

    /** Whether it is fighting whatever comes, so that there is no need to break off to hit back. */
    public boolean takesOnAll() {
        return this.pillar != null || this.mobs != null && MobFight.suits(this.bot, this.target);
    }

    /** Endermen are fought from a pillar, as long as they are all there is. */
    private boolean fightEnderman() {
        if (this.pillar == null && (this.bot.tickCount < this.nextPillar || !EndermanFight.suits(this.bot, this.target))) {
            return false;
        }
        if (this.pillar == null) {
            Kit.readyForFight(this.bot);
            this.bot.stopFighting();
            if (this.mobs != null) {
                this.mobs.stop();
            }
            this.pillar = new EndermanFight(this.bot);
        }
        if (this.pillar.tick((EnderMan) this.target)) {
            return true;
        }
        // Hit, it often teleports off, and then there may be time to climb after all.
        this.nextPillar = this.bot.tickCount + (this.pillar.caught() ? 20 : 300);
        this.endPillar();
        return false;
    }

    private void endPillar() {
        if (this.pillar != null) {
            this.pillar.stop();
            this.pillar = null;
        }
    }

    /** Monsters are fought all together, whichever of them it was sent for. False when none can be got at from here. */
    private boolean fightMobs() {
        LivingEntity threat = this.bot.threat();
        LivingEntity foe = MobFight.suits(this.bot, this.target) ? this.target : threat;
        if (!MobFight.suits(this.bot, foe)) {
            return false;
        }
        if (this.mobs == null) {
            Kit.readyForFight(this.bot);
            this.mobs = new MobFight(this.bot);
        }
        return this.mobs.tick((Mob) foe);
    }

    /** Beside a drop into lava one hit is the end of it, so it takes the fight somewhere else first. True while going. */
    private boolean findFooting() {
        if (this.firm != null) {
            if (this.bot.tickCount < this.firmUntil && this.firm.tick() == PathFollower.Status.MOVING) {
                return true;
            }
            this.firm.halt();
            this.firm = null;
            this.path = null;
            return false;
        }
        if (this.bot.tickCount < this.nextFooting || !this.bot.onGround()
            || this.bot.distanceTo(this.target) > DISENGAGE) {
            return false;
        }
        this.nextFooting = this.bot.tickCount + 40;
        Footing footing = new Footing(new Terrain(this.bot));
        BlockPos feet = PathFollower.feet(this.bot);
        // These toss it through the air; anything else only shoves.
        boolean tossed = !this.bot.level().getEntitiesOfClass(Mob.class, this.bot.getBoundingBox().inflate(16.0),
            mob -> (mob instanceof HoglinBase || mob instanceof Ravager || mob instanceof IronGolem)
                && mob.getTarget() == this.bot).isEmpty();
        if (!footing.atEdge(feet.getX(), feet.getY(), feet.getZ(), tossed ? 5 : 2)) {
            return false;
        }
        BlockPos spot = tossed ? footing.firmGround(feet, this.target.blockPosition(), 16, 6) : null;
        if (spot == null && footing.atEdge(feet.getX(), feet.getY(), feet.getZ(), 2)) {
            spot = footing.firmGround(feet, this.target.blockPosition(), 12, 3);
        }
        if (spot == null) {
            return false;
        }
        this.bot.stopFighting();
        this.fighting = false;
        this.firm = new PathFollower(this.bot, Goal.near(spot, 1.0), PathOptions.WALK_ONLY).bold();
        this.firmUntil = this.bot.tickCount + 100;
        return true;
    }

    /** Over, but for what they dropped. Not after a mere reflex: there is something else to get back to. */
    private Status spoils(String how) {
        this.endPillar();
        if (this.reflex) {
            return this.done(how);
        }
        this.ending = how + (this.picked > 0 ? "; picked up " + this.picked + " stack(s) on the way" : "");
        this.collecting = new CollectTask(this.bot, 16.0, PathOptions.WALK_ONLY);
        return Status.RUNNING;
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
            this.giveUpOn(this.target);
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
        this.endDragon();
    }

    private void endDragon() {
        if (this.mobs != null) {
            this.mobs.stop();
        }
        if (this.dragon != null) {
            this.dragon.stop();
            this.dragon = null;
        }
        if (this.flyer != null) {
            this.flyer.stop();
            this.flyer = null;
        }
    }

    @Override
    public void stop() {
        this.endPillar();
        this.endDragon();
        super.stop();
    }

    /** The nearest of the first kind on the list that has any: the list is in order of importance. */
    private @Nullable LivingEntity next() {
        for (Targets wanted : this.targets) {
            LivingEntity best = null;
            // There is only the one, and it circles far out for most of the fight.
            for (EnderDragon boss : this.bot.level().getDragons()) {
                if (boss.isAlive() && wanted.matches(this.bot, boss)) {
                    return boss;
                }
            }
            for (LivingEntity entity :
 this.bot.level().getEntitiesOfClass(LivingEntity.class,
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
        this.firm = null;
        if (this.picking != null) {
            this.picking.resume();
        }
        if (this.collecting != null) {
            this.collecting.resume();
        }
    }

    @Override
    public String describe() {
        return "attacking " + this.names() + (this.target == null ? "" : String.format(java.util.Locale.ROOT,
            " (now %s, %.0f health, %.0f blocks away)", this.target.getDisplayName().getString(),
            this.target.getHealth(), this.bot.distanceTo(this.target)))
            + (this.killed > 0 ? ", " + this.killed + " killed" : "");
    }
}
