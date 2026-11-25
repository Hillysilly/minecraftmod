package com.hillysilly.hillysillymod.jarvis;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.Vec3;

import java.util.Base64;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * What Jarvis can find out about the world around its owner.
 *
 * <ul>
 *   <li>{@code where_am_i}, always: the owner's position, facing and state.
 *       Cheap, and what the other two need to aim at anything.</li>
 *   <li>{@code get_blocks} and {@code take_screenshot}, only under
 *       {@code /gamerule jarvismax}: each can cost thousands of tokens.</li>
 * </ul>
 *
 * <p>The network rule holds here as a distance: everything is measured from
 * the owner, in the owner's dimension, and only chunks already loaded are
 * read. A Jarvis cannot survey the far side of the world, or load chunks to
 * do it.
 */
final class JarvisSenses {
    /** A screenshot's camera may be at most this far from the owner. */
    private static final double SHOT_RANGE = 64.0;
    /** Every corner of a block map must be within this of the owner. */
    private static final double MAP_RANGE = 128.0;
    /** Largest block map: a 32-cube, or anything else of the same volume. */
    private static final int MAP_VOLUME = 32_768;
    /** Longest side of a block map. */
    private static final int MAP_SIDE = 96;
    /** Largest box analyze_build reads; its answer is short whatever the size. */
    private static final int ANALYZE_VOLUME = 262_144;

    private JarvisSenses() {}

    static boolean max(MinecraftServer server) {
        return server.getGameRules().get(JarvisRules.JARVIS_MAX.get());
    }

    static void addTools(JsonArray tools, MinecraftServer server) {
        tools.add(JarvisMcp.tool("where_am_i",
            "Where the player talking to you is and how they are: position, the way they are "
                + "facing, dimension, health, food, game mode and held item. Use it before aiming "
                + "a screenshot or a block map.",
            new JsonObject(), new JsonArray()));
        if (!max(server)) {
            return;
        }

        JsonObject box = new JsonObject();
        for (String axis : new String[] {"x1", "y1", "z1", "x2", "y2", "z2"}) {
            box.add(axis, integer("corner " + axis.charAt(1) + ", " + axis.charAt(0)));
        }
        JsonArray boxRequired = new JsonArray();
        box.keySet().forEach(boxRequired::add);
        tools.add(JarvisMcp.tool("get_blocks",
            "A map of every block in a box between two corners (inclusive), near the player: "
                + "a palette giving each block one character, with its state written the way "
                + "build and /setblock take it (e.g. oak_stairs[facing=east,half=top]; properties "
                + "at their default are left out), then one grid per y level. "
                + "At most " + MAP_VOLUME + " blocks (e.g. 32x32x32) and " + MAP_SIDE
                + " along any side, every corner within " + (int) MAP_RANGE
                + " blocks of the player, loaded chunks only. Costs roughly one token per 2-4 "
                + "solid blocks (a full 32-cube can pass 10,000), so ask for the smallest box "
                + "that answers the question.",
            box, boxRequired));

        tools.add(JarvisMcp.tool("analyze_build",
            "Understand a build as space instead of blocks: which air is inside and which outside, "
                + "each room (its extent, the floor levels you can stand on, whether any floor is "
                + "dark and needs light), every door and window with where it is, its size and "
                + "which way it faces, doors between rooms, and the outside walls on each side with "
                + "the plane they mostly lie in. For each side it also measures depth, looking at "
                + "the build straight on: how much of the surface stands out from or sits back "
                + "from the main plane, and the largest flat patches (one plane, no openings, "
                + BuildAnalysis.FLAT_AREA + "+ blocks, at least " + BuildAnalysis.FLAT_SIDE
                + " each way) with their corners and material; and whether the build rests on "
                + "the ground and any door has a drop outside it. Use it before furnishing rooms "
                + "or dressing the outside, and after each detail pass until no flat patch is "
                + "left. Give a box a block or two bigger than the build, with the ground under "
                + "it; trees or walls in front of a side hide it. Glass, panes and bars count as windows, doors and fence "
                + "gates as doors; an empty gap up to " + BuildAnalysis.GAP + " wide under a roof "
                + "counts as a doorway or window. A closed door splits two rooms, an empty doorway "
                + "does not. At most " + ANALYZE_VOLUME + " blocks (e.g. 64x64x64), the same "
                + "range and loaded-chunk rules as get_blocks. Its answer is short.",
            box, boxRequired));

        JsonObject shot = new JsonObject();
        shot.add("x", number("camera x"));
        shot.add("y", number("camera y (eye height)"));
        shot.add("z", number("camera z"));
        shot.add("look_x", number("x of the point to look at; default the player"));
        shot.add("look_y", number("y of the point to look at; default the player's eyes"));
        shot.add("look_z", number("z of the point to look at; default the player"));
        JsonArray shotRequired = new JsonArray();
        shotRequired.add("x");
        shotRequired.add("y");
        shotRequired.add("z");
        tools.add(JarvisMcp.tool("take_screenshot",
            "Take a picture of the world from a camera position, looking at a point, and see "
                + "it. The camera must be within " + (int) SHOT_RANGE + " blocks of the player, "
                + "in the open air (inside a block the picture is dark). The player's view jumps "
                + "there for half a second while it is taken. Costs around 500 tokens a picture.",
            shot, shotRequired));
    }

