package com.hillysilly.hillysillymod.aiplayer;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.hillysilly.hillysillymod.aiplayer.claude.McpServer;
import com.hillysilly.hillysillymod.aiplayer.claude.McpServer.Result;
import com.hillysilly.hillysillymod.aiplayer.task.BadStep;
import com.hillysilly.hillysillymod.aiplayer.task.BlockFilter;
import com.hillysilly.hillysillymod.aiplayer.task.Code;
import com.hillysilly.hillysillymod.aiplayer.task.DragonFight;
import com.hillysilly.hillysillymod.aiplayer.task.Pattern;
import com.hillysilly.hillysillymod.aiplayer.task.Steps;
import com.hillysilly.hillysillymod.aiplayer.task.Targets;
import com.hillysilly.hillysillymod.aiplayer.task.Task;
import com.hillysilly.hillysillymod.fakeplayer.FightBrain;
import com.hillysilly.hillysillymod.fakeplayer.FightTactics;
import com.hillysilly.hillysillymod.jarvis.BlockGrid;
import com.mojang.logging.LogUtils;
import com.hillysilly.hillysillymod.aiplayer.path.Terrain;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.level.block.state.BlockState;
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
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * The tools each of an AI player's two models gets. Both can look. Only the
 * operator can act, and only the strategist can change goals, plan and
 * scripts, so the two never pull the same body two ways.
 *
 * <p>Every action tool is one of the orders in {@link Steps}, under the same
 * name with the same arguments, so what works as a tool works as a line of a
 * script.
 */
final class AiTools implements McpServer.ToolBox {
    enum Role {
        STRATEGIST, OPERATOR
    }

    private static final Logger LOGGER = LogUtils.getLogger();
    /** Longest any tool may wait for the server thread. */
    private static final int PATIENCE = 20;
    private static final int VIEW = 24;
    /** Characters on the strategist's scratchpad. */
    private static final int PAGE = 6000;

    private final AiAgent agent;
    private final Role role;

    private static final String CODE_HELP = codeHelp();

