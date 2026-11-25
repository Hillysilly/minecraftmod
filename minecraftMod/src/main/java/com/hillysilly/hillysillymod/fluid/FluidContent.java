package com.hillysilly.hillysillymod.fluid;

import com.hillysilly.hillysillymod.HillysillyMod;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraftforge.eventbus.api.bus.BusGroup;
import net.minecraftforge.fluids.FluidType;
import net.minecraftforge.fluids.ForgeFlowingFluid;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.List;

/**
 * The mod's one fluid.
 *
 * <p>A fluid is four registrations that all point at each other: a
 * {@link FluidType} that says what it is like, a source and a flowing
 * {@link Fluid} that are the fluid proper, and a {@code LiquidBlock} so the
 * world has somewhere to put it. The cycle is broken by handing every one of
 * them a supplier rather than a value, and by building the shared
 * {@link ForgeFlowingFluid.Properties} in {@link #properties()} - a method
 * rather than a field, so static initialisation order stops mattering.
 *
 * <p>The bucket is the fifth registration and the only one a player ever
 * holds. It behaves as a lava bucket does - one to a stack, leaving an empty
 * bucket behind when poured - and it is the only way to get abyssal lava
 * anywhere other than the bottom of the abyss.
 */
public final class FluidContent {
    public static final DeferredRegister<FluidType> FLUID_TYPES =
        DeferredRegister.create(ForgeRegistries.Keys.FLUID_TYPES, HillysillyMod.MODID);
    public static final DeferredRegister<Fluid> FLUIDS =
        DeferredRegister.create(ForgeRegistries.FLUIDS, HillysillyMod.MODID);
    public static final DeferredRegister<Block> BLOCKS =
        DeferredRegister.create(ForgeRegistries.BLOCKS, HillysillyMod.MODID);
    public static final DeferredRegister<Item> ITEMS =
        DeferredRegister.create(ForgeRegistries.ITEMS, HillysillyMod.MODID);

    private static final String ABYSSAL_LAVA_ID = "abyssal_lava";

    public static final RegistryObject<FluidType> ABYSSAL_LAVA_TYPE =
        FLUID_TYPES.register(ABYSSAL_LAVA_ID, AbyssalLavaFluidType::new);

    public static final RegistryObject<FlowingFluid> ABYSSAL_LAVA =
        FLUIDS.register(ABYSSAL_LAVA_ID,
            () -> new ForgeFlowingFluid.Source(properties()));

    public static final RegistryObject<FlowingFluid> ABYSSAL_LAVA_FLOWING =
        FLUIDS.register(ABYSSAL_LAVA_ID + "_flowing",
            () -> new ForgeFlowingFluid.Flowing(properties()));

    /**
     * The block form.
     *
     * <p>{@code noCollision} and {@code replaceable} are what make it a
     * liquid rather than a solid you can stand on, and the strength is
     * vanilla's for lava: unbreakable by hand, and blast resistant, so an
     * explosion in a pool does not open a hole in the abyss floor.
     */
    public static final RegistryObject<Block> ABYSSAL_LAVA_BLOCK =
        BLOCKS.register(ABYSSAL_LAVA_ID, () -> new AbyssalLavaBlock(
            ABYSSAL_LAVA,
            BlockBehaviour.Properties.of()
                .setId(BLOCKS.key(ABYSSAL_LAVA_ID))
                .mapColor(MapColor.FIRE)
                .replaceable()
                .noCollision()
                .randomTicks()
                .strength(100.0F)
                .pushReaction(PushReaction.DESTROY)
                .noLootTable()
                .liquid()
                .lightLevel(state -> 15)));

    private static final String BUCKET_ID = ABYSSAL_LAVA_ID + "_bucket";

    /**
     * A bucket of it.
     *
     * <p>Takes the fluid as a supplier rather than a value: the bucket and the
     * fluid name each other, and the bucket is registered first.
     */
    public static final RegistryObject<Item> ABYSSAL_LAVA_BUCKET =
        ITEMS.register(BUCKET_ID, () -> new BucketItem(ABYSSAL_LAVA,
            new Item.Properties()
                .setId(ITEMS.key(BUCKET_ID))
                .craftRemainder(Items.BUCKET)
                .stacksTo(1)));

    private FluidContent() {}

    /** What the creative tab should show. */
    public static List<RegistryObject<Item>> tabItems() {
        return List.of(ABYSSAL_LAVA_BUCKET);
    }

    /**
     * The shared properties, rebuilt per call.
     *
     * <p>A method rather than a static field because the fields above need it
     * and it needs them; deferring the whole thing into the registration
     * lambdas means every supplier is resolved long after all four fields
     * exist. The flow numbers are lava's own: it moves two blocks before
     * giving up a level, and it thinks slowly.
     */
    private static ForgeFlowingFluid.Properties properties() {
        return new ForgeFlowingFluid.Properties(
                ABYSSAL_LAVA_TYPE, ABYSSAL_LAVA, ABYSSAL_LAVA_FLOWING)
            .block(() -> (net.minecraft.world.level.block.LiquidBlock)
                ABYSSAL_LAVA_BLOCK.get())
            .bucket(ABYSSAL_LAVA_BUCKET)
            .slopeFindDistance(2)
            .levelDecreasePerBlock(2)
            .tickRate(30)
            .explosionResistance(100.0F);
    }

    public static void register(final BusGroup modBusGroup) {
        FLUID_TYPES.register(modBusGroup);
        FLUIDS.register(modBusGroup);
        BLOCKS.register(modBusGroup);
        ITEMS.register(modBusGroup);
    }
}
