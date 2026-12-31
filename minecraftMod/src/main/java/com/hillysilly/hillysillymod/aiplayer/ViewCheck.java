package com.hillysilly.hillysillymod.aiplayer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Writes down what an AI player sees, told and drawn, next to how far it
 * could really walk each way: for finding out which of the two serves Claude
 * better ({@code /aiplayer view}).
 */
final class ViewCheck {
    private static final int REACH = 100;
    private static final int FALL = 3;

    private ViewCheck() {
    }

    static byte[] png(BufferedImage image) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            ImageIO.write(image, "png", out);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }

    static String save(AiPlayer bot, Path folder) throws IOException {
        Files.createDirectories(folder);
        String name = bot.getGameProfile().name();
        long start = System.nanoTime();
        BufferedImage strip = new View(bot).picture();
        long drawn = System.nanoTime();
        String told = new View(bot).describe();
        long said = System.nanoTime();
        Files.write(folder.resolve(name + "-view.png"), png(strip));
        Files.write(folder.resolve(name + "-map.png"), png(bot.agent().explored().picture(bot, 1)));
        Files.write(folder.resolve(name + "-wide.png"), png(bot.agent().explored().picture(bot, AiAgent.MAP_ZOOM)));
        Files.writeString(folder.resolve(name + "-lines.txt"), told + "\n");
        Files.writeString(folder.resolve(name + "-reach.txt"), reach(bot) + "\n");
        try {
            Files.writeString(folder.resolve(name + "-update.txt"), WorldUpdate.of(bot));
        } catch (RuntimeException e) {
            StringWriter trace = new StringWriter();
            e.printStackTrace(new PrintWriter(trace));
            Files.writeString(folder.resolve(name + "-error.txt"), trace.toString());
        }
        return String.format(Locale.ROOT, "%s: drawn in %.1f ms, told in %.1f ms", name, (drawn - start) / 1.0E6, (said - drawn) / 1.0E6);
    }

    /** How far off it can get on foot in each direction, without digging or bridging: one step up, three down. */
    private static String reach(AiPlayer bot) {
        ServerLevel level = bot.level();
        BlockPos from = bot.blockPosition();
        double[] far = new double[8];
        Set<BlockPos> been = new HashSet<>(Set.of(from));
        Deque<BlockPos> next = new ArrayDeque<>(been);
        while (!next.isEmpty() && been.size() < 300000) {
            BlockPos pos = next.removeFirst();
            double x = pos.getX() - from.getX();
            double z = pos.getZ() - from.getZ();
            double off = Math.sqrt(x * x + z * z);
            if (off > REACH) {
                continue;
            }
            int point = Math.floorMod(Math.round(Math.toDegrees(Math.atan2(x, -z)) / 45.0), 8);
            far[point] = Math.max(far[point], off);
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos to = pos.relative(side);
                if (free(level, pos.above(2)) && stands(level, to.above())) {
                    to = to.above();
                } else {
                    for (int down = 0; down < FALL && free(level, to) && free(level, to.above()) && !stands(level, to); down++) {
                        to = to.below();
                    }
                    if (!stands(level, to)) {
                        continue;
                    }
                }
                if (been.add(to)) {
                    next.add(to);
                }
            }
        }
        StringBuilder out = new StringBuilder();
        for (int point = 0; point < 8; point++) {
            out.append(View.COMPASS[point]).append(' ').append(Math.round(far[point])).append(point < 7 ? " " : "");
        }
        return out.toString();
    }

    private static boolean free(ServerLevel level, BlockPos pos) {
        return level.isLoaded(pos) && level.getFluidState(pos).isEmpty()
            && level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }

    private static boolean stands(ServerLevel level, BlockPos pos) {
        return free(level, pos) && free(level, pos.above()) && !level.getFluidState(pos.below()).is(FluidTags.LAVA)
            && !level.getBlockState(pos.below()).getCollisionShape(level, pos.below()).isEmpty();
    }
}
