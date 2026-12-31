package com.hillysilly.hillysillymod.fakeplayer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.monster.zombie.ZombifiedPiglin;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.AttackRange;
import net.minecraft.world.item.component.UseEffects;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.ToolActions;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * What a fake player is doing: Carpet's action pack. Held keys (move, sneak,
 * sprint) and repeated clicks (attack, use, jump, drop...) are kept here and
 * played every tick, before the player moves, the way a client's input is.
 *
 * <p>Every click goes through the server's own packet handlers where one
 * exists, or the same calls they make, so a fake player has a real player's
 * reach, cooldowns and limits - nothing extra.
 */
public class ActionPack {
    public enum Type {
        USE, ATTACK, JUMP, DROP_ITEM, DROP_STACK, SWAP_HANDS
    }

    /**
     * How often an action is done: once, every tick (a held button), every
     * {@code interval} ticks, or (attack only) each time the attack cooldown
     * is full and something is in reach.
     */
    public record Action(int limit, int interval, boolean holds, boolean onCooldown) {
        public static Action once() {
            return new Action(1, 1, false, false);
        }

        public static Action continuous() {
            return new Action(-1, 1, true, false);
        }

        public static Action interval(int ticks) {
            return new Action(-1, Math.max(1, ticks), false, false);
        }

        public static Action charged() {
            return new Action(-1, 1, false, true);
        }
    }

    private static final class Running {
        final Action action;
        int next;
        int count;
        boolean done;

        Running(Action action) {
            this.action = action;
        }
    }

    /** How to turn, for a player with {@link #setHuman a human hand}; anybody else is simply there. */
    public enum Turn {
        /** Out walking, or looking about. */
        EASY,
        /** In a hurry. */
        QUICK,
        /** Quick, and then exactly on it: digging and shooting. */
        STEADY
    }

    private final FakePlayer player;
    private final Camera camera;
    private boolean human;
    /** When its hand is on what it last took hold of. */
    private int handsAt;
    private final Map<Type, Running> actions = new EnumMap<>(Type.class);

    private float forward;
    private float strafing;
    private boolean sneaking;
    private boolean sprinting;
    private @Nullable Entity lookTarget;
    private @Nullable Input lastInput;

    private @Nullable BlockPos currentBlock;
    private float blockDamage;
    private int blockHitDelay;
    private int itemUseCooldown;

    ActionPack(FakePlayer player) {
        this.player = player;
        this.camera = new Camera(player);
    }

    // ---- commands -------------------------------------------------------

    public void start(Type type, Action action) {
        Running old = this.actions.remove(type);
        if (old != null) {
            this.inactive(type);
        }
        this.actions.put(type, new Running(action));
    }

    /** Lets go of one action. */
    public void stop(Type type) {
        if (this.actions.remove(type) != null) {
            this.inactive(type);
        }
    }

    public boolean isRunning(Type type) {
        return this.actions.containsKey(type);
    }

    /** The entity under the crosshair within reach, as an attack click would find it, or null. */
    public @Nullable Entity crosshairEntity() {
        return this.pick() instanceof EntityHitResult hit ? hit.getEntity() : null;
    }

    /** Which way over the ground the keys it holds take it; zero for none. */
    public Vec3 heading() {
        float yaw = this.player.getYRot() * Mth.DEG_TO_RAD;
        Vec3 way = new Vec3(-Mth.sin(yaw) * this.forward + Mth.cos(yaw) * this.strafing, 0.0,
            Mth.cos(yaw) * this.forward + Mth.sin(yaw) * this.strafing);
        return way.lengthSqr() < 1.0E-4 ? Vec3.ZERO : way.normalize();
    }

    public float forward() {
        return this.forward;
    }