    /** The tool by that name, or null if it is not one of these. */
    static Function<ServerPlayer, CompletableFuture<JsonObject>> action(
            String name, JsonObject arguments, MinecraftServer server) {
        return switch (name) {
            case "where_am_i" -> player -> done(JarvisMcp.toolResult(whereAmI(player), false));
            case "get_blocks" -> player -> !max(server) ? done(maxOff())
                : done(blocks(player, arguments));
            case "analyze_build" -> player -> !max(server) ? done(maxOff())
                : done(analyze(player.level(), player.position(), player.getGameProfile().name(), arguments));
            case "take_screenshot" -> player -> !max(server) ? done(maxOff())
                : screenshot(player, arguments);
            default -> null;
        };
    }

    private static String whereAmI(ServerPlayer player) {
        Vec3 position = player.position();
        String held = player.getMainHandItem().isEmpty() ? "nothing"
            : player.getMainHandItem().getCount() + " x "
                + BuiltInRegistries.ITEM.getKey(player.getMainHandItem().getItem());
        return String.format(Locale.ROOT,
            "%s is at x=%.1f y=%.1f z=%.1f (block %d %d %d) in %s, eyes at y=%.1f, facing %s "
                + "(yaw %.0f, pitch %.0f). Health %.0f/%.0f, food %d/20, %s mode, holding %s.",
            player.getGameProfile().name(), position.x, position.y, position.z,
            player.blockPosition().getX(), player.blockPosition().getY(), player.blockPosition().getZ(),
            player.level().dimension().identifier(), player.getEyeY(),
            player.getDirection().getName(), player.getYRot(), player.getXRot(),
            player.getHealth(), player.getMaxHealth(), player.getFoodData().getFoodLevel(),
            player.gameMode.getGameModeForPlayer().getName(), held);
    }

    /**
     * The box a sense tool was given, sorted and checked: size, height,
     * distance from the owner, loaded chunks. Returns the corners
     * {x1, y1, z1, x2, y2, z2}, or a String saying what is wrong.
     */
    static Object box(ServerLevel level, Vec3 from, String owner, JsonObject arguments, int maxVolume) {
        return box(level, from, owner, arguments, maxVolume, MAP_SIDE);
    }

    /** As above, with a different longest side. */
    static Object box(ServerLevel level, Vec3 from, String owner, JsonObject arguments, int maxVolume,
            int maxSide) {
        int[] c = new int[6];
        String[] keys = {"x1", "y1", "z1", "x2", "y2", "z2"};
        for (int i = 0; i < 6; i++) {
            if (!arguments.has(keys[i])) {
                return "Missing " + keys[i] + ".";
            }
            c[i] = (int) Math.floor(arguments.get(keys[i]).getAsDouble());
        }
        int x1 = Math.min(c[0], c[3]), x2 = Math.max(c[0], c[3]);
        int y1 = Math.min(c[1], c[4]), y2 = Math.max(c[1], c[4]);
        int z1 = Math.min(c[2], c[5]), z2 = Math.max(c[2], c[5]);
        long dx = x2 - x1 + 1L, dy = y2 - y1 + 1L, dz = z2 - z1 + 1L;
        if (dx * dy * dz > maxVolume || Math.max(dx, Math.max(dy, dz)) > maxSide) {
            return "That box is " + dx + " x " + dy + " x " + dz + "; the most is " + maxVolume
                + " blocks and " + maxSide + " along a side.";
        }
        if (y1 < level.getMinY() || y2 > level.getMaxY()) {
            return "This world runs from y=" + level.getMinY() + " to y=" + level.getMaxY() + ".";
        }
        for (int corner = 0; corner < 8; corner++) {
            Vec3 point = new Vec3((corner & 1) == 0 ? x1 : x2 + 1,
                (corner & 2) == 0 ? y1 : y2 + 1, (corner & 4) == 0 ? z1 : z2 + 1);
            if (point.distanceTo(from) > MAP_RANGE) {
                return "Part of that box is more than " + (int) MAP_RANGE + " blocks from " + owner + ".";
            }
        }
        for (int cx = x1 >> 4; cx <= x2 >> 4; cx++) {
            for (int cz = z1 >> 4; cz <= z2 >> 4; cz++) {
                if (!level.isLoaded(new BlockPos(cx << 4, y1, cz << 4))) {
                    return "Part of that box is in chunks that are not loaded; keep it closer to the player.";
                }
            }
        }
        return new int[] {x1, y1, z1, x2, y2, z2};
    }

