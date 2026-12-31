package com.hillysilly.hillysillymod.aiplayer.task;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Breaks end crystals by hand, for want of arrows. It climbs up to three
 * blocks beside one, puts a block between the two of them and strikes over it:
 * the blast comes from the floor the crystal stands on, so that one block
 * keeps all of it off.
 */
public final class CrystalTask extends Task {
    private enum Stage {
        PICK, DOWN, BLOCKS, CLIMB, COVER, STRIKE
    }

    private static final double AROUND = 128.0;
    private static final int OUT = 3;
    private static final int SPARE = 8;
    private static final int LEAPING = 300;
    /** Higher than this over nearly all that is round it, it is up on a pillar or a tower. */
    private static final int PERCHED = 8;
    private static final PathOptions DIG = new PathOptions(true, false);
    /** Health it wants before the blow, cover or not. */
    private static final float WELL = 12.0F;
    private static final int COVERING = 400;
    private static final int STRIKING = 600;
    private static final int LIMIT = 24000;

    private final Set<UUID> given = new HashSet<>();
    private Stage stage = Stage.PICK;
    private @Nullable EndCrystal crystal;
    private @Nullable Direction side;
    private @Nullable GotoTask climb;
    private @Nullable Task digging;
    /** The height it climbs from. */
    private int base = Integer.MIN_VALUE;
    private @Nullable Direction leap;
    private int turned;
    private int waited;
    private int broken;
    private int ticks;
    private String trouble = "";

    /** Only down from wherever it stands, crystals or not. */
    private boolean onlyDown;
    /** It has tried to get down after the last one. */
    private boolean landed;
    /** There is no digging its way down from here, so it may build. */
    private boolean builds;

    public CrystalTask(AiPlayer bot) {
        super(bot);
    }

    static CrystalTask getDown(AiPlayer bot) {
        CrystalTask task = new CrystalTask(bot);
        task.onlyDown = true;
        return task;
    }

    private List<EndCrystal> crystals() {
        return this.bot.level().getEntitiesOfClass(EndCrystal.class, this.bot.getBoundingBox().inflate(AROUND),
            crystal -> crystal.isAlive() && !this.given.contains(crystal.getUUID()));
    }

    /** Height costs more than way. */
    private double bother(EndCrystal crystal) {
        return Math.hypot(crystal.getX() - this.bot.getX(), crystal.getZ() - this.bot.getZ())
            + 4.0 * Math.abs(crystal.getY() - this.bot.getY());
    }

    private Status go(Stage stage) {
        this.stage = stage;
        this.waited = 0;
        if (this.climb != null) {
            this.climb.stop();
            this.climb = null;
        }
        return Status.RUNNING;
    }

    private BlockPos stand() {
        return this.crystal.blockPosition().relative(this.side, OUT);
    }

    private BlockPos cover() {
        return this.crystal.blockPosition().relative(this.side, OUT - 1);
    }

    @Override
    public Status tick() {
        if (++this.ticks > LIMIT) {
            return this.over("it took too long");
        }
        if (this.stage != Stage.PICK && this.crystal != null && !this.crystal.isAlive()) {
            this.broken++;
            return this.go(Stage.PICK);
        }
        return switch (this.stage) {
            case PICK -> this.pick();
            case DOWN -> this.down(this.bot.level());
            case BLOCKS -> this.blocks();
            case CLIMB -> this.climb();
            case COVER -> this.cover(this.bot.level());
            case STRIKE -> this.strike();
        };
    }

    private Status pick() {
        this.crystal = this.onlyDown ? null
            : this.crystals().stream().min(Comparator.comparingDouble(this::bother)).orElse(null);
        if (this.crystal == null) {
            if (this.base == Integer.MIN_VALUE && this.onlyDown) {
                this.base = ground(this.bot);
            }
            // Up there one flap of the dragon's wing is the end of it.
            if (this.base != Integer.MIN_VALUE && this.high() && !this.landed) {
                this.landed = true;
                return this.go(Stage.DOWN);
            }
            return this.over("");
        }
        this.turned = 0;
        this.side = this.towards();
        if (this.base == Integer.MIN_VALUE) {
            this.base = ground(this.bot);
        }
        // Not through the air from tower to tower: that takes more blocks than it has, and strands it up there.
        return this.go(this.high() && Math.hypot(this.crystal.getX() - this.bot.getX(), this.crystal.getZ() - this.bot.getZ()) > 8.0
            ? Stage.DOWN : Stage.BLOCKS);
    }

    private boolean high() {
        return this.bot.getY() > this.base + 4;
    }

    /** About how high the ground lies round here, going by the middle one of what is round about. */
    static int ground(AiPlayer bot) {
        List<Integer> heights = around(bot);
        return heights.isEmpty() ? bot.getBlockY() : Math.min(bot.getBlockY(), heights.get(heights.size() / 2));
    }

