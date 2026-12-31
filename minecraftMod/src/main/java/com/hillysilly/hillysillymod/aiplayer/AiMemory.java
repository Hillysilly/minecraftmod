package com.hillysilly.hillysillymod.aiplayer;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;


/**
 * What an AI player keeps in mind: what it was asked for, its goals, its plan,
 * notes and scripts, and what it thinks of the players it met. It lives here and not in Claude's conversation, so a
 * session can be thrown away and started fresh, a death or a restart costs
 * nothing, and both models see the same thing.
 *
 * <p>Saved as {@code <world>/aiplayer/<name>.json} on every change.
 */
public final class AiMemory {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final int MAX_NOTES = 40;
    private static final int MAX_SCRIPTS = 40;
    private static final int MAX_PEOPLE = 40;
    private static final int MAX_PLACES = 60;

    public static final class Goal {
        String text = "";
        String status = "open";
    }

    public static final class Script {
        String description = "";
        JsonArray steps = new JsonArray();
        /** Instead of steps: see {@code Code}. */
        @Nullable String code;

        public boolean isCode() {
            return this.code != null && !this.code.isBlank();
        }

        public String code() {
            return this.code == null ? "" : this.code;
        }

        public JsonArray steps() {
            return this.steps;
        }

        public String description() {
            return this.description;
        }
    }

    /** What it makes of a player, and what for. */
    public enum Feeling {
        FRIEND, NEUTRAL, WARY, ENEMY
    }

    public static final class Opinion {
        String name = "";
        Feeling feeling = Feeling.NEUTRAL;
        String why = "";
        /** How many times they went for it, and killed it. That stays, whatever it thinks of them. */
        int attacks;
        int kills;
    }

    /** What is in the file. */
    private static final class Saved {
        String mission = "";
        /** The player who gave it that; empty if it came from the console. */
        String owner = "";
        List<Goal> goals = new ArrayList<>();
        String plan = "";
        /** The strategist's own thoughts; the operator never sees them. */
        String scratchpad = "";
        Map<String, String> notes = new TreeMap<>();
        Map<String, Script> scripts = new TreeMap<>();
        /** By name in lower case. */
        Map<String, Opinion> people = new TreeMap<>();
        @Nullable Home home;
        List<Left> left = new ArrayList<>();
        /** Oldest first. */
        List<Place> places = new ArrayList<>();
        /** Of the end portal: see {@link EndFrames}. */
        List<Place> frames = new ArrayList<>();
        /** Patches of the Nether: see {@link Searched}. */
        java.util.Set<String> searched = new java.util.TreeSet<>();
        /** Where it walked last: see {@link Trail}. */
        java.util.List<String> trail = new java.util.ArrayList<>();
        /** Parts of fortresses: see {@link Halls}. */
        java.util.Set<String> halls = new java.util.TreeSet<>();
    }

    /** A crafting table, furnace, chest or bed that it put down or used: see {@link Places}. */
    static final class Place {
        String dimension = "";
        int x;
        int y;
        int z;
        String what = "";

        Place() {
        }

        Place(String dimension, BlockPos pos, String what) {
            this.dimension = dimension;
            this.x = pos.getX();
            this.y = pos.getY();
            this.z = pos.getZ();
            this.what = what;
        }

        BlockPos pos() {
            return new BlockPos(this.x, this.y, this.z);
        }
    }

    java.util.Set<String> halls() {
        return this.saved.halls;
    }

    void halls(List<String> parts) {
        if (this.saved.halls.addAll(parts)) {
            this.save();
        }
    }

    java.util.Set<String> searched() {
        return this.saved.searched;
    }

    List<String> trail() {
        return this.saved.trail == null ? List.of() : this.saved.trail;
    }

    void trail(List<String> marks) {
        this.saved.trail = marks;
        this.save();
    }

    void searched(List<String> patches) {
        if (this.saved.searched.addAll(patches)) {
            this.save();
        }
    }

    List<Place> frames() {
        return this.saved.frames;
    }

    void frame(Place frame) {
        for (Place known : this.saved.frames) {
            if (known.dimension.equals(frame.dimension) && known.pos().equals(frame.pos())) {
                if (!known.what.equals(frame.what)) {
                    known.what = frame.what;
                    this.save();
                }
                return;
            }
        }
        // Another stronghold: only the one it was at last counts.
        this.saved.frames.removeIf(known -> !known.dimension.equals(frame.dimension) || !known.pos().closerThan(frame.pos(), 32.0));
        this.saved.frames.add(frame);
        this.save();
    }

    List<Place> places() {
        return this.saved.places;
    }

    void place(Place place) {
        for (Place known : this.saved.places) {
            if (known.dimension.equals(place.dimension) && known.pos().equals(place.pos()) && known.what.equals(place.what)) {
                return;
            }
        }
        this.saved.places.removeIf(known -> known.dimension.equals(place.dimension) && known.pos().equals(place.pos()));
        if (this.saved.places.size() >= MAX_PLACES) {
            this.saved.places.remove(0);
        }
        this.saved.places.add(place);
        this.save(); // every update lists them anyway
    }

