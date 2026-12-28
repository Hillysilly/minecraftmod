package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import com.hillysilly.hillysillymod.aiplayer.Ranged;
import com.hillysilly.hillysillymod.aiplayer.path.Footing;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.aiplayer.path.Terrain;
import com.hillysilly.hillysillymod.aiplayer.path.Terrain.Kind;
import com.hillysilly.hillysillymod.fakeplayer.ActionPack;
import com.hillysilly.hillysillymod.fakeplayer.FightTactics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Fighting monsters, all of those about at once. The PvP brain knows one
 * opponent; this looks at the whole group.
 *
 * <p>Several times a second it scores the places it could step to by how
 * dangerous each monster is to somebody standing there ({@link Danger}), by
 * the footing, and by how well they suit its way of fighting, and heads for
 * the best. Meanwhile its hands do the most pressing thing: hit what is in
 * reach, hold the shield to an arrow, eat, or shoot.
 *
 * <p>It is an archer as long as it has a bow and arrows, keeping what it
 * shoots at some distance off, and fights with a sword otherwise. One monster
 * alone with nothing to shoot is a duel, which the PvP brain does better.
 */
final class MobFight {
    private static final double LOOK = 24.0;
    /** Monsters that haven't noticed it are left out beyond this. */
    private static final double NOTICED = 10.0;
    private static final double SHOOTING = 30.0;
    /** The distance an archer likes. */
    private static final double NEAREST = 9.0;
    private static final double FURTHEST = 20.0;
    /** Nearer than this there is no time to draw. */
    private static final double TOO_CLOSE = 4.5;
    private static final int FULL_DRAW = 21;
    /** In AUTO, with no more arrows than this they are for special cases. */
    private static final int SPARE = 8;
    /** Ticks of holding the shield up to archers before it shoots back regardless. */
    private static final int PATIENCE = 30;
    /** Ticks without anybody being hurt before the pathfinder gets a turn. */
    private static final int STALEMATE = 160;
    private static final int THINK = 3;
    private static final int DIRECTIONS = 16;

    private final AiPlayer bot;
    private final ActionPack pack;
    private final Set<LivingEntity> fought = new HashSet<>();
    private final List<LivingEntity> fallen = new ArrayList<>();
    private List<Mob> group = List.of();
    private @Nullable Mob foe;
    private Vec3 heading = Vec3.ZERO;
    private int ticks;
    private boolean duel;
    private boolean drawing;
    private boolean eating;
    private int eatTicks;
    private int blocked;
    private int shootUntil;
    private int quiet;
    private int leaveUntil;
    private float lastHealth;
    private boolean engaged;

    MobFight(AiPlayer bot) {
        this.bot = bot;
        this.pack = bot.actions;
    }

    /** Monsters, and anything else that has turned on it. Those with a fight of their own are left out. */
    static boolean suits(AiPlayer bot, @Nullable LivingEntity target) {
        return target instanceof Mob mob && !(mob instanceof EnderDragon) && !FlyerFight.suits(mob)
            && (mob instanceof Enemy || mob.getTarget() == bot);
    }

    /** False when there is nobody to fight from here, and somebody has to be walked to. */
    boolean tick(Mob target) {
        this.ticks++;
        if (this.ticks < this.leaveUntil) {
            return false;
        }
        this.group = this.gather(target);
        this.foe = this.pick(target);
        if (this.foe == null) {
            return this.standDown();
        }
        if (this.foe instanceof EnderMan && Math.abs(this.foe.getY() - this.bot.getY()) > EndermanFight.LEVEL) {
            return this.standDown(); // arrows are no use, and a calm one won't come up: go to it
        }
        this.fought.add(this.foe);
        if (this.foe.getHealth() != this.lastHealth || this.bot.hurtTime > 0) {
            this.lastHealth = this.foe.getHealth();
            this.quiet = 0;
        } else if (++this.quiet > STALEMATE) {
            this.quiet = 0;
            this.leaveUntil = this.ticks + 100;
            return this.standDown();
        }
        this.engaged = true;
        if (this.duel()) {
            return true;
        }
        if (this.ticks % THINK == 0) {
            this.heading = this.bestHeading();
        }
        this.useHands();
        return true;
    }