    /**
     * One right click on this face of this block, with the crosshair put on
     * that face first: how the fight brain places a block (under itself while
     * pillaring, at the edge while bridging). The same checks and the same
     * server call as any use click on a block; true if something was placed
     * or used.
     */
    public boolean placeAgainst(BlockPos against, Direction face) {
        Vec3 at = Vec3.atCenterOf(against).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
        this.lookAt(at);
        ServerLevel level = this.player.level();
        ItemStack held = this.player.getMainHandItem();
        if (held.isEmpty() || !held.isItemEnabled(level.enabledFeatures())
            || !this.player.isWithinBlockInteractionRange(against, 1.0)
            || against.getY() > level.getMaxY() || against.getY() < level.getMinY()
            || !level.mayInteract(this.player, against)
            || level.getServer().isUnderSpawnProtection(level, against, this.player)) {
            return false;
        }
        BlockHitResult hit = new BlockHitResult(at, face, against, false);
        if (this.player.gameMode.useItemOn(this.player, level, held, InteractionHand.MAIN_HAND, hit)
                instanceof InteractionResult.Success success) {
            this.swing(InteractionHand.MAIN_HAND, success);
            return true;
        }
        return false;
    }

    /**
     * One right click on a block, at this point of this face, with whatever
     * is in hand, nothing included: opens, presses or lights it, and
     * otherwise uses the item, the way a client's click does. True if
     * anything came of it.
     */
    public boolean click(BlockPos pos, Direction face, Vec3 at) {
        this.lookAt(at);
        ServerLevel level = this.player.level();
        ItemStack held = this.player.getMainHandItem();
        if (!held.isItemEnabled(level.enabledFeatures()) || !this.player.isWithinBlockInteractionRange(pos, 1.0)
            || pos.getY() > level.getMaxY() || pos.getY() < level.getMinY() || !level.mayInteract(this.player, pos)
            || level.getServer().isUnderSpawnProtection(level, pos, this.player)) {
            return false;
        }
        InteractionResult result = this.player.gameMode.useItemOn(this.player, level, held, InteractionHand.MAIN_HAND,
            new BlockHitResult(at, face, pos, false));
        if (result instanceof InteractionResult.Success success) {
            this.swing(InteractionHand.MAIN_HAND, success);
            return true;
        }
        return !(result instanceof InteractionResult.Fail) && this.useHeld();
    }

    /** One right click at nothing: throws, fills, empties or starts drawing whatever is in hand. */
    public boolean useHeld() {
        ItemStack held = this.player.getMainHandItem();
        if (held.isEmpty() || !held.isItemEnabled(this.player.level().enabledFeatures())) {
            return false;
        }
        if (this.player.gameMode.useItem(this.player, this.player.level(), held, InteractionHand.MAIN_HAND)
                instanceof InteractionResult.Success success) {
            this.swing(InteractionHand.MAIN_HAND, success);
            return true;
        }
        return false;
    }

    /** One right click on a creature within reach, with whatever is in hand. */
    public boolean clickEntity(Entity entity) {
        this.lookAt(entity.getBoundingBox().getCenter());
        if (!this.player.isWithinEntityInteractionRange(entity, 0.0)) {
            return false;
        }
        if (this.player.interactOn(entity, InteractionHand.MAIN_HAND, entity.getBoundingBox().getCenter()
                .subtract(entity.position())) instanceof InteractionResult.Success success) {
            this.swing(InteractionHand.MAIN_HAND, success);
            return true;
        }
        return false;
    }

    /**
     * Whether a blow at this one now would also hit somebody who has no part
     * in the fight: a sword at full swing, on the ground, sweeps whatever is
     * beside its target, and one scratch on a zombified piglin brings all of
     * them. A blow from a jump sweeps nothing. (Taking an axe or a pickaxe
     * instead was tried: too weak, it nearly died in 3 fights of 8.)
     */
    public boolean wouldScratch(Entity target) {
        if (!this.player.onGround() || this.player.isSprinting() || this.player.getAttackStrengthScale(0.5F) <= 0.9F
            || !this.player.getMainHandItem().canPerformAction(ToolActions.SWORD_SWEEP)) {
            return false;
        }
        List<LivingEntity> near = this.player.level().getEntitiesOfClass(LivingEntity.class,
            this.player.getBoundingBox().inflate(4.0), entity -> entity.isAlive() && entity != this.player && entity != target);
        AABB swept = target.getBoundingBox().inflate(1.2, 0.3, 1.2); // a little more than the game takes: they walk about
        return near.stream().anyMatch(entity -> this.player.distanceToSqr(entity) < 10.0
            && entity.getBoundingBox().intersects(swept) && this.standsBy(entity, near));
    }

