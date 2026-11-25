package com.hillysilly.hillysillymod.reef;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.navigation.WaterBoundPathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The awake half of a reef animal.
 *
 * <p>Wakes {@linkplain #startStartled() startled}, wanders for as long as
 * anyone is watching, and settles back into a {@link DormantBlock} once the
 * coast is clear. The round trip is the point: a reef that turns into animals
 * and never turns back would be a reef that empties out the first time someone
 * swims through it.
 *
 * <p>Settling is refused unless the animal is standing on something solid and
 * still in water, because the block form cannot survive anywhere else - see
 * {@link DormantBlock#canSurvive}. An animal that has been carried, pushed or
 * washed somewhere impossible simply stays an animal.
 */
public abstract class ReefCreature extends PathfinderMob {
    /** No player within this many blocks means nobody is watching. */
    private static final double SETTLE_RADIUS = 9.0D;

    /** How long the coast has to stay clear before it settles, in ticks. */
    private static final int SETTLE_DELAY = 200;

    /** How long it refuses to settle after waking, in ticks. */
    private static final int STARTLED_TICKS = 100;

    private int unwatchedTicks;
    private int startledTicks;

    protected ReefCreature(EntityType<? extends ReefCreature> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes()
            .add(Attributes.MAX_HEALTH, 4.0D)
            .add(Attributes.MOVEMENT_SPEED, 0.1D);
    }

    /** Which block this animal folds back into. */
    protected abstract ReefKind kind();

    /** Called the moment it is woken, before it joins the level. */
    public void startStartled() {
        this.startledTicks = STARTLED_TICKS;
        this.unwatchedTicks = 0;
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide()) {
            return;
        }
        if (this.startledTicks > 0) {
            this.startledTicks--;
            return;
        }
        if (this.level().getNearestPlayer(this, SETTLE_RADIUS) != null) {
            this.unwatchedTicks = 0;
            return;
        }
        if (++this.unwatchedTicks >= SETTLE_DELAY) {
            this.settle();
        }
    }

    /** Fold back into a block, if this is somewhere a block can be. */
    private void settle() {
        this.unwatchedTicks = 0;
        if (!(this.level() instanceof ServerLevel level)) {
            return;
        }
        BlockPos pos = this.blockPosition();
        BlockState state = ReefContent.blockFor(this.kind()).get().defaultBlockState();
        BlockPos below = pos.below();
        boolean footing = level.getBlockState(below).isFaceSturdy(level, below, Direction.UP);
        boolean wet = level.getFluidState(pos).is(FluidTags.WATER);
        if (!footing || !wet || !level.getBlockState(pos).canBeReplaced()) {
            return;
        }
        level.setBlockAndUpdate(pos, state);
        this.discard();
    }

    /** It lives on the seafloor, so it navigates the way the swimmers do. */
    @Override
    protected PathNavigation createNavigation(Level level) {
        return new WaterBoundPathNavigation(this, level);
    }

    @Override
    public boolean canBreatheUnderwater() {
        return true;
    }

    /** A current that shoved these around would undo the settling. */
    @Override
    public boolean isPushedByFluid() {
        return false;
    }

    @Override
    public boolean canBeLeashed() {
        return false;
    }
}
