package com.hillysilly.hillysillymod.aiplayer.path;

import net.minecraft.core.BlockPos;

import java.util.List;

/** One move of a path, from one block its feet are in to the next. */
public record Step(Move move, BlockPos from, BlockPos to) {
    public enum Move {
        /** One block along, on the level (or half a step up or down). */
        WALK,
        /** One block along both ways at once, between open corners. */
        DIAGONAL,
        /** One along and one up, with a jump. */
        ASCEND,
        /** One along and then down, up to three blocks, or further into water. */
        FALL,
        /** One along over nothing, placing the floor first. */
        BRIDGE,
        /** Straight up: jump, and place a block underneath. */
        PILLAR,
        /** Straight down, by mining the floor. */
        DIG_DOWN,
        /** Through water, along or up. */
        SWIM
    }

    /** What has to be out of the way before this move, in the order to clear it. */
    public List<BlockPos> clearance() {
        return switch (this.move) {
            case WALK, BRIDGE, SWIM -> List.of(this.to.above(), this.to);
            case DIAGONAL -> List.of();
            case ASCEND -> List.of(this.from.above(2), this.to.above(), this.to);
            case FALL -> {
                BlockPos beside = new BlockPos(this.to.getX(), this.from.getY(), this.to.getZ());
                yield List.of(beside.above(), beside);
            }
            case PILLAR -> List.of(this.from.above(2));
            case DIG_DOWN -> List.of(this.from.below());
        };
    }

    /** Whether the next move simply carries on the same way, so there is no need to slow down. */
    boolean flowsInto(Step next) {
        return (this.move == Move.WALK || this.move == Move.DIAGONAL)
            && (next.move == Move.WALK || next.move == Move.DIAGONAL)
            && this.to.getX() - this.from.getX() == next.to.getX() - next.from.getX()
            && this.to.getZ() - this.from.getZ() == next.to.getZ() - next.from.getZ();
    }
}