    private boolean standsBy(LivingEntity entity, List<LivingEntity> near) {
        if (entity instanceof AbstractVillager) {
            return true;
        }
        if (!(entity instanceof NeutralMob || entity instanceof AbstractPiglin) || !(entity instanceof Mob mob) || mob.getTarget() == this.player
            || this.player.getLastHurtMob() == entity) {
            return false;
        }
        // Once one of a pack is after it they all are. Endermen each keep to their own quarrel.
        return entity instanceof EnderMan || near.stream().noneMatch(other -> other.getType() == entity.getType()
            && other instanceof Mob angry && angry.getTarget() == this.player);
    }

    /** Whether a piglin of either kind that minds its own business is about, with a sword in hand: then every blow had better come from a jump. */
    public boolean amongPiglins(Entity target) {
        if (!this.player.getMainHandItem().canPerformAction(ToolActions.SWORD_SWEEP)) {
            return false;
        }
        List<LivingEntity> near = this.player.level().getEntitiesOfClass(LivingEntity.class,
            this.player.getBoundingBox().inflate(PIGLINS), entity -> entity.isAlive() && entity != this.player && entity != target);
        return near.stream().anyMatch(entity -> (entity instanceof ZombifiedPiglin || entity instanceof AbstractPiglin)
            && this.standsBy(entity, near));
    }

    private static final double PIGLINS = 6.0;

    /** One hit on this, if it is within reach. The server decides whether it lands. */
    public void hit(Entity entity) {
        if (entity instanceof LivingEntity && !this.player.isInWater() && this.amongPiglins(entity)) {
            if (this.player.onGround()) {
                this.setSprinting(false);
                if (!this.isRunning(Type.JUMP)) {
                    this.start(Type.JUMP, Action.once());
                }
                return;
            }
            if (this.player.fallDistance <= 0.0) {
                return; // on the way down it is a crit, and sweeps nobody
            }
        }
        if (this.wouldScratch(entity)) {
            return; // a moment later they stand differently
        }
        this.player.connection.handleAttack(new ServerboundAttackPacket(entity.getId()));
        this.swing(InteractionHand.MAIN_HAND);
    }

    public void stopAll() {
        for (Type type
 : List.copyOf(this.actions.keySet())) {
            this.inactive(type);
        }
        this.actions.clear();
        this.forward = 0.0F;
        this.strafing = 0.0F;
        this.sneaking = false;
        this.sprinting = false;
        this.lookTarget = null;
        if (this.player.isSprinting()) {
            this.command(ServerboundPlayerCommandPacket.Action.STOP_SPRINTING);
        }
    }

    public void setForward(float forward) {
        this.forward = forward;
    }

    public void setStrafing(float strafing) {
        this.strafing = strafing;
    }

    public void setSneaking(boolean sneaking) {
        this.sneaking = sneaking;
        if (sneaking) {
            this.sprinting = false;
        }
    }

    public void setSprinting(boolean sprinting) {
        this.sprinting = sprinting;
        if (sprinting) {
            this.sneaking = false;
        } else if (this.player.isSprinting()) {
            this.command(ServerboundPlayerCommandPacket.Action.STOP_SPRINTING);
        }
    }

    /** Whether it turns its head and handles things at a human pace. Off for a plain fake player. */
    public void setHuman(boolean human) {
        this.human = human;
    }

    public boolean isHuman() {
        return this.human;
    }

