package com.hillysilly.hillysillymod.fluid;

import com.hillysilly.hillysillymod.HillysillyMod;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions;
import net.minecraftforge.common.SoundActions;
import net.minecraftforge.fluids.FluidType;
import org.joml.Vector3f;

import java.util.function.Consumer;

/**
 * What abyssal lava <em>is</em>, as far as the game is concerned.
 *
 * <p>The point of it being its own fluid type rather than a reskin of lava is
 * the thing it does not do. Vanilla's lava turns to obsidian the moment water
 * touches it, and that check - in {@code LiquidBlock} - is gated on
 * {@code this.fluid.is(FluidTags.LAVA)}, routed through Forge's
 * {@code FluidInteractionRegistry}. A fluid outside that tag with no
 * interaction registered for it is simply never asked the question. So
 * <strong>abyssal lava must never be put in {@code #minecraft:lava}</strong>;
 * the whole behaviour hangs on its absence, and adding it to the tag for
 * convenience somewhere would skin over every pool in the abyss on the first
 * block update.
 *
 * <p>It does not burn you either, in the vanilla sense. Being set alight is
 * undone by water on the same tick, and this stuff only exists at the bottom
 * of an ocean, so the damage is
 * {@link com.hillysilly.hillysillymod.effect.HillysillyEffects#HEATWAVE}
 * instead - see {@link AbyssalLavaBlock}.
 */
public class AbyssalLavaFluidType extends FluidType {

    private static final Identifier STILL = Identifier.fromNamespaceAndPath(
        HillysillyMod.MODID, "block/abyssal_lava_still");
    private static final Identifier FLOW = Identifier.fromNamespaceAndPath(
        HillysillyMod.MODID, "block/abyssal_lava_flow");

    /**
     * The fog you see from inside it, and the tint on the sprites.
     *
     * <p>White, because the textures are already the colour they should be -
     * they are recoloured in the generator, not tinted at runtime - and a tint
     * multiplies. Anything but white here would darken twice.
     */
    private static final int TINT = 0xFFFFFFFF;
    private static final Vector3f FOG = new Vector3f(0.32F, 0.06F, 0.02F);

    public AbyssalLavaFluidType() {
        super(FluidType.Properties.create()
            .descriptionId("fluid_type." + HillysillyMod.MODID + ".abyssal_lava")
            // Thick, hot, and nothing to swim in. The numbers are lava's,
            // because it is lava in every way that is not about water.
            .density(3000)
            .viscosity(6000)
            .temperature(1300)
            .lightLevel(15)
            .motionScale(0.0023)
            .canSwim(false)
            .canDrown(false)
            .supportsBoating(false)
            // Two deliberate falses. It cannot put out a fire, which is moot
            // down here, and it cannot make new source blocks - the pools are
            // meant to be the size worldgen made them, not to creep.
            .canExtinguish(false)
            .canConvertToSource(false)
            .canHydrate(false)
            .fallDistanceModifier(0.0F)
            .pathType(PathType.LAVA)
            .adjacentPathType(PathType.DAMAGING_IN_NEIGHBOR)
            .sound(SoundActions.BUCKET_FILL, SoundEvents.BUCKET_FILL_LAVA)
            .sound(SoundActions.BUCKET_EMPTY, SoundEvents.BUCKET_EMPTY_LAVA));
    }

    @Override
    public void initializeClient(Consumer<IClientFluidTypeExtensions> consumer) {
        consumer.accept(new IClientFluidTypeExtensions() {
            @Override
            public Identifier getStillTexture() {
                return STILL;
            }

            @Override
            public Identifier getFlowingTexture() {
                return FLOW;
            }

            @Override
            public int getTintColor() {
                return TINT;
            }

            @Override
            public Vector3f modifyFogColor(Camera camera, float partialTick,
                                           ClientLevel level, int renderDistance,
                                           float darkenWorldAmount,
                                           Vector3f fluidFogColor) {
                return FOG;
            }
        });
    }
}