    /** Hands off, once: whoever walks over there now may have to dig, and stopping it every tick undoes that. */
    boolean standDown() {
        if (this.engaged) {
            this.engaged = false;
            this.stop();
        }
        return false;
    }

    void stop() {
        this.drawing = false;
        this.eating = false;
        this.duel = false;
        this.bot.stopFighting();
    }

    /** Those it fought that have died since this was last asked. */
    List<LivingEntity> takeFallen() {
        this.countFallen();
        List<LivingEntity> fallen = List.copyOf(this.fallen);
        this.fallen.clear();
        return fallen;
    }

    private void countFallen() {
        this.fought.removeIf(mob -> {
            if (!mob.isAlive()) {
                this.fallen.add(mob);
            }
            return !mob.isAlive() || mob.isRemoved();
        });
    }

    // ---- who ---------------------------------------------------------------

    private List<Mob> gather(Mob target) {
        return this.bot.level().getEntitiesOfClass(Mob.class, this.bot.getBoundingBox().inflate(LOOK, 12.0, LOOK),
            mob -> mob.isAlive() && !(mob instanceof EnderDragon) && (mob == target || !this.bot.ignored().has(mob))
                && (mob == target || mob.getTarget() == this.bot
                || mob instanceof Enemy && !(mob instanceof NeutralMob) && !(mob instanceof AbstractPiglin)
                    && this.bot.distanceTo(mob) < NOTICED && this.bot.hasLineOfSight(mob)));
    }

    /** What to deal with first: the most dangerous, creepers while they are still some way off above all. */
    private @Nullable Mob pick(Mob target) {
        Mob best = null;
        double most = Double.NEGATIVE_INFINITY;
        for (Mob mob : this.group) {
            double distance = this.bot.distanceTo(mob);
            boolean sees = this.bot.hasLineOfSight(mob);
            if (!sees || FlyerFight.suits(mob) || distance > (this.maySpend(mob) ? SHOOTING : 12.0)) {
                continue;
            }
            // Where it will be in a moment is what counts.
            double value = Danger.at(mob, Math.max(1.0, distance - 3.0), true) - 0.15 * distance
                + (mob == target ? 1.0 : 0.0) + (mob == this.foe ? 1.0 : 0.0)
                + (mob instanceof Creeper && distance > TOO_CLOSE ? 6.0 : 0.0);
            if (value > most) {
                most = value;
                best = mob;
            }
        }
        return best;
    }

    // ---- where ---------------------------------------------------------------

    /** Which way to go, as a flat unit vector; zero to stay. */
    private Vec3 bestHeading() {
        Terrain terrain = new Terrain(this.bot);
        Footing footing = new Footing(terrain);
        BlockPos feet = PathFollower.feet(this.bot);
        boolean archer = this.maySpend(this.foe);
        Vec3 here = this.bot.position();
        Vec3 best = Vec3.ZERO;
        double least = this.cost(here, here, feet, terrain, footing, archer);
        for (int i = 0; i < DIRECTIONS; i++) {
            double angle = i * Math.PI * 2.0 / DIRECTIONS;
            Vec3 way = new Vec3(Math.cos(angle), 0.0, Math.sin(angle));
            BlockPos at = feet;
            for (int step = 1; step <= 6; step++) {
                Vec3 there = here.add(way.scale(step));
                BlockPos next = step(terrain, at, Mth.floor(there.x), Mth.floor(there.z));
                if (next == null) {
                    break;
                }
                at = next;
                if (step == 2 || step == 4 || step == 6) {
                    // Something to gain, or it would fidget.
                    double cost = 0.3 + this.cost(here, new Vec3(there.x, at.getY(), there.z), at, terrain, footing,
                        archer);
                    if (cost < least) {
                        least = cost;
                        best = way;
                    }
                }
            }
        }
        return best;
    }

    /** One block along: level, a step up, or a drop that does no harm. Null if a wall or a fall is in the way. */
    private static @Nullable BlockPos step(Terrain terrain, BlockPos from, int x, int z) {
        for (int y = from.getY() + 1; y >= from.getY() - 3; y--) {
            Kind kind = terrain.at(x, y, z).kind();
            boolean room = (kind == Kind.OPEN || kind == Kind.LOW || kind == Kind.WATER)
                && terrain.at(x, y + 1, z).kind() == Kind.OPEN;
            if (!room) {
                if (y <= from.getY()) {
                    return null;
                }
            } else if (kind != Kind.OPEN || terrain.at(x, y - 1, z).floor()) {
                return new BlockPos(x, y, z);
            }
        }
        return null;
    }

