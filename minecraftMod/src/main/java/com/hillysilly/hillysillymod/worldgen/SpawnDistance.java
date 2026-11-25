package com.hillysilly.hillysillymod.worldgen;

import com.mojang.serialization.MapCodec;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;

/**
 * How far this column is from the world origin, in blocks.
 *
 * <p>The mod's one custom density function, and it exists because
 * <strong>vanilla has no way to read x or z</strong>. The whole type list is
 * {@code abs add beardifier blend_* cache_* clamp constant cube end_islands
 * flat_cache half_negative interpolated max min mul noise old_blended_noise
 * quarter_negative range_choice shift* shifted_noise spline square squeeze
 * y_clamped_gradient} - {@code y_clamped_gradient} reads the height and
 * nothing reads the other two. ({@code shift_x} and {@code shift_z} sound like
 * they would; they sample a noise for coordinate warping and never expose the
 * coordinate itself.)
 *
 * <p>So anything that has to know <em>where</em> it is rather than what the
 * noise says there - a spawn island at the origin, a shelf that is commoner
 * near it - needs this. It returns the raw distance and lets a
 * {@code minecraft:spline} do the shaping, so one function serves every such
 * use rather than each one baking in its own falloff.
 *
 * <p>Cheap: one {@code sqrt} per column, and every reader wraps it in
 * {@code cache_2d} so it is computed once per column rather than once per
 * block of that column's height.
 */
public enum SpawnDistance implements DensityFunction.SimpleFunction {
    INSTANCE;

    /**
     * The world border, which is as far as any column can be.
     *
     * <p>A spline validates itself against its coordinate's declared range, so
     * this has to be an honest upper bound rather than a convenient one.
     */
    private static final double FURTHEST = 3.0E7;

    public static final MapCodec<SpawnDistance> DATA_CODEC =
        MapCodec.unit(INSTANCE);
    private static final KeyDispatchDataCodec<SpawnDistance> CODEC =
        KeyDispatchDataCodec.of(DATA_CODEC);

    @Override
    public double compute(final DensityFunction.FunctionContext context) {
        double x = context.blockX();
        double z = context.blockZ();
        return Math.sqrt(x * x + z * z);
    }

    @Override
    public double minValue() {
        return 0.0;
    }

    @Override
    public double maxValue() {
        return FURTHEST;
    }

    @Override
    public KeyDispatchDataCodec<? extends DensityFunction> codec() {
        return CODEC;
    }
}
