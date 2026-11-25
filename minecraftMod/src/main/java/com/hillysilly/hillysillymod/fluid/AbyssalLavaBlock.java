package com.hillysilly.hillysillymod.fluid;

import com.hillysilly.hillysillymod.effect.HillysillyEffects;
import net.minecraft.core.BlockPos;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;

import java.util.function.Supplier;

/**
 * The block half of abyssal lava, and the one thing it does to you.
 *
 * <p>Touching it applies
 * {@link com.hillysilly.hillysillymod.effect.HillysillyEffects#HEATWAVE},
 * refreshed for as long as you are in it. The damage lives in the effect
 * rather than here on purpose: a burn applied at the point of contact would
 * stop the instant you swam clear, and the whole character of the stuff is
 * that getting out is not the end of it. It also sidesteps the thing that
 * makes fire useless in this dimension - water cancels fire ticks on the same
 * tick they are set, and there is nothing down here but water.
 */
public class AbyssalLavaBlock extends LiquidBlock {

    public AbyssalLavaBlock(Supplier<? extends FlowingFluid> fluid,
                            Properties properties) {
        super(fluid, properties);
    }

    @Override
    protected void entityInside(BlockState state, Level level, BlockPos pos,
                                Entity entity, InsideBlockEffectApplier applier,
                                boolean isPrecise) {
        super.entityInside(state, level, pos, entity, applier, isPrecise);
        if (level.isClientSide() || !(entity instanceof LivingEntity living)) {
            return;
        }
        // Whatever is already immune to fire wades through it. The effect
        // makes the same call, so a heatwave picked up before some source of
        // immunity also stops biting.
        if (living.fireImmune()) {
            return;
        }
        living.addEffect(new MobEffectInstance(
            HillysillyEffects.holderOf(HillysillyEffects.HEATWAVE),
            HillysillyEffects.HEATWAVE_DURATION, 0, false, true, true));
    }
}
