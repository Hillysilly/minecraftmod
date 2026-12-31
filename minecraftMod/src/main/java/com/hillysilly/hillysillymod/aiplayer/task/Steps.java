package com.hillysilly.hillysillymod.aiplayer.task;

import net.minecraft.tags.ItemTags;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.hillysilly.hillysillymod.aiplayer.AiMemory;
import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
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
        "drop_items", "equip", "eat", "wait", "say", "run_script", "trade", "librarian", "enchant", "anvil", "brew", "farm", "breed", "barter", "sail", "ride", "dive", "loot");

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
            case "mine_pattern" -> MineTask.pattern(bot, () -> pattern(bot, step));
            case "mine_blocks" -> MineTask.kind(bot, !step.has("caves") || step.get("caves").getAsBoolean(),
                new BlockFilter(strings(step, "blocks")),
                whole(step, "count", 1, 1, 1024), whole(step, "radius", 24, 1, 48))
                .anyway(step.has("anyway") && step.get("anyway").getAsBoolean());
            case "collect_items" -> {
                if (step.has("back")) {
                    bot.takeBack(new ItemFilter(required(step, "back")));
                }
                yield new CollectTask(bot, number(step, "radius", 16.0, 1.0, 48.0), PathOptions.ANYTHING);
            }
            case "attack" -> attack(bot, step);
            case "attack_living"
 -> new AttackTask(bot, strings(step, "targets").stream().map(Targets::parse).toList(),
                number(step, "radius", strings(step, "targets").stream().anyMatch(name -> name.startsWith("#")) ? 96.0 : 32.0,
                    1.0, 96.0), whole(step, "count", 0, 0, 1000));
            case "retreat" -> new RetreatTask(bot, number(step, "distance", 24.0, 8.0, 64.0));
            case "shelter" -> new ShelterTask(bot);
            case "place_block" -> isBed(required(step, "block")) ? new BedTask(bot,
                new ItemFilter(required(step, "block")), position(bot, step, "x", "y", "z")) : new PlaceTask(bot, required(step, "block"), position(bot, step, "x", "y", "z"));
            case "use_item" -> use(bot, step);
            case "craft" -> new CraftTask(bot, new ItemFilter(required(step, "item")), whole(step, "count", 1, 1, 640));
            case "smelt" -> new SmeltTask(bot, new ItemFilter(required(step, "item")), whole(step, "count", 0, 0, 640),
                !step.has("wait") || step.get("wait").getAsBoolean());
            case "open_container" -> new ContainerTask(bot, position(bot, step, "x", "y", "z"), items(step, "take"),
                items(step, "put"));
            case "loot" -> new LootTask(bot, text(step, "structure", ""), step.has("anyway") && step.get("anyway").getAsBoolean());
            case "enter_portal" -> new PortalTask(bot,
                step.has("anyway") && step.get("anyway").getAsBoolean());
            case "explore" -> step.has("x") && step.has("z")
                ? ExploreTask.towards(bot, strings(step, "find"), (int) Math.floor(coordinate(step, "x", bot.getX())),
                    (int) Math.floor(coordinate(step, "z", bot.getZ())))
                : new ExploreTask(bot, strings(step, "find"), direction(bot, step),
                whole(step, "distance", 256, 16, 4096));
            case "drop_items" -> drop(bot, new ItemFilter(required(step, "item")), whole(step, "keep", 0, 0, 2304),
                step.has("anyway") && step.get("anyway").getAsBoolean());
            case "equip" -> equip(bot, required(step, "item"));
            case "eat" -> new EatTask(bot).ordered();
            case "trade" -> new TradeTask(bot, text(step, "villager", ""), filter(step, "buy"), filter(step, "sell"),
                whole(step, "count", step.has("buy") ? 1 : 0, 0, 640), whole(step, "max_price", 64, 1, 64));
            case "librarian" -> new LibrarianTask(bot, items(step, "books"), whole(step, "max_price", 64, 1, 64));
            case "enchant" -> new EnchantTask(bot, new ItemFilter(required(step, "item")), whole(step, "most", 3, 1, 3));
            case "anvil" -> new AnvilTask(bot, new ItemFilter(required(step, "item")), items(step, "with"));
            case "brew" -> new BrewTask(bot, required(step, "potion"), step.has("splash") && step.get("splash").getAsBoolean(),
                whole(step, "count", 3, 1, 3));
            case "farm" -> new FarmTask(bot, required(step, "crop"), whole(step, "size", 0, 0, 80));
            case "breed" -> new BreedTask(bot, Targets.parse(required(step, "animal")), whole(step, "pairs", 1, 1, 16));
            case "barter" -> new BarterTask(bot, whole(step, "count", 999, 1, 999), step.has("until") ? new ItemFilter(required(step, "until")) : null,
                whole(step, "until_count", 1, 1, 64), !step.has("pit") || step.get("pit").getAsBoolean());
            case "sail" -> new SailTask(bot, coordinate(step, "x", bot.getX()), coordinate(step, "z", bot.getZ()));
            case "ride" -> new RideTask(bot, coordinate(step, "x", bot.getX()), coordinate(step, "z", bot.getZ()));
            case "dive" -> new DiveTask(bot, position(bot, step, "x", "y", "z"));
            case "break_crystals" -> new CrystalTask(bot);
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

    /** An end crystal is a thing, not a creature, and hitting one by hand blows up in its face: those get shot, or broken from behind cover. */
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
        // What it has no arrows for, or can't get a shot at, it climbs up to.
        shoot.addProperty("or_continue", true);
        JsonObject climb = new JsonObject();
        climb.addProperty("do", "break_crystals");
        if (!others.isEmpty()) {
            climb.addProperty("or_continue", true);
        }
        JsonArray names = new JsonArray();
        others.forEach(names::add);
        living.add("targets", names);
        JsonArray steps = Kit.count(bot, stack -> stack.is(ItemTags.ARROWS)) > 0 ? wrap(shoot) : new JsonArray();
        steps.add(climb);
        if (!others.isEmpty()) {
            steps.add(living);
        }
        if (steps.size() == 1) {
            return new CrystalTask(bot);
        }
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
                return new PortalTask(bot, false, to);
            }
            return new GotoTask(bot, Goal.near(to, range), options, to.toShortString()).knowing(to)
                .offPerch(to.getX(), to.getZ(), to.getY());
        }
        int x = coordinate(step, "x", bot.getX());
        int z = coordinate(step, "z", bot.getZ());
        return new GotoTask(bot, Goal.column(x, z, range), options, "x=" + x + " z=" + z).offPerch(x, z, null);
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

    /** Ticks left of a potion against fire at which the next one is no waste. */
    private static final int SPENT = 200;
    /** Drunk 55 blocks short of the spawner at 19 health, for having caught fire, half of one was gone on the way. */
    private static final double BY_SPAWNER = 24.0;
    private static final float HURT = 14.0F;

    private static Task use(AiPlayer bot, JsonObject step) {
        String item = text(step, "item", "").strip();
        String face = text(step, "face", "").strip().toLowerCase(Locale.ROOT);
        String look = text(step, "look", "").strip().toLowerCase(Locale.ROOT);
        Direction side = face.isEmpty() ? null : Direction.byName(face);
        if (!face.isEmpty() && side == null) {
            throw new BadStep("\"face\" is up, down, north, south, east or west");
        }
        MobEffectInstance proof = bot.getEffect(MobEffects.FIRE_RESISTANCE);
        if (proof != null && proof.getDuration() > SPENT && !item.isEmpty()
            && Kit.find(bot, new ItemFilter(item)::test) >= 0 && Kit.find(bot, new ItemFilter(item)::test) == Kit.find(bot, Kit::isFireproof)) {
            throw new BadStep("not used: a potion of fire resistance is still working on you, for " + proof.getDuration() / 20
                + " seconds more, and a second one on top would be wasted. Keep it until then");
        }
        if (proof == null && !item.isEmpty() && Kit.find(bot, new ItemFilter(item)::test) >= 0
            && Kit.find(bot, new ItemFilter(item)::test) == Kit.find(bot, Kit::isFireproof)
            && bot.healthLeft() > HURT && !bot.isInLava() && SpawnerTask.blazes(bot, BY_SPAWNER) == null) {
            throw new BadStep("not used: it lasts three minutes, no spawner of blazes you have seen is within " + (int) BY_SPAWNER
                + " blocks, and you have " + Math.round(bot.getHealth()) + " health. The rods are at the spawner: keep it until you are there. "
                + "Being on fire is no reason, a shield or cover stops blazes too. It goes by itself if you are about to burn to death");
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
        if (!item.isEmpty() && !step.has("target") && direction == null && isBed(item)) {
            BlockPos at = step.has("x") || step.has("y") || step.has("z") ? position(bot, step, "x", "y", "z") : null;
            boolean there = at != null && bot.level().getBlockState(at).is(BlockTags.BEDS)
                || step.has("block") && isBed(text(step, "block", ""));
            if (!there) {
                return new BedTask(bot, new ItemFilter(item), at);
            }
        }
        return new UseItemTask(bot, item.isEmpty() ? null : new ItemFilter(item),
            step.has("x") || step.has("y") || step.has("z") ? position(bot, step, "x", "y", "z") : null,
            step.has("block") ? new BlockFilter(List.of(required(step, "block"))) : null, side,
            step.has("target") ? Targets.parse(required(step, "target")) : null, direction,
            (int) (20.0 * number(step, "hold", 0.0, 0.0, 60.0)), whole(step, "times", 1, 1, 100));
    }

    private static boolean isBed(String item) {
        String name = item.strip().toLowerCase(Locale.ROOT);
        return name.equals("bed") || name.endsWith("_bed");
    }

    private static Task drop(AiPlayer bot, ItemFilter what, int keep, boolean anyway) {
        return new Task(bot) {
            @Override
            public Status tick() {
                int over = Kit.count(bot, what) - keep;
                String sorts = Kit.sorts(bot, what);
                if (over > 0 && !sorts.isEmpty() && !what.toString().contains("(")) {
                    return this.failed("dropped nothing, since " + what + " could be any of " + sorts + ": name the one you mean, just like that");
                }
                int free = anyway ? over : Math.min(over, Kit.count(bot, what) - Kit.needed(bot, what));
                if (free < over) {
                    this.drop(Math.max(0, free));
                    return this.failed("kept " + Kit.count(bot, what) + " " + what + ": it needs that to beat the game. "
                        + "Drop something else (" + Kit.full(bot) + "), or say anyway: true, as when giving it to somebody");
                }
                int spare = Kit.spareBlocks(bot, what);
                boolean held = spare < over;
                this.drop(Math.min(over, spare));
                return this.done(held ? "kept " + Kit.count(bot, what) + ": it needs blocks to bridge and climb with, "
                    + "and is stranded without them" : "done");
            }

            @Override
            public String describe() {
                return "dropping " + what;
            }

            private void drop(int over) {
                while (over > 0) {
                    ItemStack dropped = bot.getInventory().removeItem(Kit.find(bot, what), over);
                    over -= dropped.getCount();
                    bot.throwOut(dropped);
                }
            }
        };
    }

    private static @Nullable ItemFilter filter(JsonObject step, String key) {
        String name = text(step, key, "").strip();
        return name.isEmpty() ? null : new ItemFilter(name);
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
            int slot = Kit.find(bot, Kit.named(item));
            return Kit.wear(bot, slot) || Kit.hold(bot, slot) ? null : "it has no " + item;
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
        // Asked for by name with an empty list beside it, it means the saved one: a wall against blazes came to nothing that way.
        if (step.has("steps") && !(step.get("steps").isJsonArray() && step.getAsJsonArray("steps").isEmpty() && step.has("name"))) {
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
