package com.hillysilly.hillysillymod.aiplayer;

import com.hillysilly.hillysillymod.AiOnly;
import com.hillysilly.hillysillymod.Config;
import com.hillysilly.hillysillymod.aiplayer.claude.ClaudeSession;
import com.hillysilly.hillysillymod.aiplayer.claude.McpServer;
import com.hillysilly.hillysillymod.aiplayer.task.ExploreTask;
import com.hillysilly.hillysillymod.aiplayer.task.Task;
import com.mojang.logging.LogUtils;
import net.minecraft.world.level.Level;
import net.minecraft.resources.ResourceKey;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * One AI player, apart from its body: its memory, and the two Claude Code
 * sessions that run it.
 *
 * <ul>
 *   <li>The <b>strategist</b> (Sonnet) thinks rarely: when given something to
 *       do, when asked, when something big happens, and every couple of
 *       minutes. It keeps the goals and the plan, and writes scripts.</li>
 *   <li>The <b>operator</b> (Haiku) gets a world update every five seconds, or
 *       at once when a task ends, and gives the body its orders.</li>
 * </ul>
 *
 * <p>Neither is ever waited for. A model still thinking when the next update
 * is due simply doesn't get that one; the body carries on with its task and
 * its reflexes, and events are kept for the next. Once every goal is done
 * both rest until something happens. Conversations are ended and

 * started fresh after so many turns, because every turn sends all of the ones
 * before it; nothing is lost, since what matters is in {@link AiMemory}.
 *
 * <p>Everything here runs on the server thread.
 */
public final class AiAgent implements ClaudeSession.Listener {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int RESPAWN_TICKS = 100;
    /** Soonest it is told again that something is going wrong. */
    private static final int SNAG_TICKS = 200;
    /** How long an order that failed is not worth giving again in the same place. */
    private static final int FAILED_TICKS = 600;
    /** Soonest an update follows the last when something has just happened. */
    private static final int EAGER_TICKS = 20;
    private static final int STRATEGIST_GAP_TICKS = 200;
    /** Turns before a conversation is started fresh. */
    private static final int OPERATOR_TURNS = 60;
    private static final int STRATEGIST_TURNS = 20;
    /** Longest a turn may take before it is given up on. */
    private static final long OPERATOR_LIMIT = 60_000L;
    private static final long STRATEGIST_LIMIT = 240_000L;
    private static final int MAX_EVENTS = 24;
    private static final int MAX_TROUBLES = 3;
    private static final int TROUBLE_TICKS = 200;
    private static final int MAX_SAID = 240;

    /** One of the two models, and what it still has to be told. */
    /** Updates in a row spent idle before it is told off, and before its conversation is started fresh. */
    private static final int NUDGE = 3;
    private static final int ASLEEP = 9;
    private int idleUpdates;

    private static final class Mind {
        final AiTools.Role role;
        final List<String> events = new ArrayList<>();
        @Nullable ClaudeSession session;
        @Nullable String token;
        int toldRevision;
        /** The last line of chat it knows of. */
        int toldChat;
        int lastSent = Integer.MIN_VALUE / 2;
        boolean eager;
        /** Whether to show it the map next time: a search has come up empty, and it has to think of somewhere else. */
        boolean wantsMap;
        int turns;
        double cost;
        long lastMillis;

        Mind(AiTools.Role role) {
            this.role = role;
        }

        void event(String event) {
            if (this.events.size() >= MAX_EVENTS) {
                this.events.removeFirst();
            }
            this.events.add(event);
        }

        String label() {
            return this.role.name().toLowerCase(Locale.ROOT);
        }
    }

    private final MinecraftServer server;
    private final McpServer mcp;
    private final String name;
    private final AiMemory memory;
    private final Places places;
    private final Searched searched;
    private final Halls halls;
    private final Clock clock = new Clock();
    private final EndFrames frames;
    private final Mind strategist = new Mind(AiTools.Role.STRATEGIST);
    private final Mind operator = new Mind(AiTools.Role.OPERATOR);

    private ServerLevel homeLevel;
    private Vec3 home;
    private @Nullable AiPlayer body;
    private int respawnAt = -1;
    /** The body that died, until there is a new one. */
    private @Nullable AiPlayer fallen;


