package com.hillysilly.hillysillymod.aiplayer.path;

import com.hillysilly.hillysillymod.aiplayer.path.Terrain.Cell;
import com.hillysilly.hillysillymod.aiplayer.path.Terrain.Kind;
import it.unimi.dsi.fastutil.longs.Long2BooleanOpenHashMap;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

/**
 * Where a slip, or a push, would be the end of it: beside a drop into lava,
 * into the void, or too deep to live through.
 */
public final class Footing {
    /** Deeper than this counts as no bottom at all. */
    private static final int DEEP = 40;

    private final Terrain terrain;
    private final Long2BooleanOpenHashMap known = new Long2BooleanOpenHashMap();

    public Footing(Terrain terrain) {
        this.terrain = terrain;
    }

    /** Whether something let go of here would die. */
    public boolean deadly(int x, int y, int z) {
        int bottom = y;
        boolean deadly = true;
        for (; y - bottom < DEEP; bottom--) {
            long key = BlockPos.asLong(x, bottom, z);
            if (this.known.containsKey(key)) {
                deadly = this.known.get(key);
                break;
            }
            Cell cell = this.terrain.at(x, bottom, z);
            if (cell.kind() == Kind.UNKNOWN && bottom == y) {
                deadly = false; // not loaded; below the world is another matter
                break;
            }
            if (cell.floor()
 || cell.kind() == Kind.WATER || cell.kind() == Kind.DANGER) {
                deadly = cell.kind() == Kind.DANGER;
                break;
            }
        }
        this.known.put(BlockPos.asLong(x, y, z), deadly);
        return deadly;
    }

    /** Whether there is such a drop within this many blocks to any side. */
    public boolean atEdge(int x, int y, int z, int within) {
        for (int dx = -within; dx <= within; dx++) {
            for (int dz = -within; dz <= within; dz++) {
                if (this.deadly(x + dx, y, z + dz)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** The nearest place to stand well away from any such drop, rather away from this than toward it. */
    public @Nullable BlockPos firmGround(BlockPos from, BlockPos awayFrom, int range, int within) {
        BlockPos best = null;
        double least = Double.POSITIVE_INFINITY;
        for (BlockPos pos : BlockPos.betweenClosed(from.offset(-range, -3, -range), from.offset(range, 3, range))) {
            double cost = Math.sqrt(pos.distSqr(from)) - 0.5 * Math.sqrt(pos.distSqr(awayFrom));
            if (cost < least && this.terrain.at(pos.getX(), pos.getY() - 1, pos.getZ()).floor()
                && this.terrain.at(pos.getX(), pos.getY(), pos.getZ()).kind() == Kind.OPEN
                && this.terrain.at(pos.getX(), pos.getY() + 1, pos.getZ()).kind() == Kind.OPEN
                && !this.atEdge(pos.getX(), pos.getY(), pos.getZ(), within)) {
                least = cost;
                best = pos.immutable();
            }
        }
        return best;
    }
}
