package com.hillysilly.hillysillymod.aiplayer.task;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * Shapes to mine, as lists of blocks. An ordered shape is mined in the order
 * given (a tunnel is dug from its mouth); one that isn't goes top layer first,
 * nearest first.
 */
public record Pattern(String name, List<BlockPos> blocks, boolean ordered) {
    public static final int MAX_BLOCKS = 4096;

    private static Pattern of(String name, Collection<BlockPos> blocks, boolean ordered) {
        if (blocks.isEmpty()) {
            throw new BadStep("that " + name + " has no blocks in it");
        }
        if (blocks.size() > MAX_BLOCKS) {
            throw new BadStep("that " + name + " is " + blocks.size() + " blocks; the most at once is " + MAX_BLOCKS);
        }
        return new Pattern(name, List.copyOf(blocks), ordered);
    }

    /** Whether this is a way through rock, with walls worth looking at. */
    boolean tunnels() {
        return this.ordered && !this.name.equals("pattern")
;
    }

    /** Everything between two corners. */

    static Pattern box(BlockPos a, BlockPos b) {
        long size = (Math.abs(a.getX() - b.getX()) + 1L) * (Math.abs(a.getY() - b.getY()) + 1L)
            * (Math.abs(a.getZ() - b.getZ()) + 1L);
        if (size > MAX_BLOCKS) {
            throw new BadStep("that box is " + size + " blocks; the most at once is " + MAX_BLOCKS);
        }
        List<BlockPos> blocks = new ArrayList<>();
        BlockPos.betweenClosed(a, b).forEach(pos -> blocks.add(pos.immutable()));
        blocks.sort(Comparator.comparingInt((BlockPos pos) -> -pos.getY()));
        return of("box", blocks, false);
    }

    /** Straight ahead from these feet: {@code width} across, centred, and {@code height} up from the feet. */
    static Pattern tunnel(BlockPos feet, Direction ahead, int length, int width, int height) {
        LinkedHashSet<BlockPos> blocks = new LinkedHashSet<>();
        tunnel(blocks, feet, ahead, length, width, height);
        return of("tunnel", blocks, true);
    }

    private static void tunnel(LinkedHashSet<BlockPos> blocks, BlockPos feet, Direction ahead, int length, int width,
                               int height) {
        Direction side = ahead.getClockWise();
        for (int along = 1; along <= length && blocks.size() <= MAX_BLOCKS; along++) {
            for (int across = 0; across < width; across++) {
                // 0, 1, -1, 2, -2: the middle first, so there is somewhere to stand.
                int offset = (across + 1) / 2 * (across % 2 == 1 ? 1 : -1);
                for (int up = height - 1; up >= 0; up--) {
                    blocks.add(feet.relative(ahead, along).relative(side, offset).above(up));
                }
            }
        }
    }

    /** Stairs down (or up) from these feet until they are at {@code toY}. */
    static Pattern stairs(BlockPos feet, Direction ahead, int toY) {
        List<BlockPos> blocks = new ArrayList<>();
        int drop = Integer.signum(toY - feet.getY());
        int steps = Math.abs(toY - feet.getY());
        for (int i = 1; i <= steps; i++) {
            BlockPos next = feet.relative(ahead, i).above(drop * i);
            // Going up, the jump needs room over the step it leaves; going down, over the one it lands on.
            if (drop > 0) {
                blocks.add(feet.relative(ahead, i - 1).above(i - 1 + 2));
            } else {
                blocks.add(next.above(2));
            }
            blocks.add(next.above());
            blocks.add(next);
        }
        return of("staircase", blocks, true);
    }

    /** Branch mining: a tunnel two high with side branches off it, both ways, every few blocks. */
    static Pattern strip(BlockPos feet, Direction ahead, int length, int branch, int spacing) {
        LinkedHashSet<BlockPos> blocks = new LinkedHashSet<>();
        for (int along = 1; along <= length && blocks.size() <= MAX_BLOCKS; along++) {
            tunnel(blocks, feet.relative(ahead, along - 1), ahead, 1, 1, 2);
            if (along % spacing == 0) {
                BlockPos junction = feet.relative(ahead, along);
                tunnel(blocks, junction, ahead.getClockWise(), branch, 1, 2);
                tunnel(blocks, junction, ahead.getCounterClockWise(), branch, 1, 2);
            }
        }
        return of("strip mine", blocks, true);
    }

    /** Any shape at all, block by block, in the order given. */
    static Pattern list(List<BlockPos> blocks) {
        return of("pattern", new LinkedHashSet<>(blocks), true);
    }
}
