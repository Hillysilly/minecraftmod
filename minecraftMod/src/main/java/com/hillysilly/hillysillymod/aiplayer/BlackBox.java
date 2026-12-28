package com.hillysilly.hillysillymod.aiplayer;

import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;

/**
 * Remembers the last two minutes of an AI player: how it was twice a second,
 * and everything that happened or was decided in between. When its owner says
 * something about how it plays ({@code /aiplayer lesson}), or it dies, all of
 * that goes into a file of its own, with the ten seconds that follow, for
 * somebody to work out later what went wrong and change the code or prompts.
 *
 * <p>Nothing here changes how it plays. Server thread only.
 */
final class BlackBox {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int KEPT_TICKS = 2400;
    private static final int KEPT_LINES = 2000;
    private static final int EVERY = 10;
    private static final int AFTERWARDS = 200;
    private static final int LONGEST = 1500;
    private static final double NEAR = 24.0;
    private static final int AROUND = 7;
    private static final DateTimeFormatter FILE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");

    private record Line(int tick, String text) {
    }

    /** A file still waiting for what happened next. */
    private record Open(Path file, int tick) {
    }

    private final AiAgent agent;
    private final ArrayDeque<Line> lines = new ArrayDeque<>();
    private final List<Open> open = new ArrayList<>();
    private final TreeMap<String, String> told = new TreeMap<>();
    private String lastState = "";
    private String carried = "";

    BlackBox(AiAgent agent) {
        this.agent = agent;
    }

    private MinecraftServer server() {
        return this.agent.server();
    }

    /** Something happened, or somebody decided something. */
    void note(String kind, String text) {
        String line = text.strip().replaceAll("\\s*\\R\\s*", " / ");
        this.add(kind + ": " + (line.length() > LONGEST ? line.substring(0, LONGEST) + "..." : line));
    }

    /** The last message a model got: what it had to go on. */
    void told(String model, String message) {
        this.told.put(model, message);
        this.add(model + " gets an update");
    }

    private void add(String text) {
        int now = this.server().getTickCount();
        this.lines.addLast(new Line(now, text));
        while (this.lines.size() > KEPT_LINES || this.lines.getFirst().tick < now - KEPT_TICKS) {
            this.lines.removeFirst();
        }
    }

    void tick() {
        int now = this.server().getTickCount();
        AiPlayer bot = this.agent.body();
        if (bot != null && bot.isAlive() && now % EVERY == 0) {
            String state = state(bot);
            if (!state.equals(this.lastState)) {
                this.lastState = state;
                this.add(state);
            }
            if (this.carried.isEmpty() || now % (EVERY * 10) == 0) {
                this.carried = carried(bot);
            }
        }
        this.open.removeIf(file -> now >= file.tick + AFTERWARDS && this.finish(file));
    }

    /** The game is closing or the player is leaving: what there is will have to do. */
    void close() {
        this.open.forEach(this::finish);
        this.open.clear();
    }

    // ---- a moment, in one line -----------------------------------------------

    private static String state(AiPlayer bot) {
        StringBuilder out = new StringBuilder(String.format(Locale.ROOT, "at %.1f %.1f %.1f, health %.1f, food %d",
            bot.getX(), bot.getY(), bot.getZ(), bot.getHealth(), bot.getFoodData().getFoodLevel()));
        if (bot.getAirSupply() < bot.getMaxAirSupply()) {
            out.append(", air ").append(bot.getAirSupply() / 20).append(" s");
        }
        flag(out, !bot.onGround() && !bot.isInWater(), "in the air");
        flag(out, bot.isInWater(), "in water");
        flag(out, bot.isInLava(), "IN LAVA");
        flag(out, bot.isOnFire(), "on fire");
        flag(out, bot.isSprinting(), "sprinting");
        flag(out, bot.isCrouching(), "sneaking");
        flag(out, bot.isBlocking(), "shield up");
        flag(out, bot.isUsingItem() && !bot.isBlocking(), "using it");
        flag(out, bot.isSleeping(), "asleep");
        out.append(", holds ").append(item(bot.getMainHandItem()));
        out.append(" | ").append(bot.doing());
        if (bot.brain() != null) {
            out.append(" [").append(bot.brain().describe()).append(']');
        }
        List<Mob> near = bot.level().getEntitiesOfClass(Mob.class, bot.getBoundingBox().inflate(NEAR),
            mob -> mob.isAlive() && (mob.getTarget() == bot || bot.distanceTo(mob) < 6.0));
        near.sort(Comparator.comparingDouble(bot::distanceToSqr));
        if (!near.isEmpty()) {
            out.append(" | ");
            for (Mob mob : near.subList(0, Math.min(6, near.size()))) {
                out.append(String.format(Locale.ROOT, "%s #%d %.1f off, %.0f health%s%s; ", name(mob), mob.getId(),
                    bot.distanceTo(mob), mob.getHealth(), mob.getTarget() == bot ? ", after it" : "",
                    bot.hasLineOfSight(mob) ? "" : ", out of sight"));
            }
        }
        return out.toString();
    }

