package com.hillysilly.hillysillymod.jarvis;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.arguments.blocks.BlockInput;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.storage.LevelResource;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.levelgen.synth.SimplexNoise;
import net.minecraft.core.Vec3i;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * Jarvis builds: one {@code build} call places a whole list of shapes, and
 * {@code undo_build} takes the last few back.
 *
 * <p>Before this, building meant one {@code /fill} per tool call through
 * {@code run_command}, with no way to say a stair's facing in a map Jarvis
 * could read, and no texture. Now:
 *
 * <ul>
 *   <li><b>Shapes:</b> box (solid, hollow, outline, walls, frame), line,
 *       cylinder, sphere or dome, and layers, which are character grids in the
 *       same layout {@code get_blocks} prints, so a map read can be edited and
 *       written back.</li>
 *   <li><b>Materials:</b> any block with its state and block-entity data, in
 *       {@code /setblock} syntax ({@code chest[facing=east]{LootTable:"..."}}),
 *       named in a palette, or a weighted mix: speckled, or in clumps when
 *       given a {@code clump} size, which reads more like real wear.</li>
 *   <li><b>Masks:</b> an op can replace everything, only air, only
 *       replaceable blocks (air, grass, water...), or only listed blocks.</li>
 * </ul>
 *
 * <p>Mixes are chosen per position from a hash of the seed and the position,
 * so the same build always comes out the same, and two calls that overlap
 * agree.
 *
 * <h2>Placing</h2>
 *
 * <p>Exactly as {@code /fill} does: each block through {@link BlockInput},
 * which fits stairs, fences and walls to their neighbours and applies any
 * block-entity data, with flags that keep containers from spilling; then one
 * pass of neighbour updates once everything is down, so connections settle
 * against the finished build rather than half of it.
 *
 * <h2>Limits</h2>
 *
 * <p>The same as {@code run_command} plus what {@code /fill} enforces:
 * {@code /gamerule creativejarvis} must be on, the owner must have the
 * permission {@code /fill} needs, and one call may touch at most
 * {@code max_block_modifications} positions (the gamerule {@code /fill}
 * reads). Everything must be in the owner's dimension, within
 * {@link #RANGE} blocks of them and in loaded chunks. All of that, and every
 * block name, is checked before anything is placed, so a call either builds
 * all of it or none.
 */
final class JarvisBuild {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Every corner of every shape must be within this of the owner. */
    private static final double RANGE = 128.0;
    /** How many builds each owner can undo. */
    private static final int UNDO_DEPTH = 8;
    /** Neighbour updates and no container spills, as /fill places. */
    private static final int PLACE_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS;

    /** Each owner's recent builds, newest first. Server thread only. */
    private static final Map<UUID, Deque<Snapshot>> UNDO = new HashMap<>();

    private JarvisBuild() {}

    /** What one build changed, to put back. */
    private record Snapshot(ResourceKey<Level> dimension, LinkedHashMap<BlockPos, BlockState> before) {}

    /** A thing the build could not do, reported before anything was placed. */
    static final class Refusal extends Exception {
        Refusal(String message) {
            super(message);
        }
    }

    // --- the tools --------------------------------------------------------

    static void addTools(JsonArray tools) {
        tools.add(JarvisMcp.tool("start_build",
            "Call this FIRST whenever the player asks you to build, rebuild, extend or redesign "
                + "something, before planning: it returns the building guide (the passes, scale, "
                + "the depth rules that keep walls from looking flat, windows, roofs, texture, "
                + "interiors, and how to check each pass with analyze_build). Follow it for the "
                + "whole build. Call it again at the start of each new build.",
            new JsonObject(), new JsonArray()));

        JsonObject properties = new JsonObject();
        properties.add("origin", schema("array",
            "Optional [x, y, z]. When given, every coordinate in ops is relative to it, which is "
                + "the easy way to design a build once and place it anywhere."));
        properties.getAsJsonObject("origin").add("items", type("integer"));
        properties.add("seed", schema("integer",
            "Optional. Chooses which block of a mix goes where. The same seed always gives the "
                + "same result; change it to reroll the texture."));
        properties.add("palette", schema("object",
            "Optional named materials, used by name in ops and, when the name is one character, "
                + "in layers. A material is a block string, or a mix (see ops)."));
        properties.add("ops", schema("array",
            "The shapes, built in order (later ones overwrite earlier ones). Each is an object "
                + "with \"op\" and its fields. Points are [x, y, z]; boxes include both corners.\n"
                + "- box: from, to, block, style = solid (default) | hollow (shell, inside cleared "
                + "to air) | outline (shell, inside left alone) | walls (four sides, no floor or "
                + "roof) | frame (the 12 edges)\n"
                + "- line: from, to, block\n"
                + "- cylinder: base (centre of the bottom), radius, height, block, axis = y "
                + "(default) | x | z, hollow = false\n"
                + "- sphere: center, radius, block, hollow = false, half = top | bottom (a dome or "
                + "a bowl; leave out for a whole sphere)\n"
                + "- layers: from (the lowest north-west corner), layers = a list of y levels, "
                + "bottom first, each a list of rows (north to south) of characters (west to "
                + "east), exactly as get_blocks prints them. A character is a one-letter palette "
                + "name; '.' is air; ' ' leaves the block as it is.\n"
                + "- stamp: name, at, rotate = 0 | 90 | 180 | 270 (clockwise seen from above), "
                + "mirror = none | x | z. Places a saved stamp (see stamps) with its lowest "
                + "north-west corner at \"at\", turning stairs, doors and the like with it.\n"
                + "- decorate: from, to, block, on = floor | floor_edge (floor against a wall) | "
                + "ceiling | wall, chance = 1 (fraction of spots used), spacing = 0 (least distance "
                + "between chosen spots, e.g. 5 for lanterns), facing = optional list of "
                + "north/south/east/west (wall only: only walls whose face looks that way). Puts "
                + "the block on empty spots in the box against that surface, as built so far in "
                + "this call, and fits it: torches, signs, banners and heads take their wall form "
                + "facing out of the wall, anything with a facing faces away from the wall, "
                + "lanterns hang from ceilings, and spots where it could not stay are skipped. "
                + "Use a room's box from analyze_build for inside, or the strip of air just "
                + "outside a wall for a facade. Every block of its box counts toward the limit.\n"
                + "Any op may add replace = all (default) | air | replaceable (air, grass, water, "
                + "snow...) | a list of block ids to overwrite only those.\n"
                + "A block is a string in /setblock syntax: \"stone_bricks\", "
                + "\"oak_stairs[facing=north,half=top]\", "
                + "\"chest[facing=east]{LootTable:\\\"minecraft:chests/simple_dungeon\\\"}\", or a "
                + "palette name. Or a mix: {\"mix\": {\"stone_bricks\": 6, "
                + "\"cracked_stone_bricks\": 2, \"mossy_stone_bricks\": 2}} speckles them by "
                + "weight; add \"clump\": 3 (a size in blocks) for patches instead of speckles, "
                + "proportions then only roughly by weight."));
        properties.add("stamps", schema("object",
            "Optional reusable pieces to define or replace, by name (a-z, 0-9, _): each "
                + "{\"palette\": {...}, \"layers\": [...]}, layers as in the layers op, designed "
                + "facing north (the side the player would face it from is south), palette "
                + "symbols falling back to the call's palette. They are saved for this player "
                + "and kept across calls and restarts, so define furniture (a table, a chair, a "
                + "bed nook, a window with sill and shutters, a hanging lantern) once and place "
                + "it with the stamp op wherever it is needed. A call with stamps and no ops "
                + "just saves them."));
        JsonObject opItem = new JsonObject();
        opItem.addProperty("type", "object");
        properties.getAsJsonObject("ops").add("items", opItem);
        JsonArray required = new JsonArray();
        tools.add(JarvisMcp.tool("build",
            "Build in the world near the player in one call: boxes, lines, cylinders, spheres "
                + "and block-by-block layers, from any blocks with their states, with weighted "
                + "and clumped mixes for texture (real builds mix cracked, mossy and plain blocks "
                + "rather than using one). Everything is checked first, so a call builds all of "
                + "it or nothing. At most max_block_modifications positions a call (the /fill "
                + "limit, 32768 unless changed), within " + (int) RANGE + " blocks of the player, "
                + "loaded chunks only. Look at the result with get_blocks or take_screenshot, "
                + "and take it back with undo_build. They see each build in chat.",
            properties, required));

        tools.add(JarvisMcp.tool("undo_build",
            "Take back the most recent build (call again for the one before; the last "
                + UNDO_DEPTH + " are kept). Puts back the blocks exactly as they were, except "
                + "that a container's contents are not restored.",
            new JsonObject(), new JsonArray()));

        JsonObject save = new JsonObject();
        save.add("name", schema("string",
            "1-32 of a-z, 0-9 and _. Saving under a name already used replaces that save."));
        for (String axis : new String[] {"x1", "y1", "z1", "x2", "y2", "z2"}) {
            save.add(axis, schema("integer", "corner " + axis.charAt(1) + ", " + axis.charAt(0)));
        }
        save.add("include_entities", schema("boolean",
            "Optional, default false: also save mobs, item frames, armour stands and the like in the box."));
        save.add("skip_air", schema("boolean",
            "Optional, default false. False saves the air too, so placing the structure clears the "
                + "space it covers (rooms come out empty, terrain inside the box is cut away). True "
                + "leaves whatever is already there wherever the box held air."));
        JsonArray saveRequired = new JsonArray();
        for (String key : new String[] {"name", "x1", "y1", "z1", "x2", "y2", "z2"}) {
            saveRequired.add(key);
        }
        tools.add(JarvisMcp.tool("save_structure",
            "Save everything in a box (corners inclusive) as a Minecraft structure file (.nbt), the "
                + "same as a structure block's SAVE, so it can be placed again anywhere: with "
                + "/place template <id> x y z [rotation] [mirror], loaded in a structure block, or "
                + "copied into a mod or datapack for world generation. Take the box exactly around "
                + "the build, ground floor and foundation included; analyze_build's 'Solid blocks "
                + "span' helps, but trim the land. At most " + STRUCTURE_SIDE + " along a side, "
                + "within " + (int) RANGE + " blocks of the player, loaded chunks only. The result "
                + "gives the id and the file.",
            save, saveRequired));
    }

    static Function<ServerPlayer, CompletableFuture<JsonObject>> action(
            String name, JsonObject arguments, MinecraftServer server) {
        return switch (name) {
            case "start_build" -> player -> done(guarded(server, player, "No guide.",
                () -> new Outcome(JarvisMcp.toolResult(guide(), false), null)));
            case "build" -> player -> done(guarded(server, player, "Nothing was built.",
                () -> build(Owner.of(player), arguments)));
            case "undo_build" -> player -> done(guarded(server, player, "Nothing was undone.",
                () -> undo(Owner.of(player))));
            case "save_structure" -> player -> done(guarded(server, player, "Nothing was saved.",
                () -> saveStructure(Owner.of(player), arguments)));
            default -> null;
        };
    }

    // --- save_structure -----------------------------------------------------

    /**
     * Longest side of a saved structure. Bigger than a structure block's 48 so
     * a large build (a 64 x 36 x 108 bunker) goes in one file; /place
     * template takes any size.
     */
    private static final int STRUCTURE_SIDE = 160;
    /** Namespace of Jarvis's saved structures: {@code jarvis:<owner>/<name>}. */
    private static final String STRUCTURE_NAMESPACE = "jarvis";

    /**
     * {@code save_structure}: the box as a structure template, saved where a
     * structure block saves ({@code <world>/generated/jarvis/structure/}).
     * Each owner saves under their own name, so one player's Jarvis cannot
     * overwrite another's saves: the network rule, for files.
     */
    static Outcome saveStructure(Owner owner, JsonObject arguments) throws Refusal {
        if (!arguments.has("name") || !arguments.get("name").isJsonPrimitive()) {
            throw new Refusal("name is required.");
        }
        String name = arguments.get("name").getAsString();
        if (!name.matches("[a-z0-9_]{1,32}")) {
            throw new Refusal("name \"" + name + "\" must be 1-32 of a-z, 0-9 and _.");
        }
        ServerLevel level = owner.level();
        Object checked = JarvisSenses.box(level, owner.position(), owner.name(), arguments,
            STRUCTURE_SIDE * STRUCTURE_SIDE * 128, STRUCTURE_SIDE);
        if (checked instanceof String problem) {
            throw new Refusal(problem);
        }
        int[] b = (int[]) checked;
        boolean entities = arguments.has("include_entities") && arguments.get("include_entities").getAsBoolean();
        boolean skipAir = arguments.has("skip_air") && arguments.get("skip_air").getAsBoolean();

        Identifier id = Identifier.fromNamespaceAndPath(STRUCTURE_NAMESPACE,
            owner.name().toLowerCase(Locale.ROOT) + "/" + name);
        StructureTemplateManager manager = level.getStructureManager();
        Path file = manager.worldTemplates().createAndValidatePathToStructure(id,
            StructureTemplateManager.WORLD_STRUCTURE_LISTER);
        boolean replaced = Files.exists(file);
        StructureTemplate template = manager.getOrCreate(id);
        template.fillFromWorld(level, new BlockPos(b[0], b[1], b[2]),
            new Vec3i(b[3] - b[0] + 1, b[4] - b[1] + 1, b[5] - b[2] + 1), entities,
            skipAir ? List.of(Blocks.STRUCTURE_VOID, Blocks.AIR) : List.of(Blocks.STRUCTURE_VOID));
        template.setAuthor(owner.name());
        if (!manager.save(id)) {
            throw new Refusal("The file could not be written (see the server log).");
        }
        Vec3i size = template.getSize();
        String text = String.format(Locale.ROOT,
            "Saved %s, %d x %d x %d (x by y by z) from (%d, %d, %d), to %s.%s Place it with /place template "
                + "%s x y z (that corner goes at x y z; add a rotation such as clockwise_90 to turn it), "
                + "or load it in a structure block. For world generation, copy the file into a mod's or "
                + "datapack's data/<namespace>/structure/ folder.",
            id, size.getX(), size.getY(), size.getZ(), b[0], b[1], b[2], file.toAbsolutePath(),
            replaced ? " It replaced the earlier save of that name." : "", id);
        return new Outcome(JarvisMcp.toolResult(text, false), "Jarvis saved the structure " + id);
    }

    /** Where {@code start_build}'s guide is; edit that file to change how Jarvis builds. */
    private static final String GUIDE = "/hillysilly_jarvis/build_guide.md";

    /** The building guide, read fresh each call (it is small, and called once a build). */
    private static String guide() throws Refusal {
        try (java.io.InputStream stream = JarvisBuild.class.getResourceAsStream(GUIDE)) {
            if (stream == null) {
                throw new Refusal("The guide " + GUIDE + " is missing from the mod.");
            }
            return new String(stream.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new Refusal("The guide could not be read: " + e.getMessage());
        }
    }

    /**
     * Who is building, and from where. Kept apart from the player so the
     * building itself needs nothing a test lacks (a player's connection).
     */
    record Owner(UUID id, String name, ServerLevel level, Vec3 position) {
        static Owner of(ServerPlayer player) {
            return new Owner(player.getUUID(), player.getGameProfile().name(), player.level(),
                player.position());
        }
    }

    /** A tool's answer, and the grey line shown to the owner in chat (or null). */
    record Outcome(JsonObject result, String chat) {}

    private interface Body {
        Outcome run() throws Refusal;
    }

    private static JsonObject guarded(MinecraftServer server, ServerPlayer player, String failed, Body body) {
        if (!server.getGameRules().get(JarvisRules.CREATIVE_JARVIS.get())) {
            return JarvisMcp.toolResult("Creative Jarvis is off in this world. An operator can "
                + "turn it on with /gamerule creativejarvis true.", true);
        }
        if (!player.createCommandSourceStack().permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)) {
            return JarvisMcp.toolResult(player.getGameProfile().name() + " cannot use /fill, so "
                + "Jarvis cannot build for them either.", true);
        }
        Outcome outcome;
        try {
            outcome = body.run();
        } catch (Refusal refusal) {
            return JarvisMcp.toolResult(failed + " " + refusal.getMessage(), true);
        } catch (RuntimeException e) {
            // A field of the wrong JSON type; nothing is placed until all of it has parsed.
            return JarvisMcp.toolResult(failed + " The arguments did not parse: " + e.getMessage(), true);
        }
        if (outcome.chat() != null) {
            player.sendSystemMessage(Component.literal(outcome.chat())
                .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        }
        return outcome.result();
    }

    // --- build --------------------------------------------------------------

    static Outcome build(Owner owner, JsonObject arguments) throws Refusal {
        ServerLevel level = owner.level();
        HolderLookup<Block> blocks = level.registryAccess().lookupOrThrow(Registries.BLOCK);
        int[] origin = arguments.has("origin") ? point(arguments.get("origin"), "origin", new int[3])
            : new int[3];
        long seed = arguments.has("seed") ? arguments.get("seed").getAsLong() : 0L;
        int limit = level.getGameRules().get(GameRules.MAX_BLOCK_MODIFICATIONS);

        Map<String, Material> palette = new HashMap<>();
        if (arguments.has("palette")) {
            if (!arguments.get("palette").isJsonObject()) {
                throw new Refusal("palette must be an object of name: material.");
            }
            int index = 0;
            for (Map.Entry<String, JsonElement> entry : arguments.getAsJsonObject("palette").entrySet()) {
                palette.put(entry.getKey(), material(entry.getValue(), blocks, Map.of(), seed + ++index,
                    "palette entry \"" + entry.getKey() + "\""));
            }
        }

        // Stamps: the owner's saved ones, plus any this call defines or replaces.
        Map<String, JsonObject> stamps = new HashMap<>(Stamps.of(owner));
        List<String> defined = new ArrayList<>();
        if (arguments.has("stamps")) {
            if (!arguments.get("stamps").isJsonObject()) {
                throw new Refusal("stamps must be an object of name: {palette, layers}.");
            }
            for (Map.Entry<String, JsonElement> entry : arguments.getAsJsonObject("stamps").entrySet()) {
                String name = entry.getKey();
                if (!name.matches("[a-z0-9_]{1,32}")) {
                    throw new Refusal("stamp name \"" + name + "\" must be 1-32 of a-z, 0-9 and _.");
                }
                if (!entry.getValue().isJsonObject() || !entry.getValue().getAsJsonObject().has("layers")
                    || !entry.getValue().getAsJsonObject().get("layers").isJsonArray()) {
                    throw new Refusal("stamp \"" + name + "\" needs layers (and may have a palette).");
                }
                stamps.put(name, entry.getValue().getAsJsonObject());
                defined.add(name);
            }
        }

        if (arguments.has("ops") && !arguments.get("ops").isJsonArray()) {
            throw new Refusal("ops must be a list of shapes.");
        }
        List<Op> ops = new ArrayList<>();
        int opIndex = 0;
        JsonArray opList = arguments.has("ops") ? arguments.getAsJsonArray("ops") : new JsonArray();
        for (JsonElement element : opList) {
            opIndex++;
            if (!element.isJsonObject()) {
                throw new Refusal("op " + opIndex + " is not an object.");
            }
            ops.add(op(element.getAsJsonObject(), origin, level, blocks, palette, stamps, seed + 1000L * opIndex,
                "op " + opIndex, limit));
        }
        if (ops.isEmpty()) {
            if (!defined.isEmpty()) {
                Stamps.save(owner, stamps);
                return new Outcome(JarvisMcp.toolResult("Saved stamp(s) " + String.join(", ", defined)
                    + ". Stamps you have: " + String.join(", ", new java.util.TreeSet<>(stamps.keySet()))
                    + ".", false), null);
            }
            throw new Refusal("ops is empty.");
        }

        // Everything about where, before anything is placed.
        long volume = 0;
        int[] bounds = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE,
            Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (Op op : ops) {
            volume += op.positions().size();
            for (int i = 0; i < 3; i++) {
                bounds[i] = Math.min(bounds[i], op.min()[i]);
                bounds[i + 3] = Math.max(bounds[i + 3], op.max()[i]);
            }
        }
        if (volume > limit) {
            throw new Refusal("That is " + volume + " positions; one call may touch at most "
                + limit + " (the max_block_modifications gamerule). Split it over several calls.");
        }
        checkWhere(owner, ops);

        // Place, op by op, so masks see what earlier ops built.
        LinkedHashMap<BlockPos, BlockState> before = new LinkedHashMap<>();
        Set<BlockPos> touched = new HashSet<>();
        List<BlockPos> changedOrder = new ArrayList<>();
        int placed = 0;
        int same = 0;
        int masked = 0;
        StringBuilder decorated = new StringBuilder();
        for (int index = 0; index < ops.size(); index++) {
            Op op = ops.get(index);
            int placedBefore = placed;
            for (BlockPos pos : op.positions()) {
                BlockState old = level.getBlockState(pos);
                if (!op.mask().allows(old)) {
                    masked++;
                    continue;
                }
                Spec spec = op.material().at(pos);
                if (spec == null) {
                    continue;
                }
                if (!before.containsKey(pos)) {
                    before.put(pos, old);
                }
                if (spec.input().place(level, pos, PLACE_FLAGS)) {
                    placed++;
                    if (touched.add(pos)) {
                        changedOrder.add(pos);
                    }
                } else {
                    same++;
                }
            }
            if (op.kind().equals("decorate")) {
                int count = placed - placedBefore;
                decorated.append(" Op ").append(index + 1).append(" (decorate) placed ").append(count)
                    .append(count == 0 ? ": no spot in its box had that surface, or the block could not "
                        + "stay on it (a lantern needs a block above or below, not a wall)." : ".");
            }
        }
        for (BlockPos pos : changedOrder) {
            level.updateNeighboursOnBlockSet(pos, before.get(pos));
        }

        if (!changedOrder.isEmpty()) {
            Deque<Snapshot> history = UNDO.computeIfAbsent(owner.id(), uuid -> new ArrayDeque<>());
            history.addFirst(new Snapshot(level.dimension(), before));
            while (history.size() > UNDO_DEPTH) {
                history.removeLast();
            }
        }

        if (!defined.isEmpty()) {
            Stamps.save(owner, stamps);
        }
        String summary = String.format(Locale.ROOT, "%d op%s, %d block%s placed",
            ops.size(), ops.size() == 1 ? "" : "s", placed, placed == 1 ? "" : "s");
        return new Outcome(JarvisMcp.toolResult(String.format(Locale.ROOT,
            "Built: %s; %d already that block; %d left alone by replace masks. Everything lies "
                + "within (%d, %d, %d) to (%d, %d, %d). undo_build takes it back.%s%s",
            summary, same, masked, bounds[0], bounds[1], bounds[2], bounds[3], bounds[4], bounds[5],
            decorated,
            stamps.isEmpty() ? "" : " Stamps you have: "
                + String.join(", ", new java.util.TreeSet<>(stamps.keySet())) + "."),
            false), "Jarvis built " + summary + ".");
    }

    private static void checkWhere(Owner owner, List<Op> ops) throws Refusal {
        ServerLevel level = owner.level();
        Vec3 from = owner.position();
        for (int index = 0; index < ops.size(); index++) {
            Op op = ops.get(index);
            int[] min = op.min();
            int[] max = op.max();
            if (min[1] < level.getMinY() || max[1] > level.getMaxY()) {
                throw new Refusal("op " + (index + 1) + " reaches outside y " + level.getMinY()
                    + " to " + level.getMaxY() + ".");
            }
            for (int corner = 0; corner < 8; corner++) {
                Vec3 point = new Vec3((corner & 1) == 0 ? min[0] : max[0] + 1,
                    (corner & 2) == 0 ? min[1] : max[1] + 1, (corner & 4) == 0 ? min[2] : max[2] + 1);
                if (point.distanceTo(from) > RANGE) {
                    throw new Refusal("op " + (index + 1) + " reaches more than " + (int) RANGE
                        + " blocks from " + owner.name() + ".");
                }
            }
            for (int cx = min[0] >> 4; cx <= max[0] >> 4; cx++) {
                for (int cz = min[2] >> 4; cz <= max[2] >> 4; cz++) {
                    if (!level.isLoaded(new BlockPos(cx << 4, min[1], cz << 4))) {
                        throw new Refusal("op " + (index + 1) + " reaches chunks that are not "
                            + "loaded; keep it closer to the player.");
                    }
                }
            }
        }
    }

    /**
     * Each owner's saved stamps, in {@code <world>/jarvis_stamps/<uuid>.json},
     * read on first use and written whenever a call defines one. Server thread
     * only.
     */
    private static final class Stamps {
        private static final Map<UUID, Map<String, JsonObject>> LOADED = new HashMap<>();

        static Map<String, JsonObject> of(Owner owner) {
            return LOADED.computeIfAbsent(owner.id(), id -> {
                Map<String, JsonObject> found = new HashMap<>();
                Path file = file(owner);
                if (Files.isRegularFile(file)) {
                    try {
                        JsonObject saved = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
                        saved.entrySet().forEach(e -> found.put(e.getKey(), e.getValue().getAsJsonObject()));
                    } catch (IOException | RuntimeException e) {
                        LOGGER.warn("Could not read Jarvis stamps from {}", file, e);
                    }
                }
                return found;
            });
        }

        static void save(Owner owner, Map<String, JsonObject> stamps) {
            LOADED.put(owner.id(), new HashMap<>(stamps));
            JsonObject out = new JsonObject();
            new java.util.TreeMap<>(stamps).forEach(out::add);
            Path file = file(owner);
            try {
                Files.createDirectories(file.getParent());
                Files.writeString(file, out.toString());
            } catch (IOException e) {
                LOGGER.warn("Could not save Jarvis stamps to {}", file, e);
            }
        }

        private static Path file(Owner owner) {
            return owner.level().getServer().getWorldPath(LevelResource.ROOT)
                .resolve("jarvis_stamps").resolve(owner.id() + ".json");
        }
    }

    // --- undo ---------------------------------------------------------------

    static Outcome undo(Owner owner) throws Refusal {
        Deque<Snapshot> history = UNDO.get(owner.id());
        if (history == null || history.isEmpty()) {
            throw new Refusal("There is no build to undo.");
        }
        Snapshot last = history.peekFirst();
        ServerLevel level = owner.level();
        if (!level.dimension().equals(last.dimension())) {
            throw new Refusal("The last build is in " + last.dimension().identifier()
                + "; " + owner.name() + " has to be there to undo it.");
        }
        for (BlockPos pos : last.before().keySet()) {
            if (!level.isLoaded(pos)) {
                throw new Refusal("Part of the last build is in chunks that are not loaded; go "
                    + "closer to it.");
            }
        }
        history.removeFirst();
        List<Map.Entry<BlockPos, BlockState>> entries = new ArrayList<>(last.before().entrySet());
        Map<BlockPos, BlockState> replaced = new HashMap<>();
        for (Map.Entry<BlockPos, BlockState> entry : entries) {
            replaced.put(entry.getKey(), level.getBlockState(entry.getKey()));
            level.setBlock(entry.getKey(), entry.getValue(), PLACE_FLAGS | Block.UPDATE_KNOWN_SHAPE);
        }
        for (Map.Entry<BlockPos, BlockState> entry : entries) {
            level.updateNeighboursOnBlockSet(entry.getKey(), replaced.get(entry.getKey()));
        }
        return new Outcome(JarvisMcp.toolResult("Put back " + entries.size() + " blocks. "
            + history.size() + " earlier build" + (history.size() == 1 ? "" : "s")
            + " can still be undone.", false), "Jarvis undid a build (" + entries.size() + " blocks).");
    }

    // --- shapes -------------------------------------------------------------

    /**
     * A shape's positions, refusing as soon as there are more than one call may
     * touch, so a huge shape is turned down before it is ever listed in full.
     */
    private static final class Cells extends ArrayList<BlockPos> {
        private final int limit;

        Cells(int limit) {
            this.limit = limit;
        }

        void put(BlockPos pos, String where) throws Refusal {
            if (size() >= this.limit) {
                throw new Refusal(where + " covers more than " + this.limit + " positions, the "
                    + "most one call may touch (the max_block_modifications gamerule). Split it "
                    + "over several calls.");
            }
            add(pos);
        }
    }

    /** One shape: the positions it covers, what goes there, and what it may overwrite. */
    private record Op(String kind, List<BlockPos> positions, Material material, Mask mask, int[] min, int[] max) {}

    private static Op op(JsonObject json, int[] origin, ServerLevel level, HolderLookup<Block> blocks,
                         Map<String, Material> palette, Map<String, JsonObject> stamps, long seed,
                         String where, int limit) throws Refusal {
        String kind = json.has("op") ? json.get("op").getAsString() : "";
        Mask mask = mask(json.get("replace"), blocks, where);
        Cells positions = new Cells(limit);
        Material material;
        switch (kind) {
            case "box" -> {
                int[] a = point(json.get("from"), where + " from", origin);
                int[] b = point(json.get("to"), where + " to", origin);
                String style = json.has("style") ? json.get("style").getAsString() : "solid";
                Material block = material(require(json, "block", where), blocks, palette, seed, where);
                material = box(positions, a, b, style, block, Material.single(Spec.air()), where);
            }
            case "line" -> {
                int[] a = point(json.get("from"), where + " from", origin);
                int[] b = point(json.get("to"), where + " to", origin);
                material = material(require(json, "block", where), blocks, palette, seed, where);
                int steps = Math.max(Math.abs(b[0] - a[0]), Math.max(Math.abs(b[1] - a[1]), Math.abs(b[2] - a[2])));
                Set<BlockPos> seen = new HashSet<>();
                for (int i = 0; i <= steps; i++) {
                    double t = steps == 0 ? 0.0 : (double) i / steps;
                    BlockPos pos = BlockPos.containing(a[0] + (b[0] - a[0]) * t + 0.5,
                        a[1] + (b[1] - a[1]) * t + 0.5, a[2] + (b[2] - a[2]) * t + 0.5);
                    if (seen.add(pos)) {
                        positions.put(pos, where);
                    }
                }
            }
            case "cylinder" -> {
                int[] base = point(json.get("base"), where + " base", origin);
                double radius = number(json, "radius", where);
                int height = (int) number(json, "height", where);
                String axis = json.has("axis") ? json.get("axis").getAsString() : "y";
                boolean hollow = json.has("hollow") && json.get("hollow").getAsBoolean();
                material = material(require(json, "block", where), blocks, palette, seed, where);
                if (height < 1 || radius < 0) {
                    throw new Refusal(where + ": height must be at least 1 and radius not negative.");
                }
                int r = (int) Math.ceil(radius);
                double outer = (radius + 0.5) * (radius + 0.5);
                double inner = (radius - 0.5) * (radius - 0.5);
                for (int h = 0; h < height; h++) {
                    for (int u = -r; u <= r; u++) {
                        for (int v = -r; v <= r; v++) {
                            double d = u * u + v * v;
                            if (d > outer || hollow && d < inner) {
                                continue;
                            }
                            positions.put(switch (axis) {
                                case "x" -> new BlockPos(base[0] + h, base[1] + u, base[2] + v);
                                case "z" -> new BlockPos(base[0] + u, base[1] + v, base[2] + h);
                                case "y" -> new BlockPos(base[0] + u, base[1] + h, base[2] + v);
                                default -> throw new Refusal(where + ": axis must be x, y or z.");
                            }, where);
                        }
                    }
                }
            }
            case "sphere" -> {
                int[] c = point(json.get("center"), where + " center", origin);
                double radius = number(json, "radius", where);
                boolean hollow = json.has("hollow") && json.get("hollow").getAsBoolean();
                String half = json.has("half") ? json.get("half").getAsString() : "";
                material = material(require(json, "block", where), blocks, palette, seed, where);
                int r = (int) Math.ceil(radius);
                double outer = (radius + 0.5) * (radius + 0.5);
                double inner = (radius - 0.5) * (radius - 0.5);
                for (int dy = -r; dy <= r; dy++) {
                    if (half.equals("top") && dy < 0 || half.equals("bottom") && dy > 0) {
                        continue;
                    }
                    for (int dx = -r; dx <= r; dx++) {
                        for (int dz = -r; dz <= r; dz++) {
                            double d = dx * dx + dy * dy + dz * dz;
                            if (d <= outer && !(hollow && d < inner)) {
                                positions.put(new BlockPos(c[0] + dx, c[1] + dy, c[2] + dz), where);
                            }
                        }
                    }
                }
            }
            case "layers" -> {
                int[] from = point(json.get("from"), where + " from", origin);
                if (!json.has("layers") || !json.get("layers").isJsonArray()) {
                    throw new Refusal(where + ": layers must be a list of y levels.");
                }
                Map<BlockPos, Material> cells = new HashMap<>();
                for (Cell cell : grid(json.getAsJsonArray("layers"), palette, where)) {
                    BlockPos pos = new BlockPos(from[0] + cell.x(), from[1] + cell.y(), from[2] + cell.z());
                    positions.put(pos, where);
                    cells.put(pos, cell.material());
                }
                material = pos -> cells.get(pos).at(pos);
            }
            case "stamp" -> {
                String name = require(json, "name", where).getAsString();
                JsonObject stamp = stamps.get(name);
                if (stamp == null) {
                    throw new Refusal(where + ": there is no stamp called \"" + name + "\""
                        + (stamps.isEmpty() ? "; define it in stamps first." : "; you have "
                        + String.join(", ", new java.util.TreeSet<>(stamps.keySet())) + "."));
                }
                int[] at = point(json.get("at"), where + " at", origin);
                int turn = json.has("rotate") ? json.get("rotate").getAsInt() : 0;
                Rotation rotation = switch (Math.floorMod(turn, 360)) {
                    case 0 -> Rotation.NONE;
                    case 90 -> Rotation.CLOCKWISE_90;
                    case 180 -> Rotation.CLOCKWISE_180;
                    case 270 -> Rotation.COUNTERCLOCKWISE_90;
                    default -> throw new Refusal(where + ": rotate must be 0, 90, 180 or 270.");
                };
                String flip = json.has("mirror") ? json.get("mirror").getAsString() : "none";
                Mirror mirror = switch (flip) {
                    case "none" -> Mirror.NONE;
                    case "x" -> Mirror.FRONT_BACK;
                    case "z" -> Mirror.LEFT_RIGHT;
                    default -> throw new Refusal(where + ": mirror must be none, x or z.");
                };
                Map<String, Material> local = new HashMap<>(palette);
                if (stamp.has("palette")) {
                    int index = 0;
                    for (Map.Entry<String, JsonElement> entry : stamp.getAsJsonObject("palette").entrySet()) {
                        local.put(entry.getKey(), material(entry.getValue(), blocks, palette,
                            seed + name.hashCode() + ++index, where + " (stamp " + name + ")"));
                    }
                }
                List<Cell> grid = grid(stamp.getAsJsonArray("layers"), local, where + " (stamp " + name + ")");
                // Mirror, then turn, about the stamp's corner; then shift so the lowest
                // north-west corner of what is placed lands on "at", whatever the turn.
                List<BlockPos> turned = new ArrayList<>();
                int minX = Integer.MAX_VALUE;
                int minZ = Integer.MAX_VALUE;
                for (Cell cell : grid) {
                    int x = mirror == Mirror.FRONT_BACK ? -cell.x() : cell.x();
                    int z = mirror == Mirror.LEFT_RIGHT ? -cell.z() : cell.z();
                    BlockPos t = new BlockPos(x, cell.y(), z).rotate(rotation);
                    turned.add(t);
                    minX = Math.min(minX, t.getX());
                    minZ = Math.min(minZ, t.getZ());
                }
                Map<BlockPos, Material> cells = new HashMap<>();
                for (int i = 0; i < grid.size(); i++) {
                    BlockPos t = turned.get(i);
                    BlockPos pos = new BlockPos(at[0] + t.getX() - minX, at[1] + t.getY(), at[2] + t.getZ() - minZ);
                    positions.put(pos, where);
                    cells.put(pos, grid.get(i).material());
                }
                material = pos -> {
                    Spec spec = cells.get(pos).at(pos);
                    return spec == null ? null : spec.transform(mirror, rotation);
                };
            }
            case "decorate" -> {
                int[] a = point(json.get("from"), where + " from", origin);
                int[] b = point(json.get("to"), where + " to", origin);
                String on = json.has("on") ? json.get("on").getAsString() : "floor";
                if (!Set.of("floor", "floor_edge", "ceiling", "wall").contains(on)) {
                    throw new Refusal(where + ": on must be floor, floor_edge, ceiling or wall.");
                }
                double chance = json.has("chance") ? json.get("chance").getAsDouble() : 1.0;
                double spacing = json.has("spacing") ? json.get("spacing").getAsDouble() : 0.0;
                Set<Direction> facings = new HashSet<>();
                if (json.has("facing")) {
                    for (JsonElement element : json.getAsJsonArray("facing")) {
                        Direction d = Direction.byName(element.getAsString());
                        if (d == null || d.getAxis().isVertical()) {
                            throw new Refusal(where + ": facing takes north, south, east and west.");
                        }
                        facings.add(d);
                    }
                }
                Material block = material(require(json, "block", where), blocks, palette, seed, where);
                for (int y = Math.min(a[1], b[1]); y <= Math.max(a[1], b[1]); y++) {
                    for (int z = Math.min(a[2], b[2]); z <= Math.max(a[2], b[2]); z++) {
                        for (int x = Math.min(a[0], b[0]); x <= Math.max(a[0], b[0]); x++) {
                            positions.put(new BlockPos(x, y, z), where);
                        }
                    }
                }
                material = decorate(level, block, on, chance, spacing, facings, seed);
            }
            default -> throw new Refusal(where + ": op must be box, line, cylinder, sphere, "
                + "layers, stamp or decorate, not \"" + kind + "\".");
        }
        int[] min = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE};
        int[] max = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (BlockPos pos : positions) {
            min[0] = Math.min(min[0], pos.getX());
            min[1] = Math.min(min[1], pos.getY());
            min[2] = Math.min(min[2], pos.getZ());
            max[0] = Math.max(max[0], pos.getX());
            max[1] = Math.max(max[1], pos.getY());
            max[2] = Math.max(max[2], pos.getZ());
        }
        if (positions.isEmpty()) {
            throw new Refusal(where + " covers no blocks.");
        }
        return new Op(kind, positions, material, mask, min, max);
    }

    /**
     * decorate: chooses its spots when it is placed, not when the call is
     * read, so it sees what earlier ops in the same call built. A spot is an
     * empty (or replaceable) block against the right surface: a sturdy face
     * below (floor), below and beside (floor_edge), above (ceiling), or beside
     * (wall, optionally only walls with outside faces looking some ways). The
     * block is then fitted to it: torches, signs, banners, heads and coral
     * fans swap to their wall form on a wall, anything with a facing is turned
     * to face away from the wall (unless the build named one), lanterns hang
     * from a ceiling and stand on a floor, and a block that could not stay
     * there (a torch on glass) is skipped. chance thins the spots by a hash of
     * seed and position; spacing keeps chosen spots at least that far apart.
     */
    private static Material decorate(ServerLevel level, Material block, String on, double chance,
                                     double spacing, Set<Direction> facings, long seed) {
        // What this op has placed is never a surface for it, or barrels against a
        // wall would chain out into the room, each leaning on the last.
        List<BlockPos> chosen = new ArrayList<>();
        Set<BlockPos> mine = new HashSet<>();
        return pos -> {
            if (!level.getBlockState(pos).canBeReplaced()) {
                return null;
            }
            Direction away = null;
            boolean floor = !mine.contains(pos.below()) && sturdy(level, pos.below(), Direction.UP);
            boolean ceiling = !mine.contains(pos.above()) && sturdy(level, pos.above(), Direction.DOWN);
            for (Direction d : Direction.Plane.HORIZONTAL) {
                // A wall on side d of the spot; the block faces the other way, out of it.
                if (!mine.contains(pos.relative(d)) && sturdy(level, pos.relative(d), d.getOpposite())
                    && (facings.isEmpty() || facings.contains(d.getOpposite()))) {
                    away = d.getOpposite();
                    break;
                }
            }
            boolean fits = switch (on) {
                case "floor" -> floor;
                case "floor_edge" -> floor && away != null;
                case "ceiling" -> ceiling;
                default -> away != null;
            };
            if (!fits || chance < 1.0 && unit(seed ^ 0x5DEECE66DL, pos) >= chance) {
                return null;
            }
            for (BlockPos other : chosen) {
                if (other.distSqr(pos) < spacing * spacing) {
                    return null;
                }
            }
            Spec spec = block.at(pos);
            if (spec == null) {
                return null;
            }
            BlockState state = spec.state();
            if (on.equals("wall")) {
                state = wallForm(state);
            }
            if (away != null && (on.equals("wall") || on.equals("floor_edge"))) {
                if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                    && !spec.named.contains(BlockStateProperties.HORIZONTAL_FACING)) {
                    state = state.setValue(BlockStateProperties.HORIZONTAL_FACING, away);
                } else if (state.hasProperty(BlockStateProperties.FACING)
                    && !spec.named.contains(BlockStateProperties.FACING)) {
                    state = state.setValue(BlockStateProperties.FACING, away);
                }
            }
            if (state.hasProperty(BlockStateProperties.HANGING) && !spec.named.contains(BlockStateProperties.HANGING)) {
                state = state.setValue(BlockStateProperties.HANGING, on.equals("ceiling"));
            }
            if (!state.canSurvive(level, pos)) {
                return null;
            }
            chosen.add(pos.immutable());
            mine.add(pos.immutable());
            return new Spec(state, spec.named, spec.tag);
        };
    }

    private static boolean sturdy(ServerLevel level, BlockPos pos, Direction face) {
        return level.getBlockState(pos).isFaceSturdy(level, pos, face);
    }

    /** torch to wall_torch, oak_sign to oak_wall_sign and so on, when there is one. */
    private static BlockState wallForm(BlockState state) {
        Identifier id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        String path = id.getPath();
        String wall = null;
        if (path.endsWith("torch") && !path.contains("wall_")) {
            wall = path.substring(0, path.length() - "torch".length()) + "wall_torch";
        } else if (path.endsWith("_hanging_sign") && !path.contains("_wall_")) {
            wall = path.replace("_hanging_sign", "_wall_hanging_sign");
        } else if (path.endsWith("_sign") && !path.contains("_wall_")) {
            wall = path.replace("_sign", "_wall_sign");
        } else if (path.endsWith("_banner") && !path.contains("_wall_")) {
            wall = path.replace("_banner", "_wall_banner");
        } else if (path.endsWith("_head") && !path.contains("_wall_")) {
            wall = path.replace("_head", "_wall_head");
        } else if (path.endsWith("_skull") && !path.contains("_wall_")) {
            wall = path.replace("_skull", "_wall_skull");
        } else if (path.endsWith("_fan") && !path.contains("_wall_")) {
            wall = path.replace("_fan", "_wall_fan");
        }
        if (wall == null) {
            return state;
        }
        return BuiltInRegistries.BLOCK.get(Identifier.fromNamespaceAndPath(id.getNamespace(), wall))
            .map(holder -> holder.value().defaultBlockState())
            .orElse(state);
    }

    /** One character of a layers grid: where it is in the grid, and what it is. */
    private record Cell(int x, int y, int z, Material material) {}

    /**
     * A layers grid (y levels bottom first, rows north to south, characters
     * west to east) read into cells. '.' is air, ' ' is left out, anything
     * else is a one-letter palette name.
     */
    private static List<Cell> grid(@Nullable JsonArray layers, Map<String, Material> palette, String where)
            throws Refusal {
        if (layers == null) {
            throw new Refusal(where + ": layers must be a list of y levels.");
        }
        Material air = Material.single(Spec.air());
        List<Cell> out = new ArrayList<>();
        for (int y = 0; y < layers.size(); y++) {
            if (!layers.get(y).isJsonArray()) {
                throw new Refusal(where + ": layer " + y + " must be a list of rows.");
            }
            JsonArray rows = layers.get(y).getAsJsonArray();
            for (int z = 0; z < rows.size(); z++) {
                String row = rows.get(z).getAsString();
                for (int x = 0; x < row.length(); x++) {
                    char symbol = row.charAt(x);
                    if (symbol == ' ') {
                        continue;
                    }
                    Material cell = symbol == '.' ? air : palette.get(String.valueOf(symbol));
                    if (cell == null) {
                        throw new Refusal(where + ": '" + symbol + "' (layer " + y + ", row " + z
                            + ") is not a one-letter palette name.");
                    }
                    out.add(new Cell(x, y, z, cell));
                }
            }
        }
        return out;
    }

    /** A box's positions in the given style; hollow also clears the inside. */
    private static Material box(Cells positions, int[] a, int[] b, String style,
                                Material block, Material air, String where) throws Refusal {
        int x1 = Math.min(a[0], b[0]), x2 = Math.max(a[0], b[0]);
        int y1 = Math.min(a[1], b[1]), y2 = Math.max(a[1], b[1]);
        int z1 = Math.min(a[2], b[2]), z2 = Math.max(a[2], b[2]);
        if (!Set.of("solid", "hollow", "outline", "walls", "frame").contains(style)) {
            throw new Refusal(where + ": style must be solid, hollow, outline, walls or frame.");
        }
        Set<BlockPos> inside = new HashSet<>();
        for (int y = y1; y <= y2; y++) {
            for (int z = z1; z <= z2; z++) {
                for (int x = x1; x <= x2; x++) {
                    boolean onX = x == x1 || x == x2;
                    boolean onY = y == y1 || y == y2;
                    boolean onZ = z == z1 || z == z2;
                    int faces = (onX ? 1 : 0) + (onY ? 1 : 0) + (onZ ? 1 : 0);
                    boolean shell = faces > 0;
                    boolean keep = switch (style) {
                        case "solid" -> true;
                        case "hollow" -> true;
                        case "outline" -> shell;
                        case "walls" -> onX || onZ;
                        default -> faces >= 2; // frame: the edges
                    };
                    if (!keep) {
                        continue;
                    }
                    BlockPos pos = new BlockPos(x, y, z);
                    positions.put(pos, where);
                    if (style.equals("hollow") && !shell) {
                        inside.add(pos);
                    }
                }
            }
        }
        return inside.isEmpty() ? block : pos -> (inside.contains(pos) ? air : block).at(pos);
    }

    // --- materials ----------------------------------------------------------

    /** What goes at a position; null leaves it alone. */
    @FunctionalInterface
    private interface Material {
        Spec at(BlockPos pos);

        static Material single(Spec spec) {
            return pos -> spec;
        }
    }

    /**
     * One block to place: its state, the properties the build named (which
     * placing will not let neighbours change), and any block-entity data.
     * Kept apart from {@link BlockInput}, which has no way to read its data
     * back, so a stamp can be turned without losing a chest's loot table.
     */
    static final class Spec {
        private final BlockState state;
        private final Set<Property<?>> named;
        private final @Nullable CompoundTag tag;
        private @Nullable BlockInput input;

        Spec(BlockState state, Set<Property<?>> named, @Nullable CompoundTag tag) {
            this.state = state;
            this.named = named;
            this.tag = tag;
        }

        static Spec air() {
            return new Spec(Blocks.AIR.defaultBlockState(), Set.of(), null);
        }

        BlockState state() {
            return this.state;
        }

        BlockInput input() {
            if (this.input == null) {
                this.input = new BlockInput(this.state, this.named, this.tag);
            }
            return this.input;
        }

        /** The same block mirrored, then turned, as a stamp is. */
        Spec transform(Mirror mirror, Rotation rotation) {
            if (mirror == Mirror.NONE && rotation == Rotation.NONE) {
                return this;
            }
            return new Spec(this.state.mirror(mirror).rotate(rotation), this.named, this.tag);
        }
    }

    private static Material material(JsonElement json, HolderLookup<Block> blocks,
                                     Map<String, Material> palette, long seed, String where) throws Refusal {
        if (json.isJsonPrimitive()) {
            String text = json.getAsString();
            Material named = palette.get(text);
            return named != null ? named : Material.single(parse(text, blocks, where));
        }
        if (!json.isJsonObject()) {
            throw new Refusal(where + ": a block must be a string or a mix object.");
        }
        JsonObject object = json.getAsJsonObject();
        JsonObject weights = object.has("mix") ? object.getAsJsonObject("mix") : object;
        double clump = object.has("clump") ? object.get("clump").getAsDouble() : 0.0;
        List<Material> choices = new ArrayList<>();
        List<Double> cumulative = new ArrayList<>();
        double total = 0.0;
        for (Map.Entry<String, JsonElement> entry : weights.entrySet()) {
            if (entry.getKey().equals("clump") || entry.getKey().equals("mix")) {
                continue;
            }
            double weight = entry.getValue().getAsDouble();
            if (weight <= 0.0) {
                continue;
            }
            Material named = palette.get(entry.getKey());
            choices.add(named != null ? named : Material.single(parse(entry.getKey(), blocks, where)));
            total += weight;
            cumulative.add(total);
        }
        if (choices.isEmpty()) {
            throw new Refusal(where + ": a mix needs at least one block with a weight above 0.");
        }
        double sum = total;
        SimplexNoise noise = clump > 0.0 ? new SimplexNoise(RandomSource.create(seed)) : null;
        return pos -> {
            double u;
            if (noise != null) {
                // Simplex noise turns over faster than its scale suggests; at 1.5x the
                // clump size, patches come out about clump blocks across. Its values sit
                // mostly within -0.7..0.7, stretched here to 0..1.
                double scale = clump * 1.5;
                double v = noise.getValue(pos.getX() / scale, pos.getY() / scale, pos.getZ() / scale);
                u = Math.clamp(0.5 + v * 0.7, 0.0, 0.999_999);
            } else {
                u = unit(seed, pos);
            }
            double target = u * sum;
            for (int i = 0; i < cumulative.size(); i++) {
                if (target < cumulative.get(i)) {
                    return choices.get(i).at(pos);
                }
            }
            return choices.getLast().at(pos);
        };
    }

    private static Spec parse(String text, HolderLookup<Block> blocks, String where) throws Refusal {
        try {
            BlockStateParser.BlockResult result = BlockStateParser.parseForBlock(blocks, text, true);
            return new Spec(result.blockState(), Set.copyOf(result.properties().keySet()), result.nbt());
        } catch (CommandSyntaxException e) {
            throw new Refusal(where + ": \"" + text + "\" is not a block: " + e.getRawMessage().getString());
        }
    }

    /** A number in [0, 1) fixed by the seed and the position. */
    private static double unit(long seed, BlockPos pos) {
        long h = seed ^ pos.asLong() * 0x9E3779B97F4A7C15L;
        h ^= h >>> 33;
        h *= 0xFF51AFD7ED558CCDL;
        h ^= h >>> 33;
        h *= 0xC4CEB9FE1A85EC53L;
        h ^= h >>> 33;
        return (h >>> 11) * 0x1.0p-53;
    }

    // --- masks --------------------------------------------------------------

    @FunctionalInterface
    private interface Mask {
        boolean allows(BlockState current);
    }

    private static Mask mask(JsonElement json, HolderLookup<Block> blocks, String where) throws Refusal {
        if (json == null) {
            return state -> true;
        }
        if (json.isJsonPrimitive()) {
            return switch (json.getAsString()) {
                case "all" -> state -> true;
                case "air" -> BlockState::isAir;
                case "replaceable" -> BlockState::canBeReplaced;
                default -> throw new Refusal(where + ": replace must be all, air, replaceable or a "
                    + "list of blocks.");
            };
        }
        Set<Block> allowed = new HashSet<>();
        for (JsonElement element : json.getAsJsonArray()) {
            allowed.add(parse(element.getAsString(), blocks, where + " replace").state().getBlock());
        }
        return state -> allowed.contains(state.getBlock());
    }

    // --- arguments ----------------------------------------------------------

    private static JsonElement require(JsonObject json, String key, String where) throws Refusal {
        if (!json.has(key)) {
            throw new Refusal(where + " needs \"" + key + "\".");
        }
        return json.get(key);
    }

    private static double number(JsonObject json, String key, String where) throws Refusal {
        JsonElement value = require(json, key, where);
        try {
            return value.getAsDouble();
        } catch (RuntimeException e) {
            throw new Refusal(where + ": \"" + key + "\" must be a number.");
        }
    }

    /** [x, y, z], shifted by the origin. */
    private static int[] point(JsonElement json, String where, int[] origin) throws Refusal {
        if (json == null || !json.isJsonArray() || json.getAsJsonArray().size() != 3) {
            throw new Refusal(where + " must be [x, y, z].");
        }
        JsonArray array = json.getAsJsonArray();
        int[] out = new int[3];
        for (int i = 0; i < 3; i++) {
            out[i] = (int) Math.floor(array.get(i).getAsDouble()) + origin[i];
        }
        return out;
    }

    private static JsonObject schema(String type, String description) {
        JsonObject property = type(type);
        property.addProperty("description", description);
        return property;
    }

    private static JsonObject type(String type) {
        JsonObject property = new JsonObject();
        property.addProperty("type", type);
        return property;
    }

    private static CompletableFuture<JsonObject> done(JsonObject result) {
        return CompletableFuture.completedFuture(result);
    }
}
