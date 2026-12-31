package com.hillysilly.hillysillymod.aiplayer.task;

import com.mojang.logging.LogUtils;
import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import net.minecraft.core.BlockPos;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.projectile.hurtingprojectile.DragonFireball;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Fighting the Ender Dragon, which the fight brain can't: it flies, it is
 * made of parts, and it can only be reached while it perches. So: arrows
 * while it flies, if there are any, and the sword to its head (four times the
 * damage of anywhere else) when it sits down. Out of its breath either way.
 */
public final class DragonFight {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final double REACH = 3.0;
    /** How far from the middle it waits for the dragon to come down. */
    private static final double WAIT = 14.0;
    /** Nearer than this it would be standing where the dragon lands and swings its head round. */
    private static final double CLEAR = 9.0;
    /**
     * How far in front of its head it stands: head and neck hurt whatever comes within a block of them, and the wings push off
     * whatever is beside the body. Right ahead, a step from the head, neither does, and the sword still reaches.
     */
    private static final double NEAREST = 2.6;
    private static final double FARTHEST = 3.0;
    private static final double TOUCHES = 1.2;
    /** How wide of it one runs, and how high it has to be to run under. */
    private static final double BERTH = 4.0;
    private static final double LOW = 5.0;
    /** Where the breath falls, seen from the head, how far one stays off its middle, and the ticks of roaring before it. */
    private static final double BREATH = 2.5;
    private static final double OFF = 7.0;
    private static final int ROAR = 30;
    /** It lands and takes off head first, through whatever stands there. */
    private static final double SWEEP = 6.0;
    /** What a brush with its head does to somebody without armour, and what more a fall after it. */
    private static final float BRUSH = 10.0F;
    private static final float FALL = 3.0F;
    /** Out of its way while it is hurt, and how well it wants to be before it goes on. */
    private static final double APART = 26.0;
    private static final float WELL = 18.0F;
    /** Ticks without a scratch on the dragon after which something is wrong. */
    private static final int STALE = 20 * 360;
    /** How far off a fireball is dodged. */
    private static final double FIREBALL = 48.0;

    private final AiPlayer bot;
    private final EnderDragon dragon;
    private @Nullable PathFollower path;
    private @Nullable CrystalTask down;
    private int nextDown;

    private @Nullable Vec3 fled;
    private float health;
    private @Nullable EatTask eating;
    private boolean mending;
    private float weakest = Float.MAX_VALUE;
    private int scratchedAt;
    private int roaring;
    private boolean shutIn;
    private BlockPos aimed = BlockPos.ZERO;
    private @Nullable UseItemTask shot;
    private int cooldown;

    DragonFight(AiPlayer bot, EnderDragon dragon) {
        this.bot = bot;
        this.dragon = dragon;
        this.scratchedAt = bot.tickCount;
    }

    /** Nothing has come of it for minutes, so somebody should think of something else. */
    public boolean stale() {
        return this.bot.tickCount - this.scratchedAt > STALE;
    }

    /** What the next brush with it would cost, armour reckoned in: head and wing, half a second apart, and then a fall. */
    private float brush() {
        int armour = this.bot.getArmorValue();
        float blow = BRUSH * (1.0F - Math.clamp(armour - BRUSH / 2.0F, armour * 0.2F, 20.0F) / 25.0F);
        return Math.min(2.0F * blow + FALL, WELL - 2.0F);
    }

    /** Eats and heals out of the dragon's way, when one more blow could be the last. True while it is at it. */
    private boolean mends() {
        if (this.eating != null) {
            if (this.eating.tick() == Task.Status.RUNNING) {
                return true;
            }
            this.stopEating();
        }
        int food = this.bot.getFoodData().getFoodLevel();
        boolean fare = Kit.foodSlot(this.bot) >= 0;
        boolean heals = food >= 18 || fare;
        boolean before = this.mending;
        this.mending = heals && this.bot.getHealth() < Math.min(WELL, this.bot.getMaxHealth())
            && (this.mending || this.bot.getHealth() <= this.brush());
        if (before != this.mending) {
            this.path = null;
        }
        boolean sitting = this.dragon.getPhaseManager().getCurrentPhase().isSitting();
        if (!this.mending && (sitting || food >= 18)) {
            return false;
        }
        Vec3 middle = Vec3.atBottomCenterOf(this.dragon.getFightOrigin());
        boolean clear = this.bot.position().subtract(middle).horizontalDistance() >= (this.mending ? APART - 4.0 : CLEAR);
        if (clear && fare && (food < 18 || this.mending && food < 20) && this.bot.onGround()) {
            this.path = null;
            this.bot.actions.stopAll();
            this.eating = new EatTask(this.bot);
            return true;
        }
        if (!this.mending) {
            return false;
        }
        if (clear) {
            this.path = null;
            this.bot.actions.stopAll();
        } else {
            this.walk(Goal.away(List.of(middle), APART), this.dragon.getFightOrigin());
        }
        return true;
    }

