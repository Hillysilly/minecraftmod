package com.hillysilly.hillysillymod.aiplayer;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Which parts of a fortress it has looked into, and which it has only seen from
 * outside or walked past the opening of. A person remembers that; the operator
 * looked for the spawner in the same arms again and again, with the two that
 * were there right above its head. Parts it has seen nothing of are not
 * mentioned, and where the spawner is not for this to say. Kept in the memory
 * file. Server thread only.
 */
final class Halls {
    private static final int EVERY = 10;
    /** How far off it can tell one part from another, and how far into one it can see what is there. */
    private static final double RANGE = 64.0;
    private static final double INTO = 28.0;
    /** Parts nearer together than this are one place to go to. */
    private static final double APART = 14.0;
    private static final int MOST = 6;
    /** Higher than this it is a bridge or a platform, with the floor in the middle of its height. */
    private static final int TALL = 8;
    private static final String SEEN = "?";

    private final AiMemory memory;

    Halls(AiMemory memory) {
        this.memory = memory;
    }

    void tick(AiPlayer bot) {
        if (bot.tickCount % EVERY != 0 || bot.level().dimension() != Level.NETHER) {
            return;
        }
        Vec3 eyes = bot.getEyePosition();
        Set<String> known = this.memory.halls();
        List<String> fresh = new ArrayList<>();
        for (BoundingBox part : bot.agent().sight().parts(bot, "fortress")) {
            String key = key(part);
            if (known.contains(key)) {
                continue;
            }
            Vec3 middle = middle(part);
            double distance = middle.distanceTo(eyes);
            if (distance > RANGE) {
                continue;
            }
            if (part.isInside(bot.blockPosition()) || distance <= INTO && clear(bot, eyes, middle)) {
                fresh.add(key);
            } else if (!known.contains(SEEN + key) && bot.agent().sight().glimpses(bot, part)) {
                fresh.add(SEEN + key);
            }
        }
        this.memory.halls(fresh);
    }

    /** What is left to look into, nearest first; empty away from any fortress. */
    String describe(AiPlayer bot) {
        if (bot.level().dimension() != Level.NETHER) {
            return "";
        }
        List<BoundingBox> parts = bot.agent().sight().parts(bot, "fortress");
        Set<String> known = this.memory.halls();
        List<BoundingBox> been = parts.stream().filter(part -> known.contains(key(part))).toList();
        List<Vec3> left = parts.stream().filter(part -> !known.contains(key(part)))
            .filter(part -> known.contains(SEEN + key(part)) || been.stream().anyMatch(part.inflatedBy(1)::intersects))
            .map(Halls::middle).sorted(Comparator.comparingDouble(middle -> middle.distanceTo(bot.position()))).toList();
        if (been.isEmpty() && left.isEmpty()) {
            return "";
        }
        List<Vec3> named = new ArrayList<>();
        for (Vec3 middle : left) {
            if (named.stream().noneMatch(other -> other.distanceTo(middle) < APART)) {
                named.add(middle);
            }
        }
        String text = been.size() + " parts looked into; ";
        if (named.isEmpty()) {
            return text + "none seen that are not";
        }
        List<String> words = named.stream().limit(MOST).map(middle -> String.format(Locale.ROOT, "%.0f %.0f %.0f (%s)",
            middle.x, middle.y, middle.z, WorldUpdate.where(bot, middle))).toList();
        return text + "seen or passed, but not looked into yet: " + String.join(", ", words)
            + (named.size() > MOST ? ", and " + (named.size() - MOST) + " further off" : "");
    }

    /** In the open part of it, over the floor. */
    private static Vec3 middle(BoundingBox part) {
        BlockPos centre = part.getCenter();
        return new Vec3(centre.getX() + 0.5, part.minY() + (part.getYSpan() >= TALL ? 6.5 : 2.5), centre.getZ() + 0.5);
    }

    private static boolean clear(AiPlayer bot, Vec3 eyes, Vec3 to) {
        return bot.level().clip(new ClipContext(eyes, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
            CollisionContext.empty())).getType() == HitResult.Type.MISS;
    }

    private static String key(BoundingBox part) {
        return part.minX() + "," + part.minY() + "," + part.minZ();
    }
}