    private static JsonObject blocks(ServerPlayer player, JsonObject arguments) {
        ServerLevel level = player.level();
        Object checked = box(level, player.position(), player.getGameProfile().name(), arguments, MAP_VOLUME);
        if (checked instanceof String problem) {
            return JarvisMcp.toolResult(problem, true);
        }
        int[] b = (int[]) checked;
        int x1 = b[0], y1 = b[1], z1 = b[2], x2 = b[3], y2 = b[4], z2 = b[5];
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        String map = BlockGrid.format(x1, y1, z1, x2, y2, z2,
            (x, y, z) -> describe(level.getBlockState(cursor.set(x, y, z))));
        if (map == null) {
            return JarvisMcp.toolResult("That box holds too many kinds of block to give each "
                + "one character; ask for a smaller one.", true);
        }
        return JarvisMcp.toolResult(map, false);
    }

    /**
     * {@code analyze_build}: the box's rooms, doors, windows and outside walls
     * (see {@link BuildAnalysis}), read from the world.
     */
    static JsonObject analyze(ServerLevel level, Vec3 from, String owner, JsonObject arguments) {
        Object checked = box(level, from, owner, arguments, ANALYZE_VOLUME);
        if (checked instanceof String problem) {
            return JarvisMcp.toolResult(problem, true);
        }
        int[] b = (int[]) checked;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        BuildAnalysis.Cells cells = new BuildAnalysis.Cells() {
            @Override
            public BuildAnalysis.Kind kind(int x, int y, int z) {
                BlockState state = level.getBlockState(cursor.set(x, y, z));
                Block block = state.getBlock();
                if (block instanceof DoorBlock || block instanceof FenceGateBlock) {
                    return BuildAnalysis.Kind.DOOR;
                }
                if (state.is(BlockTags.IMPERMEABLE) || block instanceof IronBarsBlock) {
                    return BuildAnalysis.Kind.WINDOW;
                }
                return state.getCollisionShape(level, cursor).isEmpty()
                    ? BuildAnalysis.Kind.OPEN : BuildAnalysis.Kind.SOLID;
            }

            @Override
            public int light(int x, int y, int z) {
                return level.getBrightness(LightLayer.BLOCK, cursor.set(x, y, z));
            }

            @Override
            public boolean natural(int x, int y, int z) {
                BlockState state = level.getBlockState(cursor.set(x, y, z));
                if (state.getBlock() instanceof LeavesBlock) {
                    return !state.getValue(LeavesBlock.PERSISTENT);
                }
                return state.is(BlockTags.DIRT) || state.is(BlockTags.SAND)
                    || state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.BASE_STONE_NETHER)
                    || state.is(BlockTags.SNOW) || state.is(BlockTags.ICE)
                    || state.is(Blocks.GRAVEL) || state.is(Blocks.CLAY) || state.is(Blocks.CALCITE)
                    || BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().endsWith("_ore");
            }

            @Override
            public String block(int x, int y, int z) {
                return BuiltInRegistries.BLOCK.getKey(level.getBlockState(cursor.set(x, y, z)).getBlock()).toString();
            }
        };
        return JarvisMcp.toolResult(BuildAnalysis.analyze(b[0], b[1], b[2], b[3], b[4], b[5], cells), false);
    }

    /**
     * A block as {@code /setblock} would take it: the id, then only the
     * properties that differ from the block's default, e.g.
     * {@code minecraft:oak_stairs[facing=east,half=top]}. Defaults are left
     * out because a stair's four connection shapes and a fence's four sides
     * would otherwise fill every line; anything left out comes back as the
     * default, and placing recomputes connections anyway.
     */
    static String describe(BlockState state) {
        StringBuilder out = new StringBuilder(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
        BlockState plain = state.getBlock().defaultBlockState();
        boolean first = true;
        for (Property<?> property : state.getProperties()) {
            if (state.getValue(property).equals(plain.getValue(property))) {
                continue;
            }
            out.append(first ? '[' : ',').append(property.getName()).append('=')
                .append(valueName(state, property));
            first = false;
        }
        return first ? out.toString() : out.append(']').toString();
    }

    private static <T extends Comparable<T>> String valueName(BlockState state, Property<T> property) {
        return property.getName(state.getValue(property));
    }

    private static CompletableFuture<JsonObject> screenshot(ServerPlayer player, JsonObject arguments) {
        if (!arguments.has("x") || !arguments.has("y") || !arguments.has("z")) {
            return done(JarvisMcp.toolResult("Missing the camera's x, y or z.", true));
        }
        Vec3 camera = new Vec3(arguments.get("x").getAsDouble(), arguments.get("y").getAsDouble(),
            arguments.get("z").getAsDouble());
        if (camera.distanceTo(player.getEyePosition()) > SHOT_RANGE) {
            return done(JarvisMcp.toolResult("The camera must be within " + (int) SHOT_RANGE
                + " blocks of " + player.getGameProfile().name() + ".", true));
        }
        Vec3 target = new Vec3(
            arguments.has("look_x") ? arguments.get("look_x").getAsDouble() : player.getX(),
            arguments.has("look_y") ? arguments.get("look_y").getAsDouble() : player.getEyeY(),
            arguments.has("look_z") ? arguments.get("look_z").getAsDouble() : player.getZ());
        Vec3 look = target.subtract(camera);
        // Minecraft's angles: yaw 0 faces south (+z), 90 west; pitch is positive looking down.
        float yaw = (float) (Math.toDegrees(Math.atan2(look.z, look.x)) - 90.0);
        float pitch = (float) -Math.toDegrees(Math.atan2(look.y, Math.hypot(look.x, look.z)));
        if (look.lengthSqr() < 1.0E-6) {
            yaw = player.getYRot();
            pitch = player.getXRot();
        }

        player.sendSystemMessage(Component.literal(String.format(Locale.ROOT,
                "Jarvis is taking a picture from %.0f %.0f %.0f", camera.x, camera.y, camera.z))
            .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        String where = String.format(Locale.ROOT,
            "Screenshot from (%.1f, %.1f, %.1f) looking toward (%.1f, %.1f, %.1f), yaw %.0f, pitch %.0f.",
            camera.x, camera.y, camera.z, target.x, target.y, target.z, yaw, pitch);
        return JarvisVision.request(player, camera.x, camera.y, camera.z, yaw, pitch)
            .thenApply(png -> {
                JsonObject text = new JsonObject();
                text.addProperty("type", "text");
                text.addProperty("text", where);
                JsonObject image = new JsonObject();
                image.addProperty("type", "image");
                image.addProperty("data", Base64.getEncoder().encodeToString(png));
                image.addProperty("mimeType", "image/png");
                JsonArray content = new JsonArray();
                content.add(text);
                content.add(image);
                JsonObject result = new JsonObject();
                result.add("content", content);
                result.addProperty("isError", false);
                return result;
            })
            .exceptionally(error -> JarvisMcp.toolResult("No picture: "
                + (error.getCause() != null ? error.getCause().getMessage() : error.getMessage())
                + ".", true));
    }

    private static JsonObject maxOff() {
        return JarvisMcp.toolResult("Jarvis Max is off in this world. An operator can turn it on "
            + "with /gamerule jarvismax true.", true);
    }

    private static CompletableFuture<JsonObject> done(JsonObject result) {
        return CompletableFuture.completedFuture(result);
    }

    private static JsonObject integer(String description) {
        JsonObject property = new JsonObject();
        property.addProperty("type", "integer");
        property.addProperty("description", description);
        return property;
    }

    private static JsonObject number(String description) {
        JsonObject property = new JsonObject();
        property.addProperty("type", "number");
        property.addProperty("description", description);
        return property;
    }
}