    /** Whether Claude is running it. Off until it has been given something to do. */
    private boolean thinking;
    /** Whether Claude answers when talked to although it isn't thinking: since somebody did, until told to be quiet. */
    private boolean talking;
    /** Whether somebody is waiting for an answer. */
    private boolean spokenTo;
    /** Told not to think, or in trouble: then talking to it does nothing. */
    private boolean silenced;
    private Quarrels quarrels = Quarrels.PROVOKED;
    private @Nullable ServerPlayer lastKill;
    private int troubles;
    private int waitUntil;
    private final Map<String, Float> damage = new TreeMap<>();
    /** The people who hit it, by name, and when they last did. Dying doesn't wipe that out. */
    private final Map<String, Integer> grudges = new TreeMap<>();
    /** Whether home is beside a bed, and lasts only as long as the bed does. */
    private boolean bed;
    /** Whether they get a map at all: {@code -Dhillysillymod.aiMaps=false} is for comparing. */
    private static final boolean MAPS = !"false".equals(System.getProperty("hillysillymod.aiMaps"));
    /** Wide enough to take in a square with one fortress in it. */
    static final int MAP_ZOOM = 2;
    private static final int LEFT_NEAR = 130;
    /** From this near it sees whether any of it is still there. */
    private static final double LEFT_SEEN = 6.0;
    private static final int LEFT_LASTS = 6000;
    private final BlackBox box = new BlackBox(this);
    private final Experience experience = new Experience(this);
    private String toldRecord = "";
    private final TalkLog talk = new TalkLog(this);
    private final Sight sight = new Sight();
    private final Furnaces furnaces = new Furnaces();
    private final Drops drops = new Drops();
    private final Explored explored = new Explored();
    private final Trail trail;
    /** The order that last failed, when and where. */
    private @Nullable Task failed;
    private int failedAt;
    private BlockPos failedPos = BlockPos.ZERO;
    private int snaggedAt = Integer.MIN_VALUE / 2;
    private final Conversation conversation = new Conversation(this);

    /** How long somebody who hit it stays fair game. */
    private static final int GRUDGE_TICKS = 12000;
    /** A blow this long after the last one is another attack. */
    private static final int BOUT_TICKS = 200;

    /** Which real players it may attack. Whoever attacks it is always fair game. */
    enum Quarrels {
        /** Nobody else. */
        NEVER,
        /** And whoever it has made an enemy of, over something said or done. */
        PROVOKED,
        ANYONE
    }

    AiAgent(MinecraftServer server, McpServer mcp, String name, ServerLevel level, Vec3 pos, float yRot) {
        this.server = server;
        this.mcp = mcp;
        this.name = name;
        this.homeLevel = level;
        this.home = pos;
        this.bed = bed;
        this.memory = new AiMemory(server.getWorldPath(LevelResource.ROOT).resolve("aiplayer")
            .resolve(name.toLowerCase(Locale.ROOT) + ".json"));
        this.places = new Places(this.memory);
        this.searched = new Searched(this.memory);
        this.trail = new Trail(this.memory);
        this.halls = new Halls(this.memory);
        this.frames = new EndFrames(this.memory);
        this.body = AiPlayer.spawn(server, this, level, pos, yRot);
        this.recallHome();
    }


    public String name() {
        return this.name;
    }

    public AiMemory memory() {
        return this.memory;
    }

    MinecraftServer server() {
        return this.server;
    }

    BlackBox box() {
        return this.box;
    }

    EndFrames frames() {
        return this.frames;
    }

    Clock clock() {
        return this.clock;
    }

    Halls halls() {
        return this.halls;
    }

    Searched searched() {
        return this.searched;
    }

    public Places places() {
        return this.places;
    }

    public Furnaces furnaces() {
        return this.furnaces;
    }

    Drops drops() {
        return this.drops;
    }

    public Trail trail() {
        return this.trail;
    }

    Explored explored() {
        return this.explored;
    }

    public Sight sight() {
        return this.sight;
    }

    TalkLog talk() {
        return this.talk;
    }

    /** Its player, or null between a death and the respawn. */
    @Nullable AiPlayer body() {
        return this.body;
    }

    // ---- orders from its owner -----------------------------------------------

    /** @param from null for the server's own console */
    void setMission(@Nullable ServerPlayer from, String mission) {
        this.ownedBy(from);
        this.box.note("new mission", mission);
        this.talk.game("new mission: " + mission);
        this.memory.setMission(mission);
        this.think(true);
        this.askStrategist("Your owner has given you something new to do: " + mission);
        this.operator.event("Your owner has given you something new to do; a plan is on its way.");
    }