    /** What it dropped where it died, and for how many ticks it has been near since: only then does it rot. */
    static final class Left {
        String dimension = "";
        int x;
        int y;
        int z;
        String key = "";
        String what = "";
        int age;

        Left() {
        }

        Left(String dimension, BlockPos pos, String key, String what) {
            this.dimension = dimension;
            this.x = pos.getX();
            this.y = pos.getY();
            this.z = pos.getZ();
            this.key = key;
            this.what = what;
        }

        BlockPos pos() {
            return new BlockPos(this.x, this.y, this.z);
        }
    }

    List<Left> left() {
        return this.saved.left;
    }

    void leave(Left left) {
        this.saved.left.add(left);
        this.changed();
    }

    void forget(Left left) {
        this.saved.left.remove(left);
        this.changed();
    }

    /** A tick near it. Saved now and then, for the server may stop. */
    int age(Left left) {
        if (++left.age % 200 == 0) {
            this.save(); // nothing the models need telling
        }
        return left.age;
    }

    /** Where it comes back to life. */
    record Home(String dimension, double x, double y, double z, boolean bed) {
    }

    @Nullable Home home() {
        return this.saved.home;
    }

    void setHome(Home home) {
        this.saved.home = home;
        this.changed();
    }


    /** Scripts every AI player knows from the start. Data like any other: see scripts.json. */
    private static final Map<String, Script> READY_MADE = readyMade();

