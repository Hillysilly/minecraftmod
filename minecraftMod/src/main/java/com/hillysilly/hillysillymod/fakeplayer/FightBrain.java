package com.hillysilly.hillysillymod.fakeplayer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Locale;
import java.util.function.Predicate;

/**
 * A fake player's fighting: what a good PvP player does, played through the
 * {@link ActionPack} like keys and mouse, so every hit, crit, block, bite and
 * placed block follows the same server rules as a real player's.
 *
 * <ul>
 *   <li><b>Aim:</b> turns toward where it saw the target, at most so many
 *       degrees a tick, with a slowly wandering aim error; it only swings when
 *       the target is under its crosshair (easy also swings wildly).</li>
 *   <li><b>Spacing:</b> runs in sprinting, holds the edge of its reach, backs
 *       off when crowded, strafes around the target and switches direction,
 *       jumps over a block in its way and swims up in water.</li>
 *   <li><b>Hits:</b> waits for its attack to charge. Closing in, it hits while
 *       sprinting for the extra knockback, then lets go of forward for a tick
 *       or two (a w-tap). In range, it jump-crits: stops sprinting, jumps so
 *       the charge is full while it falls, and hits for half again.</li>
 *   <li><b>Defence:</b> raises a shield in its off hand while its own attack
 *       is charging and the target is about to swing (not against an axe),
 *       drops it to hit, jumps as it is hit to take less knockback, and backs
 *       off to eat a golden apple when hurt.</li>
 *   <li><b>Weapon:</b> the best damage-per-second item in its hotbar, or an
 *       axe against a raised shield.</li>
 *   <li><b>Terrain</b> (normal and hard): sneaks instead of walking off a drop
 *       of three or more (or into lava). With building blocks in its hotbar it
 *       gets to a target it cannot reach: it pillars up (jump, block under its
 *       feet) to someone above it, pillars past a wall too tall to hop, and
 *       bridges across a gap, sneaking at the edge and placing the next block
 *       against the side of the one it stands on.</li>
 * </ul>
 *
 * <p>Difficulty sets reaction time (how many ticks old its picture of the
 * target is), aim speed and error, how full a charge it waits for, which
 * tricks it uses and how fast it builds.
 */
public class FightBrain {
    public enum Difficulty {
        //   reaction aimError turnSpeed charge crit   strafe shield wtap   jumpReset eatBelow spacing placeEvery
        EASY(8,       9.0F,    18.0F,    0.55F, 0.0F,  false, false, false, false,    4.0F,    2.3,    0),
        NORMAL(4,     3.5F,    40.0F,    0.9F,  0.45F, true,  true,  true,  false,    8.0F,    2.7,    5),
        HARD(1,       0.8F,    90.0F,    1.0F,  0.8F,  true,  true,  true,  true,     10.0F,   2.9,    2);

        /** Ticks between the target moving and this brain knowing. */
        final int reaction;
        /** How far off its aim wanders, in degrees. */
        final float aimError;
        /** Most it can turn in a tick, in degrees. */
        final float turnSpeed;
        /** Least attack charge it swings at (easy picks between this and full each time). */
        final float charge;
        /** Chance of going for a jump crit when one is possible. */
        final float crit;
        final boolean strafes;
        final boolean shields;
        final boolean wTaps;
        final boolean jumpResets;
        /** Health at or below which it eats a golden apple. */
        final float eatBelow;
        /** Distance between centres it tries to hold. */
        final double spacing;
        /** Ticks between blocks it places while bridging; 0 = it never builds or minds edges. */
        final int placeEvery;

        Difficulty(int reaction, float aimError, float turnSpeed, float charge, float crit, boolean strafes,
                   boolean shields, boolean wTaps, boolean jumpResets, float eatBelow, double spacing,
                   int placeEvery) {
            this.reaction = reaction;
            this.aimError = aimError;
            this.turnSpeed = turnSpeed;
            this.charge = charge;
            this.crit = crit;
            this.strafes = strafes;
            this.shields = shields;
            this.wTaps = wTaps;
            this.jumpResets = jumpResets;
            this.eatBelow = eatBelow;
            this.spacing = spacing;
            this.placeEvery = placeEvery;
        }

        public String id() {
            return this.name().toLowerCase(Locale.ROOT);
        }
    }