    /** How high the ground is at 16 places 8 blocks off, from low to high, without those over the void. */
    private static List<Integer> around(AiPlayer bot) {
        ServerLevel level = bot.level();
        List<Integer> heights = new ArrayList<>();
        for (int turn = 0; turn < 16; turn++) {
            BlockPos at = BlockPos.containing(bot.getX() + 8.0 * Math.cos(turn * Math.PI / 8.0), 0.0,
                bot.getZ() + 8.0 * Math.sin(turn * Math.PI / 8.0));
            int y = level.isLoaded(at) ? level.getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ()) : level.getMinY();
            if (y > level.getMinY() + 1) {
                heights.add(y);
            }
        }
        heights.sort(null);
        return heights;
    }

    /** Whether it is up on a pillar or a tower, with land to come down to and all of it far below. */
    static boolean perched(AiPlayer bot) {
        List<Integer> heights = around(bot);
        return bot.onGround() && heights.size() >= 4 && heights.get(heights.size() * 3 / 4) < bot.getBlockY() - PERCHED;
    }

    /** Down the way it came up, taking its own pillar apart; or else a leap, with a boat to land in. */
    private Status down(ServerLevel level) {
        if (this.bot.getY() < this.base + 3 && this.bot.onGround()) {
            this.leap = null;
            return this.go(this.crystal == null ? Stage.PICK : Stage.BLOCKS);
        }
        if (this.leap == null) {
            if (this.climb == null) {
                int low = this.base + 2;
                this.climb = new GotoTask(this.bot, new Goal() {
                    @Override
                    public boolean reached(int x, int y, int z) {
                        return y <= low;
                    }

                    @Override
                    public double heuristic(int x, int y, int z) {
                        return Math.max(0, y - low);
                    }
                }, this.builds ? PathOptions.ANYTHING : DIG, "the ground"); // with blocks to spare it wanders off over the sky
            }
            if (this.climb.tick() != Status.FAILED) {
                return Status.RUNNING;
            }
            if (Kit.find(this.bot, stack -> stack.is(ItemTags.BOATS) || stack.is(Items.SLIME_BLOCK)
                || stack.is(Items.WATER_BUCKET)) < 0) {
                if (!this.builds) {
                    this.builds = true;
                    return this.go(Stage.DOWN);
                }
                return this.over("it is stuck up at " + this.bot.blockPosition().toShortString() + ": " + this.climb.result());
            }
            for (int far = 2; far <= 8 && this.leap == null; far++) { // the nearest edge with land below
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    BlockPos off = this.bot.blockPosition().relative(side, far);
                    int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, off.getX(), off.getZ());
                    if (y > level.getMinY() + 1 && y < this.bot.getY() - 3) {
                        this.leap = side;
                    }
                }
            }
            if (this.leap == null) {
                return this.over("it is stuck up at " + this.bot.blockPosition().toShortString() + ", with only the void beside it");
            }
            this.go(Stage.DOWN);
        }
        if (++this.waited > LEAPING) {
            this.leap = null;
            return this.over("it could not get down from " + this.bot.blockPosition().toShortString());
        }
        if (this.bot.onGround()) {
            this.bot.actions.walk(this.leap.getStepX(), this.leap.getStepZ(), false);
        } else {
            this.bot.actions.walk(0.0, 0.0, false); // straight down, so that it lands where it looked
        }
        return Status.RUNNING;
    }

    /** What the pillar up there takes, dug out of the ground first. */
    private Status blocks() {
        double up = this.crystal.getY() - this.bot.getY();
        boolean beside = Math.abs(up) < 3.0 && Math.hypot(this.crystal.getX() - this.bot.getX(),
            this.crystal.getZ() - this.bot.getZ()) < 8.0;
        int takes = beside ? 2 : (int) Math.max(0.0, up) + (this.high() ? 3 : SPARE); // half way up already, it goes on
        if (this.digging == null) {
            int lacks = takes - Kit.throwaways(this.bot);
            if (lacks <= 0) {
                return this.go(Stage.CLIMB);
            }
            if (this.high()) {
                return this.go(Stage.DOWN);
            }
            JsonObject mine = new JsonObject();
            mine.addProperty("do", "mine_blocks");
            JsonArray blocks = new JsonArray();
            (this.bot.level().dimension() == Level.END ? List.of("end_stone") : List.of("stone", "cobblestone", "dirt", "end_stone"))
                .forEach(blocks::add);
            mine.add("blocks", blocks);
            mine.addProperty("count", lacks + SPARE);
            this.digging = Steps.parse(this.bot, mine);
        }
        if (this.digging.tick() == Status.RUNNING) {
            return Status.RUNNING;
        }
        String result = this.digging.result();
        this.digging.stop();
        this.digging = null;
        return Kit.throwaways(this.bot) >= takes ? this.go(Stage.CLIMB)
            : this.over("it takes " + takes + " blocks to climb to the next one: " + result);
    }

    /** The side it is on already. */
    private Direction towards() {
        Vec3 to = this.bot.position().subtract(this.crystal.position());
        return Direction.getApproximateNearest(to.x, 0.0, to.z);
    }

    /** Another side of the same crystal, or, all four tried, another crystal. */
    private Status round(String why) {
        this.trouble = why;
        if (++this.turned >= 4) {
            this.given.add(this.crystal.getUUID());
            return this.go(Stage.PICK);
        }
        this.side = this.side.getClockWise();
        return this.go(Stage.CLIMB);
    }

    private Status climb() {
        if (this.climb == null) {
            this.climb = new GotoTask(this.bot, Goal.near(this.stand(), 0.5), PathOptions.ANYTHING, "a crystal");
        }
        return switch (this.climb.tick()) {
            case RUNNING -> Status.RUNNING;
            case FAILED -> this.round("it can't climb up to the one at " + this.crystal.blockPosition().toShortString() + ": "
                + this.climb.result());
            case DONE -> this.go(Stage.COVER);
        };
    }

    private Status cover(ServerLevel level) {
        if (this.waited == 0) {
            this.bot.actions.stopAll(); // not every tick, or it would never get through a bar
        }
        BlockPos feet = this.bot.blockPosition();
        if (!feet.equals(this.stand())) {
            return this.go(Stage.CLIMB);
        }
        if (++this.waited > COVERING) {
            return this.round("it could not put a block between itself and the one at "
                + this.crystal.blockPosition().toShortString());
        }
        BlockPos cover = this.cover();
        BlockState there = level.getBlockState(cover);
        if (!there.getCollisionShape(level, cover.above()).isEmpty() && !there.isCollisionShapeFullBlock(level, cover)) {
            this.bot.dig(cover); // the bars of a cage are no cover
            return Status.RUNNING;
        }
        if (!level.getBlockState(cover.above()).getCollisionShape(level, cover.above()).isEmpty()) {
            this.bot.dig(cover.above()); // and it has to get at the crystal over it
            return Status.RUNNING;
        }
        this.bot.actions.stopAll();
        if (!there.isCollisionShapeFullBlock(level, cover)) {
            if (Kit.throwaways(this.bot) == 0) {
                return this.over("it has no block left to take cover behind");
            }
            double dx = feet.getX() + 0.5 - this.bot.getX();
            double dz = feet.getZ() + 0.5 - this.bot.getZ();
            boolean centred = Math.max(Math.abs(dx), Math.abs(dz)) < 0.19; // else it is in the way of the block itself
            if (!centred && this.bot.onGround()) {
                this.bot.actions.setSneaking(true);
                this.bot.actions.walk(dx, dz, false);
            }
            if (this.waited % 5 == 0 && centred && Kit.holdThrowaway(this.bot)) {
                this.bot.actions.placeAgainst(cover.below(), Direction.UP);
            }
            return Status.RUNNING;
        }
        return this.go(Stage.STRIKE);
    }

    private Status strike() {
        this.bot.actions.stopAll();
        if (!this.bot.blockPosition().equals(this.stand())
            || !this.bot.level().getBlockState(this.cover()).isCollisionShapeFullBlock(this.bot.level(), this.cover())) {
            return this.go(Stage.COVER);
        }
        if (++this.waited > STRIKING) {
            return this.round("it can't reach the one at " + this.crystal.blockPosition().toShortString());
        }
        if (this.bot.getHealth() < WELL && this.waited < STRIKING / 2) {
            return Status.RUNNING; // it mends, or eats by reflex, before it goes on
        }
        if (this.waited % 10 == 5) {
            Kit.holdWeapon(this.bot);
            this.bot.actions.lookAt(this.crystal.position().add(0.0, 1.6, 0.0));
            if (this.bot.isWithinEntityInteractionRange(this.crystal, 0.0)) {
                this.bot.actions.hit(this.crystal);
            }
        }
        return Status.RUNNING;
    }

    private Status over(String why) {
        int left = this.bot.level().getEntitiesOfClass(EndCrystal.class, this.bot.getBoundingBox().inflate(AROUND)).size();
        String how = "broke " + this.broken + " end crystal(s) by hand, " + left + " left" + (why.isEmpty() ? "" : "; " + why)
            + (left == 0 || this.trouble.isEmpty() ? "" : "; " + this.trouble);
        return left == 0 ? this.done(how) : this.failed(how);
    }

    @Override
    public void stop() {
        if (this.climb != null) {
            this.climb.stop();
        }
        if (this.digging != null) {
            this.digging.stop();
        }
        super.stop();
    }

    @Override
    public void resume() {
        if (this.digging != null) {
            this.digging.resume();
        } else if (this.stage != Stage.PICK) {
            this.leap = null;
            this.go(this.stage == Stage.DOWN ? Stage.DOWN : Stage.CLIMB);
        }
    }

    @Override
    public String describe() {
        return "breaking end crystals by hand, " + this.broken + " so far" + (this.crystal == null
            ? this.stage == Stage.DOWN ? " (getting down to the ground)" : "" : ", now the one at "
            + this.crystal.blockPosition().toShortString() + switch (this.stage) {
                case DOWN -> " (getting down to the ground first)";
                case BLOCKS -> " (first digging blocks for the pillar up to it, "
                    + Kit.throwaways(this.bot) + " so far)";
                case CLIMB -> " (climbing up beside it)";
                case COVER -> " (putting a block in between)";
                default -> "";
            });
    }
}