    /** One tick of turning this way; call it every tick. At once without a human hand. */
    public void turnTo(float yRot, float xRot, Turn turn) {
        if (!this.human) {
            this.look(yRot, xRot);
            return;
        }
        float[] now = this.camera.toward(yRot, xRot, turn);
        this.look(now[0], now[1]);
    }

    public void turnTo(Vec3 point, Turn turn) {
        Vec3 d = point.subtract(this.player.getEyePosition());
        this.turnTo((float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90.0F,
            (float) -(Mth.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)) * Mth.RAD_TO_DEG), turn);
    }

    /** Whether {@link #turnTo} had got to within so many degrees. */
    public boolean facing(float within) {
        return !this.human || this.camera.left() <= within;
    }

    /** Walks this way over the ground whichever way it faces, with the eight ways the keys allow. */
    public void walk(double x, double z, boolean sprint) {
        double length = Math.sqrt(x * x + z * z);
        if (length < 1.0E-4) {
            this.forward = 0.0F;
            this.strafing = 0.0F;
            this.setSprinting(false);
            return;
        }
        float yaw = this.player.getYRot() * Mth.DEG_TO_RAD;
        double ahead = (-Mth.sin(yaw) * x + Mth.cos(yaw) * z) / length;
        double left = (Mth.cos(yaw) * x + Mth.sin(yaw) * z) / length;
        this.forward = Math.abs(ahead) < 0.38 ? 0.0F : (float) Math.signum(ahead);
        this.strafing = Math.abs(left) < 0.38 ? 0.0F : (float) Math.signum(left);
        this.setSprinting(sprint && this.forward > 0.0F);
    }

    public void hotbar(int slot) {
        if (this.human && slot != this.player.getInventory().getSelectedSlot()) {
            this.handsAt = this.player.tickCount + 1 + this.player.getRandom().nextInt(3);
        }
        this.player.connection.handleSetCarriedItem(new ServerboundSetCarriedItemPacket(slot));
    }

    public void look(float yRot, float xRot) {
        this.lookTarget = null;
        this.rotate(yRot, xRot);
    }

    public void turn(float yRot, float xRot) {
        this.look(this.player.getYRot() + yRot, this.player.getXRot() + xRot);
    }

    public void lookAt(Vec3 point) {
        this.lookTarget = null;
        this.face(point);
    }

    /** Keeps facing this entity (aimed at its body, level with the eyes where it can be) until told otherwise. */
    public void lookUpon(Entity target) {
        this.lookTarget = target;
        this.faceTarget();
    }

    public boolean mount(boolean anything) {
        AABB area = this.player.getBoundingBox().inflate(3.0, 1.0, 3.0);
        List<Entity> near = this.player.level().getEntities(this.player, area, entity -> anything
            || entity instanceof AbstractMinecart || entity instanceof AbstractBoat || entity instanceof AbstractHorse);
        Entity closest = near.stream()
            .min(Comparator.comparingDouble(this.player::distanceToSqr))
            .orElse(null);
        return closest != null && this.player.startRiding(closest, true, true);
    }

    public void dismount() {
        this.player.stopRiding();
    }

    // ---- every tick -----------------------------------------------------

    void tick() {
        if (this.lookTarget != null) {
            if (!this.lookTarget.isAlive() || this.lookTarget.level() != this.player.level()) {
                this.lookTarget = null;
            } else {
                this.faceTarget();
            }
        }

        // Use first: a click that used something isn't also an attack.
        boolean used = false;
        boolean fumbling = this.human && this.player.tickCount < this.handsAt;
        Running use = this.actions.get(Type.USE);
        if (use != null && !fumbling) {
            used = this.run(Type.USE, use);
        }
        for (Type type : Type.values()) {
            Running running = this.actions.get(type);
            if (running == null || type == Type.USE || type == Type.ATTACK && (used || fumbling)) {
                continue;
            }
            this.run(type, running);
        }
        this.actions.values().removeIf(running -> running.done);

        this.applyInput();
    }

    /** One tick of one action, Carpet's timing: returns whether it did something. */
    private boolean run(Type type, Running running) {
        if (running.done) {
            return false;
        }
        boolean did = false;
        if (--running.next <= 0) {
            if (running.action.interval() == 1 && !running.action.holds() && !running.action.onCooldown()) {
                // A click every tick: let go in between, or a bow never fires.
                this.inactive(type);
            }
            did = this.execute(type, running.action);
            running.count++;
            if (running.count == running.action.limit()) {
                this.inactive(type);
                running.done = true;
            }
            running.next = running.action.interval();
        } else {
            this.inactive(type);
        }
        return did;
    }

    private boolean execute(Type type, Action action) {
        if (this.player.isSpectator() && type != Type.JUMP) {
            return false;
        }
        return switch (type) {
            case USE -> this.use();
            case ATTACK -> this.attack(action);
            case JUMP -> {
                if (action.limit() == 1) {
                    if (this.player.onGround()) {
                        this.player.jumpFromGround();
                    }
                } else {
                    this.player.setJumping(true);
                }
                yield true;
            }
            case DROP_ITEM -> this.playerAction(ServerboundPlayerActionPacket.Action.DROP_ITEM);
            case DROP_STACK -> this.playerAction(ServerboundPlayerActionPacket.Action.DROP_ALL_ITEMS);
            case SWAP_HANDS -> this.playerAction(ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND);
        };
    }

    /** The button is up: stop whatever holding it was doing. */
    private void inactive(Type type) {
        switch (type) {
            case USE -> {
                this.itemUseCooldown = 0;
                if (this.player.isUsingItem()) {
                    this.playerAction(ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM);
                }
            }
            case ATTACK -> {
                if (this.currentBlock != null) {
                    this.player.gameMode.handleBlockBreakAction(this.currentBlock,
                        ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK, Direction.DOWN,
                        this.player.level().getMaxY(), 0);
                    this.currentBlock = null;
                    this.blockDamage = 0.0F;
                }
            }
            case JUMP -> this.player.setJumping(false);
            default -> {
            }
        }
    }

    // ---- clicks ---------------------------------------------------------

    private boolean attack(Action action) {
        ItemStack held = this.player.getMainHandItem();
        if (!held.isItemEnabled(this.player.level().enabledFeatures()) || this.player.cannotAttackWithItem(held, 0)) {
            return false;
        }
        if (action.onCooldown() && this.player.getAttackStrengthScale(0.5F) < 1.0F) {
            return false;
        }
        HitResult hit = this.pick();
        if (held.has(DataComponents.PIERCING_WEAPON)) {
            // Spears stab whatever is in front, nothing aimed.
            if (action.onCooldown() && hit.getType() != HitResult.Type.ENTITY) {
                return false;
            }
            this.playerAction(ServerboundPlayerActionPacket.Action.STAB);
            this.swing(InteractionHand.MAIN_HAND);
            return true;
        }
        switch (hit.getType()) {
            case ENTITY -> {
                if (action.holds()) {
                    return false; // holding the button doesn't repeat a hit
                }
                EntityHitResult entityHit = (EntityHitResult) hit;
                AttackRange range = held.get(DataComponents.ATTACK_RANGE);
                if (range == null || range.isInRange(this.player, entityHit.getLocation())) {
                    this.player.connection.handleAttack(new ServerboundAttackPacket(entityHit.getEntity().getId()));
                }
                this.swing(InteractionHand.MAIN_HAND);
                return true;
            }
            case BLOCK -> {
                return !action.onCooldown() && this.mine((BlockHitResult) hit);
            }
            default -> {
                if (action.holds() || action.onCooldown()) {
                    return false;
                }
                this.swing(InteractionHand.MAIN_HAND); // a swing at nothing still resets the cooldown
                return true;
            }
        }
    }

    /** Holding attack on a block, the way the client's continueDestroyBlock does. */
    private boolean mine(BlockHitResult hit) {
        if (this.blockHitDelay > 0) {
            this.blockHitDelay--;
            return false;
        }
        ServerLevel level = this.player.level();
        BlockPos pos = hit.getBlockPos();
        Direction side = hit.getDirection();
        int maxY = level.getMaxY();
        if (this.player.blockActionRestricted(level, pos, this.player.gameMode.getGameModeForPlayer())) {
            return false;
        }
        if (this.currentBlock != null && level.getBlockState(this.currentBlock).isAir()) {
            this.currentBlock = null;
            return false;
        }
        BlockState state = level.getBlockState(pos);
        boolean broken = false;
        if (this.player.gameMode.getGameModeForPlayer().isCreative()) {
            this.player.gameMode.handleBlockBreakAction(pos, ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK,
                side, maxY, 0);
            this.blockHitDelay = 5;
            broken = true;
        } else if (!pos.equals(this.currentBlock)) {
            if (this.currentBlock != null) {
                this.player.gameMode.handleBlockBreakAction(this.currentBlock,
                    ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK, side, maxY, 0);
            }
            this.player.gameMode.handleBlockBreakAction(pos, ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK,
                side, maxY, 0);
            if (!state.isAir() && state.getDestroyProgress(this.player, level, pos) >= 1.0F) {
                this.currentBlock = null;
                broken = true;
            } else {
                this.currentBlock = pos;
                this.blockDamage = 0.0F;
            }
        } else {
            this.blockDamage += state.getDestroyProgress(this.player, level, pos);
            if (this.blockDamage >= 1.0F) {
                this.player.gameMode.handleBlockBreakAction(pos, ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK,
                    side, maxY, 0);
                this.currentBlock = null;
                this.blockHitDelay = 5;
                broken = true;
            }
        }
        this.player.resetLastActionTime();
        this.swing(InteractionHand.MAIN_HAND);
        return broken;
    }

    /** A right click: the client's startUseItem, server side. */
    private boolean use() {
        if (this.itemUseCooldown > 0) {
            this.itemUseCooldown--;
            return true;
        }
        if (this.player.isUsingItem()) {
            return true; // still drawing the bow, eating, blocking...
        }
        ServerLevel level = this.player.level();
        HitResult hit = this.pick();
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack held = this.player.getItemInHand(hand);
            if (!held.isItemEnabled(level.enabledFeatures())) {
                return false;
            }
            if (hit instanceof BlockHitResult blockHit && hit.getType() == HitResult.Type.BLOCK) {
                BlockPos pos = blockHit.getBlockPos();
                if (this.player.isWithinBlockInteractionRange(pos, 1.0) && pos.getY() <= level.getMaxY()
                    && pos.getY() >= level.getMinY() && level.mayInteract(this.player, pos)
                    && !level.getServer().isUnderSpawnProtection(level, pos, this.player)) {
                    InteractionResult result = this.player.gameMode.useItemOn(this.player, level, held, hand, blockHit);
                    if (result instanceof InteractionResult.Success success) {
                        this.swing(hand, success);
                        this.itemUseCooldown = 3;
                        return true;
                    }
                    if (result instanceof InteractionResult.Fail) {
                        return false;
                    }
                }
            } else if (hit instanceof EntityHitResult entityHit) {
                Entity entity = entityHit.getEntity();
                if (level.getWorldBorder().isWithinBounds(entity.blockPosition())
                    && this.player.isWithinEntityInteractionRange(entity, 0.0)) {
                    Vec3 at = entityHit.getLocation().subtract(entity.position());
                    if (this.player.interactOn(entity, hand, at) instanceof InteractionResult.Success success) {
                        this.swing(hand, success);
                        this.itemUseCooldown = 3;
                        return true;
                    }
                }
            }
            if (!held.isEmpty()
                && this.player.gameMode.useItem(this.player, level, held, hand) instanceof InteractionResult.Success success) {
                this.swing(hand, success);
                this.itemUseCooldown = 3;
                return true;
            }
        }
        return false;
    }

    // ---- held keys --------------------------------------------------------

    /** The client's applyInput and sprint rules, from this pack's held keys. */
    private void applyInput() {
        boolean onVehicle = this.player.isPassenger();
        Input input = new Input(this.forward > 0.0F, this.forward < 0.0F, this.strafing > 0.0F, this.strafing < 0.0F,
            this.actions.containsKey(Type.JUMP), this.sneaking, this.sprinting);
        if (!input.equals(this.lastInput)) {
            this.player.connection.handlePlayerInput(new ServerboundPlayerInputPacket(input));
            this.lastInput = input;
        }

        Vec2 move = new Vec2(this.strafing, this.forward);
        if (move.lengthSquared() > 0.0F) {
            move = move.scale(0.98F);
            if (this.player.isUsingItem() && !onVehicle) {
                move = move.scale(this.useEffects().speedMultiplier());
            }
            if (this.player.isCrouching() || this.player.isVisuallyCrawling()) {
                move = move.scale((float) this.player.getAttributeValue(Attributes.SNEAKING_SPEED));
            }
            move = squareMovement(move);
        }
        this.player.xxa = move.x;
        this.player.zza = move.y;
        if (this.sneaking && !onVehicle && this.player.isInWater() && !this.player.getAbilities().flying) {
            this.player.setDeltaMovement(this.player.getDeltaMovement().add(0.0, -0.04, 0.0)); // the client's goDownInWater
        }

        boolean canSprint = !this.player.isMobilityRestricted()
            && (onVehicle || this.player.getFoodData().getFoodLevel() > 6 || this.player.getAbilities().mayfly);
        boolean slowedByItem = this.player.isUsingItem() && !onVehicle && !this.useEffects().canSprint();
        if (!this.player.isSprinting()) {
            if (this.sprinting && this.forward > 0.0F && canSprint && !slowedByItem
                && (!this.player.isCrouching() || this.player.isUnderWater())
                && (!this.player.isFallFlying() || this.player.isUnderWater())) {
                this.command(ServerboundPlayerCommandPacket.Action.START_SPRINTING);
            }
        } else if (this.player.isSwimming()
            ? !canSprint || !this.player.isInWater() || this.forward <= 0.0F && !this.player.onGround() && !this.sneaking
            : !canSprint || this.forward <= 0.0F
                || this.player.horizontalCollision && !this.player.minorHorizontalCollision) {
            // Like the client: letting go of forward (a w-tap) or running
            // into a wall ends a sprint; letting go of sprint does not.
            this.command(ServerboundPlayerCommandPacket.Action.STOP_SPRINTING);
        }
    }

    private UseEffects useEffects() {
        return this.player.getUseItem().getOrDefault(DataComponents.USE_EFFECTS, UseEffects.DEFAULT);
    }

    /** The client lets diagonal input reach the corners of the unit square. */
    private static Vec2 squareMovement(Vec2 input) {
        float length = input.length();
        if (length <= 0.0F) {
            return input;
        }
        Vec2 direction = input.scale(1.0F / length);
        float x = Math.abs(direction.x);
        float y = Math.abs(direction.y);
        float tan = y > x ? x / y : y / x;
        float toSquare = Mth.sqrt(1.0F + tan * tan);
        return direction.scale(Math.min(length * toSquare, 1.0F));
    }

    // ---- helpers -------------------------------------------------------------

    /** What the crosshair is on: the client's pick, with this player's reach. */
    private HitResult pick() {
        double blockRange = this.player.blockInteractionRange();
        double entityRange = this.player.entityInteractionRange();
        double max = Math.max(blockRange, entityRange);
        Vec3 from = this.player.getEyePosition();
        HitResult blockHit = this.player.pick(max, 1.0F, false);
        double maxSq = max * max;
        double blockSq = blockHit.getLocation().distanceToSqr(from);
        if (blockHit.getType() != HitResult.Type.MISS) {
            maxSq = blockSq;
            max = Math.sqrt(maxSq);
        }
        Vec3 view = this.player.getViewVector(1.0F);
        Vec3 to = from.add(view.scale(max));
        AABB box = this.player.getBoundingBox().expandTowards(view.scale(max)).inflate(1.0);
        EntityHitResult entityHit = ProjectileUtil.getEntityHitResult(this.player, from, to, box,
            EntitySelector.CAN_BE_PICKED, maxSq);
        if (entityHit != null && entityHit.getLocation().distanceToSqr(from) < blockSq) {
            return withinReach(entityHit, from, entityRange);
        }
        return withinReach(blockHit, from, blockRange);
    }

    private static HitResult withinReach(HitResult hit, Vec3 from, double range) {
        Vec3 at = hit.getLocation();
        if (at.closerThan(from, range)) {
            return hit;
        }
        Direction direction = Direction.getApproximateNearest(at.x - from.x, at.y - from.y, at.z - from.z);
        return BlockHitResult.miss(at, direction, BlockPos.containing(at));
    }

    private void faceTarget() {
        Entity target = this.lookTarget;
        if (target == null) {
            return;
        }
        AABB box = target.getBoundingBox();
        double eye = this.player.getEyeY();
        double y = Mth.clamp(eye, box.minY + 0.1 * box.getYsize(), box.maxY - 0.1 * box.getYsize());
        this.face(new Vec3(box.getCenter().x, y, box.getCenter().z));
    }

    private void face(Vec3 point) {
        Vec3 d = point.subtract(this.player.getEyePosition());
        double horizontal = Math.sqrt(d.x * d.x + d.z * d.z);
        float yRot = (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90.0F;
        float xRot = (float) -(Mth.atan2(d.y, horizontal) * Mth.RAD_TO_DEG);
        this.rotate(yRot, xRot);
    }

    private void rotate(float yRot, float xRot) {
        yRot = Mth.wrapDegrees(yRot);
        xRot = Mth.clamp(Mth.wrapDegrees(xRot), -90.0F, 90.0F);
        this.player.setYRot(yRot);
        this.player.setXRot(xRot);
        this.player.setYHeadRot(yRot);
    }

    private boolean playerAction(ServerboundPlayerActionPacket.Action action) {
        this.player.connection.handlePlayerAction(new ServerboundPlayerActionPacket(action, BlockPos.ZERO, Direction.DOWN));
        return true;
    }

    private void command(ServerboundPlayerCommandPacket.Action action) {
        this.player.connection.handlePlayerCommand(new ServerboundPlayerCommandPacket(this.player, action));
    }

    /** The client's swing: a swing packet, which also resets the attack cooldown. */
    private void swing(InteractionHand hand) {
        this.player.connection.handleAnimate(new ServerboundSwingPacket(hand));
    }

    /** After a use: the server swings for some results, the client (a swing packet) for others. */
    private void swing(InteractionHand hand, InteractionResult.Success success) {
        if (success.swingSource() == InteractionResult.SwingSource.SERVER) {
            this.player.swing(hand, true);
        } else if (success.swingSource() == InteractionResult.SwingSource.CLIENT) {
            this.swing(hand);
        }
    }

    // ---- for the command's feedback -----------------------------------------

    public List<String> describe() {
        List<String> lines = new ArrayList<>();
        this.actions.forEach((type, running) -> lines.add(type.name().toLowerCase() + " "
            + (running.action.onCooldown() ? "charged" : running.action.holds() ? "continuous"
            : running.action.limit() == 1 ? "once" : "every " + running.action.interval() + " ticks")));
        if (this.forward != 0.0F || this.strafing != 0.0F) {
            lines.add("moving " + (this.forward > 0 ? "forward " : this.forward < 0 ? "backward " : "")
                + (this.strafing > 0 ? "left" : this.strafing < 0 ? "right" : "").trim());
        }
        if (this.sneaking) {
            lines.add("sneaking");
        }
        if (this.sprinting) {
            lines.add("sprinting");
        }
        if (this.lookTarget != null) {
            lines.add("looking at " + this.lookTarget.getDisplayName().getString());
        }
        return lines;
    }
}