    /** What it is building, if anything. */
    private enum Build {
        NONE, PILLAR, BRIDGE
    }

    /** -Dhillysilly.fightdebug=true logs every swing, block and bite (for testing). */
    private static final boolean DEBUG = Boolean.getBoolean("hillysilly.fightdebug");
    /** "fight nearest" looks this far for someone to fight. */
    private static final double HUNT_RANGE = 32.0;
    /** A named target further away than this is given up. */
    private static final double GIVE_UP_RANGE = 128.0;
    /** A drop this deep (fall damage starts below 3) or lava is not walked off; across one, it bridges. */
    private static final int DEEP = 4;
    /** It will drop down to a target below it by at most this much. */
    private static final int CHASE_DROP = 6;
    /** {@link #dropAt} for lava. */
    private static final int LAVA = 1000;
    /** Most blocks it pillars before giving up. */
    private static final int MAX_PILLAR = 24;

    private final FakePlayer bot;
    private final ActionPack pack;
    private Difficulty difficulty;
    private FightTactics tactics;
    private final boolean hunting;
    private final RandomSource random;
    private @Nullable LivingEntity target;

    /** Where the target was, oldest first: the brain acts on the oldest. */
    private final ArrayDeque<Vec3> seen = new ArrayDeque<>();
    private float aimErrorYaw;
    private float aimErrorPitch;
    private float aimErrorGoalYaw;
    private float aimErrorGoalPitch;

    private float nextCharge;
    private boolean critPlanned;
    private int airTicks;
    private int wTap;
    private int strafe = 1;
    private int strafeTimer;
    private int threat;
    private boolean swimming;

    private boolean eating;
    private int eatTicks;
    private int eatCooldown;
    private int weaponCheck;
    private int weaponSlot = -1;

    private Build build = Build.NONE;
    /** Pillaring: the cell the next block goes in, once its feet are above it. */
    private @Nullable BlockPos pillarCell;
    private int pillarHeight;
    private boolean pillarForWall;
    private int buildTicks;
    private int placeCooldown;
    private int buildCooldown;

    FightBrain(FakePlayer bot, @Nullable LivingEntity target, FightTactics tactics) {
        this.bot = bot;
        this.pack = bot.actions;
        this.tactics = tactics;
        this.difficulty = tactics.skill();
        this.hunting = target == null;
        this.target = target;
        this.random = bot.getRandom();
        this.nextCharge = this.rollCharge();
    }

    /** Changes how it fights from the next tick on; the fight itself carries on. */
    public void setTactics(FightTactics tactics) {
        this.tactics = tactics;
        this.difficulty = tactics.skill();
    }

    public @Nullable LivingEntity target() {
        return this.target;
    }

    public String describe() {
        return "fighting " + (this.target != null ? this.target.getDisplayName().getString() : "nobody yet")
            + (this.hunting ? " (nearest player)" : "") + " on " + this.difficulty.id()
            + (this.eating ? ", eating" : "") + (this.critPlanned ? ", going for a crit" : "")
            + (this.build == Build.PILLAR ? ", pillaring" : this.build == Build.BRIDGE ? ", bridging" : "");
    }

    /** One tick, before the action pack plays. False once the fight is over. */
    boolean tick() {
        LivingEntity target = this.target;
        if (target == null || !this.valid(target)) {
            if (!this.hunting) {
                this.pack.stopAll();
                return false;
            }
            target = this.target = this.nearest();
            this.seen.clear();
            if (target == null) {
                this.endBuild();
                this.idle();
                return true;
            }
        }

        this.seen.addLast(target.position());
        while (this.seen.size() > this.difficulty.reaction + 1) {
            this.seen.removeFirst();
        }
        Vec3 perceived = this.seen.peekFirst();
        Vec3 offset = perceived.subtract(this.bot.position());
        double distance = Math.sqrt(offset.x * offset.x + offset.z * offset.z);

        this.aim(target, perceived);
        if (this.eat(target, distance)) {
            return true;
        }
        if (this.build(perceived, distance)) {
            return true;
        }
        this.chooseWeapon(target);
        this.shield(target, distance);
        this.move(distance, this.bot.getY() - perceived.y);
        this.attack(target, distance);
        return true;
    }

