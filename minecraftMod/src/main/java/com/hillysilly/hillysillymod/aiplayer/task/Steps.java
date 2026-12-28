package com.hillysilly.hillysillymod.aiplayer.task;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.hillysilly.hillysillymod.aiplayer.AiMemory;
import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Orders as JSON, {@code {"do": "goto", "x": 10, "z": -40}}, made into
 * {@link Task}s. The one place that knows what every order is called and
 * takes: a tool call, a line of a script and {@code /aiplayer do} all come
 * through here.
 *
 * <p>A coordinate is a number, or {@code "~5"}: relative to where the player
 * is when the step begins.
 */
public final class Steps {
    /** Every order there is; each is also a tool of the same name. */
    public static final Set<String> ALL = Set.of("goto", "follow", "mine_pattern", "mine_blocks", "collect_items",
        "attack", "retreat", "shelter", "place_block", "use_item", "craft", "smelt", "open_container", "enter_portal", "explore",
        "drop_items", "equip", "eat", "wait", "say", "run_script");

    private static final int MAX_NESTING = 8;

    private Steps() {
    }

    /** The task for one order. Throws {@link BadStep} with something useful to tell Claude. */
    public static Task parse(AiPlayer bot, JsonObject step) {
        String what = text(step, "do", "");
        return switch (what) {
            case "goto" -> go(bot, step);
            case "follow" -> new FollowTask(bot, entity(bot, required(step, "target")),
                number(step, "distance", 3.0, 1.0, 32.0));
            case "mine_pattern" -> MineTask.pattern(bot, pattern(bot, step));
            case "mine_blocks" -> MineTask.kind(bot, !step.has("caves") || step.get("caves").getAsBoolean(),
                new BlockFilter(strings(step, "blocks")),
                whole(step, "count", 1, 1, 1024), whole(step, "radius", 24, 1, 48));
            case "collect_items" -> new CollectTask(bot, number(step, "radius", 16.0, 1.0, 48.0),
                PathOptions.ANYTHING);
            case "attack" -> attack(bot, step);
            case "attack_living"
 -> new AttackTask(bot, strings(step, "targets").stream().map(Targets::parse).toList(),
                number(step, "radius", strings(step, "targets").stream().anyMatch(name -> name.startsWith("#")) ? 96.0 : 32.0,
                    1.0, 96.0), whole(step, "count", 0, 0, 1000));
            case "retreat" -> new RetreatTask(bot, number(step, "distance", 24.0, 8.0, 64.0));
            case "shelter" -> new ShelterTask(bot);
            case "place_block" -> new PlaceTask(bot, required(step, "block"), position(bot, step, "x", "y", "z"));
            case "use_item" -> use(bot, step);
            case "craft" -> new CraftTask(bot, new ItemFilter(required(step, "item")), whole(step, "count", 1, 1, 640));
            case "smelt" -> new SmeltTask(bot, new ItemFilter(required(step, "item")), whole(step, "count", 0, 0, 640),
                !step.has("wait") || step.get("wait").getAsBoolean());
            case "open_container" -> new ContainerTask(bot, position(bot, step, "x", "y", "z"), items(step, "take"),
                items(step, "put"));
            case "enter_portal" -> new PortalTask(bot,
                step.has("anyway") && step.get("anyway").getAsBoolean());
            case "explore" -> new ExploreTask(bot, strings(step, "find"), direction(bot, step),
                whole(step, "distance", 256, 16, 4096));
            case "drop_items" -> drop(bot, new ItemFilter(required(step, "item")), whole(step, "keep", 0, 0, 2304));
            case "equip" -> equip(bot, required(step, "item"));
            case "eat" -> new EatTask(bot);
            case "wait" -> pause(bot, whole(step, "seconds", 1, 0, 600));
            case "say" -> once(bot, "saying something", () -> {
                bot.agent().say(required(step, "text"));
                return null;
            });
            case "run_script" -> script(bot, step);
            case "repeat" -> new ScriptTask(bot, "loop", wrap(step), Map.of());
            default -> throw new BadStep("there is no order called \"" + what + "\"; there are "
                + String.join(", ", ALL.stream().sorted().toList()) + " and, in a script, repeat");
        };
    }