    private static void flag(StringBuilder out, boolean is, String text) {
        if (is) {
            out.append(", ").append(text);
        }
    }

    private static String name(Entity entity) {
        return entity instanceof ServerPlayer player ? player.getGameProfile().name()
            : BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).getPath();
    }

    private static String item(ItemStack stack) {
        return stack.isEmpty() ? "nothing" : BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath()
            + (stack.getCount() > 1 ? " x" + stack.getCount() : "")
            + (stack.isDamageableItem() ? " (" + (stack.getMaxDamage() - stack.getDamageValue()) + "/"
                + stack.getMaxDamage() + " left)" : "");
    }

    private static String carried(AiPlayer bot) {
        List<String> items = new ArrayList<>();
        for (int slot = 0; slot < bot.getInventory().getContainerSize(); slot++) {
            ItemStack stack = bot.getInventory().getItem(slot);
            if (!stack.isEmpty()) {
                items.add(slot + ": " + item(stack));
            }
        }
        return items.isEmpty() ? "nothing" : String.join(", ", items);
    }

    // ---- the file ----------------------------------------------------------------

    /**
     * Writes it all down. {@code by} is who said it, or null when it is written
     * by itself. Returns the file, or null if it could not be written.
     */
    @Nullable Path save(String text, @Nullable ServerPlayer by, String who) {
        LocalDateTime time = LocalDateTime.now();
        Path folder = this.server().getServerDirectory().resolve("aiplayer-lessons").toAbsolutePath().normalize();
        String kind = who.isEmpty() ? "death" : "lesson";
        Path file = folder.resolve(FILE_TIME.format(time) + "_" + this.agent.name() + "_" + kind + ".md");
        for (int i = 2; Files.exists(file); i++) {
            file = folder.resolve(FILE_TIME.format(time) + "_" + this.agent.name() + "_" + kind + "_" + i + ".md");
        }
        int now = this.server().getTickCount();
        String index = String.format(Locale.ROOT, "- %s, %s, %s: %s ([%s](%s))%n", FILE_TIME.format(time),
            this.agent.name(), kind, text.replaceAll("\\s+", " "), "log", file.getFileName());
        try {
            Files.createDirectories(folder);
            Files.writeString(file, this.write(text, by, who, time, now), StandardCharsets.UTF_8);
            Files.writeString(folder.resolve("index.md"), index, StandardCharsets.UTF_8, StandardOpenOption.CREATE,
                StandardOpenOption.APPEND);
        } catch (IOException e) {
            LOGGER.warn("Could not write {}", file, e);
            return null;
        }
        this.open.add(new Open(file, now));
        this.note(kind, text);
        return file;
    }

    private String write(String text, @Nullable ServerPlayer by, String who, LocalDateTime time, int now) {
        AiPlayer bot = this.agent.body();
        StringBuilder out = new StringBuilder();
        out.append("# ").append(who.isEmpty() ? "Death" : "Lesson").append(": ").append(text).append("\n\n");
        out.append("- AI player: ").append(this.agent.name()).append(this.agent.thinking() ? ", run by Claude"
            : ", without Claude").append('\n');
        out.append("- Written: ").append(time.withNano(0)).append(who.isEmpty() ? ", by itself" : ", said by " + who)
            .append('\n');
        out.append("- World: ").append(this.server().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize()
            .getFileName()).append(", seed ").append(this.server().overworld().getSeed()).append(", tick ").append(now)
            .append(", ").append(this.server().getWorldData().getDifficulty().getSerializedName()).append('\n');
        if (bot != null) {
            Vec3 speed = bot.getDeltaMovement();
            out.append(String.format(Locale.ROOT, "- Body: %s at %.2f %.2f %.2f, looking %.0f/%.0f, moving %.2f %.2f "
                    + "%.2f a tick%n", bot.level().dimension().identifier(), bot.getX(), bot.getY(), bot.getZ(),
                bot.getYRot(), bot.getXRot(), speed.x, speed.y, speed.z));
            out.append("- Tactics: ").append(AiTools.describeTactics(bot)).append(", human ")
                .append(bot.actions.isHuman()).append('\n');
        }
        if (by != null) {
            out.append(String.format(Locale.ROOT, "- %s stands at %.1f %.1f %.1f in %s%s, looking at %s%n", who,
                by.getX(), by.getY(), by.getZ(), by.level().dimension().identifier(),
                bot != null && bot.level() == by.level() ? String.format(Locale.ROOT, ", %.0f blocks away",
                    by.distanceTo(bot)) : "", lookingAt(by)));
        }
        out.append("\nTimes below are seconds before (-) or after this was written, at 20 ticks a second.\n");
        section(out, "What it saw", bot == null ? "It was dead." : WorldUpdate.of(bot));
        section(out, "What it carried (slot: item)", (bot == null || !bot.isAlive() ? "Some seconds before: "
            + this.carried : carried(bot)));
        section(out, "Blocks around it", bot == null ? "" : around(bot));
        section(out, "Before", this.timeline(now - KEPT_TICKS, now, now));
        section(out, "Goals, plan and notes", this.agent.memory().describe());
        StringBuilder scripts = new StringBuilder();
        for (String name : this.agent.memory().scriptNames()) {
            AiMemory.Script script = this.agent.memory().script(name);
            scripts.append(name).append(": ").append(script.isCode() ? script.code() : script.steps()).append('\n');
        }
        section(out, "Scripts", scripts.toString());
        this.told.forEach((model, message) -> section(out, "The last thing the " + model + " was told", message));
        return out.toString();
    }

    private static void section(StringBuilder out, String title, String text) {
        if (!text.isBlank()) {
            // Quoted, since much of this was written by players and models.
            out.append("\n## ").append(title).append("\n\n````text\n").append(text.stripTrailing().replace("````", "'''"))
                .append("\n````\n");
        }
    }

    private String timeline(int from, int to, int zero) {
        StringBuilder out = new StringBuilder();
        for (Line line : this.lines) {
            if (line.tick >= from && line.tick <= to) {
                out.append(String.format(Locale.ROOT, "%+7.2f  %s%n", (line.tick - zero) / 20.0, line.text));
            }
        }
        return out.toString();
    }

    private boolean finish(Open file) {
        StringBuilder out = new StringBuilder();
        section(out, "Afterwards", this.timeline(file.tick, Integer.MAX_VALUE, file.tick));
        try {
            Files.writeString(file.file, out, StandardCharsets.UTF_8, StandardOpenOption.APPEND);
        } catch (IOException e) {
            LOGGER.warn("Could not finish {}", file.file, e);
        }
        return true;
    }

    private static String around(AiPlayer bot) {
        BlockPos feet = bot.blockPosition();
        JsonObject box = new JsonObject();
        box.addProperty("x1", feet.getX() - AROUND);
        box.addProperty("y1", feet.getY() - 4);
        box.addProperty("z1", feet.getZ() - AROUND);
        box.addProperty("x2", feet.getX() + AROUND);
        box.addProperty("y2", feet.getY() + 4);
        box.addProperty("z2", feet.getZ() + AROUND);
        return AiTools.view(bot, box).text();
    }

    private static String lookingAt(ServerPlayer player) {
        Vec3 from = player.getEyePosition();
        HitResult block = player.pick(48.0, 1.0F, false);
        Vec3 to = block.getLocation();
        EntityHitResult entity = ProjectileUtil.getEntityHitResult(player, from, to, player.getBoundingBox()
            .expandTowards(to.subtract(from)).inflate(1.0), found -> !found.isSpectator() && found.isPickable(),
            from.distanceToSqr(to));
        if (entity != null) {
            return name(entity.getEntity()) + " #" + entity.getEntity().getId();
        }
        return block instanceof BlockHitResult hit && block.getType() != HitResult.Type.MISS
            ? BuiltInRegistries.BLOCK.getKey(player.level().getBlockState(hit.getBlockPos()).getBlock()).getPath() + " at "
                + hit.getBlockPos().toShortString() : "nothing in particular";
    }
}