    private static String codeHelp() {
        try (InputStream in = AiTools.class.getResourceAsStream("/hillysilly_aiplayer/code.md")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    AiTools(AiAgent agent, Role role) {
        this.agent = agent;
        this.role = role;
    }

    // ---- what there is -----------------------------------------------------

    @Override
    public JsonArray list() {
        JsonArray tools = new JsonArray();
        tools.add(tool("look", "A fresh world update: state, inventory, creatures, blocks, structures."));
        tools.add(tool("find_blocks", "Where the nearest blocks of some kinds are, of those you can see from here "
                + "or have seen before. Nothing behind walls.",
            strings("blocks!", "ids like iron_ore (includes deepslate_iron_ore), or tags like #logs"),
            number("radius", "default 32, at most 48")));
        tools.add(tool("view_blocks", "A map of every block in a box, one character each, layer by layer. What you "
                + "can't see from here and haven't seen says unseen. At most "
                + VIEW + " blocks along a side; ask for the smallest box that will do.",
            place("x1!"), place("y1!"), place("z1!"), place("x2!"), place("y2!"), place("z2!")));
        tools.add(tool("say", "Say something in chat, to everyone.", text("text!", "one short line")));
        if (this.role == Role.STRATEGIST) {
            this.planning(tools);
        } else {
            this.acting(tools);
        }
        return tools;
    }

    /** Notes and scripts, which both write: the operator for what it is doing, the strategist for what will come up. */
    private static void scripting(JsonArray tools, boolean mayCode) {
        tools.add(tool("save_note", "Remember a fact worth keeping: where home, a mine, a portal or a village is, which "
            + "way an eye flew. Empty text forgets it.", text("key!", "a short name"), text("text!", "the fact")));
        JsonObject steps = property("array", mayCode ? "steps" : "steps!",
            "Each step is an order as an object: {\"do\": \"mine_pattern\", \"pattern\": \"tunnel\", \"length\": 8}. "
                + "Also {\"do\": \"repeat\", \"times\": 5, \"steps\": [...]}. Coordinates: \"^3\" is 3 from where the "
                + "script began, which is what building something needs; \"~3\" is 3 from where you stand when that "
                + "step starts. \"$name\" is an argument given to run_script. \"or_continue\": true lets a step fail "
                + "without ending the script. An empty list deletes the script.");
        steps.add("items", type("object"));
        String what = "Save a script, to run by name with run_script. For anything done more than "
            + "once: a mining pattern, a portal frame, a bucket trick, a farm round.";
        JsonObject name = text("name!", "short_name");
        JsonObject description = text("description!", "what it does and which arguments it takes");
        tools.add(mayCode ? tool("save_script", what + " Give either steps, for a fixed list of orders, or code, when "
                + "it depends on what happens: above all, how to fight something. Saving code that is being run swaps it "
                + "in at once.", name, description, steps,
            text("code", "while, if and else, in the language script_help explains. Checked as it is saved"))
            : tool("save_script", what, name, description, steps));
        tools.add(tool("script_help", mayCode ? "How to write code, with every check and move there is, and every order "
            + "with its arguments. Or, given a name, what that script says." : "Every step a script can use, with its "
            + "arguments. Or, given a name, what that script says.", text("name", "a saved script")));
    }

    private void planning(JsonArray tools) {
        tools.add(tool("write_scratchpad", "Your planning page for the approach, which only you see and which outlasts your conversation. "
            + "Replaces what is on it.", text("text!", "the whole page, at most " + PAGE + " characters")));
        tools.add(tool("set_goals", "Replace the list of goals, in order of importance.",
            strings("goals!", "each one checkable: \"have 3 iron ingots\", not \"get stronger\"")));
        tools.add(tool("set_goal_status", "Mark a goal.", number("goal!", "its number"),
            text("status!", "open, active, done, or blocked: why")));
        tools.add(tool("set_plan", "Replace the plan the operator works from. It sees this, the goals, the notes and "
            + "the script names, and nothing else you write.", text("plan!", "short, concrete next steps")));
        scripting(tools, true);
    }

    private void acting(JsonArray tools) {
        orders().forEach(tools::add);
        scripting(tools, false);
        tools.add(tool("stop", "Drop the current task and everything queued.",
            text("because", "what has changed; needed while the task is still getting on")));
        tools.add(tool("set_tactics", "How you fight, from now on and in the fight you are in. Only give what "
                + "should change.",
            text("skill", "easy, normal or hard: reactions and aim"),
            text("stance", "press (stay on them), kite (back off between hits: strong melee enemies), or hold (don't "
                + "chase: guarding a spot)"),
            number("spacing", "distance to keep, 1.5 to 4; default 2.9"),
            number("crit", "chance of going for jump crits, 0 to 1"),
            number("eat_below", "health at which you eat a golden apple"),
            number("retreat_below", "health at which you break off and run; default 0, never: hurt, "
                + "you fight more carefully"),
            text("ranged", "bow against monsters: auto (the default: shoot whenever you have a bow and arrows, "
                + "keeping your distance, but save the last 8), never, or always"),
            flag("strafe", "circle the target"), flag("shield", "use a shield if you have one"),
            flag("build", "pillar and bridge to reach the target"),
            flag("defend", "hit back by reflex when attacked")));
        tools.add(tool("ignore_mobs", "Overrule your reflexes about monsters: you walk, mine and smelt on as if they "
            + "weren't there, neither hitting back, going round them nor running. One that lands a blow counts again.",
            strings("targets!", "#id, a kind such as zombie, or hostile for all of them"),
            number("seconds", "how long; default 60, at most 600; 0 to mind them all again")));
        tools.add(tool("set_goal_status", "Mark a goal once it is really done, or blocked.",
            number("goal!", "its number"), text("status!", "active, done, or blocked: why")));
        tools.add(tool("feel_about", "Make up your mind about a player, over what they said or did. It is kept, and "
            + "you see it from then on. An enemy you may attack, by name, until you make up or kill them: "
            + "for a duel they ask for, too. So you may whoever hit or killed you in the last ten minutes, without this.",
            text("player!", "their name"), text("feeling!", "friend, neutral, wary or enemy"),
            text("why!", "what they said or did, in a few words")));
        tools.add(tool("ask_strategist", "Ask for a new plan: the plan is finished, isn't working, or something big "
            + "changed. Carry on with something sensible meanwhile.", text("why!", "what happened")));
    }

    /** The orders, as tools. {@code queue} is added to each of them. */
    private static List<JsonObject> orders() {
        List<JsonObject> orders = new ArrayList<>();
        orders.add(order("goto", "Go somewhere. Finds its own way: jumps, swims, and unless dig is false also mines, "
                + "bridges and pillars with cheap blocks. Long trips are fine.",
            place("x"), place("y (leave out for ground level; always give it in the Nether, which has none: you end up on any floor of it)", "y"), place("z"),
            text("target", "instead of x/z: a player's name, or #id of a creature"),
            number("range", "how many blocks off still counts as there; default 1"),

            flag("dig", "may change blocks on the way; default true"),
            flag("anyway", "a long way at night though you are not fit for it, or while your food is still cooking")));
        orders.add(order("follow", "Stay near somebody until told otherwise.",
            text("target!", "a player's name, or #id"), number("distance", "default 3")));
        orders.add(order("mine_blocks", "Mine so many of some kinds of block, whole veins and trees at a "
                + "time, and pick up the drops. Takes what you can see or have seen. For ores, with none in sight, it "
                + "goes looking through the caves it can walk into from here, and mines what shows there. For stone, it digs "
                + "down to it. Lava against ore or obsidian it walls off by itself first, with 8 or more cobblestone.",
            strings("blocks!", "ids like iron_ore, or tags like #logs"), number("count", "how many; default 1"),
            number("radius", "how far to look; default 24, at most 48"),
            flag("caves", "for ores: go looking through caves; default true"),
            flag("anyway", "into the caves though you are not fit for them")));
        orders.add(order("mine_pattern", "Mine a shape, then pick up the drops. At most " + Pattern.MAX_BLOCKS
                + " blocks. Shapes: box (x1..z2); tunnel (length, width, height); stairs (to_y, up or down); strip "
                + "(branch mine: length, branch, spacing); custom (offsets). All but box start where you stand, or at "
                + "x y z, and go in direction.",
            text("pattern!", "box, tunnel, stairs, strip or custom"),
            text("direction", "north, south, east or west; default the way you face"),
            place("x"), place("y"), place("z"),
            number("length", "tunnel, strip"), number("width", "tunnel; default 1"),
            number("height", "tunnel; default 2"), place("to_y"), number("branch", "strip: side tunnel length; 6"),
            number("spacing", "strip: blocks between side tunnels; 3"),
            place("x1"), place("y1"), place("z1"), place("x2"), place("y2"), place("z2"), offsets()));
        orders.add(order("collect_items", "Pick up everything lying around, but for what you threw away yourself.",
            number("radius", "default 16"), text("back", "an item id: something you threw away and want back after all")));
        orders.add(order("attack", "Fight through a list of targets, most important kind first. Gets to them, fights "
                + "with your tactics, uses your best weapon and armour by itself.",
            strings("targets!", "#id, a kind like zombie, a player's name, hostile for any monster, or end_crystal: shot, or "
                + "without arrows broken by hand from behind cover, all by itself"),
            number("count", "how many to kill; default all. Order the whole number you need at once: it takes them one at a time, eats "
                + "and rests in between, picks up what they drop and goes on to the next. An order for each only adds waiting"),
            number("radius", "how far to look; default 32, or 96 for a #id")));
        orders.add(order("retreat", "Run from everything that is after you.", number("distance", "default 24")));
        orders.add(order("shelter", "Dig in: finds dry ground close by, digs a hole three deep, closes it overhead and stays "
                + "until morning (by day: until healed). With a pickaxe and 10 or more health it uses the night to dig a "
                + "strip mine from there. Order it once, before anything is close, and leave it; any new order ends it."));
        orders.add(order("place_block", "Put one block down, against something already there.",
            text("block!", "an item you carry, like torch"), place("x!"), place("y!"), place("z!")));
        orders.add(order("use_item", "Right-click with any item, the way a player would: how everything without a "
                + "tool of its own gets done. Buckets on water or lava, flint and steel, seeds, beds, doors, levers, "
                + "ender eyes, gold ingots on a piglin, a bow at a target. Walks to where it can click by itself. "
                + "You hear exactly what changed afterwards, such as the block, what you hold now, and which way "
                + "something thrown flew.",
            text("item", "an item you carry; leave out to click with whatever you hold"),
            place("the block to click, or the empty space to use it into (pour, light, place)", "x"),
            place("y"), place("z"),
            text("face", "which side of the block: up, down, north, south, east, west; default any"),
            text("block", "instead of x y z: the nearest block of this kind, such as lava or water to fill a bucket at"),
            text("target", "instead of x y z: a creature or thing, as in attack, or end_crystal. Bows, tridents, "
                + "snowballs and pearls are aimed at it from a distance"),
            text("look", "instead of either: up, down, north, south, east, west or ahead"),
            number("hold", "seconds to hold the button; by default as long as the item needs"),
            number("times", "default 1; with a bow it stops when the target is dead")));
        orders.add(order("craft", "Craft something, with everything in between (planks, sticks) and a crafting table "
                + "if it takes one. If something is missing it says what.",
            text("item!", "an item id, or a kind like planks"), number("count", "how many more to make; default 1")));
        orders.add(order("smelt", "Smelt or cook in a furnace: one nearby, your own, or a new one from 8 cobblestone. "
                + "Finds fuel in your inventory (coal, charcoal, planks, logs). Takes 10 seconds an item, which you don't "
                + "stand around for: it is left cooking, and fetched by itself when it is ready and you are near, or when "
                + "you craft with it.",
            text("item!", "what goes in or what should come out: raw_iron or iron_ingot"),
            number("count", "default all you have"), flag("wait", "stand by until it is done; default false")));
        orders.add(order("open_container", "Open a chest, barrel or anything else that holds things, and move items.",
            place("x!"), place("y!"), place("z!"),
            strings("take", "item ids to take; if you give neither take nor put, everything"),
            strings("put", "item ids to leave in it")));
        orders.add(order("loot", "Go through a structure you have seen, within 64 blocks: walks its rooms, opens every chest it "
                + "comes to see (chests in minecarts too), takes all but rubbish, and hay bales and gold blocks along. The update "
                + "says what each kind of structure has and where; what is buried or under water you go to yourself first.",
            text("structure", "which kind, like village or shipwreck; default the nearest"),
            flag("anyway", "into a bastion though you are not fit for it")));
        orders.add(order("enter_portal", "Go through the nearest lit portal, Nether or End, within 48 blocks. "
                + "Checks first that you are packed for the Nether.",
            flag("anyway", "go to the Nether without what it says is missing, or leave it hurt at night or with food still cooking")));
        orders.add(order("explore", "Walk one way until you see something you are looking for. Much better than goto "
                + "for finding things.",
            strings("find!", "blocks (coal_ore, #logs, lava), creatures (cow, enderman), structures (village, "
                + "fortress, stronghold) or biomes (plains); any one of them ends it"),
            text("direction", "north, south, east or west; default the way you face"),
            place("x"), place("z (with x: explore towards there, in place of a direction and distance)", "z"),
            number("distance", "blocks to go before giving up; default 256"),
            flag("anyway", "at night though you are not fit for it, or while your food is still cooking")));
        orders.add(order("drop_items", "Throw items away to make room.", text("item!", "an item id"),
            number("keep", "how many to keep; default 0. Of blocks to build with it always keeps 64 in the Nether and 16 elsewhere"),
            flag("anyway", "even what the way to the dragon needs, such as your only bed; for giving it to somebody")));
        orders.add(order("trade", "Trade with a villager or wandering trader within 48 blocks: buys one thing, or sells it for "
                + "emeralds. Asks round until one has it. With neither buy nor sell it reports what the nearest one offers.",
            text("buy", "what you want: an item id, or an enchantment for its book, such as mending or protection_3"),
            text("sell", "what you give for emeralds, such as wheat, stick, coal, iron_ingot"),
            number("count", "how many to buy (default 1) or sell (default all it takes)"),
            text("villager", "#id, or a trade such as librarian, armorer, cleric, or wandering_trader; default anybody"),
            number("max_price", "most emeralds for one trade; default 64")));
        orders.add(order("librarian", "Get a villager to sell the enchanted book you want: puts a lectern down by one without a "
                + "trade, looks at its offers, takes the lectern away and starts over until one is right, then buys it, so that it stays. "
                + "Takes a lectern (4 slabs and a bookshelf), a villager without a trade, daylight, and up to 64 emeralds and a book.",
            strings("books!", "enchantments, with the level it needs at least; any one of them will do: mending, protection_3, "
                + "unbreaking_3, power_4. One takes about 60 tries of 5 seconds, several are quicker, a high level takes longer"),
            number("max_price", "settle for no dearer; default 64")));
        orders.add(order("enchant", "Enchant a tool, weapon, piece of armour (worn or not) or book at an enchanting table, "
                + "near by or carried. Takes the best offer you have the levels and lapis_lazuli for.",
            text("item!", "an item id"), number("most", "the highest of the three offers to take, 1 to 3; default 3")));
        orders.add(order("anvil", "Put enchanted books onto something, or mend it, at an anvil near by or carried. Costs levels.",
            text("item!", "what to work on, worn or not"),
            strings("with!", "one after another: enchantments you have a book of (mending, protection), its material "
                + "(iron_ingot, diamond) to mend it, or the same item to join the two")));
        orders.add(order("brew", "Brew up to three bottles of a potion at a brewing stand near by, or your own. Crafts and fills what "
                + "it can by itself and says what is missing. Everything starts with nether_wart. 20 seconds a step.",
            text("potion!", "fire_resistance (magma_cream), healing (glistering_melon_slice), strength (blaze_powder), slow_falling "
                + "(phantom_membrane), swiftness (sugar), regeneration (ghast_tear), water_breathing (pufferfish); long_ before "
                + "the name takes redstone too, strong_ glowstone_dust"),
            flag("splash", "to throw rather than drink; takes gunpowder"), number("count", "bottles, 1 to 3; default 3")));
        orders.add(order("farm", "See to a field within 20 blocks: harvest what is ripe, sow it again, and make it bigger by tilling "
                + "grass or dirt near water. Doesn't wait: come back every 20 minutes. Makes a hoe by itself.",
            text("crop!", "wheat, carrot, potato, beetroot or nether_wart (on soul_sand, no water)"),
            number("size", "blocks the field should have, such as 24; default only what is there")));
        orders.add(order("breed", "Feed grown animals within 32 blocks two by two, so that there are more: food that never runs out.",
            text("animal!", "cow or sheep (wheat), pig (carrot, potato), chicken (seeds)"),
            number("pairs", "how many pairs; default 1")));
        orders.add(order("barter", "Give gold ingots to the piglins within 24 blocks, one each at a time, and pick up what they throw back. "
                + "One takes 6 seconds over an ingot, so the more piglins the quicker. Digs a hole two deep first and throws gold in, so that they come and "
                + "can't wander off again, and makes ingots of your nuggets. Wear a piece of gold armour. One ingot in 29 brings fire resistance.",
            number("count", "how many gold_ingot at most; default all"),
            text("until", "stop once you carry this, such as fire_resistance"), number("until_count", "how many of that; default 1"),
            flag("pit", "false: leave them where they stand")));
        orders.add(order("sail", "Go by boat as near to a place as the water leads, and take the boat along again. The way to cross seas "
                + "and follow rivers: faster than running, costs no food. Uses a boat you carry or crafts one (5 planks).",
            number("x!", ""), number("z!", "")));
        orders.add(order("ride", "Ride a horse, donkey or mule within 48 blocks to a place, twice as fast as running, for long ways over "
                + "open land. Tames it and saddles it first; takes a saddle (from chests, or 3 leather and an iron_ingot).",
            number("x!", ""), number("z!", "")));
        orders.add(order("dive", "Dive for one block under water, up to 20 blocks down (64 with water_breathing): takes everything out of "
                + "it if it is a chest, mines it otherwise, and comes back up in time, as often as it takes.",
            number("x!", ""), number("y!", ""), number("z!", "")));
        orders.add(order("equip", "Hold an item, put on a piece of armour, or put on your best armour.",
            text("item!", "an item id, or \"armor\"")));
        orders.add(order("eat", "Eat until full. You also do this by reflex when hungry and safe."));
        JsonObject steps = property("array", "steps", "instead of a saved one: the steps themselves");
        steps.add("items", type("object"));
        orders.add(order("run_script", "Run a saved script, or a list of steps right here.",
            text("name", "a saved script"), property("object", "args", "its arguments"), steps,
            flag("resume", "go on with the script that last failed or was cut short, from the step it stopped at, "
                + "instead of starting one")));
        return orders;
    }

    // ---- doing it ------------------------------------------------------------

    @Override
    public Result call(String tool, JsonObject arguments) {
        try {
            return CompletableFuture.supplyAsync(() -> this.run(tool, arguments), this.agent.server())
                .get(PATIENCE, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            return Result.problem("The game did not get round to it (is it paused?).");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Result.problem("Interrupted.");
        } catch (ExecutionException e) {
            LOGGER.warn("AI player tool {} {} failed", tool, arguments, e.getCause());
            return Result.problem("That broke something: " + e.getCause());
        }
    }

    /** On the server thread. */
    private Result run(String tool, JsonObject arguments) {
        Result result = this.carryOut(tool, arguments);
        this.agent.box().note(this.role.name().toLowerCase(Locale.ROOT), tool + " " + arguments + " -> " + result.text());
        this.agent.talk().tool(this.role, tool, arguments, result.error(), result.text());
        return result;
    }

    private Result carryOut(String tool, JsonObject arguments) {
        AiPlayer bot = this.agent.body();
        if (bot == null) {
            return Result.problem("You are dead. You will be back in a few seconds.");
        }
        LOGGER.info("{} ({}): {} {}", this.agent.name(), this.role.name().toLowerCase(Locale.ROOT), tool, arguments);
        try {
            Result looked = this.look(bot, tool, arguments);
            if (looked == null) {
                looked = this.script(tool, arguments);
            }
            if (looked != null) {
                return looked;
            }
            return this.role == Role.STRATEGIST ? this.plan(tool, arguments) : this.act(bot, tool, arguments);
        } catch (BadStep | IllegalStateException | UnsupportedOperationException | NumberFormatException e) {
            return Result.problem("That makes no sense: " + e.getMessage());
        }
    }

    /** The tools both have; null if it isn't one. */
    private Result look(AiPlayer bot, String tool, JsonObject arguments) {
        return switch (tool) {
            case "look" -> Result.ok(WorldUpdate.of(bot));
            case "find_blocks" -> find(bot, arguments);
            case "view_blocks" -> view(bot, arguments);
            case "say" -> {
                this.agent.say(this.role, string(arguments, "text"));
                yield Result.ok("Said.");
            }
            default -> null;
        };
    }

    private Result plan(String tool, JsonObject arguments) {
        AiMemory memory = this.agent.memory();
        return switch (tool) {
            case "set_goals" -> {
                memory.setGoals(texts(arguments, "goals"));
                yield Result.ok("Goals set.");
            }
            case "set_goal_status" -> this.goalStatus(arguments);
            case "write_scratchpad" -> {
                String text = string(arguments, "text");
                if (text.length() > PAGE) {
                    yield Result.problem("That is " + text.length() + " characters and " + PAGE + " fit. Leave out what no longer matters.");
                }
                memory.setScratchpad(text);
                yield Result.ok("Written.");
            }
            case "set_plan" -> {
                memory.setPlan(string(arguments, "plan"));
                this.agent.planned();
                yield Result.ok("The operator will see it with its next update.");
            }
            default -> Result.problem("There is no tool called " + tool + ".");
        };
    }

    /** Notes and scripts, which both may write; null if it isn't that. */

    private @Nullable Result script(String tool, JsonObject arguments) {
        return switch (tool) {
            case "save_note" -> orProblem(this.agent.memory().note(string(arguments, "key"),
                arguments.has("text") ? arguments.get("text").getAsString() : ""), "Noted.");
            case "save_script" -> this.saveScript(arguments);
            case "script_help" -> {
                if (arguments.has("name") && !arguments.get("name").getAsString().isBlank()) {
                    yield this.showScript(arguments.get("name").getAsString());
                }
                JsonArray orders = new JsonArray();
                orders().forEach(orders::add);
                // Only for scripts: as a tool, the operator takes it for "let the task finish", which it ends.
                orders.add(tool("wait", "Do nothing for a while.", number("seconds!", "at most 600")));
                yield Result.ok((this.role == Role.STRATEGIST ? CODE_HELP + "\n\nThe orders, for steps and for code:\n"
                    : "") + orders);
            }
            default -> null;
        };
    }

    private Result saveScript(JsonObject arguments) {
        String code = arguments.has("code") && !arguments.get("code").isJsonNull()
            ? arguments.get("code").getAsString() : "";
        if (!code.isBlank()) {
            return this.saveCode(string(arguments, "name"), arguments, code);
        }
        JsonElement steps = arguments.get("steps");
        if (steps == null || !steps.isJsonArray()) {
            return Result.problem("Give either \"steps\", a list, or \"code\", a text.");
        }
        String unknown = unknownStep(steps.getAsJsonArray());
        if (unknown != null) {
            return Result.problem("Not saved: " + unknown);
        }
        return orProblem(this.agent.memory().saveScript(string(arguments, "name"),
            arguments.has("description") ? arguments.get("description").getAsString() : "", steps.getAsJsonArray(),
            ""), "Saved.");
    }

    /** Code is read through now, while whoever wrote it can still fix it, and swapped in at once if it is being run. */
    private Result saveCode(String name, JsonObject arguments, String code) {
        try {
            Code.parse(code);
        } catch (BadStep e) {
            return Result.problem("Not saved: " + e.getMessage());
        }
        AiMemory memory = this.agent.memory();
        AiMemory.Script old = memory.script(name);
        String problem = memory.saveScript(name, arguments.has("description")
            ? arguments.get("description").getAsString() : old == null ? "" : old.description(), new JsonArray(), code);
        if (problem != null) {
            return Result.problem(problem);
        }
        AiPlayer bot = this.agent.body();
        if (bot != null && bot.swapCode(name, Code.parse(code))) {
            return Result.ok("Saved. It was being run, so the new code has taken over, from the start.");
        }
        return Result.ok("Saved. It runs with run_script(name).");
    }

    /** One script as it was written, to improve on. */
    private Result showScript(String name) {
        AiMemory.Script script = this.agent.memory().script(name);
        return script == null ? Result.problem("There is no script called " + name + ".")
            : Result.ok(name + ": " + script.description() + "\n"
                + (script.isCode() ? script.code() : script.steps().toString()));
    }

    /** Checks the names of the steps now, while whoever wrote them can still fix it. */
    private static String unknownStep(JsonArray steps) {
        for (JsonElement element : steps) {
            if (!element.isJsonObject() || !element.getAsJsonObject().has("do")) {
                return element + " is not a step; one looks like {\"do\": \"goto\", \"x\": 10, \"z\": 5}";
            }
            JsonObject step = element.getAsJsonObject();
            String what = step.get("do").getAsString();
            if (what.equals("repeat")) {
                if (!step.has("steps") || !step.get("steps").isJsonArray()) {
                    return "repeat needs \"steps\"";
                }
                String inside = unknownStep(step.getAsJsonArray("steps"));
                if (inside != null) {
                    return inside;
                }
            } else if (!Steps.ALL.contains(what)) {
                return "there is no step called \"" + what + "\"";
            }
        }
        return null;
    }

    /** These may break into anything: they are about staying alive. */
    private static final Set<String> URGENT = Set.of("retreat", "shelter", "eat", "equip", "say");
    private static final double FAR = 48.0;

    /** Why anybody with sense would not set out now, or null. The order can still insist. */
    private @Nullable String unwise(AiPlayer bot, String tool, JsonObject step) {
        if (step.has("anyway") && step.get("anyway").getAsBoolean()) {
            return null;
        }
        boolean trip = tool.equals("explore") || tool.equals("goto")
            && Math.hypot(or(step, "x", bot.getX()) - bot.getX(), or(step, "z", bot.getZ()) - bot.getZ()) > FAR;
        String cooking = trip && Risk.meals(bot) < 6 ? this.agent.furnaces().mealCooking(bot) : null;
        if (cooking != null) {
            return "Not started: that is a long way, you carry little to eat, and your food is still cooking: " + cooking
                + ". It stops cooking once you are 60 blocks off, and then you have to come back for it. Do something close by "
                + "until it is done (craft, mine, gather wood), or, if it can't wait, give the order again with anyway true.";
        }
        if (!Risk.isNight(bot.level())) {
            return null;
        }
        if (!bot.level().canSeeSky(bot.blockPosition()) && or(step, "y", 64.0) < 50.0) {
            return null; // from one hole to another
        }
        String against = trip ? Risk.against(bot, Risk.Place.NIGHT) : null;
        return against == null ? null : "Not started: it is night, and you are " + against + ". Use the night: shelter digs in "
            + "and mines until morning, a bed skips it. If the way is underground, or it can't wait, give the order again with "
            + "anyway true.";
    }

    /** What takes the legs away from under the fight with the dragon. */
    private static final Set<String> ELSEWHERE = Set.of("goto", "explore", "mine_blocks", "mine_pattern", "collect_items",
        "retreat", "shelter", "place_block", "loot", "eat", "craft", "smelt", "open_container", "follow", "stop",
        "use_item", "equip");

    /** Why the fight with the dragon is not to be broken off, or null. */
    private static @Nullable String fighting(AiPlayer bot, String tool) {
        if (bot.dragonScript() && ELSEWHERE.contains(tool) && !tool.equals("stop")) {
            return "Not done: your script dragon is fighting the dragon, and sees to the crystals, dodging, eating and healing by "
                + "itself. Leave it running. If it has really gone wrong, stop it first and say because of what.";
        }
        DragonFight fight = bot.inDragonFight();
        return fight == null || fight.stale() || !ELSEWHERE.contains(tool) ? null
            : "Not done: you are in the fight with the dragon, and the body sees to all of it: where to stand (clear of the "
                + "fountain, or the dragon lands on it), dodging, eating, healing out of its way, and the blows to its head when "
                + "it perches. It can take minutes until it does. Leave it running. If nothing has come of it for six minutes, "
                + "other orders are taken again.";
    }

    /** What would make this hunt much safer and is not there: said when it matters, since nobody remembers it from the instructions. */
    private static String unprepared(AiPlayer bot, List<String> targets) {
        int meals = Risk.meals(bot);
        boolean blazes = targets.stream().anyMatch(target -> target.contains("blaze"));
        String potion = !blazes || Kit.find(bot, Kit::isFireproof) < 0 ? "" : " Your potion of fire resistance gets used by itself, one bottle at a time: in sight of "
            + "the blaze spawner, or when you are badly hurt. It lasts three minutes, and the rods are at the spawner.";
        if (meals < 6 && blazes) {
            return potion + " Note: you carry " + meals + " meal" + (meals == 1 ? "" : "s") + ". One fireball costs about 8 health with the burning, and you heal on nothing less than "
                + "18 food, so blazes by their spawner take 6 to 10 meals. Without them, stop after the few that are here and get food first: "
                + "hoglins and their pork are the nearest in the Nether.";
        }
        if (targets.stream().noneMatch(target -> target.contains("enderman")) || Kit.count(bot, stack -> stack.is(ItemTags.BOATS)) > 0) {
            return potion;
        }
        int planks = Kit.count(bot, stack -> stack.is(ItemTags.PLANKS)) + 4 * Kit.count(bot, stack -> stack.is(ItemTags.LOGS));
        return " Note: you carry no boat. With one, the body traps an enderman in it and hardly gets hurt; without, two of them can kill it. "
            + (planks >= 5 ? "You have the wood, so make it first: order craft for one now with queue false and a because (5 planks of one kind, such as spruce_boat), "
                + "and then this attack again with queue true. Queued behind the hunt, the boat comes too late to be of use."
                : "It takes 5 planks of one kind.");
    }

    /** The last order given, so that giving it again doesn't start it over. */
    private @Nullable JsonObject lastOrder;
    private @Nullable Task lastTask;

    private Result act(AiPlayer bot,
 String tool, JsonObject arguments) {
        if (Steps.ALL.contains(tool)) {
            String offLimits = tool.equals("attack") ? this.offLimits(bot, texts(arguments, "targets")) : null;
            if (offLimits != null) {
                return Result.problem(offLimits);
            }
            JsonObject step = arguments.deepCopy();
            step.addProperty("do", tool);
            boolean queue = arguments.has("queue") && arguments.get("queue").getAsBoolean();
            step.remove("queue");
            String because = optional(arguments, "because");
            step.remove("because");
            if (tool.equals("smelt") && !step.has("wait")) {
                step.addProperty("wait", false); // scripts count on having it when the step is over
            }
            if (step.equals(this.lastOrder) && bot.isDoing(this.lastTask)) {
                return Result.ok("That is what you are doing already, so it was left to carry on: " + bot.doing());
            }
            if (step.equals(this.lastOrder) && this.agent.justFailed(this.lastTask)) {
                return Result.problem("This very order failed here a moment ago: " + this.lastTask.result()
                    + ". It would only fail again, so do something about the reason, or something else.");
            }
            String fighting = queue ? null : fighting(bot, tool);
            if (fighting != null) {
                return Result.problem(fighting);
            }
            Task task = Steps.parse(bot, step);
            String unwise = queue ? null : this.unwise(bot, tool, step);
            if (unwise != null) {
                return Result.problem(unwise);
            }
            if (!queue && because.isBlank() && !URGENT.contains(tool) && !this.agent.freshPlan()) {
                Task going = bot.underWay();
                if (going != null && !(tool.equals("attack") && bot.threat() != null)) {
                    return Result.problem("Not started: you are in the middle of " + bot.doing() + ", and it is getting on. "
                        + "Dropping it throws away what it has done so far. Give queue true to do this afterwards, or, if it "
                        + "really has to go now, the same order again with because: what has changed. Slow, or going another "
                        + "way than you would, is no reason.");
                }
            }
            if (queue) {
                bot.enqueue(task);
            } else {
                bot.perform(task);
            }
            this.lastOrder = step;
            this.lastTask = task;
            return Result.ok((queue ? "Queued: " : "Started: ") + task.describe()
                + ". You will hear when it is over." + (tool.equals("attack") ? unprepared(bot, texts(arguments, "targets")) : ""));
        }
        return switch (tool) {
            case "stop" -> {
                String fighting = fighting(bot, tool);
                if (fighting != null) {
                    yield Result.problem(fighting);
                }
                if (bot.underWay() != null && optional(arguments, "because").isBlank() && !this.agent.freshPlan()) {
                    yield Result.problem("Not stopped: " + bot.doing() + " is getting on. To drop it all the same, say because "
                        + "of what.");
                }
                bot.dropOrders();
                yield Result.ok("Stopped.");

            }
            case "set_tactics" -> tactics(bot, arguments);
            case "ignore_mobs" -> {
                int seconds = arguments.has("seconds") ? Mth.clamp(arguments.get("seconds").getAsInt(), 0, 600) : 60;
                List<String> names = texts(arguments, "targets");
                bot.ignored().order(names.stream().map(Targets::parse).toList(), seconds * 20);
                bot.heedless();
                yield Result.ok(seconds == 0 ? "You mind them all again."
                    : "You ignore " + String.join(", ", names) + " for " + seconds + " s. What you were doing goes on.");
            }
            case "set_goal_status" -> this.goalStatus(arguments);
            case "feel_about" -> this.feelAbout(string(arguments, "player"),
                choice(AiMemory.Feeling.class, string(arguments, "feeling")), string(arguments, "why"));
            case "ask_strategist" -> {
                if (!this.agent.thinking()) {
                    if (!this.agent.memory().mission().isBlank()) {
                        yield Result.problem("Your owner has you resting, so there will be no new plan. Do what takes "
                            + "only an order or two, or say no.");
                    }
                    this.agent.think(true); // nobody gave it anything to do, so it may as well do this
                }
                this.agent.askStrategist("The operator asks: " + string(arguments, "why")
                    + " (It has no sense of time: for how long anything took, go by \"By the clock\" below.)");
                yield Result.ok("Asked. A new plan will come with a later update.");
            }
            default -> Result.problem("There is no tool called " + tool + ".");
        };
    }

    private Result feelAbout(String name, AiMemory.Feeling feeling, String why) {
        ServerPlayer who = this.agent.server().getPlayerList().getPlayerByName(name);
        if (who == null || !AiPlayer.isPerson(who)) {
            return Result.problem("There is no real player called " + name + " here.");
        }
        String problem = this.agent.feel(who, feeling, why);
        if (problem != null || feeling != AiMemory.Feeling.ENEMY) {
            return orProblem(problem, "You will remember.");
        }
        return Result.ok(this.agent.quarrels() == AiAgent.Quarrels.NEVER
            ? "You will remember. Your owner doesn't let you attack players who haven't hit you, though."
            : "You will remember. attack [\"" + name + "\"] goes for them, if that is what you want.");
    }

    /** Why it can't attack one of these, if that is a player it can't; null when there is nothing against it. */
    private @Nullable String offLimits(AiPlayer bot, List<String> targets) {
        for (ServerPlayer player : this.agent.server().getPlayerList().getPlayers()) {
            String name = player.getGameProfile().name();
            if (!AiPlayer.isPerson(player) || targets.stream().noneMatch(target ->
                    target.strip().equalsIgnoreCase(name) || target.strip().equals("#" + player.getId()))) {
                continue;
            }
            if (!this.agent.mayFight(player)) {
                return this.agent.quarrels() == AiAgent.Quarrels.NEVER
                    ? "Your owner doesn't let you attack players who haven't hit you."
                    : name + " is not your enemy. Attack a player only over something they said or did, or if they ask for a fight: feel_about enemy first.";
            }
            if (player.isCreative() || player.isSpectator()) {
                return name + " is in " + player.gameMode().getName() + " mode, so nothing you do can hurt them.";
            }
        }
        return null;
    }

    private Result goalStatus(JsonObject arguments) {
        String status = string(arguments, "status");
        int goal = arguments.has("goal") ? arguments.get("goal").getAsInt() : 0;
        if (status.equals(this.agent.memory().goalStatus(goal))) {
            return Result.ok("It is marked so already.");
        }
        String problem = this.agent.memory().setGoalStatus(goal, status);
        if (problem == null && this.role == Role.OPERATOR && !status.startsWith("active")) {
            this.agent.askStrategist("The operator marked goal " + goal + " \"" + status + "\".");
        }
        return orProblem(problem, "Marked.");
    }

    static Result tactics(AiPlayer bot, JsonObject a) {
        FightTactics now = bot.tactics();
        FightBrain.Difficulty skill = a.has("skill")
            ? choice(FightBrain.Difficulty.class, a.get("skill").getAsString()) : now.skill();
        FightTactics.Stance stance = a.has("stance")
            ? choice(FightTactics.Stance.class, a.get("stance").getAsString()) : now.stance();
        FightTactics next = new FightTactics(skill, stance,
            a.has("spacing") ? Mth.clamp(a.get("spacing").getAsDouble(), 1.5, 4.0) : now.spacing(),
            a.has("crit") ? Mth.clamp(a.get("crit").getAsFloat(), 0.0F, 1.0F) : now.crit(),
            a.has("eat_below") ? a.get("eat_below").getAsFloat() : now.eatBelow(),
            a.has("strafe") ? a.get("strafe").getAsBoolean() : now.strafe(),
            a.has("shield") ? a.get("shield").getAsBoolean() : now.shield(),
            a.has("build") ? a.get("build").getAsBoolean() : now.build());
        bot.setTactics(next);
        if (a.has("retreat_below")) {
            bot.setRetreatBelow(a.get("retreat_below").getAsFloat());
        }
        if (a.has("ranged")) {
            bot.setRanged(choice(Ranged.class, a.get("ranged").getAsString()));
        }
        if (a.has("defend")) {
            bot.setDefend(a.get("defend").getAsBoolean());
        }
        return Result.ok(describeTactics(bot));
    }

    static String describeTactics(AiPlayer bot) {
        FightTactics now = bot.tactics();
        return String.format(Locale.ROOT, "%s, %s, spacing %.1f, crit %.2f, eat below %.0f, retreat below %.0f, "
                + "ranged %s, strafe %s, shield %s, build %s, defend %s", now.skill().id(),
            now.stance().name().toLowerCase(Locale.ROOT), now.spacing(), now.crit(), now.eatBelow(),
            bot.retreatBelow(), bot.ranged().name().toLowerCase(Locale.ROOT), now.strafe(), now.shield(), now.build(), bot.defends());
    }

    private static Result find(AiPlayer bot, JsonObject arguments) {
        int radius = arguments.has("radius") ? Mth.clamp(arguments.get("radius").getAsInt(), 1, 48) : 32;
        BlockFilter filter = new BlockFilter(texts(arguments, "blocks"));
        List<BlockPos> found = bot.agent().sight().findAnywhere(bot, filter, radius, Math.min(radius, 32), 64);
        if (found.isEmpty()) {
            return Result.ok("You see no " + filter + " within " + radius + " blocks, and remember none further off.");
        }
        List<String> lines = new ArrayList<>();
        for (BlockPos pos : found.subList(0, Math.min(12, found.size()))) {
            lines.add(BlockFilter.name(bot.level().getBlockState(pos)) + " at "

                + pos.getX() + " " + pos.getY() + " " + pos.getZ() + " ("
                + WorldUpdate.where(bot, Vec3.atBottomCenterOf(pos)) + ")"
                + (Terrain.sunk(bot.level(), pos) && BlockFilter.name(bot.level().getBlockState(pos)).endsWith("_ore")
                    ? " deep under water, leave it" : ""));
        }
        return Result.ok(found.size() + " found, nearest first: " + String.join("; ", lines));
    }

    static Result view(AiPlayer bot, JsonObject a) {
        BlockPos one = new BlockPos(whole(a, "x1"), whole(a, "y1"), whole(a, "z1"));
        BlockPos two = new BlockPos(whole(a, "x2"), whole(a, "y2"), whole(a, "z2"));
        BlockPos low = BlockPos.min(one, two);
        BlockPos high = BlockPos.max(one, two);
        BlockPos size = high.subtract(low);
        ServerLevel level = bot.level();
        if (Math.max(size.getX(), Math.max(size.getY(), size.getZ())) >= VIEW) {
            return Result.problem("At most " + VIEW + " blocks along each side.");
        }
        if (!low.closerThan(bot.blockPosition(), 64.0) || !level.isLoaded(low) || !level.isLoaded(high)) {
            return Result.problem("That is too far away to see.");
        }
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        String map = BlockGrid.format(low.getX(), low.getY(), low.getZ(), high.getX(), high.getY(), high.getZ(),
            (x, y, z) -> {
                BlockState state = level.getBlockState(cursor.set(x, y, z));
                if (!bot.agent().sight().knows(bot, cursor)) {
                    return "unseen";
                }
                return BlockFilter.flowing(state) ? BlockFilter.name(state)
                    : BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
            });
        return map == null ? Result.problem("Too many kinds of block; ask for a smaller box.") : Result.ok(map);
    }

    // ---- arguments -------------------------------------------------------------

    private static Result orProblem(String problem, String otherwise) {
        return problem == null ? Result.ok(otherwise) : Result.problem("Not done: " + problem + ".");
    }

    private static String optional(JsonObject arguments, String key) {
        return arguments.has(key) ? arguments.get(key).getAsString().strip() : "";
    }

    /** A coordinate, or where it stands for one that is left out or counted from there. */
    private static double or(JsonObject step, String key, double here) {
        try {
            return step.has(key) ? step.get(key).getAsDouble() : here;
        } catch (NumberFormatException e) {
            return here; // "~5"
        }
    }

    private static String string(JsonObject arguments, String key) {
        if (!arguments.has(key) || arguments.get(key).getAsString().isBlank()) {
            throw new BadStep("\"" + key + "\" is missing");
        }
        return arguments.get(key).getAsString().strip();
    }

    private static int whole(JsonObject arguments, String key) {
        return Mth.floor(Double.parseDouble(string(arguments, key)));
    }

    private static List<String> texts(JsonObject arguments, String key) {
        if (!arguments.has(key) || !arguments.get(key).isJsonArray()) {
            throw new BadStep("\"" + key + "\" has to be a list");
        }
        List<String> texts = new ArrayList<>();
        arguments.getAsJsonArray(key).forEach(element -> texts.add(element.getAsString()));
        return texts;
    }

    private static <E extends Enum<E>> E choice(Class<E> type, String name) {
        try {
            return Enum.valueOf(type, name.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new BadStep("\"" + name + "\" is not one of " + List.of(type.getEnumConstants()));
        }
    }

    // ---- describing tools --------------------------------------------------------

    /** One tool. A property whose name ends in "!" is required. */
    private static JsonObject tool(String name, String description, JsonObject... properties) {
        JsonObject all = new JsonObject();
        JsonArray required = new JsonArray();
        for (JsonObject property : properties) {
            String key = property.remove("name").getAsString();
            if (key.endsWith("!")) {
                key = key.substring(0, key.length() - 1);
                required.add(key);
            }
            all.add(key, property);
        }
        JsonObject schema = type("object");
        schema.add("properties", all);
        schema.add("required", required);
        JsonObject tool = new JsonObject();
        tool.addProperty("name", name);
        tool.addProperty("description", description);
        tool.add("inputSchema", schema);
        return tool;
    }

    private static JsonObject order(String name, String description, JsonObject... properties) {
        JsonObject[] all = new JsonObject[properties.length + 2];
        System.arraycopy(properties, 0, all, 0, properties.length);
        all[properties.length] = flag("queue", "do it after the current task instead of now");
        all[properties.length + 1] = text("because", "only to break off a task that is getting on: what has changed");
        return tool(name, description, all);
    }

    private static JsonObject type(String type) {
        JsonObject json = new JsonObject();
        json.addProperty("type", type);
        return json;
    }

    private static JsonObject property(String type, String name, String description) {
        JsonObject json = type(type);
        json.addProperty("name", name);
        json.addProperty("description", description);
        return json;
    }

    private static JsonObject text(String name, String description) {
        return property("string", name, description);
    }

    private static JsonObject number(String name, String description) {
        return property("number", name, description);
    }

    private static JsonObject flag(String name, String description) {
        return property("boolean", name, description);
    }

    private static JsonObject strings(String name, String description) {
        JsonObject json = property("array", name, description);
        json.add("items", type("string"));
        return json;
    }

    /** A coordinate. */
    private static JsonObject place(String name) {
        return place("a number, or \"~3\" for 3 from where you are", name);
    }

    private static JsonObject place(String description, String name) {
        JsonObject json = property("", name, description);
        JsonArray types = new JsonArray();
        types.add("number");
        types.add("string");
        json.add("type", types);
        return json;
    }

    private static JsonObject offsets() {
        JsonObject json = property("array", "offsets", "custom: [x, y, z] of each block from the start, in the order "
            + "to mine them");
        JsonObject offset = type("array");
        offset.add("items", type("integer"));
        json.add("items", offset);
        return json;
    }
}
