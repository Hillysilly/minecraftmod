package com.hillysilly.hillysillymod.aiplayer;

import com.hillysilly.hillysillymod.aiplayer.path.Footing;
import com.hillysilly.hillysillymod.aiplayer.path.Pathfinder;
import com.hillysilly.hillysillymod.aiplayer.path.Terrain;

import com.hillysilly.hillysillymod.aiplayer.task.AttackTask;

import com.hillysilly.hillysillymod.aiplayer.task.BreatheTask;
import com.hillysilly.hillysillymod.aiplayer.task.Danger;
import com.hillysilly.hillysillymod.aiplayer.task.EatTask;
import com.hillysilly.hillysillymod.aiplayer.task.EscapeTask;
import com.hillysilly.hillysillymod.aiplayer.task.ItemFilter;
import com.hillysilly.hillysillymod.aiplayer.task.LeaveCloudTask;


import com.hillysilly.hillysillymod.aiplayer.task.RetreatTask;
import com.hillysilly.hillysillymod.aiplayer.task.Task;
import com.hillysilly.hillysillymod.fakeplayer.ActionPack;
import com.hillysilly.hillysillymod.fakeplayer.FakePlayer;
import com.hillysilly.hillysillymod.fakeplayer.FightBrain;
import com.hillysilly.hillysillymod.fakeplayer.FightTactics;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.PropertyMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;

import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

import java.util.UUID;

/**
 * The body of an AI player: a {@link FakePlayer} that carries out
 * {@link Task}s, one after another, every tick. What it should do comes from
 * its {@link AiAgent} (and so from Claude) every few seconds at best; this
 * class is everything that can't wait that long.
 *
 * <p>So it also has reflexes, which interrupt a task and hand it back
 * afterwards: hitting back at what attacks it, running when badly hurt, and
 * eating when hungry.
 *
 * <p>Nothing to do with the ring-3 {@code Assassin}, which is the same kind of
 * body run by nothing but the fight brain.
 */
public final class AiPlayer extends FakePlayer {
    /** How far off a monster that is after it can be and still be a threat, dangerous or shot at in good time. */
    private static final double DEFEND_RANGE = 24.0;
    private static final double ARCHER_RANGE = 14.0;
    /** Ticks it leaves alone what it threw out. */
    private static final int LEFT_ALONE = 1200;
    /** Eats at this much food or less when nothing is after it. */
    private static final int HUNGRY = 14;
    /** Below this health it eats all it can: only a full stomach heals. */
    private static final float HURT = 14.0F;

    final AiAgent agent;

    /** How it fights; the agent may change it at any time, mid-fight included. */
    private FightTactics tactics = FightTactics.of(FightBrain.Difficulty.HARD);
    /** Health at or below which it breaks off a fight and runs. 0, never: it grows careful instead. */
    private float retreatBelow = 0.0F;
    private Ranged ranged = Ranged.AUTO;
    /** Whether it hits back without being told to. */
    private boolean defend = true;
    private final Gaze gaze = new Gaze(this);
    /** When it gets round to its next task. */
    private int startAt;
    private @Nullable LivingEntity noticed;
    private int reactAt;

    private @Nullable Task task;
    private final Deque<Task> queue = new ArrayDeque<>();
    private @Nullable Task reflex;

    private @Nullable LivingEntity attacker;
    private int attackedAt = -1000;

    private @Nullable BlockPos digging;
    private int digTicks;
    /** What it threw out, and when it may pick that up again. */
    private final Map<UUID, Integer> thrownOut = new HashMap<>();
    private int dugAt = -1000;
    /** Where and when it last got anywhere. */
    private @Nullable Vec3 busyPos;
    private int busyAt;

    private AiPlayer(MinecraftServer server, ServerLevel level, GameProfile profile, ClientInformation information,
                     AiAgent agent) {
        super(server, level, profile, information);
        this.agent = agent;
        this.actions.setHuman(true);
    }

