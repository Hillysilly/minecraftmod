package com.hillysilly.hillysillymod.aiplayer.task;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Plays {@link Code}: a little of it every tick, as far as the next action.
 *
 * <p>The main part goes from top to bottom, each action to its end before the
 * next. The conditions of {@code whenever} are looked at every tick besides;
 * when one holds, its block breaks in, and what it broke into goes on
 * afterwards. Of several, those written first come first.
 *
 * <p>An action that fails doesn't end anything: {@code worked()} tells. Only
 * when nothing has worked for a long time does it give up by itself. A loop
 * without any action in it goes round once a tick, so none can hang the game.
 */
public final class CodeTask extends Task {
    /** Statements that take no time, in one tick; the rest waits for the next. */
    private static final int MOST_AT_ONCE = 500;
    /** Ticks before a whenever is tried again after it came to nothing. */
    private static final int REST = 40;
    /** The longest a whenever rests that keeps going for something it can't get at; twice as long each time until then. */
    private static final int LONGEST_REST = 200;
    /** Ticks of nothing but failures before it gives up. */
    private static final int HOPELESS = 600;
    private static final java.util.Set<String> AT_SOMETHING = java.util.Set.of("fight", "hit", "shoot");
    private static final int LONGEST_TEXT = 200;
    /** The most values a list may hold, those in lists within it included, and how deep those may go. */
    private static final int LARGEST = 16_384;
    private static final int DEEPEST = 5;

    /** A block being played; {@code loop} is what it goes round for, if anything. */
    private static final class Frame {
        final List<Code.Stmt> body;
        final Code.@Nullable Loop loop;
        int next;
        int beganAt = -1;
        double left;

        Frame(List<Code.Stmt> body, Code.@Nullable Loop loop) {
            this.body = body;
            this.loop = loop;
        }
    }

    /** The main part, or a whenever that has broken in. */
    private static final class Run {
        /** Which whenever; the main part comes after them all. */
        final int rank;
        final Deque<Frame> frames = new ArrayDeque<>();
        @Nullable Task action;
        Code.@Nullable Act act;
        int took;
        boolean achieved;
        /** It went for something in vain, and nothing else it did worked. */
        boolean futile;
        boolean succeeded;

        Run(int rank, List<Code.Stmt> body) {
            this.rank = rank;
            this.frames.push(new Frame(body, null));
        }
    }

    private final String name;
    private final Code code;
    private final Map<String, JsonElement> given;
    private final Senses senses;
    private BlockPos origin;
    private final Map<String, @Nullable Object> variables = new HashMap<>();
    private final Deque<Run> runs = new ArrayDeque<>();
    private final int[] restUntil;
    private final int[] futile;
    private int ticks;
    private int combatAt = -1000;
    private int line;
    private int actions;
    private int failures;
    private int failingSince = -1;
    private String lastFailure = "";
    private @Nullable String over;
    private boolean well;

    public CodeTask(AiPlayer bot, String name, Code code, Map<String, JsonElement> arguments) {
        super(bot);
        this.name = name;
        this.code = code;
        this.given = arguments;
        this.senses = new Senses(bot);
        this.origin = PathFollower.feet(bot);
        this.restUntil = new int[code.rules.size()];
        this.futile = new int[code.rules.size()];
        List<String> missing = code.needs.stream().filter(need -> !arguments.containsKey(need)).toList();
        if (!missing.isEmpty()) {
            throw new BadStep("the code reads " + String.join(", ", missing) + " but nothing sets "
                + (missing.size() == 1 ? "it" : "them") + ". Text goes in quotes; anything else has to be in args");
        }
        arguments.forEach((key, value) -> this.variables.put(key, value(value)));
        this.runs.push(new Run(code.rules.size(), code.main));
    }

    /** The same with other code, and still counting from where the old one began. */
    public CodeTask with(Code code) {
        CodeTask next = new CodeTask(this.bot, this.name, code, this.given);
        next.origin = this.origin;
        return next;
    }