    private double cost(Vec3 from, Vec3 to, BlockPos feet, Terrain terrain, Footing footing, boolean archer) {
        Vec3 eyes = to.add(0.0, this.bot.getEyeHeight(), 0.0);
        double seconds = from.distanceTo(to) / 4.5;
        double most = 0.0;
        double all = 0.0;
        for (Mob mob : this.group) {
            double distance = mob.position().distanceTo(to);
            boolean ranged = Danger.shoots(mob) || mob instanceof Witch;
            if (!ranged) {
                // It comes along meanwhile, and going past it counts too.
                distance = Math.max(0.8, Math.min(distance - 10.0 * seconds
                    * mob.getAttributeValue(Attributes.MOVEMENT_SPEED), 1.0 + passing(from, to, mob.position())));
            }
            double danger = Danger.at(mob, distance, !ranged || this.clear(mob.getEyePosition(), eyes));
            all += danger;
            most = Math.max(most, danger);
        }
        // Two at once are worse than one, but only one gets the first hit in.
        double hurt = 1.0 - this.bot.getHealth() / this.bot.getMaxHealth();
        double cost = (most + 0.5 * (all - most)) * (1.0 + hurt);

        double distance = this.foe.position().distanceTo(to);
        if (archer) {
            cost += 0.5 * Math.max(0.0, NEAREST - distance) + 0.3 * Math.max(0.0, distance - FURTHEST)
                + (this.clear(eyes, this.foe.getEyePosition()) ? 0.0 : 5.0);
        } else if (this.bot.tactics().stance() != FightTactics.Stance.HOLD) {
            // In to hit, and not as keen while the next one isn't ready.
            boolean ready = this.bot.getAttackStrengthScale(0.5F) > 0.7F;
            cost += (ready ? 1.8 : 0.7) * Math.max(0.0, distance - 2.5);
        }
        if (terrain.at(feet.getX(), feet.getY(), feet.getZ()).kind() == Kind.WATER) {
            cost += 4.0;
        }
        return footing.atEdge(feet.getX(), feet.getY(), feet.getZ(), 1) ? cost + 12.0 : cost;
    }

    /** How near the way from one place to another comes to this point. */
    private static double passing(Vec3 from, Vec3 to, Vec3 point) {
        Vec3 way = to.subtract(from);
        double length = way.lengthSqr();
        double along = length < 1.0E-4 ? 0.0 : Mth.clamp(point.subtract(from).dot(way) / length, 0.0, 1.0);
        return from.add(way.scale(along)).distanceTo(point);
    }