    // ---- orders with more to them ---------------------------------------------

    /** An end crystal is a thing, not a creature, and hitting one by hand blows up in its face: those get shot. */
    private static Task attack(AiPlayer bot, JsonObject step) {
        List<String> targets = strings(step, "targets");
        List<String> others = targets.stream().filter(name -> !name.contains("crystal")).toList();
        JsonObject living = step.deepCopy();
        living.addProperty("do", "attack_living");
        if (others.size() == targets.size()) {
            return parse(bot, living);
        }
        JsonObject shoot = new JsonObject();
        shoot.addProperty("do", "use_item");
        shoot.addProperty("item", "bow");
        shoot.addProperty("target", "end_crystal");
        shoot.addProperty("times", 64);
        if (others.isEmpty()) {
            return parse(bot, shoot);
        }
        shoot.addProperty("or_continue", true);
        JsonArray names = new JsonArray();
        others.forEach(names::add);
        living.add("targets", names);
        JsonArray steps = wrap(shoot);
        steps.add(living);
        return new ScriptTask(bot, ScriptTask.UNNAMED, steps, Map.of());
    }

    private static Task go(AiPlayer bot, JsonObject step) {
        boolean dig = !step.has("dig") || step.get("dig").getAsBoolean();
        PathOptions options = dig ? PathOptions.ANYTHING : PathOptions.WALK_ONLY;
        double range = number(step, "range", 1.0, 0.0, 64.0);
        if (step.has("target")) {
            Entity to = entity(bot, required(step, "target"));
            return new GotoTask(bot, Goal.near(to.blockPosition(), Math.max(2.0, range)), options,
                to.getDisplayName().getString());
        }
        if (step.has("y")) {
            BlockPos to = position(bot, step, "x", "y", "z");
            if (range <= 1.0 && PortalTask.leadsInto(bot, to)) {
                return new PortalTask(bot, false);
            }
            return new GotoTask(bot, Goal.near(to, range), options, to.toShortString());
        }
        int x = coordinate(step, "x", bot.getX());
        int z = coordinate(step, "z", bot.getZ());
        return new GotoTask(bot, Goal.column(x, z, range), options, "x=" + x + " z=" + z);
    }

    private static Pattern pattern(AiPlayer bot, JsonObject step) {
        BlockPos feet = step.has("x") || step.has("z") ? position(bot, step, "x", "y", "z")
            : PathFollower.feet(bot);
        String shape = text(step, "pattern", "");
        return switch (shape) {
            case "box" -> Pattern.box(position(bot, step, "x1", "y1", "z1"), position(bot, step, "x2", "y2", "z2"));
            case "tunnel" -> Pattern.tunnel(feet, direction(bot, step), whole(step, "length", 8, 1, 256),
                whole(step, "width", 1, 1, 9), whole(step, "height", 2, 1, 9));
            case "stairs" -> Pattern.stairs(feet, direction(bot, step), coordinate(step, "to_y", bot.getY()));
            case "strip" -> Pattern.strip(feet, direction(bot, step), whole(step, "length", 16, 1, 128),
                whole(step, "branch", 6, 1, 32), whole(step, "spacing", 3, 2, 16));
            case "custom" -> {
                List<BlockPos> blocks = new ArrayList<>();
                for (JsonElement element : array(step, "offsets")) {
                    JsonArray offset = element.getAsJsonArray();
                    if (offset.size() != 3) {
                        throw new BadStep("each of \"offsets\" is [x, y, z] from the start");
                    }
                    blocks.add(feet.offset(offset.get(0).getAsInt(), offset.get(1).getAsInt(),
                        offset.get(2).getAsInt()));
                }
                yield Pattern.list(blocks);
            }
            default -> throw new BadStep("\"pattern\" is box, tunnel, stairs, strip or custom, not \"" + shape + "\"");
        };
    }

