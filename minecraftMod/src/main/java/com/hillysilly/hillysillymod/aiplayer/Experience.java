package com.hillysilly.hillysillymod.aiplayer;

import com.google.gson.Gson;
import com.google.gson.JsonSyntaxException;
import com.mojang.logging.LogUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.OptionalDouble;

/**
 * How good it is at the hard parts, from one game to the next: how long the blazes, the endermen and the dragon took it, what that
 * brought and whether it lived. A good player knows from before what a step will take out of them, and packs for it.
 *
 * <p>Kept outside the world, one line of JSON to a bout, in {@code aiplayer-experience.jsonl} in the game's folder, or wherever the
 * environment variable {@code AIPLAYER_EXPERIENCE} says. Bots with nobody thinking for them are only being tested, and leave no line,
 * unless {@code AIPLAYER_PRACTICE} is set: those are marked as practice.
 */
final class Experience {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new Gson();
    private static final int EVERY = 10;
    private static final double AROUND = 24.0;
    /** Ticks without any of them after which a bout is over. */
    private static final int OVER = 2400;
    /** Seconds: a shorter one that brought nothing says nothing. */
    private static final int BRIEF = 10;
    /** Seconds a potion of fire resistance lasts. */
    private static final int POTION = 180;
    private static final int RODS = 7;
    /** Potions that are enough for a player who keeps them for the spawner. Fights that went badly must not send it bartering for more. */
    private static final int ENOUGH = 2;

    enum Kind {
        BLAZES(Items.BLAZE_ROD), ENDERMEN(Items.ENDER_PEARL), DRAGON(null);

        private final @Nullable Item prize;

        Kind(@Nullable Item prize) {
            this.prize = prize;
        }
    }

    /**
     * One bout. {@code lost} is health, -1 if nobody knows; {@code fireproof} is how many of the seconds fire could do
     * nothing to it.
     */
    record Bout(Kind kind, int seconds, int got, int lost, int fireproof, boolean died, boolean practice) {
        /** Whether it had a potion against fire for the better part of it. */
        boolean guarded() {
            return this.fireproof * 2 >= this.seconds;
        }
    }

    private static final class Open {
        private int start;
        private int last;
        private int had;
        private int most;
        private float lost;
        private int fireproof;
    }

    private final AiAgent agent;
    private final Open[] open = new Open[Kind.values().length];
    private float health = Float.NaN;

    Experience(AiAgent agent) {
        this.agent = agent;
    }

    // ---- taking it down ---------------------------------------------------------

    void tick() {
        AiPlayer bot = this.agent.body();
        if (bot == null || !bot.isAlive()) {
            return;
        }
        float lost = Float.isNaN(this.health) ? 0.0F : Math.max(0.0F, this.health - bot.getHealth());
        this.health = bot.getHealth();
        int now = this.agent.server().getTickCount();
        for (Kind kind : Kind.values()) {
            Open bout = this.open[kind.ordinal()];
            if (bout != null) {
                bout.lost += lost;
            }
            if (now % EVERY != 0) {
                continue;
            }
            int has = kind.prize == null ? 0 : Kit.count(bot, stack -> stack.is(kind.prize));
            if (meets(bot, kind)) {
                if (bout == null) {
                    bout = this.open[kind.ordinal()] = new Open();
                    bout.start = now;
                    bout.had = bout.most = has;
                }
                bout.last = now;
            } else if (bout != null && now - bout.last > OVER) {
                this.close(kind, bout.last, false);
                continue;
            }
            if (bout != null) {
                bout.most = Math.max(bout.most, has);
                bout.fireproof += bot.hasEffect(MobEffects.FIRE_RESISTANCE) && bout.last == now ? EVERY : 0;
            }
        }
    }

    /** Whether it is at it: one of them is after it. */
    private static boolean meets(AiPlayer bot, Kind kind) {
        if (kind == Kind.DRAGON) {
            return bot.level().dimension() == Level.END && !bot.level().getDragons().isEmpty();
        }
        Class<? extends Mob> type = kind == Kind.BLAZES ? Blaze.class : EnderMan.class;
        return bot.level().dimension() != Level.END
            && !bot.level().getEntitiesOfClass(type, bot.getBoundingBox().inflate(AROUND), mob -> mob.isAlive() && mob.getTarget() == bot).isEmpty();
    }

    void died() {
        int now = this.agent.server().getTickCount();
        for (Kind kind : Kind.values()) {
            Open bout = this.open[kind.ordinal()];
            if (bout != null) {
                // Of something else, if they were long gone.
                boolean there = now - bout.last < 400;
                this.close(kind, there ? now : bout.last, there);
            }
        }
        this.health = Float.NaN;
    }

    /** The game closes, or it leaves. */
    void close() {
        for (Kind kind : Kind.values()) {
            if (this.open[kind.ordinal()] != null) {
                this.close(kind, this.open[kind.ordinal()].last, false);
            }
        }
    }