    private void stopEating() {
        if (this.eating != null) {
            this.eating.stop();
            this.eating = null;
            this.bot.actions.stopAll();
        }
    }

    /** What hurt it, and where the dragon was then: the only way to tell afterwards what went wrong. */
    private void note() {
        if (this.dragon.getHealth() < this.weakest) {
            this.weakest = this.dragon.getHealth();
            this.scratchedAt = this.bot.tickCount;
        }
        float health = this.bot.getHealth();
        if (health < this.health) {
            Vec3 head = this.dragon.head.position();
            LOGGER.debug("{}: dragon fight: {} to {} health by {}, phase {}, {} from its head, {} from its middle, {} cloud(s)",
                this.bot.getScoreboardName(), this.health, health,
                this.bot.getLastDamageSource() == null ? "?" : this.bot.getLastDamageSource().getMsgId(),
                this.dragon.getPhaseManager().getCurrentPhase().getPhase(),
                String.format("%.1f", head.distanceTo(this.bot.position())),
                String.format("%.1f", this.dragon.position().distanceTo(this.bot.position())), this.breath().size());
        }
        this.health = health;
    }

    void tick() {
        this.note();
        List<Vec3> breath = this.breath();
        this.roaring = this.dragon.getPhaseManager().getCurrentPhase().getPhase() == EnderDragonPhase.SITTING_ATTACKING
            ? this.roaring + 1 : 0;
        if (this.roaring > ROAR || this.dragon.getPhaseManager().getCurrentPhase().getPhase() == EnderDragonPhase.SITTING_FLAMING) {
            breath = new ArrayList<>(breath);
            breath.add(this.ahead(BREATH)); // it is about to be there
        } else if (this.passing()) {
            breath = new ArrayList<>(breath);
            breath.add(this.ahead(BREATH));
        }
        if (!breath.isEmpty()) {
            this.endShot();
            this.stopEating();
            this.leave(breath);
            return;
        }
        this.fled = null;
        if (this.comeDown()) {
            return;
        }
        if (this.shot == null && this.mends()) {
            return;
        }
        if (this.dragon.getPhaseManager().getCurrentPhase().isSitting()) {
            this.endShot();
            this.strike();
        } else if (!this.shoot()) {
            this.wait(breath);
        }
    }

    private boolean passing() {
        EnderDragonPhase<?> phase = this.dragon.getPhaseManager().getCurrentPhase().getPhase();
        return (phase == EnderDragonPhase.TAKEOFF || phase == EnderDragonPhase.LANDING)
            && this.dragon.head.position().distanceTo(this.bot.position()) < SWEEP;
    }

    /** Off whatever it shot the crystals from: up there one flap of a wing is a deadly fall. True until it is down. */
    private boolean comeDown() {
        BlockPos middle = this.ground(this.dragon.getFightOrigin().getX(), this.dragon.getFightOrigin().getZ());
        if (this.down == null && this.bot.getY() > middle.getY() + 5.0 && this.bot.tickCount >= this.nextDown) {
            this.endShot();
            this.path = null;
            this.down = CrystalTask.getDown(this.bot);
        }
        if (this.down != null && this.down.tick() != Task.Status.RUNNING) {
            this.down.stop();
            this.down = null;
            this.nextDown = this.bot.tickCount + 200;
        }
        return this.down != null;
    }

    void stop() {
        this.endShot();
        this.stopEating();
        if (this.down != null) {
            this.down.stop();
            this.down = null;
        }
        this.bot.actions.stopAll();
    }