    public String name() {
        return this.name;
    }

    // ---- who is in charge -------------------------------------------------------

    /** Whether it is saying how to fight right now, so that the body should keep its own ideas to itself. */
    public boolean inCharge() {
        return this.ticks - this.combatAt <= 20;
    }

    /** Whether it knows about this one: it has looked out for its kind, or asks who is after it. */
    public boolean handles(Entity threat) {
        return this.uses("threat") || this.uses("attacker")
            || this.senses.knows(threat);
    }

    public boolean uses(String call) {
        return this.code.uses.contains(call);
    }

    // ---- playing it --------------------------------------------------------------

    @Override
    public Status tick() {
        this.ticks++;
        this.senses.nextTick();
        try {
            this.breakIn();
            for (int i = 0; i < MOST_AT_ONCE; i++) {
                Run run = this.runs.peek();
                if (run.action != null) {
                    this.act(run);
                    break;
                }
                boolean more = this.step(run);
                if (this.over != null) {
                    return this.well ? this.done(this.over + this.tally()) : this.failed(this.over + this.tally());
                }
                if (!more) {
                    break;
                }
            }
        } catch (BadStep e) {
            return this.failed(e.getMessage());
        }
        if (this.failingSince >= 0 && this.ticks - this.failingSince > HOPELESS) {
            return this.failed("nothing it tried has worked for " + HOPELESS / 20 + " seconds" + this.tally());
        }
        return Status.RUNNING;
    }

    private String tally() {
        return " (" + this.actions + " actions" + (this.failures == 0 ? "" : ", " + this.failures
            + " of them failed, the last one on " + this.lastFailure) + ")";
    }

    private void breakIn() {
        Run now = this.runs.peek();
        int before = this.line;
        for (int i = 0; i < now.rank && i < this.restUntil.length; i++) {
            Code.Rule rule = this.code.rules.get(i);
            if (this.ticks < this.restUntil[i] && !(this.futile[i] > 0 && this.struck())) {
                continue;
            }
            this.line = rule.line();
            if (truthy(this.value(rule.when()))) {
                if (now.action != null) {
                    now.action.pause();
                }
                this.runs.push(new Run(i, rule.body()));
                return;
            }
        }
        this.line = before;
    }

    /** Plays one statement. False if there is nothing more to do this tick. */
    private boolean step(Run run) {
        Frame frame = run.frames.peek();
        if (frame == null) {
            this.finish(run);
            return false;
        }
        if (frame.next >= frame.body.size()) {
            return this.round(run, frame);
        }
        Code.Stmt statement = frame.body.get(frame.next++);
        this.line = statement.line();
        switch (statement) {
            case Code.Put put -> this.variables.put(put.name(), this.value(put.value()));
            case Code.If when -> run.frames.push(new Frame(truthy(this.value(when.when())) ? when.then()
                : when.otherwise(), null));
            case Code.Loop loop -> {
                Frame round = new Frame(loop.body(), loop);
                round.next = loop.body().size();
                if (loop.times() != null) {
                    round.left = number(this.value(loop.times()), "repeat");
                }
                run.frames.push(round);
            }
            case Code.Jump jump -> {
                while (run.frames.peek().loop == null) {
                    run.frames.pop();
                }
                if (jump.out()) {
                    run.frames.pop();
                } else {
                    run.frames.peek().next = run.frames.peek().body.size();
                }
            }
            case Code.End end -> this.end(end.well(), end.why() == null ? end.well() ? "done" : "the code says it failed"
                : show(this.value(end.why())));
            case Code.Act act -> this.begin(run, act);
        }
        return true;
    }

    /** At the end of a block: once more, if it is a loop and still means to. */
    private boolean round(Run run, Frame frame) {
        if (frame.loop == null) {
            run.frames.pop();
            return true;
        }
        if (frame.beganAt == this.ticks) {
            return false; // round once already, and no time has passed
        }
        frame.beganAt = this.ticks;
        this.line = frame.loop.line();
        if (frame.loop.when() != null ? truthy(this.value(frame.loop.when())) : frame.left-- >= 1.0) {
            frame.next = 0;
        } else {
            run.frames.pop();
        }
        return true;
    }