    private void close(Kind kind, int end, boolean died) {
        Open bout = Objects.requireNonNull(this.open[kind.ordinal()]);
        this.open[kind.ordinal()] = null;
        boolean practice = !this.agent.thinking();
        int seconds = (end - bout.start) / 20;
        if (practice && System.getenv("AIPLAYER_PRACTICE") == null || seconds < BRIEF && bout.most == bout.had && !died) {
            return;
        }
        String line = GSON.toJson(new Bout(kind, seconds, bout.most - bout.had, Math.round(bout.lost), bout.fireproof / 20, died, practice)) + "\n";
        try {
            Files.writeString(file(this.agent.server()), line, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            LOGGER.warn("Could not write down how it went", e);
        }
    }

    private static Path file(MinecraftServer server) {
        String elsewhere = System.getenv("AIPLAYER_EXPERIENCE");
        return elsewhere != null ? Path.of(elsewhere) : server.getServerDirectory().resolve("aiplayer-experience.jsonl");
    }

    // ---- going by it --------------------------------------------------------------

    private static List<Bout> all(MinecraftServer server) {
        List<Bout> all = new ArrayList<>();
        Path file = file(server);
        if (!Files.exists(file)) {
            return all;
        }
        try {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                try {
                    Bout bout = GSON.fromJson(line, Bout.class);
                    if (bout != null && bout.kind != null) {
                        all.add(bout);
                    }
                } catch (JsonSyntaxException e) {
                    LOGGER.warn("Not a line of experience: {}", line);
                }
            }
        } catch (IOException e) {
            LOGGER.warn("Could not read how it went before", e);
        }
        return all;
    }

    /** What its earlier games say about the hard parts, for the strategist. Empty if there have been none. */
    String describe() {
        List<Bout> all = all(this.agent.server());
        StringBuilder out = new StringBuilder();
        for (Kind kind : Kind.values()) {
            List<Bout> real = all.stream().filter(bout -> bout.kind == kind && !bout.practice).toList();
            List<Bout> practice = all.stream().filter(bout -> bout.kind == kind && bout.practice).toList();
            if (real.isEmpty() && practice.isEmpty()) {
                continue;
            }
            out.append("- ").append(kind.name().toLowerCase(Locale.ROOT)).append(": ");
            if (kind == Kind.BLAZES) {
                out.append(blazes(real, practice));
            } else {
                out.append(sum(real, kind));
            }
            out.append('\n');
        }
        return out.isEmpty() ? "" : "YOUR RECORD at the hard parts, in numbers:\n" + out;
    }

    private static String sum(List<Bout> bouts, Kind kind) {
        if (bouts.isEmpty()) {
            return "never yet";
        }
        int seconds = bouts.stream().mapToInt(Bout::seconds).sum();
        int got = bouts.stream().mapToInt(Bout::got).sum();
        OptionalDouble known = bouts.stream().mapToInt(Bout::lost).filter(lost -> lost >= 0).average();
        return bouts.size() + (bouts.size() == 1 ? " time" : " times") + ", died in " + bouts.stream().filter(Bout::died).count()
            + "; " + Math.max(1, seconds / 60) + " min in all" + (kind.prize == null ? "" : ", " + got + (kind == Kind.BLAZES ? " rods" : " pearls")
            + (got == 0 ? "" : ", " + seconds / got + " s each"))
            + (known.isEmpty() ? "" : ", " + Math.round(known.getAsDouble()) + " health lost a time");
    }

    /** Seconds for all the rods at the pace of these; 0 if they brought none. */
    private static double takes(List<Bout> bouts) {
        int got = bouts.stream().mapToInt(Bout::got).sum();
        return got == 0 ? 0.0 : (double) RODS * bouts.stream().mapToInt(Bout::seconds).sum() / got;
    }

    private static String blazes(List<Bout> real, List<Bout> practice) {
        List<Bout> bare = real.stream().filter(bout -> !bout.guarded()).toList();
        List<Bout> guarded = real.stream().filter(Bout::guarded).toList();
        List<Bout> drill = practice.stream().filter(Bout::guarded).toList();
        StringBuilder out = new StringBuilder("without fire resistance ").append(sum(bare, Kind.BLAZES))
            .append(". With it ").append(sum(guarded, Kind.BLAZES));
        if (!drill.isEmpty()) {
            out.append(". With it, in practice rooms with the spawner right there, ").append(sum(drill, Kind.BLAZES));
        }
        // What it did with a potion in a real game counts for most; until there is enough of that, between practice and what it took without.
        double quick = takes(guarded) > 0.0 ? takes(guarded) : takes(drill);
        double slow = guarded.size() >= 2 && takes(guarded) > 0.0 ? takes(guarded) : takes(bare);
        if (quick > 0.0 || slow > 0.0) {
            double likely = quick > 0.0 && slow > 0.0 ? (quick + slow) / 2.0 : Math.max(quick, slow);
            int want = (int) Math.clamp(Math.round(likely / POTION), 1, ENOUGH);
            out.append(". For ").append(RODS).append(" rods bring ").append(want).append(want == 1 ? " potion" : " potions")
                .append(" of fire resistance, 3 min each: enough if you keep them for the spawner");
        }
        return out.toString();
    }
}
