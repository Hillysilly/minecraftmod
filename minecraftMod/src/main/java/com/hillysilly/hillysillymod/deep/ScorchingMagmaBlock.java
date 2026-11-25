package com.hillysilly.hillysillymod.deep;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Magma that has been under pressure for longer.
 *
 * <p>Vanilla's magma block is a nuisance: one point of damage a step, which a
 * player in any armour walks straight across. The hydrothermal vents want the
 * floor itself to be a reason not to stand still, so this does
 * {@link #DAMAGE} instead - four times as much, enough that crossing a field
 * of it is a decision rather than a detail.
 *
 * <p>Everything else is copied from {@link net.minecraft.world.level.block.MagmaBlock}
 * deliberately, including the sneak exemption: {@code isSteppingCarefully} is
 * the counter-play, and a hazard with no counter-play is just a tax.
 */
public class ScorchingMagmaBlock extends Block {
    /** Half a heart is vanilla's number. Two hearts is this one's. */
    public static final float DAMAGE = 4.0F;

    public ScorchingMagmaBlock(Properties properties) {
        super(properties);
    }

    @Override
    public void stepOn(Level level, BlockPos pos, BlockState onState, Entity entity) {
        if (!entity.isSteppingCarefully() && entity instanceof LivingEntity) {
            entity.hurt(level.damageSources().hotFloor(), DAMAGE);
        }
        super.stepOn(level, pos, onState, entity);
    }
}
