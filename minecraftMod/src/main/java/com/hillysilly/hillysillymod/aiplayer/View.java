package com.hillysilly.hillysillymod.aiplayer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The lie of the land all round an AI player, taken in along lines from its
 * eyes, so that nothing behind a wall gets in. Told as a line for each
 * direction ({@link #describe}), or drawn as a strip of the whole horizon
 * ({@link #picture}), since the server has no screen to take a picture of.
 */
final class View {
    static final String[] COMPASS = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
    /** As far as it sees; the fog of the Nether ends it sooner. */
    private static final double RANGE = 128.0;
    private static final double RANGE_NETHER = 96.0;
    private static final double UP = 40.0;
    private static final double DOWN = -60.0;
    /** The left edge of the strip, so that north has a stretch to itself like the rest. */
    private static final double LEFT = -22.5;
    private static final int PIXELS = 4;
    private static final int WIDE = 280;
    private static final int HIGH = 70;
    /** For the lines a coarser look will do. */
    private static final int WIDE_TOLD = 72;
    private static final int HIGH_TOLD = 34;
    /** Steeper than this from its feet, going down hurts. */
    private static final int DROP = 4;

    /** What one line of sight ended on; no state for open sky or fog. */
    record Hit(double distance, @Nullable BlockPos pos, @Nullable BlockState state, @Nullable Direction side) {
        boolean lava() {
            return this.state != null && this.state.getFluidState().is(FluidTags.LAVA);
        }

        boolean water() {
            return this.state != null && this.state.getFluidState().is(FluidTags.WATER);
        }
    }

    private final AiPlayer bot;
    private final ServerLevel level;
    private final Vec3 eyes;
    private final double range;
    private @Nullable LevelChunk chunk;

    View(AiPlayer bot) {
        this.bot = bot;
        this.level = bot.level();
        this.eyes = bot.getEyePosition();
        this.range = this.level.dimension() == Level.NETHER ? RANGE_NETHER : RANGE;
    }

    // ---- looking -----------------------------------------------------------------

    static Vec3 along(double bearing, double pitch) {
        double yaw = Math.toRadians(bearing);
        double tilt = Math.toRadians(pitch);
        return new Vec3(Math.sin(yaw) * Math.cos(tilt), Math.sin(tilt), -Math.cos(yaw) * Math.cos(tilt));
    }

    private @Nullable BlockState at(int x, int y, int z) {
        if (this.chunk == null || this.chunk.getPos().x() != x >> 4 || this.chunk.getPos().z() != z >> 4) {
            this.chunk = this.level.getChunkSource().getChunkNow(x >> 4, z >> 4);
        }
        return this.chunk == null ? null : this.chunk.getBlockState(new BlockPos(x, y, z));
    }

    /** As {@link #trace}, and what it sees goes onto its map. */
    private Hit look(Vec3 way) {
        Hit hit = this.trace(way);
        this.bot.agent().explored().keep(this.level.dimension(), hit);
        return hit;
    }

    /** From block to block until something is in the way. */
    Hit trace(Vec3 way) {
        int x = (int) Math.floor(this.eyes.x);
        int y = (int) Math.floor(this.eyes.y);
        int z = (int) Math.floor(this.eyes.z);
        int stepX = way.x > 0 ? 1 : -1;
        int stepY = way.y > 0 ? 1 : -1;
        int stepZ = way.z > 0 ? 1 : -1;
        double perX = Math.abs(1.0 / way.x);
        double perY = Math.abs(1.0 / way.y);
        double perZ = Math.abs(1.0 / way.z);
        double nextX = (stepX > 0 ? x + 1 - this.eyes.x : this.eyes.x - x) * perX;
        double nextY = (stepY > 0 ? y + 1 - this.eyes.y : this.eyes.y - y) * perY;
        double nextZ = (stepZ > 0 ? z + 1 - this.eyes.z : this.eyes.z - z) * perZ;
        while (true) {
            double distance;
            Direction side;
            if (nextX < nextY && nextX < nextZ) {
                distance = nextX;
                nextX += perX;
                x += stepX;
                side = stepX > 0 ? Direction.WEST : Direction.EAST;
            } else if (nextY < nextZ) {
                distance = nextY;
                nextY += perY;
                y += stepY;
                side = stepY > 0 ? Direction.DOWN : Direction.UP;
            } else {
                distance = nextZ;
                nextZ += perZ;
                z += stepZ;
                side = stepZ > 0 ? Direction.NORTH : Direction.SOUTH;
            }
            if (distance > this.range || y < this.level.getMinY() || y > this.level.getMaxY()) {
                return new Hit(Math.min(distance, this.range), null, null, null);
            }
            BlockState state = this.at(x, y, z);
            if (state == null) {
                return new Hit(distance, null, null, null);
            }
            if (state.isAir() || state.getFluidState().isEmpty()
                && state.getCollisionShape(this.level, BlockPos.ZERO).isEmpty()) {
                continue;
            }
            return new Hit(distance, new BlockPos(x, y, z), state, side);
        }
    }

    // ---- told ----------------------------------------------------------------------

    /** Direction by direction: how far it is open, how the ground goes, and what lies in the way. */
    String describe() {
        List<String> lines = new ArrayList<>();
        int each = WIDE_TOLD / 8;
        for (int point = 0; point < 8; point++) {
            List<Hit> level = new ArrayList<>();
            List<double[]> ground = new ArrayList<>(); // how far off, how much higher than its feet
            double lava = Double.MAX_VALUE;
            double water = Double.MAX_VALUE;
            int lavas = 0;
            int floors = 0;
            for (int i = 0; i < each; i++) {
                double bearing = point * 45.0 - 22.5 + (i + 0.5) * 45.0 / each;
                for (int j = 0; j < HIGH_TOLD; j++) {
                    double pitch = UP + (DOWN - UP) * (j + 0.5) / HIGH_TOLD;
                    Hit hit = this.look(along(bearing, pitch));
                    if (Math.abs(pitch) < 8.0) {
                        level.add(hit);
                    }
                    if (hit.side != Direction.UP || pitch >= 0.0) {
                        continue;
                    }
                    double off = hit.distance * Math.cos(Math.toRadians(pitch));
                    floors++;
                    if (hit.lava()) {
                        lava = Math.min(lava, off);
                        lavas++;
                    } else if (hit.water()) {
                        water = Math.min(water, off);
                    } else {
                        ground.add(new double[] {off, hit.pos.getY() + 1 - this.bot.getBlockY()});
                    }
                }
            }
            lines.add(COMPASS[point] + " " + this.direction(level, ground, lava, water, floors == 0 ? 0.0 : (double) lavas / floors));
        }
        Hit above = this.look(new Vec3(1.0E-9, 1.0, 1.0E-9));
        return String.join("; ", lines) + "; above " + (above.state == null ? "nothing" : "a ceiling "
            + Math.round(above.distance - 0.2) + " up");
    }

    private String direction(List<Hit> level, List<double[]> ground, double lava, double water, double lavaShare) {
        double[] far = level.stream().mapToDouble(Hit::distance).sorted().toArray();
        double middle = far[far.length / 2];
        double furthest = far[(int) (far.length * 0.9)];
        StringBuilder out = new StringBuilder();
        if (furthest < 6.0) {
            return "shut by " + this.commonest(level) + " at " + Math.max(1, Math.round(middle));
        }
        out.append(middle < 6.0 ? "mostly shut, a gap open to " : "open to ").append(Math.round(middle < 6.0 ? furthest : middle));
        if (middle >= 6.0 && furthest > middle * 1.5 + 4.0) {
            out.append(", in places ").append(Math.round(furthest));
        }
        ground.sort((a, b) -> Double.compare(a[0], b[0]));
        double drop = Double.MAX_VALUE;
        double deep = 0.0;
        for (double[] spot : ground) {
            if (spot[1] <= -DROP) {
                drop = Math.min(drop, spot[0]);
                deep = Math.min(deep, spot[1]);
            }
        }
        if (drop < Double.MAX_VALUE) {
            out.append(", ground falls away ").append(Math.round(-deep)).append(" from ").append(Math.round(drop)).append(" on");
        } else {
            double[] distant = ground.stream().filter(spot -> spot[0] > 8.0).mapToDouble(spot -> spot[1]).sorted().toArray();
            if (distant.length > 0) {
                double rise = distant[distant.length / 2];
                out.append(rise >= 4.0 ? ", ground rises " + Math.round(rise) : ", ground level");
            }
        }
        if (lava < Double.MAX_VALUE) {
            out.append(lavaShare > 0.4 ? ", mostly LAVA from " : ", some lava from ").append(Math.round(lava));
        }
        if (water < Double.MAX_VALUE) {
            out.append(", water from ").append(Math.round(water));
        }
        return out.toString();
    }

    private String commonest(List<Hit> hits) {
        Map<String, Integer> counts = new HashMap<>();
        hits.stream().filter(hit -> hit.state != null).forEach(hit -> counts.merge(
            BuiltInRegistries.BLOCK.getKey(hit.state.getBlock()).getPath(), 1, Integer::sum));
        return counts.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse("something");
    }

    // ---- drawn -----------------------------------------------------------------------

    /** The whole horizon in one strip, north on the left, then east, south and west. */
    BufferedImage picture() {
        BufferedImage image = new BufferedImage(WIDE * PIXELS, HIGH * PIXELS, BufferedImage.TYPE_INT_RGB);
        List<LivingEntity> creatures = this.level.getEntitiesOfClass(LivingEntity.class, this.bot.getBoundingBox().inflate(64.0),
            entity -> entity != this.bot && entity.isAlive() && !entity.isSpectator() && this.bot.hasLineOfSight(entity));
        Color fog = this.level.dimension() == Level.NETHER ? new Color(70, 20, 20) : this.level.dimension() == Level.END
            ? new Color(25, 20, 35) : new Color(150, 190, 255);
        Map<LivingEntity, int[]> marks = new HashMap<>();
        for (int i = 0; i < WIDE; i++) {
            for (int j = 0; j < HIGH; j++) {
                Vec3 way = along(LEFT + (i + 0.5) * 360.0 / WIDE, UP + (DOWN - UP) * (j + 0.5) / HIGH);
                Hit hit = this.look(way);
                Color color = this.color(hit, fog);
                double nearest = hit.distance;
                for (LivingEntity creature : creatures) {
                    AABB box = creature.getBoundingBox();
                    Optional<Vec3> on = box.clip(this.eyes, this.eyes.add(way.scale(nearest)));
                    if (on.isPresent()) {
                        nearest = on.get().distanceTo(this.eyes);
                        color = creature instanceof Mob mob && mob.getTarget() == this.bot ? Color.RED
                            : creature instanceof Enemy ? Color.MAGENTA : Color.WHITE;
                        marks.putIfAbsent(creature, new int[] {i, j});
                    }
                }
                for (int px = 0; px < PIXELS; px++) {
                    for (int py = 0; py < PIXELS; py++) {
                        image.setRGB(i * PIXELS + px, j * PIXELS + py, color.getRGB());
                    }
                }
            }
        }
        Graphics2D pen = pen(image);
        int across = WIDE * PIXELS / 8;
        for (int point = 0; point < 8; point++) {
            write(pen, COMPASS[point], point * across + across / 2 - 8, 18, 18, Color.YELLOW);
            double[] ahead = new double[9];
            for (int i = 0; i < ahead.length; i++) {
                ahead[i] = this.look(along(point * 45.0 + (i - 4) * 4.0, 0.0)).distance;
            }
            Arrays.sort(ahead);
            write(pen, Math.round(ahead[4]) + " m", point * across + across / 2 - 14, horizon() - 4, 13, Color.YELLOW);
            pen.setColor(new Color(255, 255, 0, 90));
            pen.drawLine(point * across, 0, point * across, HIGH * PIXELS);
        }
        pen.setColor(new Color(255, 255, 255, 110));
        pen.drawLine(0, horizon(), WIDE * PIXELS, horizon());
        marks.forEach((creature, at) -> write(pen, BuiltInRegistries.ENTITY_TYPE.getKey(creature.getType()).getPath(),
            at[0] * PIXELS, at[1] * PIXELS - 3, 11, Color.WHITE));
        pen.dispose();
        return image;
    }

    private static int horizon() {
        return (int) (UP / (UP - DOWN) * HIGH * PIXELS);
    }

    static Graphics2D pen(BufferedImage image) {
        Graphics2D pen = image.createGraphics();
        pen.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        return pen;
    }

    static void write(Graphics2D pen, String text, int x, int y, int size, Color color) {
        pen.setFont(new Font(Font.SANS_SERIF, Font.BOLD, size));
        pen.setColor(Color.BLACK);
        pen.drawString(text, x + 1, y + 1);
        pen.drawString(text, x - 1, y - 1);
        pen.setColor(color);
        pen.drawString(text, x, y);
    }

    private Color color(Hit hit, Color fog) {
        if (hit.state == null) {
            return fog;
        }
        if (hit.lava()) {
            return new Color(255, 140, 0); // it glows, near or far
        }
        MapColor map = hit.state.getMapColor(this.level, hit.pos);
        int rgb = map == MapColor.NONE ? 0xC0C0C0 : map.col;
        double light = switch (hit.side) {
            case UP -> 1.0;
            case NORTH, SOUTH -> 0.75;
            case EAST, WEST -> 0.6;
            default -> 0.45;
        };
        // Every other block a shade darker, which shows how big things are.
        light *= (hit.pos.getX() + hit.pos.getY() + hit.pos.getZ() & 1) == 0 ? 1.0 : 0.88;
        double thick = Math.pow(hit.distance / this.range, 1.5) * 0.85;
        return new Color(mix((rgb >> 16 & 255) * light, fog.getRed(), thick), mix((rgb >> 8 & 255) * light, fog.getGreen(), thick),
            mix((rgb & 255) * light, fog.getBlue(), thick));
    }

    private static int mix(double one, double other, double share) {
        return (int) Math.clamp(one + (other - one) * share, 0.0, 255.0);
    }
}
