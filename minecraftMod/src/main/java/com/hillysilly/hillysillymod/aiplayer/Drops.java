package com.hillysilly.hillysillymod.aiplayer;

import com.hillysilly.hillysillymod.aiplayer.task.ItemFilter;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What is worth having and has been seen lying about: a blaze rod that fell
 * off the bridge in the middle of a fight is still there after it. Kept until
 * it sees that the thing is gone, or it must have rotted. Belongs to the
 * agent. Server thread only.
 */
final class Drops {
    /** From this far a player can make out what lies there. */
    static final double RANGE = 32.0;
    static final int EVERY = 10;
    /** Nearer than this it knows without looking. */
    private static final double BESIDE = 8.0;
    /** As near as this there is no need to say where it is. */
    private static final double HERE = 4.0;
    /** Things rot after five minutes, but only while somebody is about. */
    private static final int LASTS = 6000;
    private static final double LOADED = 130.0;
    private static final int LISTED = 8;
    private static final int KEPT = 60;

    private static final class Drop {
        private final ResourceKey<Level> dimension;
        private String what = "";
        private Vec3 at = Vec3.ZERO;
        private int age;

        private Drop(ResourceKey<Level> dimension) {
            this.dimension = dimension;
        }
    }

    private final Map<Integer, Drop> drops = new HashMap<>();

    /** Every {@link #EVERY} ticks. */
    void tick(AiPlayer bot) {
        ResourceKey<Level> here = bot.level().dimension();
        this.drops.values().forEach(drop -> {
            if (drop.dimension == here && drop.at.closerThan(bot.position(), LOADED)) {
                drop.age += EVERY;
            }
        });
        for (ItemEntity item : bot.level().getEntitiesOfClass(ItemEntity.class, bot.getBoundingBox().inflate(RANGE),
                item -> item.isAlive() && Kit.isGood(item.getItem()) && !bot.threwOut(item)
                    && (bot.distanceTo(item) < BESIDE || bot.hasLineOfSight(item)))) {
            if (this.drops.size() < KEPT || this.drops.containsKey(item.getId())) {
                Drop drop = this.drops.computeIfAbsent(item.getId(), id -> new Drop(here));
                drop.what = ItemFilter.id(item.getItem().getItem())
                    + (item.getItem().getCount() > 1 ? " x" + item.getItem().getCount() : "");
                drop.at = item.position();
            }
        }
        this.drops.entrySet().removeIf(entry -> {
            Drop drop = entry.getValue();
            return drop.age >= LASTS || drop.dimension == here
                && !(bot.level().getEntity(entry.getKey()) instanceof ItemEntity item && item.isAlive())
                && (drop.at.closerThan(bot.position(), BESIDE) || drop.at.closerThan(bot.position(), RANGE)
                    && Sight.sees(bot, BlockPos.containing(drop.at)));
        });
    }

    String describe(AiPlayer bot) {
        List<Drop> there = new ArrayList<>(this.drops.values());
        there.removeIf(drop -> drop.dimension != bot.level().dimension() || drop.at.closerThan(bot.position(), HERE));
        there.sort(Comparator.comparingDouble(drop -> drop.at.distanceToSqr(bot.position())));
        List<String> lines = new ArrayList<>();
        for (Drop drop : there.subList(0, Math.min(LISTED, there.size()))) {
            BlockPos pos = BlockPos.containing(drop.at);
            lines.add(String.format(Locale.ROOT, "%s at %d %d %d (%s, gone within %d s)", drop.what, pos.getX(), pos.getY(),
                pos.getZ(), WorldUpdate.where(bot, drop.at), (LASTS - drop.age) / 20));
        }
        if (there.size() > LISTED) {
            lines.add("and " + (there.size() - LISTED) + " more");
        }
        return String.join("; ", lines);
    }
}