    /** The clouds it is in or about to be in, and where the fireballs on their way to it will leave the next ones. */
    private List<Vec3> breath() {
        List<Vec3> all = new ArrayList<>(LeaveCloudTask.clouds(this.bot));
        for (DragonFireball ball : this.bot.level().getEntitiesOfClass(DragonFireball.class,
            this.bot.getBoundingBox().inflate(FIREBALL))) {
            Vec3 flight = ball.getDeltaMovement();
            if (flight.y < -0.01) {
                Vec3 lands = ball.position().add(flight.scale((this.bot.getY() - ball.getY()) / flight.y));
                if (lands.distanceTo(this.bot.position()) < OFF) {
                    all.add(lands);
                }
            }
        }
        return all;
    }

    private void strike() {
        Kit.holdHeaviest(this.bot);
        Entity part = this.dragon.head;
        Vec3 eyes = this.bot.getEyePosition();
        // Only ever the head: anywhere else a blow does a quarter, and the next one takes a second to charge.
        if (part.getBoundingBox().distanceToSqr(eyes) <= REACH * REACH
            && this.bot.getAttackStrengthScale(0.5F) >= 1.0F) {
            this.bot.actions.lookAt(part.getBoundingBox().getCenter());
            this.bot.actions.hit(part);
        }
        Vec3 head = this.dragon.head.position();
        AABB body = this.bot.getBoundingBox();
        if (body.intersects(this.dragon.head.getBoundingBox().inflate(TOUCHES))
            || body.intersects(this.dragon.getSubEntities()[1].getBoundingBox().inflate(TOUCHES))) {
            Vec3 off = this.bot.position().subtract(head);
            this.bot.actions.walk(off.x, off.z, true);
            return;
        }
        // As far off as the sword still reaches: the higher its head, the nearer.
        double up = Math.max(0.0, this.dragon.head.getBoundingBox().minY - eyes.y);
        double flat = Math.sqrt(Math.max(0.0, (REACH - 0.2) * (REACH - 0.2) - up * up)) + this.dragon.head.getBbWidth() / 2.0;
        Vec3 stand = this.ahead(Math.clamp(flat, NEAREST, FARTHEST));
        Vec3 to = stand.subtract(this.bot.position());
        if (to.horizontalDistance() > 4.0) {
            BlockPos there = this.ground(stand.x, stand.z);
            this.walk(Goal.near(there, 1.5), there);
        } else if (to.horizontalDistance() > 0.25) {
            this.path = null;
            this.bot.actions.walk(to.x, to.z, false);
        } else {
            this.path = null;
            this.bot.actions.walk(0.0, 0.0, false);
        }
    }

    /** So far in front of its head, the way it faces. */
    private Vec3 ahead(double far) {
        Vec3 head = this.dragon.head.position();
        Vec3 faces = new Vec3(head.x - this.dragon.getX(), 0.0, head.z - this.dragon.getZ()).normalize();
        return head.add(faces.scale(far));
    }

    /** Straight out of the breath, on the shortest way that isn't past the dragon. */
    private void leave(List<Vec3> breath) {
        Vec3 near = breath.stream().min(Comparator.comparingDouble(this.bot::distanceToSqr)).orElseThrow();
        Vec3 off = this.bot.position().subtract(near);
        if (off.horizontalDistance() > OFF) {
            this.bot.actions.walk(0.0, 0.0, false);
            return;
        }
        Vec3 way = this.straightOut(breath);
        if (way != null) {
            this.path = null;
            this.fled = way;
            this.bot.actions.walk(way.x, way.z, true);
            return;
        }
        this.walk(Goal.away(breath, OFF), this.bot.blockPosition());
    }

    /**
     * The direction with open ground that leads farthest from all of it. A cloud takes one second to begin, which is enough for
     * running out of it at once and not enough for looking for a path first.
     */
    private @Nullable Vec3 straightOut(List<Vec3> breath) {
        Vec3 here = this.bot.position();
        Vec3 best = null;
        double most = off(breath, here) + 1.5;
        for (int turn = 0; turn < 16; turn++) {
            Vec3 way = new Vec3(Math.cos(turn * Math.PI / 8.0), 0.0, Math.sin(turn * Math.PI / 8.0));
            BlockPos at = this.bot.blockPosition();
            int far = 0;
            while (far < 7) {
                Vec3 next = here.add(way.scale(far + 1));
                if (this.pastIt(here, next)) {
                    break;
                }
                BlockPos step = BlockPos.containing(next.x, at.getY(), next.z);
                if (!this.open(step)) {
                    step = step.below();
                    if (!this.open(step)) {
                        break;
                    }
                }
                at = step;
                far++;
            }
            double gains = off(breath, here.add(way.scale(far))) + (this.fled == null ? 0.0 : this.fled.dot(way)); // no dithering
            if (gains > most) {
                most = gains;
                best = way;
            }
        }
        return best;
    }