    void tell(@Nullable ServerPlayer from, String who, String message) {
        this.ownedBy(from);
        this.box.note(who + " tells it", message);
        this.talk.game(who + " tells it: " + message);
        this.askStrategist("Your owner, " + who + ", tells you: " + message
            + " (The operator heard it too and does the answering.)");
        this.operator.event("Your owner, " + who + ", tells you, and means it: " + message);
        this.operator.eager = true;
    }

    /** Whoever gives it orders with the command is its owner, so that it knows them in chat. */
    private void ownedBy(@Nullable ServerPlayer from) {
        if (from != null && !from.getGameProfile().name().equals(this.memory.owner())) {
            this.memory.setOwner(from.getGameProfile().name());
        }
    }

    /**
     * Something a player said in chat. Unlike a mission or {@link #tell} it is
     * only talk: what comes of it is up to the operator.
     *
     * @param others the names of the other AI players
     */
    void heard(ServerPlayer who, String message, List<String> others) {
        Conversation.Meant meant = this.conversation.heard(who, message, others);
        this.box.note(who.getGameProfile().name() + " in chat", message);
        this.talk.game(who.getGameProfile().name() + " says in chat"
            + (meant == Conversation.Meant.OVERHEARD ? " (overheard)" : "") + ": " + message);
        if (meant != Conversation.Meant.OVERHEARD) {
            this.operator.eager = true;
            this.spokenTo = true;
            this.talking |= !this.silenced;
        }
    }

    void think(boolean on) {
        this.thinking = on;
        this.silenced = !on;
        this.talking = false;
        this.troubles = 0;
        this.waitUntil = 0;
        if (on) {
            this.strategist.eager = !this.memory.planned();
        } else {
            this.forget(this.strategist);
            this.forget(this.operator);
        }
    }

    /** What the strategist is told of its earlier games. */
    String record() {
        return prompt("experience") + "\n" + this.experience.describe();
    }

    boolean thinking() {
        return this.thinking;
    }

    void setQuarrels(Quarrels quarrels) {
        this.quarrels = quarrels;
    }

    Quarrels quarrels() {
        return this.quarrels;
    }

    /** Real people are off limits unless allowed, unless they started it, or unless it has fallen out with them. */
    public boolean mayFight(LivingEntity target) {
        return !AiPlayer.isPerson(target) || !(target instanceof Player player) || this.quarrels == Quarrels.ANYONE
            || this.body != null && this.body.attackedBy(player) || this.bearsGrudge(player)
            || this.quarrels == Quarrels.PROVOKED
                && this.memory.feeling(player.getGameProfile().name()) == AiMemory.Feeling.ENEMY;
    }

    private boolean bearsGrudge(Player player) {
        Integer at = this.grudges.get(player.getGameProfile().name());
        return at != null && this.server.getTickCount() - at < GRUDGE_TICKS;
    }

    /** What it thinks of a player from now on. Null, or why not. */
    @Nullable String feel(ServerPlayer who, AiMemory.Feeling feeling, String why) {
        String name = who.getGameProfile().name();
        if (feeling == AiMemory.Feeling.ENEMY && !this.conversation.heardLately()
            && (this.body == null || !this.body.attackedBy(who)) && !this.bearsGrudge(who)) {
            return "nobody has said or done anything to you lately";
        }
        String problem = this.memory.feel(name, feeling, why);
        if (problem == null && feeling != AiMemory.Feeling.ENEMY && this.body != null) {
            this.body.forgive(who);
        }
        if (problem == null && feeling != AiMemory.Feeling.ENEMY) {
            this.grudges.remove(name);
        }
        return problem;
    }

    /** Whether this very body of a player died by its hand. */
    public boolean killed(Player player) {
        return player == this.lastKill;
    }

    /** It killed a player. That settles a quarrel, or it would be waiting for them by their bed. */
    void hasKilled(ServerPlayer player) {
        this.lastKill = player;
        String name = player.getGameProfile().name();
        this.grudges.remove(name);
        if (this.memory.feeling(name) == AiMemory.Feeling.ENEMY) {
            this.memory.feel(name, AiMemory.Feeling.WARY, "you had a quarrel and killed them, which settled it");
            this.event("You killed " + name + ". That settles it, unless they start again");
        }
    }