    /** Something beside it has just hit it, so that is within reach after all. */
    private boolean struck() {
        net.minecraft.world.entity.LivingEntity by = this.bot.getLastHurtByMob();
        return by != null && by.isAlive() && this.bot.tickCount - this.bot.getLastHurtByMobTimestamp() < 10 && this.bot.distanceTo(by) < 4.0;
    }

    private void finish(Run run) {
        if (run.rank == this.code.rules.size()) {
            this.end(true, "ran to its end");
            return;
        }
        this.futile[run.rank] = run.futile ? this.futile[run.rank] + 1 : 0;
        if (run.futile) {
            this.restUntil[run.rank] = this.ticks + Math.min(REST << Math.min(this.futile[run.rank] - 1, 8), LONGEST_REST);
        } else if (!run.achieved) {
            this.restUntil[run.rank] = this.ticks + REST; // or it would never get round to anything else
        }
        this.runs.pop();
        Run back = this.runs.peek();
        if (back.action != null) {
            back.action.resume();
            this.line = back.act.line();
        }
    }

    private void end(boolean well, String why) {
        this.over = why;
        this.well = well;
    }

    // ---- actions --------------------------------------------------------------------

    private void begin(Run run, Code.Act act) {
        run.act = act;
        run.took = 0;
        this.actions++;
        String what = act.call().name();
        Map<String, @Nullable Object> args = this.arguments(act.call());
        try {
            if (Moves.PARAMETERS.containsKey(what)) {
                run.action = Moves.start(this.bot, this.senses, what, args);
            } else {
                JsonObject step = new JsonObject();
                args.forEach((key, value) -> step.add(key, ScriptTask.anchor(key, json(value), this.origin)));
                step.addProperty("do", what);
                run.action = Steps.parse(this.bot, step);
            }
        } catch (BadStep | IllegalStateException | UnsupportedOperationException | NumberFormatException e) {
            run.action = new Impossible(this.bot, what, String.valueOf(e.getMessage()));
        }
    }

    /** Something that can't be done as things are. It takes its tick all the same, like any that fails. */
    private static final class Impossible extends Task {
        private final String what;
        private final String why;

        Impossible(AiPlayer bot, String what, String why) {
            super(bot);
            this.what = what;
            this.why = why;
        }

        @Override
        public Status tick() {
            return this.failed(this.why);
        }

        @Override
        public String describe() {
            return this.what;
        }
    }

    private void act(Run run) {
        String what = run.act.call().name();
        this.line = run.act.line();
        run.took++;
        Status status;
        this.bot.nesting++;
        try {
            status = run.action.tick();
        } finally {
            this.bot.nesting--;
        }
        if (status == Status.RUNNING) {
            if (Moves.combat(what)) {
                this.combatAt = this.ticks;
            }
            if (run.took > REST) {
                this.failingSince = -1; // it is getting on with something
            }
            run.achieved |= run.took >= 3;
            return;
        }
        Task over = run.action;
        run.action = null;
        over.stop();
        boolean worked = status == Status.DONE;
        this.senses.worked = worked;
        this.senses.why = over.result();
        if (run.act.into() != null) {
            this.variables.put(run.act.into(), worked);
        }
        if (worked) {
            this.failingSince = -1;
            run.futile = false;
            run.succeeded = true;
            return;
        }
        run.futile = !run.succeeded && AT_SOMETHING.contains(what);
        this.failures++;
        this.lastFailure = "line " + run.act.line() + ", " + what + ": " + over.result();
        if (this.failingSince < 0) {
            this.failingSince = this.ticks;
        }
    }