    /** Whether going there takes it by the head, the neck or the body: each touch is a blow, and three of them kill from full health. */
    private boolean pastIt(Vec3 here, Vec3 next) {
        for (int part = 0; part < 3; part++) { // head, neck, body
            Vec3 at = this.dragon.getSubEntities()[part].position();
            double now = at.subtract(here).horizontalDistance();
            if (at.y < here.y + LOW && at.subtract(next).horizontalDistance() < Math.min(now, BERTH)) {
                return true;
            }
        }
        return false;
    }

    private static double off(List<Vec3> breath, Vec3 at) {
        return breath.stream().mapToDouble(cloud -> cloud.subtract(at).horizontalDistance()).min().orElse(OFF);
    }

    /** Room to stand, on something to stand on. */
    private boolean open(BlockPos feet) {
        Level level = this.bot.level();
        return level.getBlockState(feet).isAir() && level.getBlockState(feet.above()).isAir()
            && level.getBlockState(feet.below()).isCollisionShapeFullBlock(level, feet.below());
    }

    /** An arrow at it, over and over. False without a bow, arrows or a view of it. */
    private boolean shoot() {
        if (this.shot == null) {
            if (--this.cooldown > 0 || this.bot.distanceTo(this.dragon) > 60.0F || !this.bot.onGround()
                || Kit.find(this.bot, stack -> stack.is(Items.BOW)) < 0
                || Kit.find(this.bot, stack -> stack.is(Items.ARROW)) < 0
                || !this.bot.hasLineOfSight(this.dragon)) {
                return false;
            }
            this.path = null;
            this.shot = new UseItemTask(this.bot, new ItemFilter("bow"), null, null, null, Targets.only(this.dragon), null,
                0, 1);
        }
        if (this.shot.tick() != Task.Status.RUNNING) {
            this.endShot();
        }
        return true;
    }

    private void endShot() {
        if (this.shot != null) {
            this.shot.stop();
            this.shot = null;
            this.cooldown = 5;
        }
    }

    private void wait(List<Vec3> breath) {
        if (!breath.isEmpty()) {
            this.leave(breath);
            return;
        }
        BlockPos middle = this.ground(this.dragon.getFightOrigin().getX(), this.dragon.getFightOrigin().getZ());
        if (Math.hypot(this.bot.getX() - middle.getX(), this.bot.getZ() - middle.getZ()) > WAIT + 3.0) {
            this.walk(Goal.column(middle.getX(), middle.getZ(), WAIT), middle);
        } else if (Math.hypot(this.bot.getX() - middle.getX(), this.bot.getZ() - middle.getZ()) < CLEAR
            && this.straightOut(List.of(Vec3.atBottomCenterOf(middle))) instanceof Vec3 way) {
            this.path = null;
            this.bot.actions.walk(way.x, way.z, false);
            Kit.holdHeaviest(this.bot);
        } else {
            this.bot.actions.stopAll();
            this.path = null;
            Kit.holdHeaviest(this.bot); // charged by the time it lands
        }
    }

    private BlockPos ground(double x, double z) {
        BlockPos column = BlockPos.containing(x, 0.0, z);
        int y = Math.min(this.bot.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.getX(),
            column.getZ()), this.bot.blockPosition().getY() + 4);
        return column.atY(y);
    }

    private void walk(Goal goal, BlockPos to) {
        if (this.path == null || to.distSqr(this.aimed) > 4.0) {
            this.aimed = to;
            this.path = new PathFollower(this.bot, goal, this.shutIn ? PathOptions.ANYTHING : PathOptions.WALK_ONLY).bold();
        }
        PathFollower.Status status = this.path.tick();
        if (status != PathFollower.Status.MOVING) {
            this.shutIn = status == PathFollower.Status.FAILED && !this.shutIn; // out of the hole it hid in, say
            this.path = null;
        }
    }

    static void holdSword(AiPlayer bot) {
        Kit.holdWeapon(bot);
    }
}