    private boolean clear(Vec3 from, Vec3 to) {
        return this.bot.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
            this.bot)).getType() == HitResult.Type.MISS;
    }

    // ---- what ----------------------------------------------------------------

    private void useHands() {
        Mob near = this.group.stream().min(Comparator.comparingDouble(this.bot::distanceToSqr)).orElse(this.foe);
        double distance = this.bot.distanceTo(near);
        boolean ready = this.bot.getAttackStrengthScale(0.5F) >= 0.95F;
        double reach = this.bot.entityInteractionRange();
        boolean inReach = near.getBoundingBox().distanceToSqr(this.bot.getEyePosition()) < reach * reach
            && this.bot.hasLineOfSight(near);

        if (this.eating) {
            if (distance < 3.5 || ++this.eatTicks > 80 || this.eatTicks > 8 && !this.bot.isUsingItem()) {
                this.eating = false;
                this.pack.stop(ActionPack.Type.USE);
            } else {
                this.pack.turnTo(this.yawTo(near.position()), -60.0F, ActionPack.Turn.QUICK);
                this.go(false);
                return;
            }
        }
        // An arrow nearly drawn is worth letting off, whatever is coming.
        if (this.drawing && (!inReach || this.bot.getTicksUsingItem() > FULL_DRAW - 6) && this.shoot()) {
            return;
        }
        Entity threat = this.toBlock(near, distance, ready);
        if (threat != null) {
            this.endDraw();
            DragonFight.holdSword(this.bot); // a bow in hand would be drawn instead
            this.pack.turnTo(threat.getBoundingBox().getCenter(), ActionPack.Turn.QUICK);
            if (!this.pack.isRunning(ActionPack.Type.USE)) {
                this.pack.start(ActionPack.Type.USE, ActionPack.Action.continuous());
            }
            this.go(false);
            return;
        }
        this.endDraw();
        this.pack.stop(ActionPack.Type.USE);
        if (inReach) {
            DragonFight.holdSword(this.bot);
            this.pack.turnTo(near.getBoundingBox().getCenter(), ActionPack.Turn.QUICK);
            this.go(this.bot.distanceTo(near) > 2.0);
            Entity aimed = this.pack.isHuman() ? this.pack.crosshairEntity() : near;
            if (ready && aimed instanceof Mob mob && this.group.contains(mob)) {
                this.fought.add(mob);
                this.pack.hit(mob);
            }
            return;
        }
        if (this.startEating(distance)) {
            return;
        }
        if (distance > TOO_CLOSE && this.maySpend(this.foe) && this.bot.distanceTo(this.foe) < SHOOTING
            && this.shoot()) {
            return;
        }
        if (distance < 7.0) {
            DragonFight.holdSword(this.bot); // in good time: a weapon just taken in hand isn't charged
        }
        // Nothing to do with its hands, so it can run properly, facing the way it goes.
        if (this.heading.lengthSqr() > 0.0) {
            this.pack.turnTo(this.yawTo(this.bot.position().add(this.heading)), 5.0F, ActionPack.Turn.QUICK);
        } else {
            this.pack.turnTo(this.foe.getEyePosition(), ActionPack.Turn.QUICK);
        }
        this.go(true);
    }

    /** What to hold the shield to: an arrow on its way, a bow being drawn, a blow or a blast about to come. */
    private @Nullable Entity toBlock(Mob near, double distance, boolean ready) {
        if (!this.bot.tactics().shield() || !this.bot.getOffhandItem().has(DataComponents.BLOCKS_ATTACKS)
            || this.bot.getCooldowns().isOnCooldown(this.bot.getOffhandItem())) {
            return null;
        }
        if (near instanceof Creeper creeper && Danger.lit(creeper) && distance < 5.0 && creeper.getSwelling(1.0F) > 0.4F) {
            return creeper;
        }
        if (distance < 3.0 && !ready && !Danger.shoots(near)) {
            return near;
        }
        // Several archers never all pause at once, so it can't wait for that for ever.
        if (this.ticks < this.shootUntil) {
            return null;
        }
        Entity shot = this.bot.level().getEntitiesOfClass(Projectile.class, this.bot.getBoundingBox().inflate(14.0),
                shot0 -> shot0.getOwner() != this.bot && shot0.getDeltaMovement().lengthSqr() > 0.05
                    && shot0.getDeltaMovement().normalize().dot(this.bot.getEyePosition()
                        .subtract(shot0.position()).normalize()) > 0.8)
            .stream().min(Comparator.comparingDouble(this.bot::distanceToSqr)).orElse(null);
        if (shot == null) {
            shot = this.group.stream().filter(mob -> Danger.shoots(mob) && mob.isUsingItem()
                    && mob.getTicksUsingItem() > 8 && this.bot.distanceTo(mob) < LOOK && this.bot.hasLineOfSight(mob))
                .min(Comparator.comparingDouble(this.bot::distanceToSqr)).orElse(null);
        }
        if (shot == null) {
            this.blocked = Math.max(0, this.blocked - 1);
        } else if (++this.blocked > PATIENCE) {
            this.blocked = 0;
            this.shootUntil = this.ticks + FULL_DRAW + 6;
            return null;
        }
        return shot;
    }

    private boolean startEating(double nearest) {
        if (nearest < 6.0) {
            return false;
        }
        int slot = this.bot.getHealth() <= this.bot.tactics().eatBelow()
            ? Kit.find(this.bot, stack -> stack.is(Items.GOLDEN_APPLE) || stack.is(Items.ENCHANTED_GOLDEN_APPLE)) : -1;
        if (slot < 0 && this.bot.getFoodData().getFoodLevel() < (this.bot.getHealth() < 14.0F ? 18 : 7)) {
            slot = Kit.foodSlot(this.bot);
        }
        if (slot < 0) {
            return false;
        }
        Kit.hold(this.bot, slot);
        this.pack.turnTo(this.bot.getYRot(), -60.0F, ActionPack.Turn.QUICK);
        this.pack.start(ActionPack.Type.USE, ActionPack.Action.continuous());
        this.eating = true;
        this.eatTicks = 0;
        return true;
    }

    // ---- the bow -----------------------------------------------------------------

    /** Whether to use arrows on this one. */
    private boolean maySpend(Mob mob) {
        Ranged ranged = this.bot.ranged();
        if (ranged == Ranged.NEVER || Kit.find(this.bot, stack -> stack.is(Items.BOW)) < 0) {
            return false;
        }
        int arrows = arrows(this.bot);
        return arrows > SPARE || arrows > 0 && (ranged == Ranged.ALWAYS || mob instanceof Creeper
            || mob instanceof Witch || Danger.shoots(mob));
    }

    static int arrows(AiPlayer bot) {
        return Kit.count(bot, stack -> stack.is(Items.ARROW) || stack.is(Items.SPECTRAL_ARROW)
            || stack.is(Items.TIPPED_ARROW));
    }

    /** Draws, and lets go once it is fully drawn. False if there is no shot. */
    private boolean shoot() {
        if (!this.maySpend(this.foe) || !this.bot.hasLineOfSight(this.foe)) {
            this.endDraw();
            return false;
        }
        if (!this.drawing) {
            Kit.hold(this.bot, Kit.find(this.bot, stack -> stack.is(Items.BOW)));
        }
        UseItemTask.aimShot(this.bot, this.foe, UseItemTask.BOW);
        if (!this.drawing) {
            this.drawing = true;
            this.pack.start(ActionPack.Type.USE, ActionPack.Action.continuous());
        } else if (this.bot.getTicksUsingItem() >= FULL_DRAW && this.pack.facing(2.0F)) {
            this.pack.stop(ActionPack.Type.USE);
            this.drawing = false;
        }
        this.go(false);
        return true;
    }

    /** Puts the bow away without wasting the arrow: changing what is in hand doesn't let go of it. */
    private void endDraw() {
        if (this.drawing) {
            this.drawing = false;
            DragonFight.holdSword(this.bot);
            this.pack.stop(ActionPack.Type.USE);
        }
    }

    // ---- one alone -----------------------------------------------------------------

    /** One monster that has to be met with a sword: the PvP brain knows about crits and footwork. */
    private boolean duel() {
        double distance = this.bot.distanceTo(this.foe);
        boolean wanted = this.group.size() == 1 && !(this.foe instanceof Creeper) && !(this.foe instanceof Witch)
            && !Danger.shoots(this.foe) && !this.drawing && !this.eating
            && distance < (this.duel ? 7.0 : this.maySpend(this.foe) ? TOO_CLOSE : 6.0);
        if (!wanted) {
            if (this.duel) {
                this.duel = false;
                this.bot.stopFighting();
            }
            return false;
        }
        if (!this.duel || this.bot.brain() == null || this.bot.brain().target() != this.foe) {
            this.bot.fight(this.foe, this.bot.tactics());
            this.duel = true;
        }
        return true;
    }

    // ---- feet --------------------------------------------------------------------------

    private float yawTo(Vec3 point) {
        return (float) (Mth.atan2(point.z - this.bot.getZ(), point.x - this.bot.getX()) * Mth.RAD_TO_DEG) - 90.0F;
    }

    /** Along the heading, whichever way it faces, with the keys a player has. */
    private void go(boolean run) {
        this.pack.setSneaking(false);
        this.pack.walk(this.heading.x, this.heading.z, run);
        if (this.bot.isInWater()) {
            if (!this.pack.isRunning(ActionPack.Type.JUMP)) {
                this.pack.start(ActionPack.Type.JUMP, ActionPack.Action.continuous());
            }
        } else if (this.bot.onGround() && this.bot.horizontalCollision && this.heading.lengthSqr() > 0.0) {
            this.pack.start(ActionPack.Type.JUMP, ActionPack.Action.once());
        } else {
            this.pack.stop(ActionPack.Type.JUMP);
        }
    }
}
