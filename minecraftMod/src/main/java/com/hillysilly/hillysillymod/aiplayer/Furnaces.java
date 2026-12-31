package com.hillysilly.hillysillymod.aiplayer;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * What an AI player has left cooking while it does something else. It fetches
 * a batch once it is ready and it is near, or when it needs it for something.
 * Belongs to the agent, so dying doesn't make it forget. Server thread only.
 */
public final class Furnaces {
    private static final int SECONDS_EACH = 10;

    /** @param own whether it put the furnace there itself, and takes it along again */
    public record Batch(ResourceKey<Level> dimension, BlockPos pos, String what, int count, boolean own) {
        private boolean here(AiPlayer bot) {
            return bot.level().dimension() == this.dimension && bot.level().isLoaded(this.pos);
        }

        /** Null when there is no telling, being too far away, or no furnace any more. */
        private @Nullable AbstractFurnaceBlockEntity furnace(AiPlayer bot) {
            return this.here(bot) && bot.level().getBlockEntity(this.pos) instanceof AbstractFurnaceBlockEntity furnace
                ? furnace : null;
        }

        /** Whether there is nothing more to wait for: it is all done, or the fire has gone out. */
        public boolean ready(AiPlayer bot) {
            AbstractFurnaceBlockEntity furnace = this.furnace(bot);
            return furnace != null && (furnace.getItem(0).isEmpty() || furnace.getItem(1).isEmpty()
                && !bot.level().getBlockState(this.pos).getValue(AbstractFurnaceBlock.LIT));
        }

        /** Whether one of these is what is cooking in there, or has come out of it. */
        public boolean holds(AiPlayer bot, Predicate<ItemStack> wanted) {
            AbstractFurnaceBlockEntity furnace = this.furnace(bot);
            return furnace != null && (wanted.test(furnace.getItem(0)) || wanted.test(furnace.getItem(2)));
        }

        /** Whether somebody took it all out, so that there is nothing to come back for. */
        boolean emptied(AiPlayer bot) {
            AbstractFurnaceBlockEntity furnace = this.furnace(bot);
            return furnace != null && furnace.getItem(0).isEmpty() && furnace.getItem(2).isEmpty();
        }

        public boolean gone(AiPlayer bot) {
            return this.here(bot) && this.furnace(bot) == null;
        }

        String describe(AiPlayer bot) {
            AbstractFurnaceBlockEntity furnace = this.furnace(bot);
            String how = furnace == null ? "too far away to tell how far along, and it only cooks while you are about"
                : this.ready(bot) ? "ready" : "ready in " + furnace.getItem(0).getCount() * SECONDS_EACH + " s, cooking as it should, no need to look";
            return this.count + " " + this.what + " in the furnace at " + this.pos.getX() + " " + this.pos.getY() + " "
                + this.pos.getZ() + ", " + how;
        }
    }

    private final List<Batch> batches = new ArrayList<>();
    private final List<Batch> told = new ArrayList<>();
    /** What it last took out of a container, and when: a plan goes on about things in there long after. */
    private final Map<BlockPos, Taken> taken = new HashMap<>();

    private record Taken(String what, long at) {
    }

    /** It took these out of the container there. */
    public void took(AiPlayer bot, BlockPos pos, String what) {
        this.taken.put(pos.immutable(), new Taken(what, bot.level().getGameTime()));
    }

    /** What to say when there is nothing in there; empty if it never took anything out. */
    public String takenBefore(AiPlayer bot, BlockPos pos) {
        Taken before = this.taken.get(pos);
        return before == null ? "" : ". You took " + before.what() + " out of there yourself "
            + Math.max(1, (bot.level().getGameTime() - before.at()) / 1200) + " min ago: nothing is left to come back for, whatever the plan says";
    }

    public void add(Batch batch) {
        this.forget(batch.pos());
        this.batches.add(batch);
    }

    /** Somebody has seen to that furnace. Says whether it was one it had put there itself. */
    public boolean forget(BlockPos pos) {
        boolean own = this.batches.stream().anyMatch(batch -> batch.pos().equals(pos) && batch.own());
        this.batches.removeIf(batch -> batch.pos().equals(pos));
        this.told.removeIf(batch -> batch.pos().equals(pos));
        return own;
    }

    /** What is still cooking in this one, in words; null when there is nothing to wait for. */
    public @Nullable String cooking(AiPlayer bot, BlockPos pos) {
        for (Batch batch : this.batches) {
            if (batch.dimension() == bot.level().dimension() && batch.pos().equals(pos) && batch.furnace(bot) != null
                && !batch.ready(bot)) {
                return batch.describe(bot);
            }
        }
        return null;
    }

    /** How long this one still takes, roughly; 0 when there is nothing to wait for, or no telling. */
    public int secondsLeft(AiPlayer bot, BlockPos pos) {
        for (Batch batch : this.batches) {
            AbstractFurnaceBlockEntity furnace = batch.pos().equals(pos) ? batch.furnace(bot) : null;
            if (furnace != null && !batch.ready(bot)) {
                return furnace.getItem(0).getCount() * SECONDS_EACH;
            }
        }
        return 0;
    }

    /** The food that is still cooking close by, in words; null when there is none. */
    public @Nullable String mealCooking(AiPlayer bot) {
        for (Batch batch : this.batches) {
            if ((batch.what().startsWith("cooked_") || batch.what().equals("baked_potato")) && batch.furnace(bot) != null
                && !batch.ready(bot) && batch.pos().closerToCenterThan(bot.position(), 48.0)) {
                return batch.describe(bot);
            }
        }
        return null;
    }

    /** The furnaces that have something other than this cooking. Putting more in would throw that out. */
    public Set<BlockPos> busyWithOther(AiPlayer bot, String what) {
        Set<BlockPos> busy = new HashSet<>();
        for (Batch batch : this.batches) {
            if (batch.dimension() == bot.level().dimension() && !batch.what().equals(what) && !batch.ready(bot)) {
                busy.add(batch.pos());
            }
        }
        return busy;
    }

    /** The nearest of these in this dimension within so many blocks. */
    public @Nullable Batch nearest(AiPlayer bot, double range, Predicate<Batch> wanted) {
        Batch best = null;
        for (Batch batch : this.batches) {
            if (batch.dimension() == bot.level().dimension() && batch.pos().closerToCenterThan(bot.position(), range)
                && (best == null || batch.pos().distSqr(bot.blockPosition()) < best.pos().distSqr(bot.blockPosition()))
                && wanted.test(batch)) {
                best = batch;
            }
        }
        return best;
    }

    /** Tells the operator once about each that is ready, or gone. */
    void tick(AiPlayer bot) {
        for (Batch batch : List.copyOf(this.batches)) {
            if (batch.gone(bot)) {
                this.forget(batch.pos());
                bot.agent.event("The furnace at " + batch.pos().toShortString() + " with your " + batch.what() + " is gone");
            } else if (batch.emptied(bot)) {
                this.forget(batch.pos()); // or every update would go on saying that it is all in there, ready
            } else if (!this.told.contains(batch) && batch.ready(bot)) {
                this.told.add(batch);
                bot.agent.event("Ready: " + batch.describe(bot) + ". You fetch it by yourself when you are near");
            }
        }
    }

    String describe(AiPlayer bot) {
        return String.join("; ", this.batches.stream().map(batch -> batch.describe(bot)).toList());
    }
}