    private static Task use(AiPlayer bot, JsonObject step) {
        String item = text(step, "item", "").strip();
        String face = text(step, "face", "").strip().toLowerCase(Locale.ROOT);
        String look = text(step, "look", "").strip().toLowerCase(Locale.ROOT);
        Direction side = face.isEmpty() ? null : Direction.byName(face);
        if (!face.isEmpty() && side == null) {
            throw new BadStep("\"face\" is up, down, north, south, east or west");
        }
        Vec3 direction = null;
        if (!look.isEmpty() && !look.equals("ahead")) {
            Direction way = Direction.byName(look);
            if (way == null) {
                throw new BadStep("\"look\" is up, down, north, south, east, west or ahead");
            }
            // Level with the horizon would mostly hit the ground it stands on; a little up doesn't.
            direction = Vec3.atLowerCornerOf(way.getUnitVec3i()).add(0.0, way.getAxis().isVertical() ? 0.0 : 0.2, 0.0);
        }
        return new UseItemTask(bot, item.isEmpty() ? null : new ItemFilter(item),
            step.has("x") || step.has("y") || step.has("z") ? position(bot, step, "x", "y", "z") : null,
            step.has("block") ? new BlockFilter(List.of(required(step, "block"))) : null, side,
            step.has("target") ? Targets.parse(required(step, "target")) : null, direction,
            (int) (20.0 * number(step, "hold", 0.0, 0.0, 60.0)), whole(step, "times", 1, 1, 100));
    }

    private static Task drop(AiPlayer bot, ItemFilter what, int keep) {
        return once(bot, "dropping " + what, () -> {
            int over = Kit.count(bot, what) - keep;
            while (over > 0) {
                int slot = Kit.find(bot, what);
                ItemStack dropped = bot.getInventory().removeItem(slot, over);
                over -= dropped.getCount();
                bot.throwOut(dropped);

            }
            return null;
        });
    }

    private static List<ItemFilter> items(JsonObject step, String key) {
        return step.has(key) ? strings(step, key).stream().map(ItemFilter::new).toList() : List.of();
    }

    private static Task equip(AiPlayer bot, String item) {
        return once(bot, "equipping " + item, () -> {
            if (item.equals("armor") || item.equals("armour")) {
                Kit.wearBest(bot);
                return null;
            }
            return Kit.hold(bot, Kit.find(bot, Kit.named(item))) ? null : "it has no " + item;
        });
    }

    private static Task script(AiPlayer bot, JsonObject step) {
        if (bot.nesting >= MAX_NESTING) {
            throw new BadStep("scripts are running scripts more than " + MAX_NESTING + " deep; does one run itself?");
        }
        Map<String, JsonElement> arguments = new HashMap<>();
        if (step.has("args") && step.get("args").isJsonObject()) {
            step.getAsJsonObject("args").entrySet().forEach(e -> arguments.put(e.getKey(), e.getValue()));
        }
        if (step.has("resume") && step.get("resume").getAsBoolean()) {
            if (bot.unfinished == null) {
                throw new BadStep("there is no script to go on with; none has failed or been cut short in this life "
                    + "(one written as code always starts over)");
            }
            return new ScriptTask(bot, bot.unfinished);
        }
        if (step.has("steps")) {
            return new ScriptTask(bot, text(step, "name", ScriptTask.UNNAMED), steps(step), arguments);
        }
        if (step.has("code")) {
            return new CodeTask(bot, text(step, "name", ScriptTask.UNNAMED), Code.parse(required(step, "code")),
                arguments);
        }
        String name = required(step, "name");
        AiMemory.Script saved = bot.agent().memory().script(name);
        if (saved == null) {
            throw new BadStep("there is no script called \"" + name + "\"; there are: "
                + String.join(", ", bot.agent().memory().scriptNames()));
        }
        return saved.isCode() ? new CodeTask(bot, name, Code.parse(saved.code()), arguments)
            : new ScriptTask(bot, name, saved.steps(), arguments);
    }

    private static JsonArray wrap(JsonObject step) {
        JsonArray steps = new JsonArray();
        steps.add(step);
        return steps;
    }

    // ---- small tasks -------------------------------------------------------------

    private interface Deed {
        /** Null, or what went wrong. */
        @Nullable String run();
    }

    private static Task once(AiPlayer bot, String what, Deed deed) {
        return new Task(bot) {
            @Override
            public Status tick() {
                String problem = deed.run();
                return problem == null ? this.done("done") : this.failed(problem);
            }

            @Override
            public String describe() {
                return what;
            }
        };
    }

