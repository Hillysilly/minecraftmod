package com.hillysilly.hillysillymod.client;

import com.hillysilly.hillysillymod.HillysillyMod;
import com.hillysilly.hillysillymod.fluid.FluidContent;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.resources.Identifier;
import net.minecraftforge.client.event.ModelEvent;

/**
 * Tells the renderer what abyssal lava looks like.
 *
 * <p>This is not optional decoration, and the reason is worth writing down
 * because it is a trap that has changed between versions. In 26.2 fluid
 * rendering goes through {@code FluidStateModelSet}, whose {@code bake} is:
 *
 * <pre>
 *   return Map.of(Fluids.WATER, waterModel, Fluids.FLOWING_WATER, waterModel,
 *                 Fluids.LAVA, lavaModel, Fluids.FLOWING_LAVA, lavaModel);
 * </pre>
 *
 * <p>A hard-coded map of the four vanilla fluids. Every other fluid in the
 * game - including this one - resolves to {@code missingModel} and draws as
 * the missing texture. <strong>{@code IClientFluidTypeExtensions}'
 * {@code getStillTexture} and {@code getFlowingTexture} are not consulted for
 * world rendering at all</strong>; Forge's {@code getModel} hook defaults to
 * returning the vanilla model unchanged, so overriding the texture getters
 * alone gets you a correctly-registered fluid that renders as black and
 * magenta. That is exactly what happened here.
 *
 * <p>The supported route is {@link ModelEvent.BakeFluidModels}, which hands
 * over the {@code MaterialBaker} the vanilla models are baked with and a map
 * to put more in. Both the source and the flowing fluid have to be registered
 * - they are separate {@code Fluid} instances and the map is keyed by
 * instance, so registering only the source leaves every flowing edge missing.
 *
 * <p>The two nulls match vanilla's own lava model: no overlay sprite (that is
 * water's, for the pane you see through when you are against glass) and no
 * tint source (the sprites are already the right colour, and lava is not
 * biome-tinted).
 */
final class AbyssalLavaModel {
    private static final Material STILL = new Material(
        Identifier.fromNamespaceAndPath(HillysillyMod.MODID,
            "block/abyssal_lava_still"));
    private static final Material FLOW = new Material(
        Identifier.fromNamespaceAndPath(HillysillyMod.MODID,
            "block/abyssal_lava_flow"));

    private AbyssalLavaModel() {}

    static void register() {
        ModelEvent.BakeFluidModels.BUS.addListener(AbyssalLavaModel::bake);
    }

    private static void bake(ModelEvent.BakeFluidModels event) {
        FluidModel model = new FluidModel.Unbaked(STILL, FLOW, null, null)
            .bake(event.materials(), () -> "Abyssal Lava");
        event.register(FluidContent.ABYSSAL_LAVA.get(), model);
        event.register(FluidContent.ABYSSAL_LAVA_FLOWING.get(), model);
    }
}
