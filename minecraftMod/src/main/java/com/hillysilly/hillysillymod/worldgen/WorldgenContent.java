package com.hillysilly.hillysillymod.worldgen;

import com.hillysilly.hillysillymod.HillysillyMod;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.placement.PlacementModifierType;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacementType;
import net.minecraftforge.eventbus.api.bus.BusGroup;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * The world generation this mod writes in Java rather than in JSON.
 *
 * <p>Almost all of the Deep Sea is data - density functions, surface rules,
 * biomes, a dozen configured features. That is the right shape for anything
 * that can be said one column at a time. This package is for the rest: shapes
 * that have to look at the terrain around them before they know what to build,
 * which no density function or vanilla feature type can do.
 *
 * <p>The {@code configured_feature} and {@code placed_feature} JSON stays in
 * the resources beside all the others, so only the shape moves into Java and
 * the tuning stays where it can be edited without a rebuild.
 */
public final class WorldgenContent {
    public static final DeferredRegister<Feature<?>> FEATURES =
        DeferredRegister.create(ForgeRegistries.FEATURES, HillysillyMod.MODID);

    /** Rock shelves growing out of cliff faces. See {@link OverhangFeature}. */
    public static final RegistryObject<OverhangFeature> OVERHANG =
        FEATURES.register("overhang",
            () -> new OverhangFeature(OverhangConfiguration.CODEC));

    /**
     * Hydrothermal vents as cracks cut into the seabed. See
     * {@link FissureFeature}.
     */
    public static final RegistryObject<FissureFeature> FISSURE =
        FEATURES.register("fissure", () -> new FissureFeature(FissureFeature.Config.CODEC));

    /**
     * Vents set flush into the seabed. See {@link VentFeature}. Nothing uses it
     * since the hydrothermal vents became fissures (2026-09-27); kept
     * registered so a configuration naming it still loads.
     */
    public static final RegistryObject<VentFeature> VENT =
        FEATURES.register("vent", () -> new VentFeature(VentConfiguration.CODEC));

    /** Vanilla lava at the bottom of the world, made ours. */
    public static final RegistryObject<AbyssalLavaFeature> ABYSSAL_LAVA =
        FEATURES.register("abyssal_lava",
            () -> new AbyssalLavaFeature(AbyssalLavaFeature.Config.CODEC));

    /** Tilted slabs on ordinary ground. See {@link SlantedSlabFeature}. */
    public static final RegistryObject<SlantedSlabFeature> SLANTED_SLAB =
        FEATURES.register("slanted_slab",
            () -> new SlantedSlabFeature(SlantedSlabFeature.Config.CODEC));

    /** Outcrops with a bite out of one side. See {@link UndercutFeature}. */
    public static final RegistryObject<UndercutFeature> UNDERCUT =
        FEATURES.register("undercut",
            () -> new UndercutFeature(UndercutFeature.Config.CODEC));

    /** Vanilla's coral at three times the size. See {@link GiantCoralFeature}. */
    public static final RegistryObject<GiantCoralFeature> GIANT_CORAL =
        FEATURES.register("giant_coral",
            () -> new GiantCoralFeature(GiantCoralFeature.Config.CODEC));

    /** Spires standing off the seabed. See {@link SpikeFeature}. */
    public static final RegistryObject<SpikeFeature> SPIKE =
        FEATURES.register("spike", () -> new SpikeFeature(SpikeFeature.Config.CODEC));

    /**
     * Walled pools of crust on the sulfur flats. See
     * {@link BrimstonePatchFeature}.
     */
    public static final RegistryObject<BrimstonePatchFeature> BRIMSTONE_PATCH =
        FEATURES.register("brimstone_patch",
            () -> new BrimstonePatchFeature(BrimstonePatchFeature.Config.CODEC));

    /** The lava pit at a volcano's summit. See {@link CraterFeature}. */
    public static final RegistryObject<CraterFeature> CRATER =
        FEATURES.register("crater", () -> new CraterFeature(CraterFeature.Config.CODEC));

