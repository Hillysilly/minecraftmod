package com.hillysilly.hillysillymod.aiplayer;

import com.hillysilly.hillysillymod.AiOnly;
import com.hillysilly.hillysillymod.Config;
import com.hillysilly.hillysillymod.aiplayer.claude.ClaudeSession;
import com.hillysilly.hillysillymod.aiplayer.claude.McpServer;
import com.hillysilly.hillysillymod.aiplayer.task.Task;
import com.mojang.logging.LogUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.levelgen.Heightmap;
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
    private static final class Mind {
        final AiTools.Role role;
        final List<String> events = new ArrayList<>();
        @Nullable ClaudeSession session;
        @Nullable String token;
        int toldRevision;
        int lastSent = Integer.MIN_VALUE / 2;
        boolean eager;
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
    /** Whether it may attack real players who haven't attacked it. */
    private boolean pvp;
    private int troubles;
    private int waitUntil;
    private final Map<String, Float> damage = new TreeMap<>();
    /** Whether home is beside a bed, and lasts only as long as the bed does. */
    private boolean bed;
    private final BlackBox box = new BlackBox(this);
    private final TalkLog talk = new TalkLog(this);

    AiAgent(MinecraftServer server, McpServer mcp, String name, ServerLevel level, Vec3 pos, float yRot) {
        this.server = server;
        this.mcp = mcp;
        this.name = name;
        this.homeLevel = level;
        this.home = pos;
        this.bed = bed;
        this.memory = new AiMemory(server.getWorldPath(LevelResource.ROOT).resolve("aiplayer")
            .resolve(name.toLowerCase(Locale.ROOT) + ".json"));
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

    TalkLog talk() {
        return this.talk;
    }

    /** Its player, or null between a death and the respawn. */
    @Nullable AiPlayer body() {
        return this.body;
    }

    // ---- orders from its owner -----------------------------------------------

    void setMission(String mission) {
        this.box.note("new mission", mission);
        this.talk.game("new mission: " + mission);
        this.memory.setMission(mission);
        this.think(true);
        this.askStrategist("Your owner has given you something new to do: " + mission);
        this.operator.event("Your owner has given you something new to do; a plan is on its way.");
    }

    void tell(String who, String message) {
        this.box.note(who + " tells it", message);
        this.talk.game(who + " tells it: " + message);
        this.askStrategist(who + " tells you: " + message + " (The operator heard it too and does the answering.)");

        this.operator.event(who + " says to you: " + message);
        this.operator.eager = true;
    }

    /** Something said in chat with its name in it. */
    void heard(String who, String message) {
        this.box.note(who + " in chat", message);
        this.talk.game(who + " says in chat: " + message);
        this.operator.event(who + " said in chat: " + message);
        this.operator.eager = true;
    }

    void think(boolean on) {
        this.thinking = on;
        this.troubles = 0;
        this.waitUntil = 0;
        if (on) {
            this.strategist.eager = !this.memory.planned();
        } else {
            this.forget(this.strategist);
            this.forget(this.operator);
        }
    }

    boolean thinking() {
        return this.thinking;
    }

    void setPvp(boolean pvp) {
        this.pvp = pvp;
    }

    /** Real people are off limits unless allowed, or unless they started it. */
    public boolean mayFight(LivingEntity target) {
        return !AiPlayer.isPerson(target) || this.pvp
            || this.body != null && target instanceof Player player && this.body.attackedBy(player);
    }

    public void say(String text) {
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
        if (this.body != null && this.body.idle()) {
            this.operator.eager = true;
        }
    }

    void hurt(@Nullable Entity by, DamageSource source, float amount) {
        String from = by == null ? source.getMsgId() : by.getDisplayName().getString();
        this.damage.merge(from, amount, Float::sum);
        this.box.note("hurt", String.format(Locale.ROOT, "%.1f by %s (%s)", amount, from, source.getMsgId()));
    }

    /** @param left what it carried that is worth going back for; @param gone whether that is lost for good */
    void died(String how, BlockPos where, String left, boolean gone) {
        LOGGER.info("{} died: {}", this.name, how);
        this.box.save(how, null, "");
        this.talk.game("DIED: " + how);
        this.fallen = this.body;
        this.body = null;
        this.respawnAt = this.server.getTickCount() + RESPAWN_TICKS;
        this.damage.clear();
        this.checkHome();
        String event = "YOU DIED at " + where.toShortString() + ": " + how
            + ". You are back at " + BlockPos.containing(this.home).toShortString() + ". "
            + (gone ? "What you carried is gone for good." : left.isEmpty() ? "You carried nothing worth going back for."
                : this.noteLeft(where, left));
        this.operator.event(event);
        this.askStrategist(event);
    }

    /** Items only age in chunks near a player, so what it left far away is still there an hour later. */
    private String noteLeft(BlockPos where, String left) {
        ServerLevel level = this.fallen.level();
        boolean near = level == this.homeLevel && where.closerToCenterThan(this.home, 8 * 16);
        String key = "dropped at " + where.toShortString();
        String text = left + "; in " + level.dimension().identifier().getPath() + ", dropped there when you died at day time "
            + Math.floorMod(level.getDefaultClockTime(), 24000L) + ". Clear this note once you have been.";
        this.memory.note(key, text);
        return "Left lying there: " + left + ". It rots away after five minutes, but only minutes in which you are within "
            + "130 blocks of it" + (near ? ", which you are now, so be quick, if you can get it without dying again."
            : ": you are further away than that, so there is no hurry. Get what you need to make it there alive first, "
                + "then fetch it; that is quicker than making it all again. It is in the notes.");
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
        if (!this.thinking || now < this.waitUntil || !this.watched()) {
            return true;
        }
        this.consider(this.strategist, now, Config.aiStrategistSeconds * 20, STRATEGIST_GAP_TICKS,
            STRATEGIST_TURNS, STRATEGIST_LIMIT);
        // Until there is a plan, the operator has nothing to go on.
        if (this.memory.planned()) {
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
        if (this.memory.finished() && !mind.eager) {
            return;
        }
        int since = now - mind.lastSent;
        if (since < (mind.eager ? Math.min(soonest, every) : every)) {
            return;
        }
        if (mind.session != null && mind.session.turns() >= maxTurns) {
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
        this.box.told(mind.label(), message);
        mind.session.send(message);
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
        out.append(WorldUpdate.of(this.body));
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
        return this.name + (this.thinking ? " is thinking" : " is not thinking")
            + (this.thinking && !this.watched() ? " (paused: no real player is online)" : "")
            + (this.pvp ? ", may attack players" : "") + "\n"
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
