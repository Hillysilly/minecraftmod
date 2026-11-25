package com.hillysilly.hillysillymod.deep;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * The plume, and the wait in between.
 *
 * <p>Twenty to thirty seconds of nothing, then a cloud of gas that gives
 * anything living above the vent Poison IV. The interval is re-rolled after
 * every plume rather than fixed, which is what keeps a field of vents from
 * firing in unison - and what stops a player learning one number and simply
 * counting.
 *
 * <p>The gas goes <em>up</em>. The hit box is a column standing on the core
 * rather than a sphere around it, because that is where a plume of anything
 * lighter than water actually goes, and because it leaves an obvious answer:
 * swim low and go round.
 */
public class PoisonCoreBlockEntity extends BlockEntity {
    /** Poison IV, as the plan asks. Amplifier 3 is the fourth level. */
    private static final int AMPLIFIER = 3;

    /** How long the poison lasts once it has you, in ticks. */
    private static final int POISON_TICKS = 200;

    /** The wait between plumes, in ticks: twenty to thirty seconds. */
    private static final int MIN_DELAY = 20 * 20;
    private static final int MAX_DELAY = 30 * 20;

    /** How far the cloud reaches sideways, and how high it climbs. */
    private static final double REACH = 3.0D;
    private static final double HEIGHT = 8.0D;

    /**
     * Ticks left before the next plume.
     * <p>
     * Not saved. A vent that has just been loaded starting its count over is
     * indistinguishable from one that was mid-count, and persisting it would
     * mean a chunk-load could hand a player a plume in the face with no warning.
     */
    private int countdown = -1;

    public PoisonCoreBlockEntity(BlockPos pos, BlockState state) {
        super(DeepContent.POISON_CORE_ENTITY.get(), pos, state);
    }

    void serverTick(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel server)) {
            return;
        }
        if (this.countdown < 0) {
            this.countdown = rearm(server);
            return;
        }
        if (--this.countdown > 0) {
            return;
        }
        this.countdown = rearm(server);
        erupt(server, pos);
    }

    private static int rearm(ServerLevel level) {
        return MIN_DELAY + level.getRandom().nextInt(MAX_DELAY - MIN_DELAY + 1);
    }

    private static void erupt(ServerLevel level, BlockPos pos) {
        double x = pos.getX() + 0.5D;
        double y = pos.getY() + 1.0D;
        double z = pos.getZ() + 0.5D;

        // Drawn rather than simulated: the cloud is a box query and a puff of
        // particles, not an entity. An area-effect cloud would drift, sink and
        // need cleaning up, and none of that is worth an effect that lasts one
        // tick either way.
        level.sendParticles(ParticleTypes.SNEEZE, x, y + 1.0D, z, 60,
                            REACH * 0.5D, HEIGHT * 0.25D, REACH * 0.5D, 0.06D);
        level.sendParticles(ParticleTypes.BUBBLE_COLUMN_UP, x, y, z, 40,
                            0.3D, 0.1D, 0.3D, 0.2D);
        level.playSound(null, pos, SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE,
                        SoundSource.BLOCKS, 0.8F, 0.6F);

        AABB plume = new AABB(x - REACH, y, z - REACH,
                              x + REACH, y + HEIGHT, z + REACH);
        for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, plume,
                                                            LivingEntity::isAlive)) {
            victim.addEffect(new MobEffectInstance(MobEffects.POISON, POISON_TICKS,
                                                   AMPLIFIER));
        }
    }
}
