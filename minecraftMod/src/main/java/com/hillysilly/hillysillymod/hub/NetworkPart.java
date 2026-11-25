package com.hillysilly.hillysillymod.hub;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;

/**
 * A block that is part of a network's structure: the controller, and the
 * devices that work off it (the drone hub, the suit station).
 *
 * <p>Devices are not linked to a network by anything stored. They are
 * connected by touching: a device belongs to the network of whichever
 * controller it reaches through a chain of network blocks, face to face. That
 * is found when it is used ({@link #findNetwork}), so nothing has to be kept
 * in step as blocks are placed and broken. It is also where this grows: a
 * cable, or a multiblock's casing, is one more {@code NetworkPart}, and the
 * search walks through it.
 */
public interface NetworkPart {
    /** How many network blocks the search will walk before giving up. */
    int MAX_REACH = 256;

    /**
     * The network the part at {@code start} is connected to: the first
     * controller found by walking through touching network blocks, in loaded
     * chunks only. Null when none is reached. A connected group should hold
     * one network's controllers; if it holds more, the nearest wins.
     */
    static @Nullable UUID findNetwork(ServerLevel level, BlockPos start) {
        Set<BlockPos> seen = new HashSet<>();
        Queue<BlockPos> queue = new ArrayDeque<>();
        queue.add(start);
        seen.add(start);
        while (!queue.isEmpty() && seen.size() <= MAX_REACH) {
            BlockPos pos = queue.poll();
            if (level.getBlockEntity(pos) instanceof HubBlockEntity controller && controller.network() != null) {
                return controller.network();
            }
            for (Direction side : Direction.values()) {
                BlockPos next = pos.relative(side);
                if (!seen.contains(next) && level.isLoaded(next)
                    && level.getBlockState(next).getBlock() instanceof NetworkPart) {
                    seen.add(next);
                    queue.add(next);
                }
            }
        }
        return null;
    }
}
