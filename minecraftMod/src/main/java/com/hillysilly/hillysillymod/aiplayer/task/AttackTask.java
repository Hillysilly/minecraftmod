package com.hillysilly.hillysillymod.aiplayer.task;

import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.phys.Vec3;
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
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.fish.AbstractFish;
import net.minecraft.world.entity.animal.rabbit.Rabbit;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Ravager;
import net.minecraft.world.entity.monster.hoglin.HoglinBase;
import net.minecraft.world.entity.player.Player;

import org.jspecify.annotations.Nullable;

import java.util.Comparator;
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
    /** How far off it swims straight at a fish, and how far its sword reaches. */
    private static final double CHASE = 16.0;
    private static final double ARM = 3.0;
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
    /** How far a hit carries it. */
    private static final int SHOVE = 3;
    private @Nullable PathFollower firm;
    private int firmUntil;
    private float firmHealth;
    /** What walking to firm ground may cost: about two blows. Whatever keeps up with it is better hit back. */
    private static final float TOLL = 3.0F;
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

    public @Nullable DragonFight dragonFight() {
        return this.target instanceof EnderDragon ? this.dragon : null;
    }

    /** Whether it has broken off for the moment to heal behind something. */
    public boolean takesCover() {
        return this.flyer != null && this.flyer.takesCover();
    }

    /** How near something on foot has to be to come before a blaze. */
    private static final double WALKERS = 7.0;
    /** How near a blaze is when the potion against fire is due. */
    private static final double BLAZES = 24.0;
    /** One blaze is worth a potion against fire anywhere, if it is this badly hurt. */
    private static final float SCORCHED = 10.0F;
    private @Nullable Task drinking;
    private int nextDrink;
    private @Nullable EndermanFight pillar;
    private int nextPillar;
    private String ending = "";
    /** Of full health: at less than this it stops to recover, and goes on from that. */
    private static final float HURT = 0.45F;
    private static final float WELL = 0.8F;
    private static final double ALONE = 7.0;
    private static final double CLOSE = 4.0;
    private final BoatTrap boats;
    private @Nullable Task resting;
    private int nextRest;
    private boolean hopeless;

    public AttackTask(AiPlayer bot, List<Targets> targets, double radius, int count) {
        super(bot);
        this.targets = targets;
        this.radius = radius;
        this.count = count;
        this.boats = new BoatTrap(bot);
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
        if (this.boats.packsUp()) {
            return Status.RUNNING;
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
        if (this.recovers()) {
            return Status.RUNNING;
        }
        if (!this.reflex && this.target != null && this.bot.getHealth() < BunkerTask.HURT && this.prey(this.target)) {
            Mob thrower = this.bot.level().getEntitiesOfClass(Mob.class, this.bot.getBoundingBox().inflate(24.0),
                mob -> mob.isAlive() && mob.getTarget() == this.bot && Danger.throwsTridents(mob)).stream().findFirst().orElse(null);
            if (thrower != null) {
                return this.failed("stopped with " + Math.round(this.bot.getHealth()) + " health left: a "
                    + thrower.getName().getString() + " with a trident at " + thrower.blockPosition().toShortString()
                    + " is after it, and every throw costs about 4. Get well away from that water and look for food somewhere else"
                    + (this.killed > 0 ? "; killed " + this.killed : ""));
            }
        }
        if (this.hopeless) {
            return this.failed("stopped with " + Math.round(this.bot.getHealth()) + " health left, too hurt to go after more of them, and with "
                + this.bot.getFoodData().getFoodLevel() + " food it doesn't heal: eat first (18 or more), then go on"
                + (this.killed > 0 ? "; killed " + this.killed : ""));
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
        if (this.drinksAgainstFire()) {
            return Status.RUNNING;
        }
        if (FlyerFight.suits(this.target)) {
            Mob walker = this.walker();
            if (walker != null) {
                if (this.flyer != null) {
                    this.flyer.stop();
                }
                if (this.mobs == null) {
                    Kit.readyForFight(this.bot);
                    this.mobs = new MobFight(this.bot);
                }
                if (this.mobs.tick(walker)) {
                    return Status.RUNNING;
                }
            } else if (this.mobs != null) {
                this.mobs.standDown();
            }
            if (this.flyer == null) {
                Kit.readyForFight(this.bot);
                this.flyer = new FlyerFight(this.bot, this.target, !this.reflex);
            }
            if (!this.flyer.tick()) {
                String spent = this.flyer.spent();
                if (spent != null) {
                    return this.failed(spent + (this.killed > 0 ? "; killed " + this.killed : ""));
                }
                this.given.add(this.target.getId());
                this.outOfReach = ". They hover where it can't walk, and it builds no bridge out to them, to be shot off it. They come down to "
                    + "somebody standing low, on the floor by their spawner; else it takes arrows";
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
        if (this.target instanceof Mob mob && this.boats.tick(mob)) {
            this.endPillar();
            if (this.mobs != null) {
                this.mobs.standDown();
            }
            this.path = null;
            this.fighting = false;
            this.vain = 0;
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
        if (this.target instanceof AbstractFish && this.swimsAfter()) {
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

    /**
     * Whether this is the place for a potion that lasts three minutes: by the spawner, or when it is that or dying. Two in a
     * corridor are not enough: it once spent two on strays far from the spawner, and had one rod to show for them.
     */
    private boolean worthPotion() {
        return this.bot.healthLeft() <= SCORCHED || SpawnerTask.ofBlazes(this.bot, BLAZES);
    }

    /** A blaze has seen it, or is about to: the potion against fire, if it carries one, before the first ball comes. */
    private boolean drinksAgainstFire() {
        if (this.drinking == null) {
            if (!(this.target instanceof Blaze) || this.bot.hasEffect(MobEffects.FIRE_RESISTANCE) || this.bot.tickCount < this.nextDrink
                || this.bot.distanceTo(this.target) > BLAZES || !this.bot.hasLineOfSight(this.target)
                || Kit.find(this.bot, Kit::isFireproof) < 0 || !this.worthPotion()) {
                return false;
            }
            if (this.flyer != null) {
                this.flyer.stop();
            }
            // Looking down, for the kind that is thrown.
            this.drinking = new UseItemTask(this.bot, new ItemFilter("fire_resistance"), null, null, null, null, new Vec3(0.0, -1.0, 0.0), 0, 1);
        }
        if (this.drinking.tick() == Status.RUNNING) {
            return true;
        }
        this.drinking.stop();
        this.drinking = null;
        this.nextDrink = this.bot.tickCount + 100;
        if (this.bot.hasEffect(MobEffects.FIRE_RESISTANCE)) {
            this.bot.tookFireproof(this.bot.getEffect(MobEffects.FIRE_RESISTANCE).getDuration() / 20);
        }
        return false;
    }

    /**
     * Badly hurt and with nobody near, going after the next one is how it
     * dies. Eats, digs in and heals first. Only for orders: whoever comes for
     * it by itself has to be dealt with as it is.
     */
    private boolean recovers() {
        if (this.resting != null) {
            boolean over = this.resting.tick() != Status.RUNNING;
            boolean well = this.bot.getHealth() >= this.bot.getMaxHealth() * WELL;
            if (!over && !well && (this.resting instanceof ShelterTask || !this.close(CLOSE))) {
                return true;
            }
            boolean ate = this.resting instanceof EatTask;
            this.resting.stop();
            this.resting = null;
            this.path = null;
            if (this.close(CLOSE)) {
                this.nextRest = this.bot.tickCount + 100;
            } else if (!well && ate && this.bot.getFoodData().getFoodLevel() >= 18) {
                this.resting = new ShelterTask(this.bot).onlyRests();
                return true;
            } else if (!well) {
                this.nextRest = this.bot.tickCount + 200;
                this.hopeless = this.bot.getHealth() < this.bot.getMaxHealth() * HURT;
            }
            return false;
        }
        if (this.reflex || this.target instanceof EnderDragon || this.bot.tickCount < this.nextRest
            || this.bot.getHealth() >= this.bot.getMaxHealth() * HURT || this.close(ALONE) || !this.bot.onGround()
            || this.bot.level().dimension() == net.minecraft.world.level.Level.END
            || this.prey(this.target != null ? this.target : this.next())) {
            return false;
        }
        this.endPillar();
        this.bot.stopFighting();
        if (this.mobs != null) {
            this.mobs.standDown();
        }
        this.resting = this.bot.getFoodData().getFoodLevel() < 20 ? new EatTask(this.bot) : new ShelterTask(this.bot).onlyRests();
        return true;
    }

    /** An animal that can't hurt it: what it needs most when it is hurt and has nothing to eat. */
    private boolean prey(@Nullable LivingEntity entity) {
        // Rabbits have an attack for the sake of the killer rabbit, which never appears by itself.
        return entity instanceof Rabbit || entity instanceof AbstractFish
            || entity instanceof Animal && entity.getAttribute(Attributes.ATTACK_DAMAGE) == null;
    }

    /** Whether something is after it within so many blocks. */
    private boolean close(double range) {
        return !this.bot.level().getEntitiesOfClass(Mob.class, this.bot.getBoundingBox().inflate(range),
            mob -> mob.isAlive() && mob.getTarget() == this.bot).isEmpty();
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

    /** Something on foot that is after it and nearly there, which comes before whatever is in the air. */
    private @Nullable Mob walker() {
        return this.bot.level().getEntitiesOfClass(Mob.class, this.bot.getBoundingBox().inflate(WALKERS, 3.0, WALKERS),
                mob -> mob.isAlive() && mob.getTarget() == this.bot && MobFight.suits(this.bot, mob)
                    && this.bot.hasLineOfSight(mob))
            .stream().min(Comparator.comparingDouble(this.bot::distanceToSqr)).orElse(null);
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
            boolean caught = this.bot.getHealth() < this.firmHealth - TOLL;
            if (!caught && this.bot.tickCount < this.firmUntil && this.firm.tick() == PathFollower.Status.MOVING) {
                return true;
            }
            if (caught || this.bot.tickCount >= this.firmUntil) {
                this.nextFooting = this.bot.tickCount + 200; // it would only set off again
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
        // These toss it through the air; anything else only shoves, but that is three blocks when it is in the middle of a jump.
        boolean tossed = !this.bot.level().getEntitiesOfClass(Mob.class, this.bot.getBoundingBox().inflate(16.0),
            mob -> (mob instanceof HoglinBase || mob instanceof Ravager || mob instanceof IronGolem)
                && mob.getTarget() == this.bot).isEmpty();
        if (!footing.atEdge(feet.getX(), feet.getY(), feet.getZ(), tossed ? 5 : SHOVE)) {
            return false;
        }
        BlockPos spot = tossed ? footing.firmGround(feet, this.target.blockPosition(), 16, 6) : null;
        for (int clear = SHOVE + 1; spot == null && clear > 2 && footing.atEdge(feet.getX(), feet.getY(), feet.getZ(), clear - 1); clear--) {
            spot = footing.firmGround(feet, this.target.blockPosition(), 12, clear);
        }
        if (spot == null) {
            return false;
        }
        this.bot.stopFighting();
        this.fighting = false;
        this.firm = new PathFollower(this.bot, Goal.near(spot, 1.0), PathOptions.WALK_ONLY).bold();
        this.firmUntil = this.bot.tickCount + 100;
        this.firmHealth = this.bot.getHealth();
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

    /** A path leads to where a fish was. In the water with it in view, it swims straight at it and hits as soon as it can. */
    private boolean swimsAfter() {
        double distance = Math.sqrt(this.target.getBoundingBox().distanceToSqr(this.bot.getEyePosition()));
        if (distance > (this.bot.isInWater() ? CHASE : ARM) || !this.bot.hasLineOfSight(this.target)) {
            return false;
        }
        if (this.path != null) {
            this.path.halt();
            this.path = null;
        }
        this.bot.stopFighting();
        this.fighting = false;
        Kit.holdWeapon(this.bot);
        this.bot.actions.lookAt(this.target.getBoundingBox().getCenter());
        if (this.bot.isInWater()) {
            this.bot.actions.setForward(distance > 1.0 ? 1.0F : 0.0F);
            this.bot.actions.setSprinting(distance > 1.0);
            double up = this.target.getBoundingBox().getCenter().y - this.bot.getEyeY();
            if (Math.abs(up) > 0.3) { // the keys for up and down
                this.bot.setDeltaMovement(this.bot.getDeltaMovement().add(0.0, up > 0.0 ? 0.04 : -0.04, 0.0));
            }
        } else {
            this.bot.actions.setForward(0.0F);
        }
        if (distance <= ARM && this.bot.getAttackStrengthScale(0.5F) >= 0.9F) {
            this.bot.actions.hit(this.target);
        }
        return true;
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
        this.boats.stop();
        if (this.resting != null) {
            this.resting.stop();
            this.resting = null;
        }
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
            + (this.target instanceof EnderDragon boss && !boss.getPhaseManager().getCurrentPhase().isSitting()
                ? "; it is in the air, and this order waits near the middle for it to land, a minute or two each time: leave it running" : "")
            + (this.target instanceof EnderDragon boss && boss.nearestCrystal != null
                ? "; the end crystal at " + boss.nearestCrystal.blockPosition().toShortString() + " IS HEALING IT, 2 health a second" : "")
            + (this.killed > 0 ? ", " + this.killed + " killed" : "");
    }
}
