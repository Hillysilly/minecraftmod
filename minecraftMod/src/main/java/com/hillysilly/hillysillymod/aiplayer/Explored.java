package com.hillysilly.hillysillymod.aiplayer;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;

/**
 * The ground an AI player has seen so far, wherever it has been, to be drawn
 * from above ({@link #picture}). It looks about along random lines all the
 * time, and what they end on is kept. Belongs to the agent; server thread only.
 */
final class Explored {
    private static final int EVERY = 10;
    private static final int LOOKS = 120;
    /** Blocks to a cell of the map, and layers it tells apart, for caves above caves. */
    private static final int CELL = 2;
    private static final int LAYER = 16;
    private static final int KEPT = 400000;
    private static final int PIXELS = 4;
    private static final int CELLS = 112;
    private static final int GROUND = 1;
    private static final int LAVA = 2;
    private static final int WATER = 3;
    private static final int WALL = 4;

    private final Map<ResourceKey<Level>, Long2IntOpenHashMap> seen = new HashMap<>();

    void tick(AiPlayer bot) {
        if (bot.tickCount % EVERY != 0) {
            return;
        }
        View view = new View(bot);
        RandomSource random = bot.getRandom();
        for (int i = 0; i < LOOKS; i++) {
            // Mostly down and level: the ground is what matters.
            this.keep(bot.level().dimension(),
                view.trace(View.along(random.nextDouble() * 360.0, 20.0 - 80.0 * Math.pow(random.nextDouble(), 1.5))));
        }
    }

    /** What a line of sight ended on. */
    void keep(ResourceKey<Level> dimension, View.Hit hit) {
        Long2IntOpenHashMap here = this.seen.computeIfAbsent(dimension, key -> new Long2IntOpenHashMap());
        if (hit.pos() == null || here.size() > KEPT) {
            return;
        }
        int kind = hit.lava() ? LAVA : hit.water() ? WATER : hit.side() == Direction.UP ? GROUND : WALL;
        long key = key(Math.floorDiv(hit.pos().getX(), CELL), Math.floorDiv(hit.pos().getZ(), CELL),
            Math.floorDiv(hit.pos().getY(), LAYER));
        if (kind != WALL || !here.containsKey(key)) {
            here.put(key, kind << 16 | hit.pos().getY() + 1024);
        }
    }

    private static long key(int x, int z, int layer) {
        return (x & 0xFFFFFFL) << 32 | (z & 0xFFFFFFL) << 8 | layer & 0xFFL;
    }

    /** What a map is to be read by. */
    static String legend(int zoom) {
        return "The ground you have seen so far, from above, north up, " + CELLS * CELL * zoom + " blocks across, a grid line every "
            + 32 * zoom + ". Green: level with you; yellow to white: higher; purple: lower; grey: wall or rock; orange: lava; blue: "
            + "water; black: not seen yet.";
    }

    /** North up, itself in the middle; of ground above ground, whichever is nearest to its own height. */
    BufferedImage picture(AiPlayer bot, int zoom) {
        BufferedImage image = new BufferedImage(CELLS * PIXELS, CELLS * PIXELS, BufferedImage.TYPE_INT_RGB);
        Long2IntOpenHashMap here = this.seen.getOrDefault(bot.level().dimension(), new Long2IntOpenHashMap());
        int left = Math.floorDiv(bot.getBlockX(), CELL) - CELLS * zoom / 2;
        int top = Math.floorDiv(bot.getBlockZ(), CELL) - CELLS * zoom / 2;
        int feet = bot.getBlockY();
        int lowest = Math.floorDiv(bot.level().getMinY(), LAYER);
        int highest = Math.floorDiv(bot.level().getMaxY(), LAYER);
        for (int i = 0; i < CELLS; i++) {
            for (int j = 0; j < CELLS; j++) {
                int best = 0;
                for (int part = 0; part < zoom * zoom; part++) {
                    for (int layer = lowest; layer <= highest; layer++) {
                        int found = here.get(key(left + i * zoom + part % zoom, top + j * zoom + part / zoom, layer));
                        if (found != 0 && (best == 0 || off(found, feet) < off(best, feet))) {
                            best = found;
                        }
                    }
                }
                int rgb = best == 0 ? 0 : color(best >> 16, (best & 0xFFFF) - 1024 + 1 - feet).getRGB();
                for (int px = 0; px < PIXELS; px++) {
                    for (int py = 0; py < PIXELS; py++) {
                        image.setRGB(i * PIXELS + px, j * PIXELS + py, rgb);
                    }
                }
            }
        }
        this.label(bot, image, left * CELL, top * CELL, zoom);
        return image;
    }

    /** Walls count as further off than ground, so that ground wins. */
    private static int off(int found, int feet) {
        return Math.abs((found & 0xFFFF) - 1024 - feet) + (found >> 16 == WALL ? 40 : 0);
    }

    private static Color color(int kind, int higher) {
        return switch (kind) {
            case LAVA -> new Color(255, 120, 0);
            case WATER -> new Color(40, 90, 255);
            case WALL -> new Color(95, 95, 95);
            default -> higher > 3 ? new Color(230, 225, Math.max(60, 170 - higher * 3))
                : higher < -3 ? new Color(Math.min(150, 90 - higher * 2), 50, 160) : new Color(60, 190, 70);
        };
    }

    private void label(AiPlayer bot, BufferedImage image, int x0, int z0, int zoom) {
        Graphics2D pen = View.pen(image);
        int across = CELLS * CELL * zoom;
        int grid = 32 * zoom;
        double scale = (double) PIXELS / (CELL * zoom);
        for (int x = Math.floorDiv(x0 + grid - 1, grid) * grid; x < x0 + across; x += grid) {
            pen.setColor(new Color(255, 255, 255, 45));
            pen.drawLine((int) ((x - x0) * scale), 0, (int) ((x - x0) * scale), image.getHeight());
            if (Math.floorMod(x, 2 * grid) == 0) {
                View.write(pen, "x " + x, (int) ((x - x0) * scale) + 2, 12, 11, Color.WHITE);
            }
        }
        for (int z = Math.floorDiv(z0 + grid - 1, grid) * grid; z < z0 + across; z += grid) {
            pen.setColor(new Color(255, 255, 255, 45));
            pen.drawLine(0, (int) ((z - z0) * scale), image.getWidth(), (int) ((z - z0) * scale));
            if (Math.floorMod(z, 2 * grid) == 0) {
                View.write(pen, "z " + z, 2, (int) ((z - z0) * scale) - 2, 11, Color.WHITE);
            }
        }
        for (Sight.Place place : bot.agent().sight().places(bot)) {
            BlockPos middle = place.box().getCenter();
            int px = (int) ((middle.getX() - x0) * scale);
            int py = (int) ((middle.getZ() - z0) * scale);
            if (px >= 0 && py >= 0 && px < image.getWidth() && py < image.getHeight()) {
                View.write(pen, place.name(), px, py, 12, Color.CYAN);
            }
        }
        int me = image.getWidth() / 2;
        pen.setColor(Color.RED);
        pen.fillOval(me - 5, me - 5, 10, 10);
        View.write(pen, "YOU", me + 7, me + 4, 12, Color.WHITE);
        pen.dispose();
    }
}