    /** What a call was given, each under its name. */
    private Map<String, @Nullable Object> arguments(Code.Call call) {
        Map<String, @Nullable Object> args = new LinkedHashMap<>();
        boolean move = Moves.PARAMETERS.containsKey(call.name());
        List<String> places = move ? Moves.PARAMETERS.get(call.name()) : Moves.PLACES.getOrDefault(call.name(), List.of());
        // goto(10, -40) is x and z.
        if (call.name().equals("goto") && call.args().size() == 2 && call.named().isEmpty()) {
            places = List.of("x", "z");
        }
        for (int i = 0; i < call.args().size(); i++) {
            args.put(places.get(i), this.value(call.args().get(i)));
        }
        call.named().forEach((key, value) -> args.put(key, this.value(value)));
        if (!move) {
            args.forEach((key, value) -> {
                if (value == null) {
                    throw new BadStep(call.name() + " was given nothing for " + key);
                }
            });
        }
        return args;
    }

    // ---- values -----------------------------------------------------------------------

    private @Nullable Object value(Code.Expr expr) {
        return switch (expr) {
            case Code.Value value -> value.value();
            case Code.Name name -> this.variables.get(name.name());
            case Code.Items items -> {
                List<@Nullable Object> list = new ArrayList<>();
                items.items().forEach(item -> list.add(this.value(item)));
                yield measured(list);
            }
            case Code.Fields fields -> {
                Map<String, @Nullable Object> map = new LinkedHashMap<>();
                fields.fields().forEach((key, value) -> map.put(key, this.value(value)));
                yield measured(map);
            }
            case Code.Unary unary -> {
                Object of = this.value(unary.of());
                yield unary.op().equals("!") ? (Object) !truthy(of) : of == null ? null : (Object) (-number(of, "-"));
            }
            case Code.Binary binary -> this.binary(binary);
            case Code.Call call -> {
                List<@Nullable Object> args = new ArrayList<>();
                call.args().forEach(arg -> args.add(this.value(arg)));
                yield Senses.CHECKS.get(call.name()).answer().of(this.senses, args);
            }
        };
    }

    private @Nullable Object binary(Code.Binary binary) {
        String op = binary.op();
        Object left = this.value(binary.left());
        // And and or don't look at the rest when there is no need.
        if (op.equals("&&")) {
            return truthy(left) && truthy(this.value(binary.right()));
        }
        if (op.equals("||")) {
            // Whichever there is, so that nearest("a") || nearest("b") is one of them.
            return truthy(left) ? left : this.value(binary.right());
        }
        Object right = this.value(binary.right());
        if (op.equals("==") || op.equals("!=")) {
            return op.equals("==") == (left == null ? right == null : left.equals(right));
        }
        if (op.equals("+") && (left instanceof String || right instanceof String)) {
            String text = show(left) + show(right);
            return text.length() > LONGEST_TEXT ? text.substring(0, LONGEST_TEXT) : text;
        }
        if (left == null || right == null) {
            return op.startsWith("<") || op.startsWith(">") ? false : null;
        }
        double a = number(left, op);
        double b = number(right, op);
        return switch (op) {
            case "<" -> a < b;
            case ">" -> a > b;
            case "<=" -> a <= b;
            case ">=" -> a >= b;
            case "+" -> a + b;
            case "-" -> a - b;
            case "*" -> a * b;
            case "/" -> b == 0.0 ? null : (Object) (a / b);
            case "%" -> b == 0.0 ? null : (Object) (a % b);
            default -> throw new BadStep("\"" + op + "\" means nothing here");
        };
    }

    private static double number(@Nullable Object value, String what) {
        if (value instanceof Double number) {
            return number;
        }
        throw new BadStep(what + " needs a number, not " + show(value));
    }

    /** Nothing, no, 0 and what is empty count as no. */
    private static boolean truthy(@Nullable Object value) {
        return switch (value) {
            case null -> false;
            case Boolean yes -> yes;
            case Double number -> number != 0.0;
            case String text -> !text.isEmpty();
            case List<?> list -> !list.isEmpty();
            default -> true;
        };
    }