    /**
     * Custom density functions.
     *
     * <p>One of them, and only because vanilla exposes no x or z - see
     * {@link SpawnDistance}.
     */
    public static final DeferredRegister<MapCodec<? extends DensityFunction>> DENSITY_FUNCTIONS =
        DeferredRegister.create(Registries.DENSITY_FUNCTION_TYPE, HillysillyMod.MODID);

    public static final RegistryObject<MapCodec<? extends DensityFunction>> SPAWN_DISTANCE =
        DENSITY_FUNCTIONS.register("spawn_distance", () -> SpawnDistance.DATA_CODEC);

    /**
     * Custom placement modifiers.
     *
     * <p>Both exist because vanilla cannot express them: no placement
     * modifier reads the position's distance from the origin. See
     * {@link AwayFromSpawn} and {@link InRings}.
     */
    public static final DeferredRegister<PlacementModifierType<?>> PLACEMENT_MODIFIERS =
        DeferredRegister.create(Registries.PLACEMENT_MODIFIER_TYPE, HillysillyMod.MODID);

    public static final RegistryObject<PlacementModifierType<AwayFromSpawn>> AWAY_FROM_SPAWN =
        PLACEMENT_MODIFIERS.register("away_from_spawn", () -> () -> AwayFromSpawn.CODEC);

    public static final RegistryObject<PlacementModifierType<InRings>> IN_RINGS =
        PLACEMENT_MODIFIERS.register("in_rings", () -> () -> InRings.CODEC);

    /**
     * Custom structure types, and the pieces they are built from.
     *
     * <p>One of each, for the boulders: shapes too big for the sixteen blocks a
     * feature may touch. See {@link BoulderStructure} for why that makes them a
     * structure rather than a feature.
     */
    public static final DeferredRegister<StructureType<?>> STRUCTURE_TYPES =
        DeferredRegister.create(Registries.STRUCTURE_TYPE, HillysillyMod.MODID);

    public static final RegistryObject<StructureType<BoulderStructure>> BOULDER =
        STRUCTURE_TYPES.register("boulder", () -> () -> BoulderStructure.CODEC);

    public static final DeferredRegister<StructurePieceType> STRUCTURE_PIECES =
        DeferredRegister.create(Registries.STRUCTURE_PIECE, HillysillyMod.MODID);

    public static final RegistryObject<StructurePieceType> BOULDER_PIECE =
        STRUCTURE_PIECES.register("boulder",
            () -> (StructurePieceType.ContextlessType) BoulderPiece::new);

    /**
     * Vanilla's two structure placements, limited to exploration ring
     * {@code min_ring} and beyond. The overrides of vanilla's
     * {@code strongholds}, {@code ocean_monuments} and
     * {@code woodland_mansions} structure sets use them.
     */
    public static final DeferredRegister<StructurePlacementType<?>> STRUCTURE_PLACEMENTS =
        DeferredRegister.create(Registries.STRUCTURE_PLACEMENT, HillysillyMod.MODID);

    public static final RegistryObject<StructurePlacementType<RingSpreadPlacement>> RING_SPREAD =
        STRUCTURE_PLACEMENTS.register("ring_spread", () -> () -> RingSpreadPlacement.CODEC);

    public static final RegistryObject<StructurePlacementType<RingConcentricPlacement>> RING_CONCENTRIC =
        STRUCTURE_PLACEMENTS.register("ring_concentric", () -> () -> RingConcentricPlacement.CODEC);

    private WorldgenContent() {}

    public static void register(final BusGroup modBusGroup) {
        FEATURES.register(modBusGroup);
        DENSITY_FUNCTIONS.register(modBusGroup);
        PLACEMENT_MODIFIERS.register(modBusGroup);
        STRUCTURE_TYPES.register(modBusGroup);
        STRUCTURE_PIECES.register(modBusGroup);
        STRUCTURE_PLACEMENTS.register(modBusGroup);
    }
}