    /** From a script. */
    public void say(String text) {
        this.say(AiTools.Role.OPERATOR, text);
    }

    void say(AiTools.Role by, String text) {
        this.conversation.said(by, text);
        String line = text.strip().replaceAll("\\s+", " ");
        if (line.length() > MAX_SAID) {
            line = line.substring(0, MAX_SAID);
        }
        this.server.getPlayerList().broadcastSystemMessage(Component.literal("<")
            .append(Component.literal(this.name).withStyle(ChatFormatting.GREEN))
            .append(Component.literal("> " + line)), false);
    }

    // ---- what happens to its body --------------------------------------------

    /** Where it comes back after dying. */
    void setHome(ServerLevel level, Vec3 pos, boolean bed) {
        this.homeLevel = level;
        this.home = pos;
        this.memory.setHome(new AiMemory.Home(level.dimension().identifier().toString(), pos.x, pos.y, pos.z, bed));
    }

    /** The home it had before the server was last stopped; without one, where it is now. */
    private void recallHome() {
        AiMemory.Home saved = this.memory.home();
        if (saved == null) {
            this.setHome(this.homeLevel, this.home, false);
            return;
        }
        for (ServerLevel level : this.server.getAllLevels()) {
            if (level.dimension().identifier().toString().equals(saved.dimension())) {
                this.homeLevel = level;
                this.home = new Vec3(saved.x(), saved.y(), saved.z());
                this.bed = saved.bed();
            }
        }
    }

    /** Coming back inside rock or under water would only mean dying again, over and over. */
    private void checkHome() {
        BlockPos feet = BlockPos.containing(this.home);
        this.homeLevel.getChunk(feet);
        if (this.bed && BlockPos.betweenClosedStream(feet.offset(-5, -3, -5), feet.offset(5, 3, 5))
                .noneMatch(pos -> this.homeLevel.getBlockState(pos).is(BlockTags.BEDS))) {
            this.goHomeToSpawn(); // as for anyone whose bed is gone
            return;
        }
        // Down to the ground, or it starts its new life with a fall.
        int drop = 0;
        while (feet.getY() > this.homeLevel.getMinY() && this.homeLevel.getBlockState(feet.below()).isAir()) {
            feet = feet.below();
            drop++;
        }
        if (drop > 1 && feet.getY() > this.homeLevel.getMinY()) {
            this.setHome(this.homeLevel, Vec3.atBottomCenterOf(feet), this.bed);
        }

        for (BlockPos pos : List.of(feet, feet.above())) {
            if (!this.homeLevel.getFluidState(pos).isEmpty()
                || this.homeLevel.getBlockState(pos).isSuffocating(this.homeLevel, pos)) {
                this.goHomeToSpawn();
                return;
            }
        }
    }

