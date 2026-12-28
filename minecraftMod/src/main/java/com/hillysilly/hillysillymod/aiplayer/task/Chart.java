package com.hillysilly.hillysillymod.aiplayer.task;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * The way for something bigger than a player: a boat over water, a horse over
 * land. Looks no further than the loaded world, and so leads to wherever comes
 * nearest to the goal in there; from there one looks again.
 */
final class Chart {
    /** Where one can go from here in one step. Null for a step that can't be made. */
    interface Steps {
        BlockPos step(BlockPos from, int dx, int dz);
    }

    private record Node(BlockPos pos, double cost, double total) {
    }

    private Chart() {
    }

    private static double away(BlockPos pos, int x, int z) {
        return Math.hypot(pos.getX() - x, pos.getZ() - z);
    }

    /** From the start to the goal, or to the nearest it can get; the start included. */
    static List<BlockPos> way(BlockPos start, int x, int z, int most, Steps steps) {
        Map<BlockPos, Double> costs = new HashMap<>();
        Map<BlockPos, BlockPos> came = new HashMap<>();
        PriorityQueue<Node> open = new PriorityQueue<>((a, b) -> Double.compare(a.total(), b.total()));
        open.add(new Node(start, 0.0, away(start, x, z)));
        costs.put(start, 0.0);
        BlockPos best = start;
        for (int seen = 0; !open.isEmpty() && seen < most; seen++) {
            Node now = open.poll();
            if (now.cost() > costs.get(now.pos())) {
                continue;
            }
            if (away(now.pos(), x, z) < away(best, x, z)) {
                best = now.pos();
                if (away(best, x, z) < 1.5) {
                    break;
                }
            }
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    BlockPos next = dx == 0 && dz == 0 ? null : steps.step(now.pos(), dx, dz);
                    if (next == null) {
                        continue;
                    }
                    double cost = now.cost() + Math.hypot(dx, dz) + 0.5 * Math.abs(next.getY() - now.pos().getY());
                    if (cost < costs.getOrDefault(next, Double.MAX_VALUE)) {
                        costs.put(next, cost);
                        came.put(next, now.pos());
                        open.add(new Node(next, cost, cost + away(next, x, z)));
                    }
                }
            }
        }
        List<BlockPos> way = new ArrayList<>();
        for (BlockPos at = best; at != null; at = came.get(at)) {
            way.add(at);
        }
        Collections.reverse(way);
        return way;
    }

    private static boolean open(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.getCollisionShape(level, pos).isEmpty() && state.getFluidState().isEmpty();
    }

    /** Whether a boat floats here: water with room above, and nothing solid it would scrape along. */
    static boolean floats(ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos) || !level.getFluidState(pos).isSource()
            || !level.getFluidState(pos).is(net.minecraft.tags.FluidTags.WATER)) {
            return false;
        }
        for (BlockPos by : BlockPos.betweenClosed(pos.offset(-1, 0, -1), pos.offset(1, 1, 1))) {
            if (!level.isLoaded(by) || !level.getBlockState(by).getCollisionShape(level, by).isEmpty()
                && !level.getBlockState(by).is(net.minecraft.world.level.block.Blocks.LILY_PAD)) {
                return false;
            }
        }
        return level.getFluidState(pos.above()).isEmpty();
    }

    static Steps boat(ServerLevel level) {
        return (from, dx, dz) -> {
            BlockPos to = from.offset(dx, 0, dz);
            return floats(level, to) ? to : null;
        };
    }

    /** Whether a horse has room to stand here, on something that holds it. */
    static boolean stands(ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos)) {
            return false;
        }
        BlockState floor = level.getBlockState(pos.below());
        if (floor.getCollisionShape(level, pos.below()).isEmpty()
            || com.hillysilly.hillysillymod.aiplayer.path.Terrain.touchesLava(level, pos.below())) {
            return false;
        }
        for (int up = 0; up < 3; up++) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    // At its feet the ground may rise by a step beside it; higher up nothing may be in the way.
                    if ((up > 0 || dx == 0 && dz == 0) && !open(level, pos.offset(dx, up, dz))) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    static Steps horse(ServerLevel level) {
        return (from, dx, dz) -> {
            for (int dy : new int[] {0, 1, -1, -2, -3}) {
                BlockPos to = from.offset(dx, dy, dz);
                if (stands(level, to)) {
                    return to;
                }
            }
            return null;
        };
    }

    /** How far along the way one can head for in a straight line, keeping to places that will do. */
    static BlockPos ahead(List<BlockPos> way, BlockPos at, int far, Steps steps) {
        int near = 0;
        for (int i = 1; i < way.size(); i++) {
            if (way.get(i).distSqr(at) < way.get(near).distSqr(at)) {
                near = i;
            }
        }
        BlockPos aim = way.get(Math.min(near + 1, way.size() - 1));
        for (int i = near + 2; i < Math.min(near + far, way.size()); i++) {
            if (!straight(way.get(near), way.get(i), steps)) {
                break;
            }
            aim = way.get(i);
        }
        return aim;
    }

    private static boolean straight(BlockPos from, BlockPos to, Steps steps) {
        BlockPos at = from;
        while (at.getX() != to.getX() || at.getZ() != to.getZ()) {
            at = steps.step(at, Integer.signum(to.getX() - at.getX()), Integer.signum(to.getZ() - at.getZ()));
            if (at == null) {
                return false;
            }
        }
        return true;
    }
}