    private static void log(String format, Object... args) {
        if (DEBUG) {
            FakePlayers.LOGGER.info("FIGHTLOG " + format, args);
        }
    }

    // ---- target ----------------------------------------------------------

    private boolean valid(LivingEntity target) {
        if (!target.isAlive() || target.isRemoved() || target.level() != this.bot.level()) {
            return false;
        }
        if (target instanceof Player player && (player.isSpectator() || this.hunting && player.isCreative())) {
            return false;
        }
        return this.bot.distanceTo(target) < (this.hunting ? HUNT_RANGE * 1.5 : GIVE_UP_RANGE);
    }

    private @Nullable LivingEntity nearest() {
        Player best = null;
        double bestDistance = HUNT_RANGE * HUNT_RANGE;
        for (Player player : this.bot.level().players()) {
            if (player == this.bot || !player.isAlive() || player.isSpectator() || player.isCreative()) {
                continue;
            }
            double d = player.distanceToSqr(this.bot);
            if (d < bestDistance) {
                bestDistance = d;
                best = player;
            }
        }
        return best;
    }

    private void idle() {
        this.pack.setForward(0.0F);
        this.pack.setStrafing(0.0F);
        this.pack.setSprinting(false);
        this.pack.setSneaking(false);
        this.pack.stop(ActionPack.Type.USE);
        this.pack.stop(ActionPack.Type.JUMP);
        this.critPlanned = false;
    }

    // ---- aim -------------------------------------------------------------