    /**
     * An id of its own, so an AI player called like somebody real never
     * touches that player's inventory, and nor does a {@code /player} bot.
     */
    static UUID idFor(String name) {
        return UUIDUtil.createOfflinePlayerUUID("AiPlayer:" + name);
    }

    static AiPlayer spawn(MinecraftServer server, AiAgent agent, ServerLevel level, Vec3 pos, float yRot) {
        GameProfile profile = new GameProfile(idFor(agent.name()), agent.name(), PropertyMap.EMPTY);
        ClientInformation information = clientInformation(true);
        return join(server, new AiPlayer(server, level, profile, information, agent), information, pos, yRot, 0.0F,
            GameType.SURVIVAL, true);
    }

    // ---- tasks -------------------------------------------------------------

    /** Drops whatever it was doing, and the queue, for this. */
    public void perform(Task next) {
        this.dropOrders();
        this.task = next;
        this.busyAt = this.tickCount;
        this.startAt = this.tickCount + this.pause(3, 10);
    }


    /** Drops what it was told to do. That is no reason to stop swimming for air, though, so such a reflex goes on. */
    void dropOrders() {
        if (this.reflex instanceof BreatheTask || this.reflex instanceof EscapeTask) {
            this.queue.clear();
            this.task = null; // paused when the reflex began, so it has let go of everything already
        } else {
            this.stopTasks();
        }
    }

    /** Does this once it has finished everything before it. */

    public void enqueue(Task next) {
        if (this.task == null) {
            this.task = next;
        } else {
            this.queue.add(next);
        }
    }

    public void stopTasks() {
        this.queue.clear();
        if (this.reflex != null) {
            this.reflex.stop();
            this.reflex = null;
        }
        if (this.task != null) {
            this.task.stop();
            this.task = null;
        }
        this.stopFighting();
    }

    public boolean idle() {
        return this.task == null && this.reflex == null;
    }

    /** Whether this is what it is doing, or has been interrupted at by a reflex. */
    boolean isDoing(@Nullable Task task) {
        return task != null && task == this.task;
    }

    /**
     * What the body is up to this moment. A count that stands still says
     * nothing about whether it is stuck, and guessing wrong means starting over.
     */
    String activity() {
        if (this.task == null && this.reflex == null) {
            return "";
        }
        int still = (this.tickCount - this.busyAt) / 20;
        if (this.digging != null && this.tickCount - this.dugAt < 10) {
            return "digging " + ItemFilter.id(this.level().getBlockState(this.digging).getBlock().asItem()) + " at "
                + this.digging.toShortString() + ", going fine";
        }
        return still < 8 ? "on the move, going fine" : "has not moved or dug for " + still + " s";
    }

    private void watchProgress() {
        if (this.busyPos == null || this.position().distanceToSqr(this.busyPos) > 1.0) {
            this.busyPos = this.position();
            this.busyAt = this.tickCount;
        }
    }

    /** What it is doing, for Claude and for {@code /aiplayer status}. */
    public String doing() {
        String doing = this.task == null ? "idle" : this.task.describe();
        if (!this.queue.isEmpty()) {
            doing += " (then " + String.join(", then ", this.queue.stream().map(Task::describe).toList()) + ")";
        }
        return this.reflex == null ? doing : "reflex: " + this.reflex.describe() + "; interrupted: " + doing;
    }

    @Override
    public void tick() {
        if (this.isAlive() && !this.isRemoved()) {
            this.reflexes();
            this.runTasks();
            this.catchItself();
            if (this.idle() && this.brain() == null && !this.isSleeping() && this.actions.isHuman()) {
                this.gaze.tick();
            }
            this.watchProgress();
        }
        super.tick();
    }