    private void goHomeToSpawn() {
        ServerLevel level = this.server.overworld();
        BlockPos spawn = this.server.getRespawnData().pos();
        level.getChunk(spawn);
        this.setHome(level, Vec3.atBottomCenterOf(
            level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, spawn)), false);
    }

    void event(String event) {
        LOGGER.debug("{}: {}", this.name, event);
        this.box.note("event", event);
        this.operator.event(event);
    }

    void taskOver(Task task, boolean done) {
        this.box.note(done ? "task finished" : "task FAILED", task.describe() + ": " + task.result());
        this.talk.game((done ? "finished " : "FAILED ") + task.describe() + ": " + task.result());
        LOGGER.info("{}: {} {}: {}", this.name, done ? "finished" : "FAILED", task.describe(), task.result());
        this.operator.event((done ? "Finished: " : "FAILED: ") + task.describe() + ": " + task.result());
        // A failure can't wait: what is queued after it mostly counted on it.
        if (!done || this.body != null && this.body.idle()) {
            this.operator.eager = true;
        }
        if (!done && MAPS && task instanceof ExploreTask) {
            this.operator.wantsMap = true;
            this.strategist.wantsMap = true;
        }
        if (!done && this.body != null) {
            this.failed = task;
            this.failedAt = this.server.getTickCount();
            this.failedPos = this.body.blockPosition();
        }
    }

    /** A new plan is reason enough to drop what it was doing, for the first orders after it. */
    void planned() {
        this.plannedAt = this.server.getTickCount();
    }

    boolean freshPlan() {
        return this.server.getTickCount() - this.plannedAt < 400;
    }

    private int plannedAt = -1000;

    /** Whether this very order failed a moment ago, about here, so that giving it again would do the same. */
    boolean justFailed(@Nullable Task task) {
        return task != null && task == this.failed && this.server.getTickCount() - this.failedAt < FAILED_TICKS
            && this.body != null && this.body.blockPosition().closerThan(this.failedPos, 6.0);
    }

    /**
     * Something it tried went wrong twice. It goes on trying other ways, but
     * the operator hears of it now instead of when it has given up.
     */
    public void snag(String what) {
        int now = this.server.getTickCount();
        if (now - this.snaggedAt < SNAG_TICKS || this.body == null || this.body.idle()) {
            return;
        }
        this.snaggedAt = now;
        this.talk.game("having trouble: " + what);
        this.event("HAVING TROUBLE with " + this.body.doing() + ": " + what + ". You are still trying other ways; if you "
            + "know better, give another order now");
        this.operator.eager = true;
    }

    void hurt(@Nullable Entity by, DamageSource source, float amount) {
        String from = by == null ? source.getMsgId() : by.getDisplayName().getString();
        this.damage.merge(from, amount, Float::sum);
        if (by instanceof ServerPlayer player && AiPlayer.isPerson(player)) {
            String name = player.getGameProfile().name();
            int now = this.server.getTickCount();
            Integer last = this.grudges.put(name, now);
            if (last == null || now - last > BOUT_TICKS) {
                this.memory.wronged(name, false);
            }
        }
        this.box.note("hurt", String.format(Locale.ROOT, "%.1f by %s (%s)", amount, from, source.getMsgId()));
    }

    /** @param left what it carried that is worth going back for; @param gone whether that is lost for good */
    void died(String how, BlockPos where, String left, boolean gone, @Nullable LivingEntity killer) {
        LOGGER.info("{} died: {}", this.name, how);
        this.box.save(how, null, "");
        this.experience.died();
        this.talk.game("DIED: " + how);
        this.fallen = this.body;
        this.body = null;
        this.respawnAt = this.server.getTickCount() + RESPAWN_TICKS;
        this.damage.clear();
        this.checkHome();
        String who = "";
        if (killer instanceof ServerPlayer player && AiPlayer.isPerson(player)) {
            String name = player.getGameProfile().name();
            this.grudges.put(name, this.server.getTickCount());
            this.memory.wronged(name, true);
            who = ". You may attack " + name + " for that";
        }
        String event = "YOU DIED at " + where.toShortString() + ": " + how + who
            + ". You are back at " + BlockPos.containing(this.home).toShortString() + ". "
            + (gone ? "What you carried is gone for good." : left.isEmpty() ? "You carried nothing worth going back for."
                : this.noteLeft(where, left));
        this.operator.event(event);
        this.askStrategist(event);
    }

    /** Items only age in chunks near a player, so what it left far away is still there an hour later. */
    private String noteLeft(BlockPos died, String left) {
        ServerLevel level = this.fallen.level();
        BlockPos where = died; // or the ground below: off a tower the one is a long way from the other
        while (where.getY() > level.getMinY() && level.isLoaded(where)
            && level.getBlockState(where.below()).getCollisionShape(level, where.below()).isEmpty()) {
            where = where.below();
        }
        if (where.getY() <= level.getMinY()) {
            where = died;
        }
        boolean near = level == this.homeLevel && where.closerToCenterThan(this.home, 8 * 16);
        String key = "dropped at " + where.toShortString();
        String text = left + "; in " + level.dimension().identifier().getPath() + ", dropped there when you died at day time "
            + Math.floorMod(level.getDefaultClockTime(), 24000L) + ". Clear this note once you have been.";
        this.memory.note(key, text);
        this.memory.leave(new AiMemory.Left(level.dimension().identifier().toString(), where, key, left));
        return "Left lying there: " + left + ". It rots away after five minutes, but only minutes in which you are within "
            + "130 blocks of it" + (near ? ", which you are now, so be quick, if you can get it without dying again."
            : ": you are further away than that, so there is no hurry. Get what you need to make it there alive first, "
                + "then fetch it; that is quicker than making it all again. It is in the notes.");
    }

    /** They age only while it is about, as they do in the world, so it can tell when they are gone. */
    private void ageLeft() {
        for (AiMemory.Left left : List.copyOf(this.memory.left())) {
            if (this.server.getTickCount() % 20 == 0 && this.cleared(left)) {
                this.memory.forget(left);
                this.memory.note(left.key, "");
                this.event("Nothing worth having is left at " + left.pos().toShortString()
                    + ", where you died: you have it back, or it is gone. No need to go there again");
                continue;
            }
            if (this.body.level().dimension().identifier().toString().equals(left.dimension)
                && left.pos().closerToCenterThan(this.body.position(), LEFT_NEAR) && this.memory.age(left) >= LEFT_LASTS) {
                this.memory.forget(left);
                this.memory.note(left.key, "");
                String event = "What you left at " + left.pos().toShortString() + " when you died there (" + left.what
                    + ") has rotted away by now, if you did not pick it up. Do not go back for it";
                this.event(event);
                this.askStrategist(event);
            }
        }
    }

    /** Standing where it died, it can see that none of it is there any more. */
    private boolean cleared(AiMemory.Left left) {
        return this.body.level().dimension().identifier().toString().equals(left.dimension)
            && left.pos().closerToCenterThan(this.body.position(), LEFT_SEEN)
            && this.body.level().getEntitiesOfClass(ItemEntity.class, new AABB(left.pos()).inflate(2.0 * LEFT_SEEN),
                item -> Kit.isGood(item.getItem())).isEmpty();
    }

    /** What still lies where it died, for the update. */
    String leftBehind() {
        return String.join("; ", this.memory.left().stream().map(left -> left.what + " at " + left.pos().toShortString() + " in "
            + left.dimension.substring(left.dimension.indexOf(':') + 1) + " (" + (LEFT_LASTS - left.age) / 20 + " s left to pick it up once you are within " + LEFT_NEAR
            + " blocks of it; until then that time stands still)").toList());
    }

    /** Wakes the strategist, with something to think about. */
    void askStrategist(String why) {
        this.strategist.event(why);
        this.strategist.eager = true;
    }

    // ---- every tick ------------------------------------------------------------

    /** False once its player has left for good (kicked, say), and it should be forgotten. */
    boolean tick() {
        this.box.tick();
        this.experience.tick();
        int now = this.server.getTickCount();
        if (this.body == null) {
            if (now >= this.respawnAt) {
                AiPlayer fresh = AiPlayer.spawn(this.server, this, this.homeLevel, this.home, 0.0F);
                if (this.fallen != null) {
                    fresh.fightLike(this.fallen);
                }
                this.fallen = null;
                this.body = fresh;
                this.operator.eager = true;
            }
            return true;
        }
        if (this.body.isAlive() && this.server.getPlayerList().getPlayer(this.body.getUUID()) != this.body) {
            this.shutDown();
            return false;
        }
        if (this.body.isAlive()) {
            this.ageLeft();
        }
        if (!this.thinking && !this.talking || now < this.waitUntil || !this.watched()) {
            return true;
        }
        if (!this.thinking) {
            // Only talking: it answers, and does what it agreed to, but the goals rest.
            this.consider(this.operator, now, Config.aiUpdateSeconds * 20, EAGER_TICKS, OPERATOR_TURNS,
                OPERATOR_LIMIT);
            return true;
        }
        this.consider(this.strategist, now, Config.aiStrategistSeconds * 20, STRATEGIST_GAP_TICKS,
            STRATEGIST_TURNS, STRATEGIST_LIMIT);
        // Until there is a plan, the operator has nothing to go on, but it can talk.
        if (this.memory.planned() || this.spokenTo) {
            this.consider(this.operator, now, Config.aiUpdateSeconds * 20, EAGER_TICKS, OPERATOR_TURNS,
                OPERATOR_LIMIT);
        }
        return true;
    }

    /** With nobody there to see it, thinking would only use up the owner's Claude limits. */
    private boolean watched() {
        return !Config.aiNeedsPlayer
            || this.server.getPlayerList().getPlayers().stream().anyMatch(AiPlayer::isPerson);
    }

    private void consider(Mind mind, int now, int every, int soonest, int maxTurns, long limit) {
        if (mind.session != null && mind.session.busy()) {
            if (mind.session.busyMillis() > limit) {
                this.trouble(mind, "the " + mind.label() + " took more than " + limit / 1000 + " seconds");
            }
            return;
        }
        // Nothing left to do: only wake for something new.
        if ((!this.thinking || this.memory.finished()) && !mind.eager) {
            return;
        }
        int since = now - mind.lastSent;
        if (since < (mind.eager ? Math.min(soonest, every) : every)) {
            return;
        }
        if (mind == this.operator) {
            this.idleUpdates = this.thinking && this.body.idle() && this.memory.planned() ? this.idleUpdates + 1 : 0;
        }
        // One that has got into the way of answering "ok" to everything goes on doing so, unless it starts anew.
        boolean asleep = mind == this.operator && this.idleUpdates > 0 && this.idleUpdates % ASLEEP == 0;
        if (mind.session != null && (mind.session.turns() >= maxTurns || asleep)) {
            this.forget(mind);
        }
        boolean fresh = mind.session == null;
        if (fresh && !this.start(mind)) {
            return;
        }
        String message = this.message(mind, fresh);
        mind.events.clear();
        mind.eager = false;
        mind.lastSent = now;
        mind.toldRevision = this.memory.revision();
        mind.toldChat = this.conversation.last();
        this.spokenTo &= mind != this.operator;
        this.box.told(mind.label(), message);
        if (mind.wantsMap) {
            mind.wantsMap = false;
            mind.session.send(message, Explored.legend(MAP_ZOOM), ViewCheck.png(this.explored.picture(this.body, MAP_ZOOM)));
        } else {
            mind.session.send(message, "", null);
        }
    }

    private String message(Mind mind, boolean fresh) {
        StringBuilder out = new StringBuilder();
        if (fresh || mind.toldRevision != this.memory.revision()) {
            out.append(this.memory.describe()).append("\n\n");
        }
        if (mind.role == AiTools.Role.OPERATOR && !this.damage.isEmpty()) {
            List<String> hits = new ArrayList<>();
            this.damage.forEach((by, amount) -> hits.add(String.format(Locale.ROOT, "%.1f from %s", amount, by)));
            mind.event("Took damage: " + String.join(", ", hits));
            this.damage.clear();
        }
        if (!mind.events.isEmpty()) {
            out.append("Since last time:\n");
            mind.events.forEach(event -> out.append("- ").append(event).append('\n'));
        }
        out.append(this.conversation.tell(mind.role, mind.toldChat, fresh));
        out.append(WorldUpdate.of(this.body));
        if (mind.role == AiTools.Role.STRATEGIST) {
            if (fresh) {
                String page = this.memory.scratchpad();
                out.append(prompt("experience")).append('\n');
                out.append("Your scratchpad: ").append(page.isBlank() ? "empty" : "\n" + page).append('\n');
            }
            String record = this.experience.describe();
            if (fresh || !record.equals(this.toldRecord)) {
                this.toldRecord = record;
                out.append(record);
            }
        }
        if (mind.role == AiTools.Role.OPERATOR && this.idleUpdates >= NUDGE) {
            out.append("YOU HAVE STOOD IDLE FOR ").append(this.idleUpdates).append(" UPDATES, with a plan that is not done. \"ok\" is "
                + "no answer to that. Give the order for its next step now; if none of it can be done, ask_strategist, and say why.\n");
        }
        if (fresh && mind.role == AiTools.Role.OPERATOR) {
            out.append("Tactics: ").append(AiTools.describeTactics(this.body)).append('\n');
        }
        return out.toString();
    }

    // ---- the sessions ------------------------------------------------------------

    private boolean start(Mind mind) {
        boolean strategist = mind.role == AiTools.Role.STRATEGIST;
        mind.token = this.mcp.open(new AiTools(this, mind.role));
        ClaudeSession session = new ClaudeSession(new ClaudeSession.Settings(this.name + "'s " + mind.label(),
            strategist ? Config.aiStrategistModel : Config.aiOperatorModel, strategist ? "medium" : "low",
            prompt(mind.label()).replace("{world}", prompt(AiOnly.ON ? "world-vanilla" : "world-modded").strip())
                .replace("{mod}", AiOnly.ON ? "no mods that change the game" : "with the Hillysilly mod: new ores, sea "
                    + "monsters, a Deep Sea dimension, stronger mobs the further you go from 0,0")
                .replace("{name}", this.name), this.mcp.url(), mind.token, Config.aiClaudePath, strategist),
            this.server.getServerDirectory().resolve("aiplayer-sessions")
                .resolve(this.name.toLowerCase(Locale.ROOT) + "-" + mind.label()).toAbsolutePath(),
            this, this.server);
        try {
            session.start();
        } catch (IOException e) {
            this.trouble(mind, e.getMessage());
            return false;
        }
        mind.session = session;
        return true;
    }

    private static String prompt(String role) {
        String path = "/hillysilly_aiplayer/" + role + ".md";
        try (InputStream in = AiAgent.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IOException(path + " is missing from the mod");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Ends the conversation. What it hadn't been told yet is kept for the next one. */
    private void forget(Mind mind) {
        if (mind.session != null) {
            mind.session.close();
            mind.session = null;
        }
        if (mind.token != null) {
            this.mcp.close(mind.token);
            mind.token = null;
        }
    }

    private @Nullable Mind mindOf(ClaudeSession session) {
        return session == this.operator.session ? this.operator
            : session == this.strategist.session ? this.strategist : null;
    }

    @Override
    public void turnOver(ClaudeSession session, ClaudeSession.Turn turn) {
        Mind mind = this.mindOf(session);
        if (mind == null) {
            return;
        }
        mind.turns++;
        mind.cost += turn.cost();
        mind.lastMillis = turn.millis();
        LOGGER.info("{}'s {} took {} ms: {}", this.name, mind.label(), turn.millis(), turn.text().strip());
        this.talk.said(mind.role, turn.text());
        this.box.note(mind.label() + " is done, after " + turn.millis() + " ms", turn.text());
        if (turn.error()) {
            this.trouble(mind, turn.text());
        } else {
            this.troubles = 0;
        }
    }

    @Override
    public void thought(ClaudeSession session, String text) {
        Mind mind = this.mindOf(session);
        if (mind != null) {
            this.talk.thought(mind.role, text);
        }
    }

    @Override
    public void ended(ClaudeSession session, String why) {
        Mind mind = this.mindOf(session);
        if (mind != null) {
            this.trouble(mind, why);
        }
    }

    /** Tries again in a while, and after a few times running gives up and says so. */
    private void trouble(Mind mind, String what) {
        LOGGER.warn("Trouble with {}'s {}: {}", this.name, mind.label(), what);
        this.forget(mind);
        mind.eager = true;
        this.waitUntil = this.server.getTickCount() + TROUBLE_TICKS;
        if (++this.troubles >= MAX_TROUBLES) {
            this.think(false);
            if (this.body != null) {
                this.body.stopTasks();
            }
            this.server.getPlayerList().broadcastSystemMessage(Component.literal(this.name
                + " has stopped thinking: " + what + " (/aiplayer think " + this.name + " true to try again)")
                .withStyle(ChatFormatting.RED), false);
        }
    }

    // ---- the end -------------------------------------------------------------------

    /** Ends both conversations; its player is somebody else's business. */
    void shutDown() {
        this.box.close();
        this.experience.close();
        this.thinking = false;
        this.forget(this.strategist);
        this.forget(this.operator);
    }

    void remove() {
        this.shutDown();
        if (this.body != null) {
            this.body.stopTasks();
            this.body.leave(Component.literal("Removed with /aiplayer remove"), false);
        }
    }

    // ---- for /aiplayer status ---------------------------------------------------------

    String status() {
        return this.name + (this.thinking ? " is thinking"
                : this.talking ? " is only talking, not working on its goals" : " is not thinking")
            + (this.thinking && !this.watched() ? " (paused: no real player is online)" : "")
            + switch (this.quarrels) {
                case ANYONE -> ", may attack any player";
                case PROVOKED -> "";
                case NEVER -> ", may only attack players who attack it";
            } + "\n"
            + (this.body == null ? "Dead, back in a moment" : "Doing: " + this.body.doing() + "\nTactics: "
                + AiTools.describeTactics(this.body)) + "\n"
            + this.memory.describe() + "\n"
            + usage(this.strategist) + "\n" + usage(this.operator) + "\n"
            + "What they think and say: " + this.talk.file();
    }

    private static String usage(Mind mind) {
        return String.format(Locale.ROOT, "The %s has had %d turns, the last taking %.1f s; at API prices, $%.4f",
            mind.label(), mind.turns, mind.lastMillis / 1000.0, mind.cost);
    }
}
