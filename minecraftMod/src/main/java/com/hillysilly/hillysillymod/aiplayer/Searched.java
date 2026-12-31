package com.hillysilly.hillysillymod.aiplayer;

import com.hillysilly.hillysillymod.AiOnly;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Which parts of the Nether it has looked into, so that a fortress there would
 * have shown: passing in a tunnel doesn't count. The game lays the Nether out in squares with one fortress
 * or one bastion each, so what is left of a square to look at is worth
 * knowing, and nobody keeps count of it in their head. Where to go is not for
 * this to say. Kept in the memory file. Server thread only.
 */
final class Searched {
    /** The game's squares, and the patches they are counted in, nine to a side. */
    private static final int SQUARE = 432;
    private static final int PATCH = 48;
    /** Patches from a square's low corner in which a structure can begin. */
    private static final int BEGINS = 8;
    /** How far it looks, in how many directions, and how many of them have to get into a patch. */
    private static final int NEAR = 80;
    private static final int WAYS = 48;
    private static final int ENOUGH = 3;
    private static final double[] TILTS = {-0.2, 0.0, 0.2};
    private static final int STEP = 8;
    /** In the open it sees at least this far in this many of them. */
    private static final int WIDE = 16;
    private static final int OPEN = 8;
    private static final int EVERY = 40;
    private static final int SQUARES = 3;
    private static final int PATCHES = 3;

    private final AiMemory memory;
    private boolean closedIn;

    Searched(AiMemory memory) {
        this.memory = memory;
    }

    void tick(AiPlayer bot) {
        if (bot.tickCount % EVERY != 0 || bot.level().dimension() != Level.NETHER) {
            return;
        }
        Vec3 eyes = bot.getEyePosition();
        Map<String, Integer> looks = new HashMap<>();
        int wide = 0;
        for (int way = 0; way < WAYS; way++) {
            double angle = way * 2.0 * Math.PI / WAYS;
            Set<String> into = new HashSet<>();
            double furthest = 0.0;
            for (double tilt : TILTS) {
                Vec3 along = new Vec3(Math.cos(angle), tilt, Math.sin(angle));
                Vec3 end = eyes.add(along.scale(NEAR));
                if (!bot.level().isLoaded(BlockPos.containing(end.x, eyes.y, end.z))) {
                    continue;
                }
                double seen = bot.level().clip(new ClipContext(eyes, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, bot))
                    .getLocation().subtract(eyes).horizontalDistance();
                furthest = Math.max(furthest, seen);
                for (int off = STEP; off <= seen; off += STEP) {
                    into.add(key(Math.floorDiv((int) Math.floor(eyes.x + along.x * off), PATCH),
                        Math.floorDiv((int) Math.floor(eyes.z + along.z * off), PATCH)));
                }
            }
            into.forEach(patch -> looks.merge(patch, 1, Integer::sum));
            wide += furthest >= WIDE ? 1 : 0;
        }
        this.closedIn = wide < OPEN;
        this.memory.searched(looks.entrySet().stream().filter(patch -> patch.getValue() >= ENOUGH).map(Map.Entry::getKey).toList());
    }

    /** The squares it has begun on, nearest first, and what is left of them; empty once it knows of a fortress. */
    String describe(AiPlayer bot) {
        if (!AiOnly.ON || bot.level().dimension() != Level.NETHER) { // the mod keeps fortresses far out, square or no square
            return "";
        }
        List<Sight.Place> seen = bot.agent().sight().places(bot);
        if (seen.stream().anyMatch(place -> place.name().contains("fortress"))) {
            return "";
        }
        int hereX = Math.floorDiv(bot.getBlockX(), SQUARE);
        int hereZ = Math.floorDiv(bot.getBlockZ(), SQUARE);
        List<int[]> squares = new ArrayList<>();
        for (int x = hereX - 1; x <= hereX + 1; x++) {
            for (int z = hereZ - 1; z <= hereZ + 1; z++) {
                squares.add(new int[] {x, z});
            }
        }
        squares.sort(Comparator.comparingDouble(square -> Math.hypot(
            square[0] * SQUARE + SQUARE / 2.0 - bot.getX(), square[1] * SQUARE + SQUARE / 2.0 - bot.getZ())));
        List<String> words = new ArrayList<>();
        for (int[] square : squares) {
            String word = this.square(bot, square[0], square[1], seen);
            if (!word.isEmpty() && words.size() < SQUARES) {
                words.add(word);
            }
        }
        if (this.closedIn && !words.isEmpty()) {
            words.add("where you are now there is rock all round, and nothing shows from in here: this doesn't count as searching");
        }
        return String.join("; ", words);
    }

    private String square(AiPlayer bot, int squareX, int squareZ, List<Sight.Place> seen) {
        int lowX = squareX * SQUARE;
        int lowZ = squareZ * SQUARE;
        String name = "square x " + lowX + ".." + (lowX + SQUARE) + ", z " + lowZ + ".." + (lowZ + SQUARE) + ": ";
        for (Sight.Place place : seen) {
            int x = (place.box().minX() + place.box().maxX()) / 2;
            int z = (place.box().minZ() + place.box().maxZ()) / 2;
            if (place.name().contains("bastion") && Math.floorDiv(x, SQUARE) == squareX && Math.floorDiv(z, SQUARE) == squareZ) {
                return name + "has the bastion, so no fortress";
            }
        }
        Set<String> searched = this.memory.searched();
        List<int[]> left = new ArrayList<>();
        for (int x = lowX / PATCH; x < lowX / PATCH + BEGINS; x++) {
            for (int z = lowZ / PATCH; z < lowZ / PATCH + BEGINS; z++) {
                if (!searched.contains(key(x, z))) {
                    left.add(new int[] {x, z});
                }
            }
        }
        int all = BEGINS * BEGINS;
        if (left.size() == all) {
            return "";
        }
        if (left.isEmpty()) {
            return name + "all searched, nothing seen";
        }
        // Not the nearest one first: that is a hop of one patch at a time, when it sees further than that.
        List<int[]> unseen = List.copyOf(left); // counting in the very list being sorted goes wrong
        left.sort(Comparator.comparingDouble(patch -> -shows(unseen, patch) / (away(bot, patch[0], patch[1]) + PATCH)));
        List<int[]> best = new ArrayList<>();
        for (int[] patch : left) {
            // Three beside each other would say no more than one.
            if (best.size() < PATCHES && best.stream().allMatch(other ->
                    Math.max(Math.abs(other[0] - patch[0]), Math.abs(other[1] - patch[1])) > 1)) {
                best.add(patch);
            }
        }
        List<String> next = best.stream()
            .map(patch -> "x " + (patch[0] * PATCH + PATCH / 2) + " z " + (patch[1] * PATCH + PATCH / 2)).toList();
        return name + (all - left.size()) * 100 / all + "% looked into, nothing yet; not yet seen " + String.join(", ", next)
            + " (first the one that shows most for the walk; explore with that x and z keeps to the open and looks, goto may tunnel past)";
    }

    /** How many patches nobody has looked into yet lie round this one, itself included. */
    private static double shows(List<int[]> left, int[] patch) {
        return left.stream().filter(other -> Math.abs(other[0] - patch[0]) <= 1 && Math.abs(other[1] - patch[1]) <= 1).count();
    }

    private static double away(AiPlayer bot, int patchX, int patchZ) {
        return Math.hypot(patchX * PATCH + PATCH / 2.0 - bot.getX(), patchZ * PATCH + PATCH / 2.0 - bot.getZ());
    }

    private static String key(int patchX, int patchZ) {
        return patchX + " " + patchZ;
    }
}