    private void runTasks() {
        if (this.reflex != null) {
            if (this.reflex.tick() != Task.Status.RUNNING) {
                this.agent.event("Reflex over: " + this.reflex.describe() + ": " + this.reflex.result());
                this.reflex.stop();
                this.reflex = null;
                if (this.task != null) {
                    this.task.resume();
                }
            }
            return;
        }
        if (this.task == null || this.tickCount < this.startAt) {
            return;
        }
        Task.Status status = this.task.tick();
        if (status == Task.Status.RUNNING) {
            return;
        }
        Task over = this.task;
        over.stop();
        this.task = this.queue.poll();
        this.startAt = this.tickCount + this.pause(3, 10);
        this.agent.taskOver(over, status == Task.Status.DONE);
    }

    // ---- reflexes ------------------------------------------------------------

    private void reflexes() {
        if (this.tickCount % 5 != 0) {
            return;
        }
        if (EscapeTask.needed(this) && !(this.reflex instanceof EscapeTask)) {
            this.react(new EscapeTask(this));
            return;
        }
        if (this.reflex instanceof EscapeTask || this.reflex instanceof BreatheTask) {
            return;
        }
        if (BreatheTask.needed(this, this.idle())) {
            this.react(new BreatheTask(this));
            return;
        }
        if (!(this.reflex instanceof LeaveCloudTask) && !(this.reflex instanceof AttackTask)
            && !(this.task instanceof AttackTask) && LeaveCloudTask.needed(this)) {
            this.react(new LeaveCloudTask(this));
            return;
        }
        LivingEntity threat = this.threat();
        boolean running = this.reflex instanceof RetreatTask || this.task instanceof RetreatTask;
        if (threat != null && this.getHealth() <= this.retreatBelow && !running) {
            this.react(new RetreatTask(this, 24.0));
        } else if (threat != null && this.defend && !running && !this.fighting()
            && this.agent.mayFight(threat) && this.hasNoticed(threat)) {
            this.react(AttackTask.against(this, threat));
        } else if (threat == null && this.reflex == null && !this.isSleeping()
            && this.getFoodData().getFoodLevel() <= (this.getHealth() < HURT ? 19 : HUNGRY)
            && this.brain() == null && this.onGround() && Kit.foodSlot(this) >= 0 && !Kit.betterCooked(this)

            && !(this.task instanceof EatTask)) {
            this.react(new EatTask(this));
        }
    }

