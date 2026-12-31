package com.hillysilly.hillysillymod.aiplayer;

import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.monster.piglin.Piglin;
import com.hillysilly.hillysillymod.aiplayer.task.RideTask;
import com.hillysilly.hillysillymod.aiplayer.task.SailTask;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.aiplayer.path.Footing;
import com.hillysilly.hillysillymod.aiplayer.path.Pathfinder;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.Terrain;

import com.hillysilly.hillysillymod.aiplayer.task.AttackTask;

import com.hillysilly.hillysillymod.aiplayer.task.BreatheTask;
import com.hillysilly.hillysillymod.aiplayer.task.BunkerTask;
import com.hillysilly.hillysillymod.aiplayer.task.ForageTask;
import com.hillysilly.hillysillymod.aiplayer.task.Danger;
import com.hillysilly.hillysillymod.aiplayer.task.DigOutTask;
import com.hillysilly.hillysillymod.aiplayer.task.DragonFight;
import com.hillysilly.hillysillymod.aiplayer.task.EatTask;
import com.hillysilly.hillysillymod.aiplayer.task.EndermanFight;
import com.hillysilly.hillysillymod.aiplayer.task.EscapeTask;
import com.hillysilly.hillysillymod.aiplayer.task.ExploreTask;
import com.hillysilly.hillysillymod.aiplayer.task.FetchTask;
import com.hillysilly.hillysillymod.aiplayer.task.GotoTask;
import com.hillysilly.hillysillymod.aiplayer.task.ItemFilter;
import com.hillysilly.hillysillymod.aiplayer.task.UseItemTask;
import net.minecraft.world.entity.monster.Blaze;
import com.hillysilly.hillysillymod.aiplayer.task.CraftTask;
import com.hillysilly.hillysillymod.aiplayer.task.MineTask;
import com.hillysilly.hillysillymod.aiplayer.task.LeaveCloudTask;


import com.hillysilly.hillysillymod.aiplayer.task.RestTask;
import com.hillysilly.hillysillymod.aiplayer.task.SpawnerTask;
import com.hillysilly.hillysillymod.aiplayer.task.RetreatTask;
import com.hillysilly.hillysillymod.aiplayer.task.ShelterTask;
import com.hillysilly.hillysillymod.aiplayer.task.BadStep;
import com.hillysilly.hillysillymod.aiplayer.task.Code;
import com.hillysilly.hillysillymod.aiplayer.task.CodeTask;
import com.hillysilly.hillysillymod.aiplayer.task.ScriptTask;
import com.hillysilly.hillysillymod.aiplayer.task.Task;
import com.hillysilly.hillysillymod.fakeplayer.ActionPack;
import com.hillysilly.hillysillymod.fakeplayer.FakePlayer;
import com.hillysilly.hillysillymod.fakeplayer.FightBrain;
import com.hillysilly.hillysillymod.fakeplayer.FightTactics;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.PropertyMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;

