package com.hillysilly.hillysillymod.aiplayer.task;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import net.minecraft.core.BlockPos;

import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;

/**
 * A list of steps played in order, with loops: how Claude automates something
 * instead of ordering it one move at a time.
 *
 * <p>Each step is what one tool call would be, {@code {"do": "goto", ...}},
 * and is only turned into a task when its turn comes, so {@code "~"} positions
 * are from where the player is by then. {@code {"do": "repeat", "times": n,
 * "steps": [...]}} loops, {@code "$name"} is replaced by an argument, and a
 * step with {@code "or_continue": true} may fail without ending the script.
 */
public final class ScriptTask extends Task {
    /** Steps one script may run in all, so a mistaken loop ends some day. */
    private static final int MAX_STEPS = 5000;
    private static final int MAX_DEPTH = 8;
    static final String UNNAMED = "unnamed";

    private static final class Frame {
        final JsonArray steps;
        final int times;
        int round;
        int next;

        Frame(JsonArray steps, int times) {
            this.steps = steps;
            this.times = times;
        }
    }

    private final String name;
    private final Map<String, JsonElement> arguments;
    /** Where it stood when the script began, which {@code "^3"} counts from. */
    private final BlockPos origin;
    private final Deque<Frame> frames = new ArrayDeque<>();
    private @Nullable Task current;
    private boolean mayFail;
    private int ran;

    public ScriptTask(AiPlayer bot, String name, JsonArray steps, Map<String, JsonElement> arguments) {
        super(bot);
        this.name = name;
        this.arguments = arguments;
        this.origin = PathFollower.feet(bot);
        this.frames.push(new Frame(steps, 1));
    }

    /** Goes on with a script that stopped, from the step it stopped at and still counting from where it began. */
    ScriptTask(AiPlayer bot, ScriptTask stopped) {
        super(bot);
        this.name = stopped.name;
        this.arguments = stopped.arguments;
        this.origin = stopped.origin;
        this.frames.addAll(stopped.frames);
        this.ran = stopped.ran;
    }

    @Override
    public Status tick() {
        if (this.current == null) {
            JsonObject step = this.next();
            if (step == null) {
                if (this.bot.unfinished != null && this.bot.unfinished.name.equals(this.name)) {
                    this.bot.unfinished = null;
                }
                return this.done("ran all " + this.ran + " step(s)");
            }
            if (++this.ran > MAX_STEPS) {
                return this.failed("it ran " + MAX_STEPS + " steps, the most a script may");
            }
            this.mayFail = false;
            try {
                JsonObject filled = this.fill(step).getAsJsonObject();
                this.mayFail = filled.has("or_continue") && filled.get("or_continue").getAsBoolean();
                if ("repeat".equals(Steps.text(filled, "do", ""))) {
                    if (this.frames.size() >= MAX_DEPTH) {
                        return this.failed("loops nested more than " + MAX_DEPTH + " deep");
                    }
                    this.frames.push(new Frame(Steps.steps(filled), Steps.whole(filled, "times", 1, 0, 1000)));
                    return Status.RUNNING;
                }
                this.current = Steps.parse(this.bot, filled);
            } catch (BadStep | IllegalStateException | UnsupportedOperationException | NumberFormatException e) {
                if (this.mayFail) {
                    return Status.RUNNING;
                }
                return
 this.failed("step " + this.ran + " makes no sense: " + e.getMessage());
            }
        }
        this.bot.nesting++;
        Status status;
        try {
            status = this.current.tick();
        } finally {
            this.bot.nesting--;
        }
        if (status == Status.RUNNING) {
            return status;
        }
        Task over = this.current;
        over.stop();
        this.current = null;
        if (status == Status.FAILED && !this.mayFail) {
            String step = "step " + this.ran + " (" + over.describe() + ") failed: " + over.result();
            this.keep();
            return this.failed(step + ". Put that right, then run_script {\"resume\": true} goes on from this step, "
                + "in the same place; without resume it starts all over");
        }
        return Status.RUNNING;
    }

    /** The next step, going round again or back out of a loop as needed. */
    private @Nullable JsonObject next() {
        while (!this.frames.isEmpty()) {
            Frame frame = this.frames.peek();
            if (frame.round < frame.times && frame.next < frame.steps.size()) {
                return frame.steps.get(frame.next++).getAsJsonObject();
            }
            frame.next = 0;
            if (++frame.round >= frame.times || frame.steps.isEmpty()) {
                this.frames.pop();
            }
        }
        return null;
    }

    /** The step with its {@code "$name"}s filled in; the steps inside a loop wait for their own turn. */
    private JsonElement fill(JsonElement json) {
        if (json.isJsonObject()) {
            JsonObject filled = new JsonObject();
            json.getAsJsonObject().entrySet().forEach(entry -> filled.add(entry.getKey(),
                entry.getKey().equals("steps") ? entry.getValue()
                    : anchor(entry.getKey(), this.fill(entry.getValue()), this.origin)));
            return filled;
        }
        if (json.isJsonArray()) {
            JsonArray filled = new JsonArray();
            json.getAsJsonArray().forEach(element -> filled.add(this.fill(element)));
            return filled;
        }
        if (json instanceof JsonPrimitive primitive && primitive.isString()
            && primitive.getAsString().startsWith("$")) {
            String argument = primitive.getAsString().substring(1);
            JsonElement value = this.arguments.get(argument);
            if (value == null) {
                throw new BadStep("the script needs an argument called \"" + argument + "\"");
            }
            return value;
        }
        return json;
    }

    /** {@code "^3"} for x, y or z: three from where the script began, however far it has walked since. */
    static JsonElement anchor(String key, JsonElement value, BlockPos origin) {
        if (!(value instanceof JsonPrimitive primitive) || !primitive.isString()
            || !primitive.getAsString().startsWith("^")) {
            return value;
        }
        String offset = primitive.getAsString().substring(1);
        int from = key.startsWith("x") ? origin.getX() : key.startsWith("z") ? origin.getZ() : origin.getY();
        return new JsonPrimitive(from + (offset.isBlank() ? 0.0 : Double.parseDouble(offset)));
    }

    /** Leaves itself for later, about to do its latest step again. */
    private void keep() {
        this.frames.peek().next--;
        this.ran--;
        ScriptTask other = this.bot.unfinished;
        // A few steps to put things right are not what anyone wants to go back to.
        if (!this.name.equals(UNNAMED) || other == null || other.name.equals(UNNAMED)) {
            this.bot.unfinished = this;
        }
    }

    @Override
    public void stop() {
        if (this.current != null) {
            this.current.stop();
            this.current = null;
            this.keep();
        }
        super.stop();
    }

    @Override
    public void pause() {
        if (this.current != null) {
            this.current.pause();
        }
    }

    @Override
    public @Nullable PathFollower travel() {
        return this.current == null ? null : this.current.travel();
    }

    @Override
    public void resume() {
        if (this.current != null) {
            this.current.resume();
        }
    }

    @Override
    public String describe() {
        return "running script " + this.name + ", step " + this.ran
            + (this.current == null ? "" : ": " + this.current.describe());
    }
}