    /**
     * Knocked off an edge with lava or nothing below: puts a block under its
     * feet, against whatever is beside it, while there still is something.
     */
    private void catchItself() {
        if (this.onGround() || this.isInWater() || this.isInLava() || this.getDeltaMovement().y > 0.3) {
            return;
        }
        BlockPos feet = this.blockPosition();
        if (!new Footing(new Terrain(this)).deadly(feet.getX(), feet.getY() - 1, feet.getZ())
            || !Kit.holdThrowaway(this)) {
            return;
        }
        for (int down = 1; down <= 2; down++) {
            BlockPos cell = feet.below(down);
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos beside = cell.relative(side);
                if (this.level().getBlockState(beside).isFaceSturdy(this.level(), beside, side.getOpposite())
                    && this.actions.placeAgainst(beside, side.getOpposite())) {
                    this.agent.event("Knocked off an edge, and caught itself with a block at " + cell.toShortString());
                    return;
                }
            }
        }
    }

    /** So many ticks of a person getting round to something. */
    private int pause(int least, int most) {
        return this.actions.isHuman() ? least + this.getRandom().nextInt(most - least + 1) : 0;
    }

    private boolean hasNoticed(LivingEntity threat) {
        if (threat != this.noticed) {
            this.noticed = threat;
            this.reactAt = this.tickCount + this.pause(2, 8);
        }
        return this.tickCount >= this.reactAt;
    }

    private boolean fighting() {
        return this.reflex instanceof AttackTask || this.brain() != null
            || this.task instanceof AttackTask attack && attack.takesOnAll();
    }

    private void react(Task reflex) {
        if (this.reflex != null) {
            this.reflex.stop();
        } else if (this.task != null) {
            this.task.pause();
        }
        this.stopFighting();
        this.reflex = reflex;
        this.agent.event("Reflex: " + reflex.describe());
    }

    /** What most needs dealing with: whoever last hit it, or the nearest monster coming for it. */
    public @Nullable LivingEntity threat() {
        if (this.attacker != null && this.attacker.isAlive() && this.tickCount - this.attackedAt < 100
            && this.attacker.level() == this.level() && this.distanceTo(this.attacker) < 16.0F
            && !(this.attacker instanceof EnderDragon)) { // no use hitting back at that by reflex
            return this.attacker;
        }
        boolean archer = this.ranged != Ranged.NEVER && Kit.find(this, stack -> stack.is(Items.BOW)) >= 0
            && Kit.find(this, stack -> stack.is(Items.ARROW)) >= 0;
        return this.level().getEntitiesOfClass(Mob.class, this.getBoundingBox().inflate(DEFEND_RANGE),
                mob -> mob instanceof Enemy && !(mob instanceof EnderDragon) && mob.isAlive() && mob.getTarget() == this
                    && (archer && this.distanceTo(mob) < ARCHER_RANGE
                        || Danger.at(mob, this.distanceTo(mob), true) >= Danger.SERIOUS)
                    && this.hasLineOfSight(mob))
            .stream().min(Comparator.comparingDouble(this::distanceToSqr)).orElse(null);
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
        float before = this.getHealth();
        boolean hurt = super.hurtServer(level, source, damage);
        if (hurt) {
            Entity by = source.getEntity();
            if (by instanceof LivingEntity living && living != this) {
                this.attacker = living;
                this.attackedAt = this.tickCount;
            }
            this.agent.hurt(by, source, before - Math.max(0.0F, this.getHealth()));
        }
        return hurt;
    }

    @Override
    public void die(DamageSource source) {
        BlockPos where = this.blockPosition();
        String how = this.getCombatTracker().getDeathMessage().getString(); // forgotten once it has died
        this.stopTasks();
        super.die(source);
        this.agent.died(how, where);
    }

    /** Where it sleeps is where it comes back to life, as for anyone. */
    @Override
    public void startSleeping(BlockPos bed) {
        super.startSleeping(bed);
        this.agent.setHome(this.level(), this.position());
    }

    /** Whether it was this player who hit it lately, which makes them fair game. */
    boolean attackedBy(Player player) {
        return this.attacker == player && this.tickCount - this.attackedAt < 600;
    }

    // ---- fighting --------------------------------------------------------------

    public FightTactics tactics() {
        return this.tactics;
    }

    public void setTactics(FightTactics tactics) {
        this.tactics = tactics;
        if (this.brain() != null) {
            this.brain().setTactics(tactics);
        }
    }

    /** Takes over how another body of the same agent was told to fight. */
    void fightLike(AiPlayer other) {
        this.tactics = other.tactics;
        this.retreatBelow = other.retreatBelow;
        this.ranged = other.ranged;
        this.actions.setHuman(other.actions.isHuman());
        this.defend = other.defend;
    }

    public Ranged ranged() {
        return this.ranged;
    }

    public void setRanged(Ranged ranged) {
        this.ranged = ranged;
    }

    public float retreatBelow() {

        return this.retreatBelow;
    }

    public void setRetreatBelow(float health) {
        this.retreatBelow = health;
    }

    public boolean defends() {
        return this.defend;
    }

    public void setDefend(boolean defend) {
        this.defend = defend;
    }

    public AiAgent agent() {
        return this.agent;
    }

    // ---- digging ------------------------------------------------------------------

    /**
     * One tick of mining this block, which has to be within reach, with the
     * best tool it has. Anything in front of the block goes first. Call it
     * until the block is gone. False when it is taking far longer than it
     * should, or when what is in front shouldn't be mined.
     */
    public boolean dig(BlockPos pos) {
        BlockState state = this.level().getBlockState(pos);
        float hardness = state.getDestroySpeed(this.level(), pos);
        if (!pos.equals(this.digging)) {
            this.digging = pos.immutable();
            this.digTicks = 0;
        }
        if (hardness < 0.0F || ++this.digTicks > 60 + 6 * Kit.breakTicks(this, state, hardness)
            * (this.isInWater() ? Pathfinder.AFLOAT : 1.0)) {
            this.digging = null;
            this.actions.stop(ActionPack.Type.ATTACK);
            return false;
        }
        this.dugAt = this.tickCount;
        this.busyAt = this.tickCount;
        Vec3 aim = this.aimAt(pos);
        BlockPos front = this.lookingAt(aim);
        if (!front.equals(pos)) {
            BlockState between = this.level().getBlockState(front);
            float strength = between.getDestroySpeed(this.level(), front);
            if (strength < 0.0F || between.hasBlockEntity() || Terrain.touchesLava(this.level(), front)) {
                this.digging = null;
                this.actions.stop(ActionPack.Type.ATTACK);
                return false;
            }
            Kit.holdToolFor(this, between, strength);
        } else {
            Kit.holdToolFor(this, state, hardness);
        }
        this.actions.setForward(0.0F);
        this.actions.setStrafing(0.0F);
        this.actions.setSprinting(false);
        this.actions.turnTo(aim, ActionPack.Turn.STEADY);
        if (!this.lookingAt(this.getEyePosition().add(this.getLookAngle().scale(this.blockInteractionRange())))
                .equals(front)) {
            this.actions.stop(ActionPack.Type.ATTACK); // still turning to it
        } else if (!this.actions.isRunning(ActionPack.Type.ATTACK)) {
            this.actions.start(ActionPack.Type.ATTACK, ActionPack.Action.continuous());
        }
        return true;
    }

    /** Throws this on the ground in front, and doesn't walk off with it again for a while. */
    public void throwOut(ItemStack stack) {
        ItemEntity thrown = this.drop(stack, false, true);
        this.thrownOut.values().removeIf(until -> until < this.tickCount);
        if (thrown != null) {
            this.thrownOut.put(thrown.getUUID(), this.tickCount + LEFT_ALONE);
        }
    }

    public boolean threwOut(ItemEntity item) {
        return this.thrownOut.getOrDefault(item.getUUID(), 0) > this.tickCount;
    }

    /** A point on this block it can see, or the middle of it if there is none. */
    private Vec3 aimAt(BlockPos pos) {
        Vec3 middle = this.level().getBlockState(pos).getShape(this.level(), pos).isEmpty()
            ? Vec3.atCenterOf(pos)
            : this.level().getBlockState(pos).getShape(this.level(), pos).bounds().getCenter()
                .add(pos.getX(), pos.getY(), pos.getZ());
        if (this.lookingAt(middle).equals(pos)) {
            return middle;
        }
        for (double[] side : new double[][] {{0.45, 0, 0}, {-0.45, 0, 0}, {0, 0.45, 0}, {0, -0.45, 0}, {0, 0, 0.45},
                {0, 0, -0.45}}) {
            Vec3 point = Vec3.atCenterOf(pos).add(side[0], side[1], side[2]);
            if (this.lookingAt(point).equals(pos)) {
                return point;
            }
        }
        return middle;
    }

    /** The first block on the way to this point, or the one the point is in. */
    private BlockPos lookingAt(Vec3 point) {
        return this.level().clip(new ClipContext(this.getEyePosition(), point,
            ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, this)).getBlockPos();
    }

    /** Whether this block's middle is near enough to mine from here. */
    public boolean inReach(BlockPos pos) {
        return this.getEyePosition().distanceTo(Vec3.atCenterOf(pos)) <= this.blockInteractionRange() - 0.2;
    }

    /** A real person, rather than any kind of bot. */
    static boolean isPerson(Entity entity) {
        return entity instanceof ServerPlayer && !(entity instanceof FakePlayer);
    }
}
