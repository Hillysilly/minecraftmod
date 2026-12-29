package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jspecify.annotations.Nullable;

/**
 * Breaks a monster spawner it can see near by, before what comes out of it
 * is too much. The one of blazes is left alone: that is where the rods are.
 */
public final class SpawnerTask extends Task {
    /** A spawner wakes up when somebody is within 16 blocks. */
    private static final double NEAR = 16.0;
    private static final double REACH = 4.0;
    private static final float WELL = 12.0F;
    private static final int LIMIT = 400;

    private final BlockPos spawner;
    private final String of;
    private @Nullable PathFollower path;
    private int ticks;

    private SpawnerTask(AiPlayer bot, BlockPos spawner, String of) {
        super(bot);
        this.spawner = spawner;
        this.of = of;
    }

    /**
     * Null if there is none in sight, or it isn't up to it.
     *
     * @param pressed something is after it already. Silverfish never stop coming, so then too; others are fought first
     */
    public static @Nullable SpawnerTask chance(AiPlayer bot, boolean pressed) {
        if (bot.getHealth() < WELL && !pressed || !Kit.canHarvest(bot, Blocks.STONE.defaultBlockState())) {
            return null;
        }
        BlockPos feet = bot.blockPosition();
        int reach = (int) NEAR;
        for (int x = SectionPos.blockToSectionCoord(feet.getX() - reach); x <= SectionPos.blockToSectionCoord(feet.getX() + reach); x++) {
            for (int z = SectionPos.blockToSectionCoord(feet.getZ() - reach); z <= SectionPos.blockToSectionCoord(feet.getZ() + reach); z++) {
                LevelChunk chunk = bot.level().getChunkSource().getChunkNow(x, z);
                if (chunk == null) {
                    continue;
                }
                for (BlockEntity entity : chunk.getBlockEntities().values()) {
                    if (!(entity instanceof SpawnerBlockEntity) || !entity.getBlockPos().closerThan(feet, NEAR)
                        || !Goal.bare(bot.level(), bot.getEyePosition(), entity.getBlockPos())) {
                        continue;
                    }
                    String data = entity.saveWithoutMetadata(bot.level().registryAccess()).toString();
                    if (data.contains("minecraft:blaze") || pressed && !data.contains("minecraft:silverfish")) {
                        continue;
                    }
                    return new SpawnerTask(bot, entity.getBlockPos().immutable(), data.contains("minecraft:silverfish") ? "silverfish" : "monster");
                }
            }
        }
        return null;
    }

    @Override
    public Status tick() {
        if (!this.bot.level().getBlockState(this.spawner).is(Blocks.SPAWNER)) {
            return this.done("broke it");
        }
        if (++this.ticks > LIMIT) {
            return this.failed("it could not get to it in time");
        }
        if (this.bot.canHit(this.spawner)) {
            if (this.path != null) {
                this.path.halt();
                this.path = null;
                this.bot.actions.stopAll();
            }
            return this.bot.dig(this.spawner) ? Status.RUNNING : this.failed("it would not break");
        }
        if (this.path == null) {
            this.path = new PathFollower(this.bot, Goal.hits(this.bot.level(), this.spawner, REACH), PathOptions.WALK_ONLY).bold();
        }
        return switch (this.path.tick()) {
            case MOVING -> Status.RUNNING;
            case FAILED -> this.failed("it can't get to it: " + this.path.problem());
            case ARRIVED -> {
                this.path = null;
                yield Status.RUNNING;
            }
        };
    }

    @Override
    public void stop() {
        if (this.path != null) {
            this.path.halt();
        }
        this.bot.actions.stopAll();
        super.stop();
    }

    @Override
    public String describe() {
        return "breaking the " + this.of + " spawner at " + this.spawner.toShortString();
    }
}