    private static Task pause(AiPlayer bot, int seconds) {
        return new Task(bot) {
            private int left = seconds * 20;

            @Override
            public Status tick() {
                return this.left-- > 0 ? Status.RUNNING : this.done("waited");
            }

            @Override
            public String describe() {
                return "waiting " + Math.max(0, this.left / 20) + "s";
            }
        };
    }

    // ---- reading arguments ---------------------------------------------------------

    static String text(JsonObject step, String key, String otherwise) {
        return step.has(key) && !step.get(key).isJsonNull() ? step.get(key).getAsString() : otherwise;
    }

    private static String required(JsonObject step, String key) {
        String value = text(step, key, "").strip();
        if (value.isEmpty()) {
            throw new BadStep("\"" + key + "\" is missing");
        }
        return value;
    }

    private static double number(JsonObject step, String key, double otherwise, double least, double most) {
        return step.has(key) ? Mth.clamp(step.get(key).getAsDouble(), least, most) : otherwise;
    }

    static int whole(JsonObject step, String key, int otherwise, int least, int most) {
        return (int) number(step, key, otherwise, least, most);
    }

    private static JsonArray array(JsonObject step, String key) {
        if (!step.has(key) || !step.get(key).isJsonArray()) {
            throw new BadStep("\"" + key + "\" has to be a list");
        }
        return step.getAsJsonArray(key);
    }

    static JsonArray steps(JsonObject step) {
        JsonArray steps = array(step, "steps");
        for (JsonElement element : steps) {
            if (!element.isJsonObject()) {
                throw new BadStep("each of \"steps\" is an object like {\"do\": \"goto\", \"x\": 10, \"z\": 5}");
            }
        }
        return steps;
    }

    private static List<String> strings(JsonObject step, String key) {
        List<String> strings = new ArrayList<>();
        if (step.has(key) && step.get(key).isJsonPrimitive()) {
            strings.add(step.get(key).getAsString());
        } else {
            array(step, key).forEach(element -> strings.add(element.getAsString()));
        }
        if (strings.isEmpty()) {
            throw new BadStep("\"" + key + "\" is empty");
        }
        return strings;
    }

    private static int coordinate(JsonObject step, String key, double from) {
        String text = required(step, key);
        try {
            return text.startsWith("~")
                ? Mth.floor(from + 0.2 * (key.startsWith("y") || key.equals("to_y") ? 1 : 0)
                    + (text.length() == 1 ? 0.0 : Double.parseDouble(text.substring(1))))
                : Mth.floor(Double.parseDouble(text));
        } catch (NumberFormatException e) {
            throw new BadStep("\"" + key + "\" should be a number, or \"~3\" for 3 from here, not \"" + text + "\"");
        }
    }

    private static BlockPos position(AiPlayer bot, JsonObject step, String x, String y, String z) {
        return new BlockPos(coordinate(step, x, bot.getX()), coordinate(step, y, bot.getY()),
            coordinate(step, z, bot.getZ()));
    }

    private static Direction direction(AiPlayer bot, JsonObject step) {
        String name = text(step, "direction", "").toLowerCase(Locale.ROOT);
        if (name.isEmpty()) {
            return bot.getDirection();
        }
        Direction direction = Direction.byName(name);
        if (direction == null || direction.getAxis().isVertical()) {
            throw new BadStep("\"direction\" is north, south, east or west");
        }
        return direction;
    }

    /** Somebody nearby: a player by name, {@code #id}, or the nearest of a kind. */
    private static Entity entity(AiPlayer bot, String name) {
        Targets wanted = Targets.parse(name);
        Entity best = null;
        for (LivingEntity entity : bot.level().getEntitiesOfClass(LivingEntity.class,
                bot.getBoundingBox().inflate(128.0), entity -> entity != bot && entity.isAlive()
                    && wanted.test().test(bot, entity))) {
            if (best == null || bot.distanceToSqr(entity) < bot.distanceToSqr(best)) {
                best = entity;
            }
        }
        if (best == null) {
            throw new BadStep("there is nobody called \"" + name + "\" within 128 blocks");
        }
        return best;
    }
}