    private static Map<String, Script> readyMade() {
        try (InputStream in = AiMemory.class.getResourceAsStream("/hillysilly_aiplayer/scripts.json")) {
            return GSON.fromJson(new InputStreamReader(in, StandardCharsets.UTF_8),
                new TypeToken<TreeMap<String, Script>>() { }.getType());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private final Path file;
    private Saved saved = new Saved();
    /** Goes up with every change, so a model is only told again when there is something new. */
    private int revision = 1;

    AiMemory(Path file) {
        this.file = file;
        if (Files.exists(file)) {
            try {
                Saved read = GSON.fromJson(Files.readString(file), Saved.class);
                if (read != null) {
                    this.saved = read;
                }
            } catch (IOException | JsonParseException e) {
                LOGGER.warn("Could not read {}; starting with nothing in mind", file, e);
            }
        }
    }

    private void changed() {
        this.revision++;
        this.save();
    }

    private void save() {
        try {
            Files.createDirectories(this.file.getParent());
            Files.writeString(this.file, GSON.toJson(this.saved));
        } catch (IOException e) {
            LOGGER.warn("Could not save {}", this.file, e);
        }
    }

    int revision() {
        return this.revision;
    }

    /** What its owner asked for, in their words. */
    public String mission() {
        return this.saved.mission;
    }

    String owner() {
        return this.saved.owner;
    }

    void setOwner(String owner) {
        this.saved.owner = owner;
        this.changed();
    }

    void setMission(String mission) {
        this.saved.mission = mission;
        this.saved.goals.clear();
        this.saved.plan = "";
        this.saved.scratchpad = "";
        this.changed();
    }

    boolean planned() {
        return !this.saved.plan.isBlank();
    }

    void setGoals(List<String> goals) {
        List<Goal> fresh = new ArrayList<>();
        for (String text : goals) {
            Goal goal = new Goal();
            goal.text = text;
            fresh.add(goal);
        }
        this.saved.goals = fresh;
        this.changed();
    }

    @Nullable String goalStatus(int number) {
        return number < 1 || number > this.saved.goals.size() ? null : this.saved.goals.get(number - 1).status;
    }

    /** Whether there were goals, and all of them have been met. */
    boolean finished() {
        return !this.saved.goals.isEmpty() && this.saved.goals.stream().allMatch(goal -> goal.status.startsWith("done"));
    }

    /** Null, or what is wrong. Goals are numbered from 1. */

    @Nullable String setGoalStatus(int number, String status) {
        if (number < 1 || number > this.saved.goals.size()) {
            return "there is no goal " + number;
        }
        this.saved.goals.get(number - 1).status = status;
        this.changed();
        return null;
    }

    String scratchpad() {
        return this.saved.scratchpad;
    }

    /** No change that anybody needs telling of: whoever wrote it knows. */
    void setScratchpad(String text) {
        this.saved.scratchpad = text;
        this.save();
    }

    void setPlan(String plan) {
        this.saved.plan = plan;
        this.changed();
    }

    /** An empty note forgets it. Null, or what is wrong. */
    public @Nullable String note(String key, String text) {
        if (text.isBlank()) {
            this.saved.notes.remove(key);
        } else if (this.saved.notes.size() >= MAX_NOTES && !this.saved.notes.containsKey(key)) {
            return "there are already " + MAX_NOTES + " notes; clear one first";
        } else {
            this.saved.notes.put(key, text);
        }
        this.changed();
        return null;
    }

    Feeling feeling(String player) {
        Opinion opinion = this.saved.people.get(player.toLowerCase(Locale.ROOT));
        return opinion == null || opinion.feeling == null ? Feeling.NEUTRAL : opinion.feeling;
    }

    /** What it thinks of somebody from now on. Null, or what is wrong. */
    @Nullable String feel(String player, Feeling feeling, String why) {
        String key = player.toLowerCase(Locale.ROOT);
        if (this.saved.people.size() >= MAX_PEOPLE && !this.saved.people.containsKey(key)) {
            // Somebody it has nothing for or against is the least loss.
            String least = this.saved.people.entrySet().stream()
                .filter(entry -> entry.getValue().feeling == Feeling.NEUTRAL).map(Map.Entry::getKey).findFirst().orElse(null);
            if (least == null) {
                return "you can't keep more than " + MAX_PEOPLE + " people in mind";
            }
            this.saved.people.remove(least);
        }
        Opinion opinion = new Opinion();
        Opinion before = this.saved.people.get(key);
        if (before != null) {
            opinion.attacks = before.attacks;
            opinion.kills = before.kills;
        }
        opinion.name = player;
        opinion.feeling = feeling;
        opinion.why = why;
        this.saved.people.put(key, opinion);
        this.changed();
        return null;
    }

    private static String times(int times) {
        return times == 1 ? "once" : times + " times";
    }

    /** Somebody went for it, or killed it. */
    void wronged(String player, boolean killed) {
        String key = player.toLowerCase(Locale.ROOT);
        if (!this.saved.people.containsKey(key) && this.feel(player, Feeling.NEUTRAL, "") != null) {
            return;
        }
        Opinion opinion = this.saved.people.get(key);
        if (killed) {
            opinion.kills++;
        } else {
            opinion.attacks++;
        }
        this.changed();
    }

    public @Nullable Script script(String name) {
        return this.saved.scripts.getOrDefault(name, READY_MADE.get(name));
    }

    public List<String> scriptNames() {
        Set<String> names = new TreeSet<>(READY_MADE.keySet());
        names.addAll(this.saved.scripts.keySet());
        return List.copyOf(names);
    }

    /** Neither steps nor code deletes it. Null, or what is wrong. */
    @Nullable String saveScript(String name, String description, JsonArray steps, String code) {
        if (steps.isEmpty() && code.isBlank()) {
            this.saved.scripts.remove(name);
        } else if (this.saved.scripts.size() >= MAX_SCRIPTS && !this.saved.scripts.containsKey(name)) {
            return "there are already " + MAX_SCRIPTS + " scripts; delete one first";
        } else {
            Script script = new Script();
            script.description = description;
            script.steps = steps;
            script.code = code.isBlank() ? null : code;
            this.saved.scripts.put(name, script);
        }
        this.changed();
        return null;
    }

    /** All of it as text, the way both models get it. */
    String describe() {
        StringBuilder out = new StringBuilder();
        out.append("What your owner").append(this.saved.owner.isBlank() ? "" : ", " + this.saved.owner + ",")
            .append(" asked for: ")
            .append(this.saved.mission.isBlank() ? "nothing yet" : this.saved.mission).append('\n');
        out.append("Goals:");
        if (this.saved.goals.isEmpty()) {
            out.append(" none set");
        }
        for (int i = 0; i < this.saved.goals.size(); i++) {
            Goal goal = this.saved.goals.get(i);
            out.append("\n  ").append(i + 1).append(". [").append(goal.status).append("] ").append(goal.text);
        }
        out.append("\nPlan: ").append(this.saved.plan.isBlank() ? "none yet" : this.saved.plan);
        if (!this.saved.notes.isEmpty()) {
            out.append("\nNotes:");
            this.saved.notes.forEach((key, text) -> out.append("\n  ").append(key).append(": ").append(text));
        }
        if (!this.saved.people.isEmpty()) {
            out.append("\nWhat you think of people:");
            this.saved.people.forEach((key, opinion) -> out.append("\n  ").append(opinion.name).append(": ")
                .append(this.feeling(key).name().toLowerCase(Locale.ROOT)).append(opinion.why.isBlank() ? "" : ", " + opinion.why)
                .append(opinion.attacks == 0 ? "" : "; has attacked you " + times(opinion.attacks))
                .append(opinion.kills == 0 ? "" : "; has killed you " + times(opinion.kills)));
        }
        // Its own come first in every sense: one saved under the name of a ready-made one replaces it.
        Map<String, Script> scripts = new TreeMap<>(READY_MADE);
        scripts.putAll(this.saved.scripts);
        out.append("\nScripts:");
        scripts.forEach((name, script) ->
            out.append("\n  ").append(name).append(script.isCode() ? " (code)" : "").append(": ")
                .append(script.description));
        return out.toString();
    }
}