    private void aim(LivingEntity target, Vec3 perceived) {
        // The error drifts toward a new random offset every so often, the way
        // a hand on a mouse does, rather than jittering every tick.
        if (this.random.nextInt(10) == 0) {
            this.aimErrorGoalYaw = (float) this.random.nextGaussian() * this.difficulty.aimError;
            this.aimErrorGoalPitch = (float) this.random.nextGaussian() * this.difficulty.aimError * 0.5F;
        }
        this.aimErrorYaw += (this.aimErrorGoalYaw - this.aimErrorYaw) * 0.2F;
        this.aimErrorPitch += (this.aimErrorGoalPitch - this.aimErrorPitch) * 0.2F;

        AABB box = target.getBoundingBox().move(perceived.subtract(target.position()));
        double eye = this.bot.getEyeY();
        double y = Mth.clamp(eye, box.minY + 0.15 * box.getYsize(), box.maxY - 0.1 * box.getYsize());
        Vec3 d = new Vec3(box.getCenter().x, y, box.getCenter().z).subtract(this.bot.getEyePosition());
        float wantYaw = (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90.0F + this.aimErrorYaw;
        float wantPitch = (float) -(Mth.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)) * Mth.RAD_TO_DEG)
            + this.aimErrorPitch;
        float turn = this.difficulty.turnSpeed;
        float yaw = this.bot.getYRot() + Mth.clamp(Mth.wrapDegrees(wantYaw - this.bot.getYRot()), -turn, turn);
        float pitch = this.bot.getXRot() + Mth.clamp(wantPitch - this.bot.getXRot(), -turn, turn);
        this.pack.turnTo(yaw, pitch, ActionPack.Turn.STEADY); // the error is in there already
    }

    // ---- moving ----------------------------------------------------------

    private void move(double distance, double below) {
        Difficulty d = this.difficulty;
        float forward;
        if (distance > this.tactics.spacing() + 0.3) {
            forward = 1.0F;
        } else if (distance < this.tactics.spacing() - 1.0 && d != Difficulty.EASY) {
            forward = -1.0F; // crowded: give itself room to swing
        } else {
            forward = d == Difficulty.EASY ? 1.0F : 0.0F;
        }
        if (this.wTap > 0) {
            this.wTap--;
            forward = Math.min(forward, 0.0F);
        }
        if (this.critPlanned && !this.bot.onGround() && distance > 1.5) {
            forward = 1.0F; // carry the jump in
        }

        switch (this.tactics.stance()) {
            case PRESS -> {
            }
            case KITE -> {
                // Out of reach until the next hit is nearly ready.
                if (!this.critPlanned && this.bot.getAttackStrengthScale(0.5F) < 0.8F
                    && distance < this.bot.entityInteractionRange() + 1.5) {
                    forward = -1.0F;
                }
            }
            case HOLD -> {
                if (forward > 0.0F && distance > this.bot.entityInteractionRange() + 0.5) {
                    forward = 0.0F;
                }
            }
        }

        float strafing = 0.0F;
        if (this.tactics.strafe() && distance < 6.0) {
            boolean blocked = this.bot.horizontalCollision && forward <= 0.0F;
            if (--this.strafeTimer <= 0 || blocked) {
                if (blocked || this.random.nextFloat() < 0.6F) {
                    this.strafe = -this.strafe;
                }
                this.strafeTimer = d == Difficulty.HARD ? 8 + this.random.nextInt(20) : 20 + this.random.nextInt(30);
            }
            strafing = this.strafe;
        }

        // Normal and hard don't walk off a big drop: sneaking stops at the edge.
        boolean edge = d.placeEvery > 0 && (forward != 0.0F || strafing != 0.0F)
            && this.dangerAhead(forward, strafing, below);
        this.pack.setForward(forward);
        this.pack.setStrafing(strafing);
        this.pack.setSneaking(edge);
        this.pack.setSprinting(forward > 0.0F && !edge && !this.critPlanned && !this.eating);

        // A step or a block in the way: hop it. Water: swim up.
        boolean onGround = this.bot.onGround();
        if (onGround && forward > 0.0F && this.bot.horizontalCollision && !this.bot.minorHorizontalCollision) {
            this.pack.start(ActionPack.Type.JUMP, ActionPack.Action.once());
        }
        boolean wet = this.bot.isInWater() || this.bot.isInLava();
        if (wet != this.swimming) {
            this.swimming = wet;
            if (wet) {
                this.pack.start(ActionPack.Type.JUMP, ActionPack.Action.continuous());
            } else {
                this.pack.stop(ActionPack.Type.JUMP);
            }
        }
        // Jump as a hit lands: less knockback, the way good players "jump reset".
        if (d.jumpResets && onGround && !wet && this.bot.hurtTime == this.bot.hurtDuration - 1
            && this.random.nextFloat() < 0.7F) {
            this.pack.start(ActionPack.Type.JUMP, ActionPack.Action.once());
        }
    }

    /**
     * Whether the way it is about to walk ends in a deep drop or lava within
     * a step or so. A drop toward a target that far below (up to
     * {@link #CHASE_DROP}) is fine: that is the way to it.
     */
    private boolean dangerAhead(float forward, float strafing, double targetBelow) {
        float yaw = this.bot.getYRot() * Mth.DEG_TO_RAD;
        double sin = Mth.sin(yaw);
        double cos = Mth.cos(yaw);
        // The client's movement frame: forward is (-sin, cos), left is (cos, sin).
        double mx = -sin * forward + cos * strafing;
        double mz = cos * forward + sin * strafing;
        double length = Math.sqrt(mx * mx + mz * mz);
        if (length < 1.0E-4) {
            return false;
        }
        for (double step : new double[] {0.5, 1.0}) {
            BlockPos below = BlockPos.containing(this.bot.getX() + mx / length * step, this.bot.getY() - 0.5,
                this.bot.getZ() + mz / length * step);
            int drop = this.dropAt(below);
            if (drop == LAVA || drop >= DEEP && !(drop <= targetBelow + 1.0 && drop <= CHASE_DROP)) {
                return true;
            }
        }
        return false;
    }

    // ---- building --------------------------------------------------------

    /**
     * Gets to a target it can't reach on foot. True while building, which
     * takes over the tick (no swinging, strafing or shielding meanwhile).
     */
    private boolean build(Vec3 perceived, double distance) {
        if (this.difficulty.placeEvery <= 0 || !this.tactics.build()) {
            return false;
        }
        if (this.placeCooldown > 0) {
            this.placeCooldown--;
        }
        if (this.buildCooldown > 0) {
            this.buildCooldown--;
        }
        double reach = this.bot.entityInteractionRange();
        double up = perceived.y - this.bot.getY();
        boolean reachable = distance < reach + 0.3 && Math.abs(up) < 2.0;
        Direction toward = Direction.getApproximateNearest(perceived.x - this.bot.getX(), 0.0,
            perceived.z - this.bot.getZ());

        if (this.build == Build.PILLAR) {
            return this.pillar(up, reachable, toward);
        }
        if (this.build == Build.BRIDGE) {
            return this.bridge(distance, reach, toward);
        }
        if (reachable || !this.bot.onGround() || this.buildCooldown > 0 || this.critPlanned) {
            return false;
        }
        BlockPos feet = this.bot.blockPosition();
        if (up >= 1.5 && distance <= 3.5) {
            return this.startBuild(Build.PILLAR, false, "the target is above");
        }
        if (distance > this.tactics.spacing() && this.bot.horizontalCollision
            && this.solid(feet.relative(toward)) && this.solid(feet.relative(toward).above())) {
            return this.startBuild(Build.PILLAR, true, "a wall too tall to hop");
        }
        if (distance > reach && up > -2.0 && this.gapAhead(toward)) {
            return this.startBuild(Build.BRIDGE, false, "a gap toward the target");
        }
        return false;
    }

    private boolean startBuild(Build kind, boolean forWall, String why) {
        int slot = this.blockSlot();
        if (slot < 0) {
            this.buildCooldown = 40; // nothing to build with; don't look again every tick
            return false;
        }
        this.build = kind;
        this.pillarForWall = forWall;
        this.pillarHeight = 0;
        this.pillarCell = null;
        this.buildTicks = 0;
        this.critPlanned = false;
        this.pack.stop(ActionPack.Type.USE);
        this.pack.setSprinting(false);
        this.pack.setStrafing(0.0F);
        this.pack.setForward(0.0F);
        if (slot != this.bot.getInventory().getSelectedSlot()) {
            this.pack.hotbar(slot);
        }
        log("{} starts {}: {}", this.name(), kind, why);
        return true;
    }

    private void endBuild() {
        if (this.build == Build.NONE) {
            return;
        }
        log("{} stops {} after {} ticks", this.name(), this.build, this.buildTicks);
        this.build = Build.NONE;
        this.pillarCell = null;
        this.pack.setSneaking(false);
        this.pack.setForward(0.0F);
        this.weaponCheck = 0; // back to the weapon next tick
        this.buildCooldown = 10;
    }

    /** Jump, and once its feet are clear of the cell it left, put a block in it. */
    private boolean pillar(double up, boolean reachable, Direction toward) {
        this.buildTicks++;
        if (reachable || this.bot.hurtTime > 0) {
            this.endBuild(); // with blocks in its hand it can't hit back
            this.buildCooldown = 40;
            return false;
        }
        this.pack.setForward(0.0F);
        this.pack.setStrafing(0.0F);
        this.pack.setSprinting(false);
        this.pack.setSneaking(false);
        BlockPos feet = this.bot.blockPosition();
        if (this.bot.onGround()) {
            boolean done = this.pillarForWall
                ? !(this.solid(feet.relative(toward)) && this.solid(feet.relative(toward).above()))
                : reachable || up < 1.0;
            if (done || this.pillarHeight >= MAX_PILLAR || this.buildTicks > MAX_PILLAR * 20
                || this.solid(feet.above(2)) || this.blockSlot() < 0) {
                this.endBuild();
                return false;
            }
            this.pillarCell = feet;
            this.pack.look(this.bot.getYRot(), 90.0F);
            this.pack.start(ActionPack.Type.JUMP, ActionPack.Action.once());
            return true;
        }
        BlockPos cell = this.pillarCell;
        if (cell != null && this.bot.getY() >= cell.getY() + 1.05 && this.free(cell) && this.solid(cell.below())) {
            if (this.selectBlocks() && this.pack.placeAgainst(cell.below(), Direction.UP)) {
                this.pillarHeight++;
                log("{} pillars to y={}", this.name(), cell.getY());
            }
            this.pillarCell = null;
        }
        return true;
    }

    /** Whether it is pillaring or bridging, which takes it to the edge on purpose. */
    public boolean builds() {
        return this.build != Build.NONE;
    }

    /**
     * Sneak to the edge toward the target and place the next block against
     * the side of the one it stands on, then step onto it.
     */
    private boolean bridge(double distance, double reach, Direction toward) {
        this.buildTicks++;
        if (!this.bot.onGround()) {
            if (this.bot.getDeltaMovement().y < -0.6 || this.buildTicks > 400) {
                this.endBuild(); // fell off after all
                return false;
            }
            return true;
        }
        BlockPos standing = this.bot.getOnPos();
        BlockPos next = standing.relative(toward);
        // Done once the target is in reach, or the floor ahead carries on by
        // itself (the block just placed, with ground or no deep drop beyond it).
        if (distance <= reach || this.buildTicks > 400 || !this.solid(standing)
            || this.solid(next) && this.dropAt(next.relative(toward)) < DEEP) {
            this.endBuild();
            return false;
        }
        this.pack.setSprinting(false);
        this.pack.setStrafing(0.0F);
        this.pack.setSneaking(true);
        if (this.free(next) && !this.solid(next)) {
            // Face the edge: forward is then toward the gap, the sneak keeps it on.
            Vec3 face = Vec3.atCenterOf(standing).add(toward.getStepX() * 0.5, 0.0, toward.getStepZ() * 0.5);
            this.pack.lookAt(face);
            if (this.placeCooldown == 0 && this.selectBlocks()) {
                if (this.pack.placeAgainst(standing, toward)) {
                    log("{} bridges at {}", this.name(), next);
                }
                this.placeCooldown = this.difficulty.placeEvery;
            }
            this.pack.setForward(1.0F);
        } else {
            this.pack.lookAt(Vec3.atCenterOf(next).add(toward.getStepX() * 2.0, 0.0, toward.getStepZ() * 2.0));
            this.pack.setForward(1.0F);
        }
        return true;
    }

    /** Whether, one block toward the target, the floor falls away by {@link #DEEP} or more. */
    private boolean gapAhead(Direction toward) {
        BlockPos standing = this.bot.getOnPos();
        return this.dropAt(standing.relative(toward)) >= DEEP;
    }

    /**
     * How far down from this cell to something to stand on: 0 if it is
     * solid, more than {@link #CHASE_DROP} if nothing is in sight, and
     * {@link #LAVA} for lava. Water breaks a fall.
     */
    private int dropAt(BlockPos pos) {
        ServerLevel level = this.bot.level();
        for (int down = 0; down <= CHASE_DROP; down++) {
            BlockPos at = pos.below(down);
            if (level.getFluidState(at).is(FluidTags.LAVA)) {
                return LAVA;
            }
            if (this.solid(at) || level.getFluidState(at).is(FluidTags.WATER)) {
                return down;
            }
        }
        return CHASE_DROP + 1;
    }

    private boolean solid(BlockPos pos) {
        BlockState state = this.bot.level().getBlockState(pos);
        return !state.getCollisionShape(this.bot.level(), pos).isEmpty();
    }

    private boolean free(BlockPos pos) {
        return this.bot.level().getBlockState(pos).canBeReplaced();
    }

    /** Puts building blocks in hand if they aren't; false if it has none left. */
    private boolean selectBlocks() {
        if (isBuildingBlock(this.bot.getMainHandItem())) {
            return true;
        }
        int slot = this.blockSlot();
        if (slot < 0) {
            return false;
        }
        this.pack.hotbar(slot);
        return true;
    }

    private int blockSlot() {
        return this.hotbarSlot(FightBrain::isBuildingBlock);
    }

    /** A plain full block: no falling sand, no chests or TNT. */
    private static boolean isBuildingBlock(ItemStack stack) {
        if (!(stack.getItem() instanceof BlockItem item)) {
            return false;
        }
        Block block = item.getBlock();
        BlockState state = block.defaultBlockState();
        return !(block instanceof FallingBlock) && !(block instanceof EntityBlock) && block != Blocks.TNT
            && state.isCollisionShapeFullBlock(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
    }

    // ---- hitting ---------------------------------------------------------

    private void attack(LivingEntity target, double distance) {
        float charge = this.bot.getAttackStrengthScale(0.5F);
        Entity aimed = this.pack.crosshairEntity();
        boolean onTarget = aimed == target;
        boolean onGround = this.bot.onGround();
        this.airTicks = onGround ? 0 : this.airTicks + 1;
        double reach = this.bot.entityInteractionRange();

        if (this.critPlanned) {
            if (!onGround && this.bot.fallDistance > 0.0 && charge >= 0.95F && onTarget) {
                this.hit(target, true);
            } else if (onGround) {
                this.critPlanned = false; // landed without the chance: back to normal hits
            }
            return;
        }

        // Plan a crit: jump now so the charge fills while falling (falling
        // starts about six ticks after a jump; landing about twelve).
        float delay = this.bot.getCurrentItemAttackStrengthDelay();
        float ticksToFull = delay * (1.0F - this.bot.getAttackStrengthScale(0.0F));
        boolean piglins = onGround && ticksToFull <= 7.0F && distance < reach + 0.4 && this.pack.amongPiglins(target);
        if (onGround && (piglins || this.tactics.crit() > 0.0F && distance > 1.2) && distance < reach + 0.4
            && ticksToFull <= 7.0F && !this.bot.isInWater() && (piglins || this.eatCooldown < 40)
            && !this.pack.isRunning(ActionPack.Type.JUMP)
            && (piglins || this.random.nextFloat() < this.tactics.crit() / 4.0F)) {
            this.critPlanned = true;
            this.pack.setSprinting(false);
            this.pack.start(ActionPack.Type.JUMP, ActionPack.Action.once());
            return;
        }

        boolean wild = this.difficulty == Difficulty.EASY && distance < reach && this.random.nextFloat() < 0.15F;
        if (charge >= this.nextCharge && (onTarget || wild) && this.pack.wouldScratch(target)) {
            if (!this.bot.isInWater() && !this.pack.isRunning(ActionPack.Type.JUMP)) {
                this.critPlanned = true; // from a jump it hits this one alone
                this.pack.start(ActionPack.Type.JUMP, ActionPack.Action.once());
            }
            return;
        }
        if (charge >= this.nextCharge && (onTarget || wild)) {
            boolean sprintHit = this.bot.isSprinting();
            this.hit(target, false);
            if (sprintHit && this.difficulty.wTaps) {
                this.wTap = this.difficulty == Difficulty.HARD ? 1 + this.random.nextInt(2) : 3;
            }
        }
    }

    private void hit(LivingEntity target, boolean crit) {
        log("{} swings: charge={} sprint={} fall={} ground={} onTarget={} targetHp={} targetBlocking={} crit={}",
            this.name(), String.format(Locale.ROOT, "%.2f", this.bot.getAttackStrengthScale(0.5F)),
            this.bot.isSprinting(), String.format(Locale.ROOT, "%.2f", this.bot.fallDistance), this.bot.onGround(),
            this.pack.crosshairEntity() == target, String.format(Locale.ROOT, "%.1f", target.getHealth()),
            target.isBlocking(), crit);
        // A raised shield has to come down first; a click while using an item does nothing.
        this.pack.stop(ActionPack.Type.USE);
        this.pack.start(ActionPack.Type.ATTACK, ActionPack.Action.once());
        this.critPlanned = false;
        this.nextCharge = this.rollCharge();
    }

    private float rollCharge() {
        float least = this.difficulty.charge;
        return least >= 1.0F ? 1.0F : least + this.random.nextFloat() * (1.0F - least);
    }

    // ---- defence ---------------------------------------------------------

    private void shield(LivingEntity target, double distance) {
        if (!this.tactics.shield() || !this.bot.getOffhandItem().has(DataComponents.BLOCKS_ATTACKS)) {
            return;
        }
        // About to be hit: close, looking our way, charged (if a player), and
        // not holding an axe, which would knock the shield out for seconds.
        Vec3 toBot = this.bot.position().subtract(target.position()).normalize();
        boolean facing = target.getLookAngle().dot(toBot) > 0.6;
        boolean charged = !(target instanceof Player player) || player.getAttackStrengthScale(0.5F) > 0.8F;
        boolean axe = target.getMainHandItem().is(ItemTags.AXES);
        boolean danger = distance < 4.0 && facing && charged && !axe;
        this.threat = danger ? this.threat + 1 : 0;

        float charge = this.bot.getAttackStrengthScale(0.5F);
        boolean wantUp = this.threat > this.difficulty.reaction && !this.critPlanned
            && charge < this.nextCharge - 0.15F;
        boolean up = this.pack.isRunning(ActionPack.Type.USE);
        if (wantUp && !up) {
            log("{} raises shield", this.name());
            this.pack.start(ActionPack.Type.USE, ActionPack.Action.continuous());
        } else if (!wantUp && up) {
            this.pack.stop(ActionPack.Type.USE);
        }
    }

    /**
     * Eating, when hurt (a golden apple) or too hungry to sprint (any food,
     * with the target not close): backs off while it eats. True while eating,
     * which takes over the tick.
     */
    private boolean eat(LivingEntity target, double distance) {
        if (this.eatCooldown > 0) {
            this.eatCooldown--;
        }
        if (this.eating) {
            this.eatTicks++;
            if (!this.bot.isUsingItem() && this.eatTicks > 4 || this.eatTicks > 80) {
                this.eating = false;
                this.pack.stop(ActionPack.Type.USE);
                if (this.weaponSlot >= 0) {
                    this.pack.hotbar(this.weaponSlot);
                }
                this.eatCooldown = 60;
                return false;
            }
            float back = distance < 6.0 ? -1.0F : 0.0F;
            float side = this.tactics.strafe() ? this.strafe : 0.0F;
            this.pack.setForward(back);
            this.pack.setStrafing(side);
            this.pack.setSprinting(false);
            this.pack.setSneaking(this.difficulty.placeEvery > 0 && this.dangerAhead(back, side, 0.0));
            return true;
        }
        if (this.eatCooldown > 0 || this.critPlanned || this.build != Build.NONE) {
            return false;
        }
        int slot = -1;
        if (this.bot.getHealth() <= this.tactics.eatBelow()) {
            slot = this.hotbarSlot(stack -> stack.is(Items.ENCHANTED_GOLDEN_APPLE));
            if (slot < 0) {
                slot = this.hotbarSlot(stack -> stack.is(Items.GOLDEN_APPLE));
            }
        }
        if (slot < 0 && this.bot.getFoodData().getFoodLevel() <= 6 && distance > 6.0) {
            slot = this.hotbarSlot(stack -> stack.has(DataComponents.FOOD) && !stack.is(Items.GOLDEN_APPLE)
                && !stack.is(Items.ENCHANTED_GOLDEN_APPLE));
        }
        if (slot < 0) {
            return false;
        }
        log("{} eats {} at hp {}", this.name(), this.bot.getInventory().getItem(slot), this.bot.getHealth());
        this.pack.stop(ActionPack.Type.USE);
        this.pack.hotbar(slot);
        this.pack.start(ActionPack.Type.USE, ActionPack.Action.continuous());
        this.eating = true;
        this.eatTicks = 0;
        return true;
    }

    // ---- weapon ----------------------------------------------------------

    private void chooseWeapon(LivingEntity target) {
        if (--this.weaponCheck > 0) {
            return;
        }
        this.weaponCheck = 10;
        int best = -1;
        if (this.difficulty != Difficulty.EASY && target.isBlocking()) {
            best = this.hotbarSlot(stack -> stack.is(ItemTags.AXES));
        }
        if (best < 0) {
            double bestScore = -1.0;
            for (int i = 0; i < 9; i++) {
                double score = damagePerSecond(this.bot.getInventory().getItem(i));
                if (score > bestScore) {
                    bestScore = score;
                    best = i;
                }
            }
        }
        this.weaponSlot = best;
        if (best >= 0 && best != this.bot.getInventory().getSelectedSlot()) {
            this.pack.stop(ActionPack.Type.USE);
            this.pack.hotbar(best);
        }
    }

    /** Damage times attacks a second, as the item's attribute modifiers give them. */
    public static double damagePerSecond(ItemStack stack) {
        if (stack.has(DataComponents.FOOD) || stack.has(DataComponents.BLOCKS_ATTACKS)
            || stack.getItem() instanceof BlockItem) {
            return 0.0; // never "fight" with an apple, a shield or a block
        }
        ItemAttributeModifiers modifiers = stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS,
            ItemAttributeModifiers.EMPTY);
        double damage = modifiers.compute(Attributes.ATTACK_DAMAGE, 1.0, EquipmentSlot.MAINHAND);
        double speed = modifiers.compute(Attributes.ATTACK_SPEED, 4.0, EquipmentSlot.MAINHAND);
        return damage * speed;
    }

    private int hotbarSlot(Predicate<ItemStack> test) {
        for (int i = 0; i < 9; i++) {
            ItemStack stack = this.bot.getInventory().getItem(i);
            if (!stack.isEmpty() && test.test(stack)) {
                return i;
            }
        }
        return -1;
    }

    private String name() {
        return this.bot.getGameProfile().name();
    }
}