import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.entity.projectile.hurtingprojectile.LargeFireball;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.List;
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
    /** Damage a second that makes something a weapon: a wooden sword has 6. */
    private static final double ARMED = 5.0;
    /** With this little there is no more fighting while there are blocks to hide behind. */
    private static final float VERY_HURT = 6.0F;
    /** Health it wants to have left after a fight it could as well leave alone. */
    private static final float SPARE = 5.0F;
    /** Blocks a second towards something in the water, and what a trident thrower costs a second without armour, as measured. */
    private static final double SWIM = 2.5;
    private static final double TRIDENT = 2.3;
    /** How far it backs off from monsters it can't get past, and how often before it says so. */
    private static final double BACK_OFF = 16.0;
    private static final int MAX_BLOCKS = 4;
    /** Near the end of its way, a monster this near has to be dealt with. */
    private static final double THERE = 8.0;
    /** Ticks it leaves alone what it threw out. */
    private static final int LEFT_ALONE = 6000;
    /** Eats at this much food or less when nothing is after it. */
    private static final int HUNGRY = 14;
    /** Below this health it eats all it can: only a full stomach heals. */
    private static final float HURT = 14.0F;
    private static final float WOUNDED = 17.0F;

    final AiAgent agent;

    /** How it fights; the agent may change it at any time, mid-fight included. */
    private FightTactics tactics = FightTactics.of(FightBrain.Difficulty.HARD);
    /** Health at or below which it breaks off a fight and runs. 0, never: it grows careful instead. */
    private float retreatBelow = 0.0F;
    private Ranged ranged = Ranged.AUTO;
    /** Whether it hits back without being told to. */
    private boolean defend = true;
    private final Gaze gaze = new Gaze(this);
    private final Ignored ignored = new Ignored(this);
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
    /** What it is really hitting, which may be something in front. */
    private @Nullable BlockPos digFront;
    /** Longest it spends on one block. */
    private static final int MAX_DIG = 600;
    /** What it threw out, and when it may pick that up again. */
    /** The script that last failed or was cut short, to go on with. */
    public @Nullable ScriptTask unfinished;
    /** How many scripts deep it is in at this moment, one having run another. */
    public int nesting;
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
        this.steadyItself();
        // Unless it is about them, orders wait until it has dealt with whoever is hitting it.
        LivingEntity threat = this.threat();
        if (this.reflex instanceof BunkerTask walls && walls.hopeless()) {
            this.bunkerAt = this.tickCount + NO_WALLS;
            this.standUntil = this.tickCount + 40;
            this.stopTasks();
        } else if (!(this.reflex instanceof BunkerTask) && (next instanceof RetreatTask || next instanceof ShelterTask
            || next instanceof AttackTask attack && threat != null && attack.wants(threat))) {
            this.stopTasks();
        } else {
            this.dropOrders();
        }
        this.task = next;
        this.busyAt = this.tickCount;
        this.startAt = this.tickCount + this.pause(3, 10);
    }


    /**
     * Drops what it was told to do. That is no reason to stop swimming for
     * air, though, so such a reflex goes on; and so does a fight, but only
     * while there is something to be afraid of. Orders once waited two minutes
     * for a fight with a zombie that couldn't get up to it.
     */
    void dropOrders() {
        if (this.reflex instanceof BreatheTask || this.reflex instanceof EscapeTask
            || this.reflex instanceof DigOutTask || this.reflex instanceof BunkerTask || this.reflex instanceof AttackTask && this.threat() != null) {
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
        this.steadyItself();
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

    /**
     * What it was told to do and is getting on with, or null if that is over,
     * stuck, or it is standing about: then a new order costs nothing.
     */
    @Nullable Task underWay() {
        return this.task == null || this.reflex == null && this.tickCount - this.busyAt > 160 ? null : this.task;
    }

    /** What it was told to do and is at, or would be but for a reflex. */
    @Nullable Task order() {
        return this.task;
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
            this.agent.sight().tick(this);
            this.agent.searched().tick(this);
            this.agent.halls().tick(this);
            this.agent.explored().tick(this);
            if (this.tickCount % Drops.EVERY == 0) {
                this.agent.drops().tick(this);
            }
            this.agent.trail().tick(this);
            if (this.tickCount % Clock.EVERY == 5) {
                this.agent.clock().tick(this);
            }
            if (this.tickCount % 20 == 10) {
                this.agent.furnaces().tick(this);
                this.agent.frames().tick(this);
            }
            this.reflexes();
            if (!this.batsAway() && !this.stepsBack()) {
                this.runTasks();
            }
            if (!this.isAlive() || this.isRemoved()) {
                return;
            }
            this.catchItself();
            this.clutch.tick();
            if (this.idle() && this.brain() == null && !this.isSleeping() && this.actions.isHuman()) {
                this.gaze.tick();
            }
            this.watchProgress();
        }
        super.tick();
        this.avertEyes();
    }

    /** Health at which a potion against fire is for now and not for later: with one blaze after it, and with more. */
    private static final float SCORCHED = 10.0F;
    private static final float SCORCHED_BY_MANY = 14.0F;
    private static final double MANY_NEAR = 24.0;
    private int fireproofAt;

    /**
     * About to burn to death, or hurt with blazes after it, and a potion against that in the pack. A fight sees to it itself,
     * but it was after something to eat, and then running away, when it burned to death with one unused.
     */
    private boolean needsFireproof() {
        float health = this.healthLeft();
        if (health > SCORCHED_BY_MANY || this.tickCount < this.fireproofAt || this.hasEffect(MobEffects.FIRE_RESISTANCE)
            || Kit.find(this, Kit::isFireproof) < 0) {
            return false;
        }
        if (this.isOnFire() && !this.isInWaterOrRain() && this.getRemainingFireTicks() / 20.0F >= health - 1.0F) {
            return true;
        }
        List<Blaze> blazes = this.level().getEntitiesOfClass(Blaze.class, this.getBoundingBox().inflate(48.0),
            blaze -> blaze.isAlive() && blaze.getTarget() == this && (this.isOnFire() || this.hasLineOfSight(blaze)));
        return !blazes.isEmpty() && health <= SCORCHED
            || blazes.stream().filter(blaze -> this.distanceTo(blaze) <= MANY_NEAR).count() > 1;
    }

    /** How near a ghast's fireball has to be to be hit with the hand, as for any player. */
    private static final double BAT = 3.0;

    /**
     * Hits a ghast's fireball back where it came from. A shield stops the burn but not the blast, which threw it off its
     * bridge and into the lava; this stops both, and may well kill the ghast. True in the tick it does so.
     */
    private boolean batsAway() {
        if (this.isSleeping()) {
            return false;
        }
        Vec3 eyes = this.getEyePosition();
        for (LargeFireball ball : this.level().getEntitiesOfClass(LargeFireball.class, this.getBoundingBox().inflate(BAT + 1.0),
                ball -> ball.getOwner() != this && ball.getDeltaMovement().dot(this.position().subtract(ball.position())) > 0.0)) {
            if (ball.getBoundingBox().distanceToSqr(eyes) > BAT * BAT || !this.hasLineOfSight(ball)) {
                continue;
            }
            this.actions.stop(ActionPack.Type.USE);
            this.actions.setForward(0.0F);
            this.actions.setStrafing(0.0F);
            this.actions.lookAt(ball.getBoundingBox().getCenter());
            this.actions.hit(ball);
            return true;
        }
        return false;
    }

    private final Noises noises = new Noises();

    Noises noises() {
        return this.noises;
    }

    @Override
    protected void hear(String sound, SoundSource source, Vec3 at) {
        this.noises.hear(this, sound, source, at);
    }

    private final Clutch clutch = new Clutch(this);

    private int stareUntil;

    /** For the next tick it means to look an enderman in the eye. */
    public void stare() {
        this.stareUntil = this.tickCount + 2;
    }

    /** Looks just past the face of any enderman that is still calm. Aiming a bow across the End would rouse them all. */
    private void avertEyes() {
        if (this.tickCount < this.stareUntil || !this.isAlive()) {
            return;
        }
        for (EnderMan enderman : this.level().getEntitiesOfClass(EnderMan.class, this.getBoundingBox().inflate(64.0),
                enderman -> enderman.isAlive() && enderman.getTarget() != this)) {
            for (int tries = 0; tries < 8 && enderman.isLookingAtMe(this, 0.03, true, false, enderman.getEyeY()); tries++) {
                float down = this.getXRot() > 80.0F ? -2.0F : 2.0F;
                this.setXRot(this.getXRot() + down);
            }
        }
    }

    private final EyeBearings bearings = new EyeBearings();

    public EyeBearings bearings() {
        return this.bearings;
    }

    /** How often in a row monsters kept it from getting by, and when they last did. */
    private int blocks;
    private int blockedAt;

    /** After running away it doesn't run again before this. */
    private int standUntil;
    /** Having failed to get at what is after it, it doesn't try again by reflex before this. */
    private int hitBackAt;

    /** Resting having done no good, not again before this. */
    private int restAt;
    /** The same for walling itself in, and for going after an animal it comes past. */
    private int bunkerAt;
    /** Ordered out of walls that did it no good, it doesn't build the next ones until this many ticks have gone. */
    private static final int NO_WALLS = 600;
    private int forageAt;
    private int spawnerAt;
    /** There being no way out of a cloud, trying again every tick only keeps it from doing anything else. */
    private int cloudAt;

    private void runTasks() {
        if (this.reflex != null) {
            Task now = this.reflex;
            Task.Status status = now.step();
            if (this.reflex != now) {
                return; // it died of what it did, and everything is over already
            }
            if (status != Task.Status.RUNNING) {
                this.agent.event("Reflex over: " + this.reflex.describe() + ": " + this.reflex.result());
                if (this.reflex instanceof UseItemTask && this.hasEffect(MobEffects.FIRE_RESISTANCE)) {
                    this.tookFireproof(this.getEffect(MobEffects.FIRE_RESISTANCE).getDuration() / 20);
                }
                if (this.reflex instanceof BunkerTask) {
                    this.bunkerAt = this.tickCount + (status == Task.Status.DONE ? 200 : 100);
                    this.standUntil = this.tickCount + 40;
                }
                if (status == Task.Status.FAILED && this.reflex instanceof LeaveCloudTask) {
                    this.cloudAt = this.tickCount + 40;
                }
                if (this.reflex instanceof SpawnerTask) {
                    this.spawnerAt = this.tickCount + (status == Task.Status.DONE ? 20 : 600);
                }
                if (this.reflex instanceof ForageTask) {
                    this.forageAt = this.tickCount + (status == Task.Status.DONE ? 20 : 600);
                }
                if (this.reflex instanceof RetreatTask) {
                    this.standUntil = this.tickCount + 60; // cornered or not, no running in circles
                }
                if (status == Task.Status.FAILED && this.reflex instanceof AttackTask) {
                    this.hitBackAt = this.tickCount + 80; // it can't be got at; time for getting away, or eating
                }
                if (status == Task.Status.FAILED && this.reflex instanceof RestTask) {
                    this.restAt = this.tickCount + 600;
                }
                this.reflex.stop();
                this.reflex = null;
                this.steadyItself();
                if (this.task != null) {
                    this.task.resume();
                }
            }
            return;
        }
        if (this.task == null || this.tickCount < this.startAt) {
            return;
        }
        Task over = this.task;
        Task.Status status = over.step();
        if (status == Task.Status.RUNNING || this.task != over) { // the latter: it died of what it did, a blast of its own say
            return;
        }
        over.stop();
        this.task = this.queue.poll();
        this.startAt = this.tickCount + this.pause(3, 10);
        this.agent.taskOver(over, status == Task.Status.DONE);
    }

    /** New code for the script it is running, if that is this one. */
    boolean swapCode(String name, Code code) {
        if (!(this.task instanceof CodeTask old) || !old.name().equals(name)) {
            return false;
        }
        CodeTask next;
        try {
            next = old.with(code);
        } catch (BadStep e) {
            return false; // it wants arguments the old one was never given
        }
        old.stop();
        this.task = next;
        return true;
    }

    // ---- reflexes ------------------------------------------------------------

    /** The monsters it acts as if they weren't there. */
    public Ignored ignored() {
        return this.ignored;
    }

    /** The code that is saying how to fight right now, if any. */
    private @Nullable CodeTask tactician() {
        return this.reflex == null && this.task instanceof CodeTask code && code.inCharge() ? code : null;
    }

    public @Nullable LivingEntity attacker() {
        return this.attacker != null && this.attacker.isAlive() && this.attacker.level() == this.level()
            && this.tickCount - this.attackedAt < 100 ? this.attacker : null;
    }

    private void reflexes() {
        if (this.tickCount % 5 != 0) {
            return;
        }
        this.ignored.tick();
        if (this.reflex == null && (this.task instanceof SailTask sail && sail.aboard()
            || this.task instanceof RideTask ride && ride.aboard())) {
            return; // nothing gets away from trouble faster
        }
        if (this.tickCount % 40 == 0 && this.brain() == null) {
            Kit.wearBest(this); // what it just picked up; and in the Nether gold, before a piglin sees it without
            if (this.getInventory().getFreeSlot() < 0 && this.containerMenu == this.inventoryMenu
                && !(this.task instanceof MineTask) && !(this.task instanceof CraftTask)) {
                Kit.tidy(this, stack -> false); // those two see to it themselves, and know what they are after
            }
        }
        if (EscapeTask.needed(this) && !(this.reflex instanceof EscapeTask)) {
            this.react(new EscapeTask(this));
            return;
        }
        if (this.reflex instanceof EscapeTask || this.reflex instanceof BreatheTask
            || this.reflex instanceof DigOutTask) {
            return;
        }
        if (DigOutTask.needed(this)) {
            this.react(new DigOutTask(this));
            return;
        }
        if (BreatheTask.needed(this, this.idle())) {
            this.react(new BreatheTask(this));
            return;
        }
        CodeTask code = this.tactician();
        if (this.tickCount >= this.cloudAt && !(this.reflex instanceof LeaveCloudTask) && !(this.reflex instanceof AttackTask)
            && !(this.reflex == null && (this.task instanceof AttackTask || this.inDragonFight() != null)) && LeaveCloudTask.needed(this)
            && !(code != null && (code.uses("in_cloud") || code.uses("leave_cloud")))) {
            this.react(new LeaveCloudTask(this));
            return;
        }
        boolean cloud = LeaveCloudTask.needed(this);
        LivingEntity threat = this.threat();
        if (this.reflex instanceof UseItemTask) {
            return; // the potion
        }
        if (this.needsFireproof()) {
            this.fireproofAt = this.tickCount + 100;
            // Looking down, for the kind that is thrown.
            this.react(new UseItemTask(this, new ItemFilter("fire_resistance"), null, null, null, null, new Vec3(0.0, -1.0, 0.0), 0, 1));
            return;
        }
        if (this.reflex instanceof BunkerTask) {
            return; // it sees to everything itself in there
        }
        if (this.reflex instanceof SpawnerTask) {
            return; // the longer it takes, the more there are
        }
        if (this.tickCount >= this.spawnerAt && this.tickCount % 20 == 0 && this.defend && code == null
            && this.getHealth() > VERY_HURT && this.level().dimension() != Level.END) {
            SpawnerTask spawner = SpawnerTask.chance(this, threat != null);
            if (spawner != null) {
                this.react(spawner);
                return;
            }
        }
        boolean running = this.reflex instanceof RetreatTask || this.task instanceof RetreatTask;
        // What it can't get at may still shoot it, and what it can't see just now comes round the corner.
        boolean hunted = threat != null || this.getHealth() < BunkerTask.HURT && this.hunted();
        if ((this.reflex == null ? this.task : this.reflex) instanceof AttackTask attack && attack.takesCover()) {
            return; // it is on its way behind something, or there already, and sees to eating itself
        }
        if (hunted && (running || this.healthLeft() <= this.retreatBelow || this.healthLeft() < VERY_HURT || this.outmatched())
            && this.tickCount >= this.bunkerAt && (code == null || this.getHealth() <= this.retreatBelow) && BunkerTask.suits(this)) {
            this.react(new BunkerTask(this));
            return;
        }
        PathFollower way = this.reflex == null && this.task != null ? this.task.travel() : null;
        if (way != null && this.onTheWay(way, threat)) {
            return;
        }
        if (code != null && this.getHealth() > this.retreatBelow
            && (threat != null ? code.handles(threat) : code.uses("eat") || !this.wantsToEat())) {
            return;
        }
        if (threat != null && !running && this.tickCount >= this.standUntil
            && (this.healthLeft() <= this.retreatBelow || this.outmatched())) {
            this.react(new RetreatTask(this, 24.0));
        } else if (threat != null && this.defend && !running && !this.fighting()
            && (this.tickCount >= this.hitBackAt || this.pressing(threat))
            && this.agent.mayFight(threat) && this.hasNoticed(threat)) {
            this.react(AttackTask.against(this, threat));
        } else if (threat == null && this.inDragonFight() != null) {
            return; // it eats and heals when the dragon lets it
        } else if (threat == null && !cloud && this.reflex == null && !this.isSleeping() && this.wantsToEat()
            && this.brain() == null && this.onGround() && Kit.foodSlot(this) >= 0 && !Kit.betterCooked(this)

            && !(this.task instanceof EatTask)) {
            this.react(new EatTask(this));
        } else if (threat == null && !cloud && this.reflex == null && this.task != null && !this.isSleeping()
            && this.brain() == null && this.tickCount >= this.restAt && RestTask.needed(this) && !this.hunted()
            && !(this.task instanceof EatTask) && !(this.task instanceof ShelterTask) && !running) {
            this.react(new RestTask(this));
        } else if (threat == null && !cloud && this.reflex == null && !this.isSleeping() && this.brain() == null
            && this.onGround() && this.tickCount % 20 == 0 && (this.task == null || this.task instanceof MineTask
                || this.task instanceof GotoTask || this.task instanceof ExploreTask)) {
            // What it left cooking, if it isn't much out of the way.
            Furnaces.Batch batch = this.agent.furnaces().nearest(this, this.task == null ? 64.0 : 24.0,
                cooked -> cooked.ready(this));
            if (batch != null) {
                this.react(new FetchTask(this, batch));
            } else if (!(this.task instanceof MineTask) && this.tickCount >= this.forageAt && !Risk.isNight(this.level())
                && this.defend && !this.outmatched()) {
                ForageTask chance = ForageTask.chance(this);
                if (chance != null) {
                    this.react(chance);
                }
            }
        }
    }

    /**
     * On its way somewhere it goes round monsters rather than stopping for each
     * of them: the legs see to that. This is for when that isn't enough. True
     * when there is nothing else to be done about them.
     */
    private boolean onTheWay(PathFollower way, @Nullable LivingEntity threat) {
        // An arrow from far off is no reason to stop: walking on is the best way out of range.
        boolean hit = this.attacker != null && this.attacker.isAlive() && !this.ignored.has(this.attacker) && this.tickCount - this.attackedAt < 60
            && !(this.attacker instanceof Mob mob && Danger.shoots(mob)
                && (this.distanceTo(mob) > THERE || this.outmatched()));
        Mob there = way.nearlyThere() ? way.company(THERE) : null;
        if (way.blocked() || there != null && threat != null && this.outmatched() && this.tickCount >= this.standUntil) {
            if (this.tickCount - this.blockedAt > 1200) {
                this.blocks = 0;
            }
            this.blockedAt = this.tickCount;
            Mob blocker = way.blocker();
            way.unblock();
            if (this.blocks >= MAX_BLOCKS) {
                way.giveUp("monsters are in the way" + (blocker == null ? "" : " (" + blocker.getDisplayName().getString()
                    + " at " + blocker.blockPosition().toShortString() + ")") + ", and there is no way round them");
            } else if (this.blocks++ == 0 || blocker == null || !this.defend
                || this.outmatched() && this.tickCount >= this.standUntil) {
                this.react(new RetreatTask(this, BACK_OFF)); // they may follow, and leave the way clear
            } else {
                this.react(AttackTask.against(this, blocker));
            }
            return true;
        }
        if (there != null && this.defend && this.tickCount >= this.hitBackAt) {
            // Somebody on the very spot has to go, whether or not they have noticed it yet.
            if (this.hasNoticed(there)) {
                this.react(AttackTask.against(this, there));
            }
            return true;
        }
        return threat != null && !hit && way.dodges();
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
        if (!new Footing(new Terrain(this)).deadly(feet.getX(), feet.getY() - 1, feet.getZ()) && !this.fallsHard(feet)
            || this.fallDistance > 5.0 && (this.fallDistance > this.getHealth() || this.clutch.softens())
            || !Kit.holdThrowaway(this)) {
            return; // too late for a block: it would only be what it hits. A boat may still do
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

    /** Whether the ground is so far down that landing there costs it half of what it has left, or more; and no water to pour. */
    private boolean fallsHard(BlockPos feet) {
        if (this.getDeltaMovement().y > -0.1 || Kit.find(this, stack -> stack.is(Items.WATER_BUCKET)) >= 0
            && this.level().dimension() != Level.NETHER) {
            return false;
        }
        int drop = 0;
        BlockPos.MutableBlockPos pos = feet.mutable();
        while (drop < 24 && this.level().getBlockState(pos.move(Direction.DOWN)).getCollisionShape(this.level(), pos).isEmpty()) {
            if (!this.level().getFluidState(pos).isEmpty()) {
                return false;
            }
            drop++;
        }
        return drop + this.fallDistance - 3.0 >= Math.max(4.0, this.getHealth() * 0.5);
    }

    /** So many ticks of a person getting round to something. */
    private int pause(int least, int most) {
        return this.actions.isHuman() ? least + this.getRandom().nextInt(most - least + 1) : 0;
    }

    /** How little food makes it eat. Below 18 it doesn't heal, so if it is hurt and has plenty, it doesn't wait. */
    private int peckish() {
        if (this.getHealth() < HURT) {
            return 19;
        }
        if (this.getHealth() < WOUNDED && Kit.count(this, stack -> stack.has(DataComponents.FOOD)) >= 2) {
            return 17; // it doesn't heal on less
        }
        if (this.task instanceof AttackTask && this.getHealth() < this.getMaxHealth() - 1.0F) {
            return 17; // a fight is no time to find out that it can't heal
        }
        return this.getHealth() < this.getMaxHealth() - 1.0F
            && Kit.count(this, stack -> stack.has(DataComponents.FOOD)) >= 8 ? 17 : HUNGRY;
    }

    private boolean wantsToEat() {
        return this.getFoodData().getFoodLevel() <= this.peckish() && Kit.foodSlot(this) >= 0;
    }

    /** What it is hitting at the moment on its way to the block it is digging, or that block. */
    public @Nullable BlockPos digFront() {
        return this.digFront;
    }

    /** Whether this one can't be left for later, though it couldn't be got at a moment ago. */
    private boolean pressing(LivingEntity threat) {
        return this.distanceTo(threat) < (threat instanceof Creeper ? 7.0F : 2.5F);
    }

    private boolean hasNoticed(LivingEntity threat) {
        if (threat != this.noticed) {
            this.noticed = threat;
            this.reactAt = this.tickCount + this.pause(2, 8);
        }
        return this.tickCount >= this.reactAt;
    }

    /** It drank a potion against fire in a fight, which is good for so long. */
    public void tookFireproof(int seconds) {
        this.agent.event("Took a potion of fire resistance: for " + seconds + " seconds neither blazes' fire nor lava hurts it");
    }

    /** What a second on fire costs, through iron armour. */
    private static final float BURN = 0.8F;

    /** Its health once the fire it is on has burnt out. In the Nether nothing puts it out sooner, and at 7 with 8 seconds to burn it is as good as dead. */
    public float healthLeft() {
        if (!this.isOnFire() || this.isInWater() || this.hasEffect(MobEffects.FIRE_RESISTANCE) || EscapeTask.needed(this)) {
            return this.getHealth();
        }
        return this.getHealth() - this.getRemainingFireTicks() / 20.0F * BURN;
    }

    /**
     * Whether it had better not see this fight through: going by what is after
     * it, it would end dead, or with a sword in its hand nearly so. What it
     * kills first does no more harm, so three of them are six times one, not
     * nine.
     */
    private boolean outmatched() {
        double swing = 2.0;
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            // Half of what the weapon could do: there is getting to them, and the shield in between.
            swing = Math.max(swing, 0.5 * FightBrain.damagePerSecond(this.getInventory().getItem(slot)));
        }
        double seconds = 0.0;
        double harm = 0.0;
        for (Mob mob : this.level().getEntitiesOfClass(Mob.class, this.getBoundingBox().inflate(24.0),
                mob -> mob instanceof Enemy && mob.isAlive() && mob.getTarget() == this
                    && (this.getBoundingBox().inflate(16.0).intersects(mob.getBoundingBox()) || Danger.throwsTridents(mob))
                    && (!this.ignored.has(mob) || Danger.shoots(mob) && this.hasLineOfSight(mob)))
            .stream().sorted(Comparator.comparingDouble(this::distanceToSqr)).toList()) {
            boolean trident = Danger.throwsTridents(mob);
            // One in the water has to be swum to first, and it throws all the while.
            seconds += mob.getHealth() / swing + (trident && mob.isInWater() ? this.distanceTo(mob) / SWIM : 0.0);
            harm += seconds * (mob instanceof Creeper ? 1.5 : trident ? TRIDENT : Danger.shoots(mob) ? 0.6 : 0.25);
        }
        if (harm == 0.0 && this.huntedByPlayer()) {
            return false; // no monsters. A player is as fast as it is, and strikes it down from behind
        }
        double margin = swing >= 0.5 * ARMED ? SPARE : 0.0;
        return harm * (1.0 - 0.04 * Math.min(20, this.getArmorValue())) > this.healthLeft() - margin;
    }

    /** Whether a script of that name has the fight with the dragon in hand. */
    public boolean dragonScript() {
        return this.task instanceof CodeTask code && code.name().equals("dragon") && this.level().dimension() == Level.END
            && !this.level().getDragons().isEmpty();
    }

    /** The fight with the dragon it is in, or null. */
    public @Nullable DragonFight inDragonFight() {
        return this.task instanceof AttackTask attack ? attack.dragonFight()
            : this.task instanceof CodeTask code ? code.dragonFight() : null;
    }

    /** Whether anything near is after it, seen or not. */
    private boolean hunted() {
        return !this.level().getEntitiesOfClass(Mob.class, this.getBoundingBox().inflate(16.0),
            mob -> mob instanceof Enemy && mob.isAlive() && mob.getTarget() == this).isEmpty();
    }

    /** Breaks off a fight or a flight that is over nobody it minds any more. */
    void heedless() {
        if ((this.reflex instanceof AttackTask || this.reflex instanceof RetreatTask) && this.threat() == null) {
            this.reflex.stop();
            this.reflex = null;
            this.steadyItself();
            if (this.task != null) {
                this.task.resume();
            }
        }
    }

    private boolean fighting() {
        return this.reflex instanceof AttackTask || this.brain() != null
            // Not while that order is put off for a rest or a bite: nobody would hit back, and it once stood there until it was dead.
            || this.reflex == null && this.task instanceof AttackTask attack && attack.takesOnAll();
    }

    private void react(Task reflex) {
        this.steadyItself();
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
            && !this.ignored.has(this.attacker)
            && !(this.attacker instanceof EnderDragon)) { // no use hitting back at that by reflex
            return this.attacker;
        }
        boolean archer = this.ranged != Ranged.NEVER && Kit.find(this, stack -> stack.is(Items.BOW)) >= 0
            && Kit.find(this, stack -> stack.is(Items.ARROW)) >= 0;
        return this.level().getEntitiesOfClass(Mob.class, this.getBoundingBox().inflate(DEFEND_RANGE),
                mob -> mob instanceof Enemy && !(mob instanceof EnderDragon) && mob.isAlive() && mob.getTarget() == this
                    && !this.ignored.has(mob) && (archer && this.distanceTo(mob) < ARCHER_RANGE
                        || EndermanFight.suits(this, mob) || Danger.at(mob, this.distanceTo(mob), true) >= Danger.SERIOUS)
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
                this.ignored.hitBy(living);
            }
            this.agent.hurt(by, source, before - Math.max(0.0F, this.getHealth()));
        }
        return hurt;
    }

    @Override
    public void die(DamageSource source) {
        BlockPos where = this.blockPosition();
        String how = this.getCombatTracker().getDeathMessage().getString(); // forgotten once it has died
        String left = Kit.valuables(this);
        boolean gone = this.isInLava() || this.getY() < this.level().getMinY();
        LivingEntity killer = this.getKillCredit(); // also whoever knocked it off an edge
        this.stopTasks();
        super.die(source);
        this.agent.died(how, where, left, gone, killer);
    }

    /** The bed it last used, by day or night, is where it comes back to life, as for anyone. */
    @Override
    public void setRespawnPosition(@Nullable RespawnConfig config, boolean showMessage) {
        super.setRespawnPosition(config, showMessage);
        if (config != null && this.agent != null) {
            this.agent.setHome(this.level(), this.position(), true);
            this.agent.event("This bed is now where you come back after dying, for as long as it stands");
        }
    }

    /** Whether it was this player who hit it lately, which makes them fair game. */
    boolean attackedBy(Player player) {
        return this.attacker == player && this.tickCount - this.attackedAt < 600;
    }

    /** Whether a player is about who hit it lately. Walls don't stop them: they have a pickaxe. */
    public boolean huntedByPlayer() {
        return this.attacker instanceof Player player && player.isAlive() && this.attackedBy(player)
            && player.level() == this.level() && this.distanceTo(player) < 16.0F;
    }

    /** Lets the last blow go, unless it was struck just now. */
    void forgive(Player player) {
        if (this.attacker == player && this.tickCount - this.attackedAt > 60) {
            this.attacker = null;
        }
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

    /** Until when it minds its step, having been in a fight just now. */
    private int mindUntil;
    /** When a path last moved it, and whether one did as it last left the ground. */
    private int walkedAt = -1000;
    private boolean tookOff;

    private int airIn;
    private int airInAt = -1000;

    /** The path it is on has its head out of the water in so many ticks. */
    public void airIn(int ticks) {
        this.airIn = ticks;
        this.airInAt = this.tickCount;
    }

    /** Those ticks; -1 if it is on no such path. */
    public int airPlan() {
        return this.tickCount - this.airInAt <= 2 ? this.airIn : -1;
    }

    /** A path is moving its feet this tick. */
    public void onPath() {
        this.walkedAt = this.tickCount;
    }

    /**
     * Fighting beside lava or a deadly drop, whatever moves its feet forgets
     * now and then: a jump for a crit, a sidestep, or letting go of sneak while
     * leaning out over the edge. This is the last word on all of that.
     */
    @Override
    protected void beforeMoving() {
        if (this.fighting() || this.tactician() != null) {
            this.mindUntil = this.tickCount + 20;
        }
        // On a path every step has been thought through, and some of them do lead over an edge. A fight that ends in
        // the middle of a jump is another matter: that jump was no part of any path.
        boolean onPath = this.walkedAt >= this.tickCount - 1;
        if (this.onGround()) {
            this.tookOff = onPath;
        }
        if (this.tickCount > this.mindUntil || this.isInWater() || this.isInLava() || this.tookOff && onPath
            || this.brain() != null && this.brain().builds()) {
            return;
        }
        BlockPos feet = PathFollower.feet(this);
        Footing footing = new Footing(new Terrain(this));
        if (!footing.atEdge(feet.getX(), feet.getY(), feet.getZ(), 2)) {
            return;
        }
        Vec3 motion = this.getDeltaMovement();
        if (this.actions.heading().lengthSqr() > 0.0 || motion.horizontalDistanceSqr() > 0.01) {
            this.actions.stop(ActionPack.Type.JUMP); // straight up is fine: that is how it pillars
        }
        boolean slips = false;
        for (double far : this.onGround() ? new double[] {0.0, 0.35, 0.7} : new double[] {0.0, 0.5, 1.0}) {
            // On the ground it goes where its keys say, in the air mostly where it was going.
            Vec3 way = this.onGround() ? this.actions.heading() : motion.horizontal().scale(6.0);
            slips |= footing.deadly(Mth.floor(this.getX() + way.x * far), feet.getY(),
                Mth.floor(this.getZ() + way.z * far));
        }
        if (!slips) {
            return;
        }
        BlockPos firm = null;
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-2, 0, -2), feet.offset(2, 0, 2))) {
            if (!footing.deadly(pos.getX(), pos.getY(), pos.getZ())
                && this.level().getBlockState(pos).getCollisionShape(this.level(), pos).isEmpty()
                && (firm == null || pos.distToCenterSqr(this.position()) < firm.distToCenterSqr(this.position()))) {
                firm = pos.immutable();
            }
        }
        this.actions.setSneaking(this.onGround());
        if (firm == null) {
            this.actions.walk(0.0, 0.0, false);
        } else {
            this.actions.walk(firm.getX() + 0.5 - this.getX(), firm.getZ() + 0.5 - this.getZ(), false);
        }
    }

    /** The block to get back onto, and until when it tries. */
    private @Nullable BlockPos ledge;
    private int steadyUntil;

    /**
     * Bridging, it leans out over the edge, and only sneaking keeps it from
     * falling. Broken off in the middle of that, it has to get back first.
     */
    private void steadyItself() {
        BlockPos feet = PathFollower.feet(this);
        Terrain terrain = new Terrain(this);
        if (this.ledge != null || !this.onGround() || terrain.at(feet.getX(), feet.getY() - 1, feet.getZ()).floor()) {
            return;
        }
        for (int down = 2; down <= 4; down++) {
            if (terrain.at(feet.getX(), feet.getY() - down, feet.getZ()).floor()) {
                return; // no harm in that
            }
        }
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-1, -1, -1), feet.offset(1, -1, 1))) {
            if (terrain.at(pos.getX(), pos.getY(), pos.getZ()).floor() && (this.ledge == null
                || pos.distToCenterSqr(this.position()) < this.ledge.distToCenterSqr(this.position()))) {
                this.ledge = pos.immutable();
            }
        }
        this.steadyUntil = this.tickCount + 20;
    }

    /** True while it is getting back from an edge. */
    private boolean stepsBack() {
        if (this.ledge == null) {
            return false;
        }
        double x = this.ledge.getX() + 0.5 - this.getX();
        double z = this.ledge.getZ() + 0.5 - this.getZ();
        if (x * x + z * z < 0.06 || this.tickCount > this.steadyUntil || !this.onGround()) {
            this.ledge = null;
            this.actions.setSneaking(false);
            this.actions.setForward(0.0F);
            this.actions.setStrafing(0.0F);
            return false;
        }
        this.actions.setSneaking(true);
        this.actions.walk(x, z, false);
        return true;
    }

    /** Edges to the middle of the block it stands on; call it every tick. False once it is there. */
    public boolean edgeToCentre() {
        BlockPos feet = PathFollower.feet(this);
        double x = feet.getX() + 0.5 - this.getX();
        double z = feet.getZ() + 0.5 - this.getZ();
        if (x * x + z * z < 0.01) {
            return false;
        }
        this.actions.setSneaking(true);
        this.actions.walk(x, z, false);
        return true;
    }

    // ---- digging ------------------------------------------------------------------

    /**
     * One tick of mining this block, which has to be within reach, with the
     * best tool it has. Anything in front of the block goes first. Call it
     * until the block is gone. False when it is taking far longer than it
     * should, when what is in front shouldn't be mined, or when the block is
     * all that keeps it from a deadly fall.
     */
    public boolean dig(BlockPos pos) {
        this.digFront = pos.equals(this.digging) ? this.digFront : null;
        if (this.holdsItUp(pos)) {
            this.digging = null;
            this.actions.stop(ActionPack.Type.ATTACK);
            return false;
        }
        BlockState state = this.level().getBlockState(pos);
        float hardness = state.getDestroySpeed(this.level(), pos);
        if (!pos.equals(this.digging)) {
            this.digging = pos.immutable();
            this.digTicks = 0;
        }
        // Twice as long as it should take as things are, and then something is wrong: better to say so than to go on.
        double slower = this.isAfloat() && !this.onGround() ? Pathfinder.AFLOAT : this.isUnderWater() ? 5.0 : 1.0;
        if (hardness < 0.0F || ++this.digTicks > Math.min(MAX_DIG,
                40 + 2 * Kit.breakTicks(this, state, hardness) * slower)) {
            this.digging = null;
            this.actions.stop(ActionPack.Type.ATTACK);
            return false;
        }
        this.dugAt = this.tickCount;
        this.busyAt = this.tickCount;
        Vec3 aim = this.aimAt(pos);
        BlockPos front = this.lookingAt(aim);
        if (this.digFront != null && !front.equals(this.digFront) && this.level().getBlockState(this.digFront).isAir()) {
            this.digTicks = 0; // one out of the way
        }
        this.digFront = front;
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

    /** Whether taking this block turns piglins on it: gold and chests, with a grown one within 16 blocks, whether it sees it or not. */
    public boolean angersPiglins(BlockPos pos) {
        return this.level().getBlockState(pos).is(BlockTags.GUARDED_BY_PIGLINS)
            && !this.level().getEntitiesOfClass(Piglin.class, this.getBoundingBox().inflate(18.0), piglin -> piglin.isAlive() && piglin.isAdult() && piglin.getTarget() != this).isEmpty();
    }

    /** Whether it stands on this block with nothing good below it, as on a bridge. */
    public boolean holdsItUp(BlockPos pos) {
        AABB body = this.getBoundingBox();
        return pos.getY() < body.minY && pos.getY() + 2.0 > body.minY && body.intersects(pos.getX() - 0.1, body.minY,
                pos.getZ() - 0.1, pos.getX() + 1.1, body.maxY, pos.getZ() + 1.1)
            && new Footing(new Terrain(this)).deadly(pos.getX(), pos.getY() - 1, pos.getZ());
    }

    /** In water, or out of it for the top of a bob: treading water it is up in the air for a few ticks each time. */
    public boolean isAfloat() {
        return this.isInWater() || !this.onGround()
            && this.level().getFluidState(BlockPos.containing(this.getX(), this.getY() - 0.4, this.getZ())).is(FluidTags.WATER);
    }

    /** Throws this on the ground in front, and doesn't walk off with it again for a while. */
    public void throwOut(ItemStack stack) {
        ItemEntity thrown = this.drop(stack, false, true);
        this.thrownOut.values().removeIf(until -> until < this.tickCount);
        if (thrown != null) {
            this.thrownOut.put(thrown.getUUID(), this.tickCount + LEFT_ALONE);
        }
    }

    /** It wants these back after all. */
    public void takeBack(java.util.function.Predicate<ItemStack> what) {
        this.level().getEntitiesOfClass(ItemEntity.class, this.getBoundingBox().inflate(48.0), item -> what.test(item.getItem()))
            .forEach(item -> this.thrownOut.remove(item.getUUID()));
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

    /** Whether it could start on this block from here, with nothing to take out of the way first. */
    public boolean canHit(BlockPos pos) {
        return this.inReach(pos) && Goal.bare(this.level(), this.getEyePosition(), pos);
    }

    /** A real person, rather than any kind of bot. */
    static boolean isPerson(Entity entity) {
        return entity instanceof ServerPlayer && !(entity instanceof FakePlayer);
    }
}