    /** Lists put into lists, over and over, would grow past anything the game could take a tick to go through. */
    private static Object measured(Object value) {
        if (size(value, 0) > LARGEST) {
            throw new BadStep("that list is too large");
        }
        return value;
    }

    private static int size(@Nullable Object value, int depth) {
        if (depth > DEEPEST) {
            throw new BadStep("lists may go " + DEEPEST + " deep at most");
        }
        int size = 1;
        Iterable<?> inside = value instanceof List<?> list ? list : value instanceof Map<?, ?> map ? map.values()
            : List.of();
        for (Object item : inside) {
            size += size(item, depth + 1);
            if (size > LARGEST) {
                break;
            }
        }
        return size;
    }

    static String show(@Nullable Object value) {
        String text = switch (value) {
            case null -> "nothing";
            case Double number -> number == Math.rint(number) && Math.abs(number) < 1.0E9
                ? String.valueOf(number.longValue()) : String.format(Locale.ROOT, "%.1f", number);
            case Entity entity -> Senses.kind(entity) + " #" + entity.getId();
            case List<?> list -> list.stream().limit(20).map(CodeTask::show).collect(Collectors.joining(", "));
            default -> value.toString();
        };
        return text.length() > LONGEST_TEXT ? text.substring(0, LONGEST_TEXT) : text;
    }

    private static @Nullable Object value(JsonElement json) {
        if (json.isJsonNull()) {
            return null;
        }
        if (json.isJsonArray()) {
            List<@Nullable Object> list = new ArrayList<>();
            json.getAsJsonArray().forEach(element -> list.add(value(element)));
            return list;
        }
        if (json.isJsonObject()) {
            Map<String, @Nullable Object> map = new LinkedHashMap<>();
            json.getAsJsonObject().entrySet().forEach(entry -> map.put(entry.getKey(), value(entry.getValue())));
            return map;
        }
        JsonPrimitive primitive = json.getAsJsonPrimitive();
        return primitive.isBoolean() ? (Object) primitive.getAsBoolean() : primitive.isNumber()
            ? (Object) primitive.getAsDouble() : primitive.getAsString();
    }

    private static JsonElement json(@Nullable Object value) {
        return switch (value) {
            case null -> JsonNull.INSTANCE;
            case Boolean yes -> new JsonPrimitive(yes);
            case Double number -> number == Math.rint(number) && Math.abs(number) < 1.0E15
                ? new JsonPrimitive(number.longValue()) : new JsonPrimitive(number);
            case Entity entity -> new JsonPrimitive("#" + entity.getId());
            case List<?> list -> {
                JsonArray array = new JsonArray();
                list.forEach(item -> array.add(json(item)));
                yield array;
            }
            case Map<?, ?> map -> {
                JsonObject object = new JsonObject();
                map.forEach((key, item) -> object.add(String.valueOf(key), json(item)));
                yield object;
            }
            default -> new JsonPrimitive(value.toString());
        };
    }

    // ---- as a task ----------------------------------------------------------------------

    /** The fight with the dragon, if an attack order of the code is in it. */
    public @Nullable DragonFight dragonFight() {
        return this.current() instanceof AttackTask attack ? attack.dragonFight() : null;
    }

    private @Nullable Task current() {
        return this.runs.peek() == null ? null : this.runs.peek().action;
    }

    @Override
    public void stop() {
        for (Run run : this.runs) {
            if (run.action != null) {
                run.action.stop();
                run.action = null;
            }
        }
        super.stop();
    }

    @Override
    public void pause() {
        if (this.current() != null) {
            this.current().pause();
        }
        this.bot.stopFighting();
    }

    @Override
    public void resume() {
        if (this.current() != null) {
            this.current().resume();
        }
    }

    @Override
    public @Nullable PathFollower travel() {
        return this.current() == null ? null : this.current().travel();
    }

    @Override
    public String describe() {
        return "running script " + this.name + ", line " + this.line
            + (this.current() == null ? "" : ": " + this.current().describe());
    }
}
