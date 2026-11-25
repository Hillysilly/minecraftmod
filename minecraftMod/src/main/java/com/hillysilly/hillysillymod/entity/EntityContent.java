package com.hillysilly.hillysillymod.entity;

import com.hillysilly.hillysillymod.HillysillyMod;
import com.hillysilly.hillysillymod.dimension.DeepSea;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementType;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.event.entity.SpawnPlacementRegisterEvent;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * The mod's mobs: what they are, how big, and where the game may put them.
 *
 * <p>Unlike the ores, none of this is read from a definition file. A mob is
 * behaviour first and numbers second, and behaviour has to be written - so this
 * is the hand-built half of the mod. Which biome each one spawns in is data,
 * though: the biome modifiers are generated, and each mob's home is set near
 * the top of {@code python_scripts/orekit/emit.py} ({@code NORMAL_OCEAN},
 * {@code VENTS} and the rest).
 */
public final class EntityContent {
    public static final DeferredRegister<EntityType<?>> ENTITIES =
        DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, HillysillyMod.MODID);
    public static final DeferredRegister<Item> ITEMS =
        DeferredRegister.create(ForgeRegistries.ITEMS, HillysillyMod.MODID);

    private static final String SEA_DRAGON_ID = "sea_dragon";
    private static final String MERFOLK_ID = "merfolk";
    private static final String TORTOISE_ID = "tortoise";
    private static final String TYPHOON_ID = "typhoon_spirit";
    private static final String EEL_ID = "electric_eel";
    private static final String SHARK_ID = "shark";
    private static final String CRAB_ID = "crab";
    private static final String JELLYFISH_ID = "jellyfish";
    private static final String ANGLERFISH_ID = "anglerfish";
    private static final String BARRACUDA_ID = "barracuda";
    private static final String HERMIT_CRAB_ID = "hermit_crab";
    private static final String COELACANTH_ID = "coelacanth";
    private static final String WATER_BALL_ID = "water_ball";
    private static final String BOOMERANG_ID = "boomerang";

    // the deep ocean
    private static final String SKELETON_FISH_ID = "skeleton_fish";
    private static final String SKELETON_SHARK_ID = "skeleton_shark";
    private static final String SKELETON_WHALE_ID = "skeleton_whale";
    private static final String LOST_SOUL_ID = "lost_soul";
    private static final String VENT_FEEDER_ID = "vent_feeder";
    private static final String ROCK_GOLEM_ID = "rock_golem";
    private static final String LAVA_GOLEM_ID = "lava_golem";

    /**
     * Four blocks of serpent, in a box that covers the head and the chest.
     * <p>
     * The tail still trails outside it, as a long animal does in vanilla too: a
     * box holding the whole length could not fit anywhere the thing lives. The
     * head is a different matter. It used to hang a block and a half in front
     * of a box half that wide, so the front of the animal - the part anyone
     * aims at - could not be hit at all. The box is wider now and the model
     * sits further back inside it.
     */
    public static final RegistryObject<EntityType<SeaDragon>> SEA_DRAGON =
        ENTITIES.register(SEA_DRAGON_ID, () -> EntityType.Builder
            .of(SeaDragon::new, MobCategory.MONSTER)
            .sized(2.2F, 1.6F)
            .eyeHeight(1.0F)
            .clientTrackingRange(10)
            .build(ResourceKey.create(Registries.ENTITY_TYPE,
                Identifier.fromNamespaceAndPath(HillysillyMod.MODID, SEA_DRAGON_ID))));

    /**
     * The Deep Sea's other people. A water creature rather than a monster:
     * they spawn by the same rules as fish, not by darkness, and they only
     * become anyone's problem if someone makes them one.
     */
    public static final RegistryObject<EntityType<Merfolk>> MERFOLK =
        ENTITIES.register(MERFOLK_ID, () -> EntityType.Builder
            .of(Merfolk::new, MobCategory.WATER_CREATURE)
            .sized(0.9F, 0.9F)
            .eyeHeight(0.7F)
            .clientTrackingRange(8)
            .build(ResourceKey.create(Registries.ENTITY_TYPE,
                Identifier.fromNamespaceAndPath(HillysillyMod.MODID, MERFOLK_ID))));

    /**
     * Enormous on purpose. The hitbox has to be tall enough that a player fits
     * underneath it, because underneath is the only place it can be hurt from -
     * see {@link Tortoise}. Five blocks across and three and a half high leaves
     * a room under the shell rather than a gap.
     */
    public static final RegistryObject<EntityType<Tortoise>> TORTOISE =
        ENTITIES.register(TORTOISE_ID, () -> EntityType.Builder
            .of(Tortoise::new, MobCategory.MONSTER)
            .sized(5.0F, 3.4F)
            .eyeHeight(2.6F)
            .clientTrackingRange(12)
            .build(ResourceKey.create(Registries.ENTITY_TYPE,
                Identifier.fromNamespaceAndPath(HillysillyMod.MODID, TORTOISE_ID))));

    /**
     * A vortex that circles what it is fighting. Small hitbox, big nuisance:
     * see {@link TyphoonSpirit} for why it is nothing like the blaze it borrows
     * the silhouette of.
     */
    public static final RegistryObject<EntityType<TyphoonSpirit>> TYPHOON_SPIRIT =
        ENTITIES.register(TYPHOON_ID, () -> EntityType.Builder
            .of(TyphoonSpirit::new, MobCategory.MONSTER)
            .sized(1.2F, 2.4F)
            .eyeHeight(1.6F)
            .clientTrackingRange(10)
            .build(ResourceKey.create(Registries.ENTITY_TYPE,
                Identifier.fromNamespaceAndPath(HillysillyMod.MODID, TYPHOON_ID))));

    /**
     * What it throws. A thrown-item projectile rather than a bespoke one, so
     * vanilla's own renderer draws it and the mod needs no second renderer -
     * the item below is only ever a sprite for this to wear.
     */
    public static final RegistryObject<EntityType<WaterBall>> WATER_BALL =
        ENTITIES.register(WATER_BALL_ID, () -> EntityType.Builder
            .<WaterBall>of(WaterBall::new, MobCategory.MISC)
            .sized(0.4F, 0.4F)
            .clientTrackingRange(4)
            .updateInterval(10)
            .build(ResourceKey.create(Registries.ENTITY_TYPE,
                Identifier.fromNamespaceAndPath(HillysillyMod.MODID, WATER_BALL_ID))));

    /**
     * A thrown boomerang - see {@link BoomerangProjectile}.
     *
     * <p>Tracked further out than a water ball because it is expected to come
     * back: the return leg starts around sixteen blocks away, and a range
     * shorter than that would have the thing vanish at the top of its arc and
     * reappear on the way home.
     */
    public static final RegistryObject<EntityType<BoomerangProjectile>> BOOMERANG =
        ENTITIES.register(BOOMERANG_ID, () -> EntityType.Builder
            .<BoomerangProjectile>of(BoomerangProjectile::new, MobCategory.MISC)
            .sized(0.5F, 0.5F)
            .clientTrackingRange(8)
            .updateInterval(2)
            .build(ResourceKey.create(Registries.ENTITY_TYPE,
                Identifier.fromNamespaceAndPath(HillysillyMod.MODID, BOOMERANG_ID))));

    /** The sprite a water ball is drawn as. Not obtainable; not in any tab. */
    public static final RegistryObject<Item> WATER_BALL_ITEM =
        ITEMS.register(WATER_BALL_ID, () -> new Item(
            new Item.Properties().setId(ITEMS.key(WATER_BALL_ID))));

    /** Long, thin, and conductive. See {@link ElectricEel}. */
    public static final RegistryObject<EntityType<ElectricEel>> ELECTRIC_EEL =
        ENTITIES.register(EEL_ID, () -> EntityType.Builder
            .of(ElectricEel::new, MobCategory.MONSTER)
            .sized(0.7F, 0.7F)
            .eyeHeight(0.4F)
            .clientTrackingRange(8)
            .build(ResourceKey.create(Registries.ENTITY_TYPE,
                Identifier.fromNamespaceAndPath(HillysillyMod.MODID, EEL_ID))));

    /** Hunts whatever is already bleeding. See {@link Shark}. */
    public static final RegistryObject<EntityType<Shark>> SHARK =
        ENTITIES.register(SHARK_ID, () -> EntityType.Builder
            .of(Shark::new, MobCategory.MONSTER)
            .sized(1.4F, 1.1F)
            .eyeHeight(0.7F)
            .clientTrackingRange(10)
            .build(ResourceKey.create(Registries.ENTITY_TYPE,
                Identifier.fromNamespaceAndPath(HillysillyMod.MODID, SHARK_ID))));

    /** Small, sideways, and in numbers. See {@link Crab}. */
    public static final RegistryObject<EntityType<Crab>> CRAB =
        ENTITIES.register(CRAB_ID, () -> EntityType.Builder
            .of(Crab::new, MobCategory.MONSTER)
            .sized(0.9F, 0.5F)
            .eyeHeight(0.4F)
            .clientTrackingRange(8)
            .build(ResourceKey.create(Registries.ENTITY_TYPE,
                Identifier.fromNamespaceAndPath(HillysillyMod.MODID, CRAB_ID))));

    /**
     * A drifting hazard. See {@link Jellyfish}.
     * <p>
     * The only WATER_AMBIENT in the mod, and the category is doing real work:
     * ambient mobs get their own spawn cap and their own budget, so a field of
     * these cannot crowd out the monsters that make the dimension dangerous.
     */
    public static final RegistryObject<EntityType<Jellyfish>> JELLYFISH =
        ENTITIES.register(JELLYFISH_ID, () -> EntityType.Builder
            .of(Jellyfish::new, MobCategory.WATER_AMBIENT)
            .sized(0.9F, 1.0F)
            .eyeHeight(0.7F)
            .clientTrackingRange(8)
            .build(ResourceKey.create(Registries.ENTITY_TYPE,
                Identifier.fromNamespaceAndPath(HillysillyMod.MODID, JELLYFISH_ID))));

    /** Waits, then lunges. See {@link Anglerfish}. */
    public static final RegistryObject<EntityType<Anglerfish>> ANGLERFISH =
        ENTITIES.register(ANGLERFISH_ID, () -> EntityType.Builder
            .of(Anglerfish::new, MobCategory.MONSTER)
            .sized(1.0F, 0.9F)
            .eyeHeight(0.6F)
            .clientTrackingRange(8)
            .build(ResourceKey.create(Registries.ENTITY_TYPE,
                Identifier.fromNamespaceAndPath(HillysillyMod.MODID, ANGLERFISH_ID))));

    /** Harmless alone, a problem in threes. See {@link Barracuda}. */
    public static final RegistryObject<EntityType<Barracuda>> BARRACUDA =
        ENTITIES.register(BARRACUDA_ID, () -> EntityType.Builder
            .of(Barracuda::new, MobCategory.MONSTER)
            .sized(0.6F, 0.5F)
            .eyeHeight(0.3F)
            .clientTrackingRange(8)
            .build(ResourceKey.create(Registries.ENTITY_TYPE,
                Identifier.fromNamespaceAndPath(HillysillyMod.MODID, BARRACUDA_ID))));

    /** Only hittable while it is out of the shell. See {@link HermitCrab}. */
    public static final RegistryObject<EntityType<HermitCrab>> HERMIT_CRAB =
        ENTITIES.register(HERMIT_CRAB_ID, () -> EntityType.Builder
            .of(HermitCrab::new, MobCategory.MONSTER)
            .sized(0.8F, 0.8F)
            .eyeHeight(0.6F)
            .clientTrackingRange(8)
            .build(ResourceKey.create(Registries.ENTITY_TYPE,
                Identifier.fromNamespaceAndPath(HillysillyMod.MODID, HERMIT_CRAB_ID))));

    /** The one thing down there not hunting you. See {@link Coelacanth}. */
    public static final RegistryObject<EntityType<Coelacanth>> COELACANTH =
        ENTITIES.register(COELACANTH_ID, () -> EntityType.Builder
            .of(Coelacanth::new, MobCategory.WATER_CREATURE)
            .sized(0.9F, 0.6F)
            .eyeHeight(0.4F)
            .clientTrackingRange(8)
            .build(ResourceKey.create(Registries.ENTITY_TYPE,
                Identifier.fromNamespaceAndPath(HillysillyMod.MODID, COELACANTH_ID))));

    // -- the deep ocean ----------------------------------------------------
    //
    // The graveyard keeps three skeletons that are the same animal at three
    // sizes - see {@link BoneSwimmer} - so the only thing differing between
    // those three registrations is the box. Each box is sized to the layer
    // definition it is drawn with rather than to a round number: a hitbox
    // smaller than the model is what makes a large mob feel like it is
    // cheating, and one larger than the model makes a small mob impossible
    // to miss.

    /** Small, quick and in fives. See {@link SkeletonFish}. */
    public static final RegistryObject<EntityType<SkeletonFish>> SKELETON_FISH =
        ENTITIES.register(SKELETON_FISH_ID, () -> EntityType.Builder
            .of(SkeletonFish::new, MobCategory.MONSTER)
            .sized(0.9F, 0.5F)
            .eyeHeight(0.3F)
            .clientTrackingRange(8)
            .build(key(SKELETON_FISH_ID)));

    /** See {@link SkeletonShark}. */
    public static final RegistryObject<EntityType<SkeletonShark>> SKELETON_SHARK =
        ENTITIES.register(SKELETON_SHARK_ID, () -> EntityType.Builder
            .of(SkeletonShark::new, MobCategory.MONSTER)
            .sized(1.5F, 1.5F)
            .eyeHeight(0.6F)
            .clientTrackingRange(10)
            .build(key(SKELETON_SHARK_ID)));

    /**
     * Four and a half blocks through and eighteen long. See {@link SkeletonWhale}.
     *
     * <p>This is only the middle of the ribcage - 4.6 across and 4.6 high,
     * which is the cage's own section in {@link BoneSwimmerModel}. A hitbox is
     * square in plan and the animal is four times longer than it is wide, so
     * the rest of it - skull, the tapering ends of the cage, tail, fluke and
     * fins - is a string of part hitboxes the whale carries and moves itself,
     * the way the ender dragon does. This box is also what the whale collides
     * with the world by, which is why it is the body's width and not the
     * fins' span.
     */
    public static final RegistryObject<EntityType<SkeletonWhale>> SKELETON_WHALE =
        ENTITIES.register(SKELETON_WHALE_ID, () -> EntityType.Builder
            .of(SkeletonWhale::new, MobCategory.MONSTER)
            .sized(4.6F, 4.6F)
            .eyeHeight(2.4F)
            .clientTrackingRange(12)
            .build(key(SKELETON_WHALE_ID)));

    /**
     * A drowned sailor in drowned mithril. See {@link LostSoul}.
     * <p>
     * Sized exactly as a drowned is, because it is drawn with the drowned
     * model: the box and the model have to agree, and only one of the two is
     * ours to change.
     */
    public static final RegistryObject<EntityType<LostSoul>> LOST_SOUL =
        ENTITIES.register(LOST_SOUL_ID, () -> EntityType.Builder
            .of(LostSoul::new, MobCategory.MONSTER)
            .sized(0.6F, 1.95F)
            .eyeHeight(1.74F)
            .clientTrackingRange(8)
            .build(key(LOST_SOUL_ID)));

    /** Plankton with a grudge. See {@link VentFeeder}. */
    public static final RegistryObject<EntityType<VentFeeder>> VENT_FEEDER =
        ENTITIES.register(VENT_FEEDER_ID, () -> EntityType.Builder
            .of(VentFeeder::new, MobCategory.MONSTER)
            .sized(0.5F, 0.4F)
            .eyeHeight(0.25F)
            .clientTrackingRange(6)
            .build(key(VENT_FEEDER_ID)));

    /** See {@link RockGolem}. */
    public static final RegistryObject<EntityType<RockGolem>> ROCK_GOLEM =
        ENTITIES.register(ROCK_GOLEM_ID, () -> EntityType.Builder
            .of(RockGolem::new, MobCategory.MONSTER)
            // as wide as the shoulders, since the reshape to a redstone-golem build
            .sized(2.0F, 2.0F)
            .eyeHeight(1.5F)
            .clientTrackingRange(10)
            .build(key(ROCK_GOLEM_ID)));

    /** Half again the size of one. See {@link LavaGolem}. */
    public static final RegistryObject<EntityType<LavaGolem>> LAVA_GOLEM =
        ENTITIES.register(LAVA_GOLEM_ID, () -> EntityType.Builder
            .of(LavaGolem::new, MobCategory.MONSTER)
            .sized(2.8F, 2.9F)
            .eyeHeight(2.2F)
            .clientTrackingRange(12)
            .build(key(LAVA_GOLEM_ID)));

    /** For getting a look at one without going to find the Deep Sea first. */
    public static final RegistryObject<Item> SEA_DRAGON_SPAWN_EGG =
        ITEMS.register(SEA_DRAGON_ID + "_spawn_egg", () -> new Item(
            new Item.Properties()
                .setId(ITEMS.key(SEA_DRAGON_ID + "_spawn_egg"))
                .spawnEgg(SEA_DRAGON.get())));

    public static final RegistryObject<Item> MERFOLK_SPAWN_EGG =
        ITEMS.register(MERFOLK_ID + "_spawn_egg", () -> new Item(
            new Item.Properties()
                .setId(ITEMS.key(MERFOLK_ID + "_spawn_egg"))
                .spawnEgg(MERFOLK.get())));

    public static final RegistryObject<Item> TORTOISE_SPAWN_EGG =
        ITEMS.register(TORTOISE_ID + "_spawn_egg", () -> new Item(
            new Item.Properties()
                .setId(ITEMS.key(TORTOISE_ID + "_spawn_egg"))
                .spawnEgg(TORTOISE.get())));

    public static final RegistryObject<Item> TYPHOON_SPAWN_EGG =
        ITEMS.register(TYPHOON_ID + "_spawn_egg", () -> new Item(
            new Item.Properties()
                .setId(ITEMS.key(TYPHOON_ID + "_spawn_egg"))
                .spawnEgg(TYPHOON_SPIRIT.get())));

    public static final RegistryObject<Item> EEL_SPAWN_EGG =
        ITEMS.register(EEL_ID + "_spawn_egg", () -> new Item(
            new Item.Properties()
                .setId(ITEMS.key(EEL_ID + "_spawn_egg"))
                .spawnEgg(ELECTRIC_EEL.get())));

    public static final RegistryObject<Item> SHARK_SPAWN_EGG =
        ITEMS.register(SHARK_ID + "_spawn_egg", () -> new Item(
            new Item.Properties()
                .setId(ITEMS.key(SHARK_ID + "_spawn_egg"))
                .spawnEgg(SHARK.get())));

    public static final RegistryObject<Item> CRAB_SPAWN_EGG =
        ITEMS.register(CRAB_ID + "_spawn_egg", () -> new Item(
            new Item.Properties()
                .setId(ITEMS.key(CRAB_ID + "_spawn_egg"))
                .spawnEgg(CRAB.get())));

    public static final RegistryObject<Item> JELLYFISH_SPAWN_EGG =
        ITEMS.register(JELLYFISH_ID + "_spawn_egg", () -> new Item(
            new Item.Properties()
                .setId(ITEMS.key(JELLYFISH_ID + "_spawn_egg"))
                .spawnEgg(JELLYFISH.get())));

    public static final RegistryObject<Item> ANGLERFISH_SPAWN_EGG =
        ITEMS.register(ANGLERFISH_ID + "_spawn_egg", () -> new Item(
            new Item.Properties()
                .setId(ITEMS.key(ANGLERFISH_ID + "_spawn_egg"))
                .spawnEgg(ANGLERFISH.get())));

    public static final RegistryObject<Item> BARRACUDA_SPAWN_EGG =
        ITEMS.register(BARRACUDA_ID + "_spawn_egg", () -> new Item(
            new Item.Properties()
                .setId(ITEMS.key(BARRACUDA_ID + "_spawn_egg"))
                .spawnEgg(BARRACUDA.get())));

    public static final RegistryObject<Item> HERMIT_CRAB_SPAWN_EGG =
        ITEMS.register(HERMIT_CRAB_ID + "_spawn_egg", () -> new Item(
            new Item.Properties()
                .setId(ITEMS.key(HERMIT_CRAB_ID + "_spawn_egg"))
                .spawnEgg(HERMIT_CRAB.get())));

    public static final RegistryObject<Item> COELACANTH_SPAWN_EGG =
        ITEMS.register(COELACANTH_ID + "_spawn_egg", () -> new Item(
            new Item.Properties()
                .setId(ITEMS.key(COELACANTH_ID + "_spawn_egg"))
                .spawnEgg(COELACANTH.get())));

    public static final RegistryObject<Item> SKELETON_FISH_SPAWN_EGG =
        spawnEgg(SKELETON_FISH_ID, SKELETON_FISH);
    public static final RegistryObject<Item> SKELETON_SHARK_SPAWN_EGG =
        spawnEgg(SKELETON_SHARK_ID, SKELETON_SHARK);
    public static final RegistryObject<Item> SKELETON_WHALE_SPAWN_EGG =
        spawnEgg(SKELETON_WHALE_ID, SKELETON_WHALE);
    public static final RegistryObject<Item> LOST_SOUL_SPAWN_EGG =
        spawnEgg(LOST_SOUL_ID, LOST_SOUL);
    public static final RegistryObject<Item> VENT_FEEDER_SPAWN_EGG =
        spawnEgg(VENT_FEEDER_ID, VENT_FEEDER);
    public static final RegistryObject<Item> ROCK_GOLEM_SPAWN_EGG =
        spawnEgg(ROCK_GOLEM_ID, ROCK_GOLEM);
    public static final RegistryObject<Item> LAVA_GOLEM_SPAWN_EGG =
        spawnEgg(LAVA_GOLEM_ID, LAVA_GOLEM);

    private EntityContent() {}

    /**
     * The registry key an entity type is built with.
     *
     * <p>The twelve above each write this out longhand. It is the same three
     * lines every time, and the deep ocean wanted seven more of them.
     */
    private static ResourceKey<EntityType<?>> key(String id) {
        return ResourceKey.create(Registries.ENTITY_TYPE,
            Identifier.fromNamespaceAndPath(HillysillyMod.MODID, id));
    }

    /** The same argument, for the egg that spawns one. */
    private static RegistryObject<Item> spawnEgg(
            String id, RegistryObject<? extends EntityType<?>> type) {
        String eggId = id + "_spawn_egg";
        return ITEMS.register(eggId, () -> new Item(
            new Item.Properties().setId(ITEMS.key(eggId)).spawnEgg(type.get())));
    }

    /** Called from the mod constructor. */
    public static void register(net.minecraftforge.eventbus.api.bus.BusGroup modBusGroup) {
        ENTITIES.register(modBusGroup);
        ITEMS.register(modBusGroup);
        // fired after registration and before common setup, on its own bus
        EntityAttributeCreationEvent.BUS.addListener(EntityContent::attributes);
    }

    private static void attributes(EntityAttributeCreationEvent event) {
        event.put(SEA_DRAGON.get(), SeaDragon.createAttributes().build());
        event.put(MERFOLK.get(), Merfolk.createAttributes().build());
        event.put(TORTOISE.get(), Tortoise.createAttributes().build());
        event.put(TYPHOON_SPIRIT.get(), TyphoonSpirit.createAttributes().build());
        event.put(ELECTRIC_EEL.get(), ElectricEel.createAttributes().build());
        event.put(SHARK.get(), Shark.createAttributes().build());
        event.put(CRAB.get(), Crab.createAttributes().build());
        event.put(JELLYFISH.get(), Jellyfish.createAttributes().build());
        event.put(ANGLERFISH.get(), Anglerfish.createAttributes().build());
        event.put(BARRACUDA.get(), Barracuda.createAttributes().build());
        event.put(HERMIT_CRAB.get(), HermitCrab.createAttributes().build());
        event.put(COELACANTH.get(), Coelacanth.createAttributes().build());
        event.put(SKELETON_FISH.get(), SkeletonFish.createAttributes().build());
        event.put(SKELETON_SHARK.get(), SkeletonShark.createAttributes().build());
        event.put(SKELETON_WHALE.get(), SkeletonWhale.createAttributes().build());
        event.put(LOST_SOUL.get(), LostSoul.createAttributes().build());
        event.put(VENT_FEEDER.get(), VentFeeder.createAttributes().build());
        event.put(ROCK_GOLEM.get(), RockGolem.createAttributes().build());
        event.put(LAVA_GOLEM.get(), LavaGolem.createAttributes().build());
    }

    /**
     * Where the game is allowed to try putting one.
     * <p>
     * IN_WATER with a NO_DETECTION heightmap is what every swimming mob uses:
     * the surface is irrelevant when the whole world is water, and the dragon's
     * own {@link SeaDragon#checkSpawnRules} is what keeps it in the Deep Sea.
     */
    /**
     * Standing on the seabed: in water, with something solid underfoot.
     *
     * <p>Vanilla has no placement for this. {@code ON_GROUND} is the obvious
     * one and it is wrong: it refuses any spawn block, and the block above it,
     * that holds fluid - so a walker whose own spawn rule asks for water could
     * never be placed at all, and the crabs, the tortoise, the lost souls and
     * both golems never spawned. {@code IN_WATER} gets the water right but
     * would put them in open water with nothing to stand on.
     */
    private static final SpawnPlacementType ON_SEABED = (level, pos, type) -> {
        if (type == null || !level.getWorldBorder().isWithinBounds(pos)) {
            return false;
        }
        BlockPos below = pos.below();
        return level.getFluidState(pos).is(FluidTags.WATER)
            && level.getBlockState(below).isFaceSturdy(level, below, Direction.UP);
    };

    /**
     * The top of the Deep Sea's water column, where the vanilla fish shoal and
     * the drowned are kept out: everything at or above this height.
     */
    private static final int SHOAL_MIN_Y = 250;

    /**
     * Vanilla's fish, allowed anywhere in the Deep Sea's water at or above
     * {@link #SHOAL_MIN_Y}.
     *
     * <p>Their own rule only lets them spawn within thirteen blocks of sea
     * level, which here is y 307 to 320 - a thin skin at the very top of a
     * four-hundred-block sea. This is OR'd onto that rule rather than replacing
     * it, so the overworld's fish are exactly as vanilla has them and this
     * adds the band below instead of moving it. Which biomes they are offered
     * in is the {@code add_surface_fish} biome modifier.
     */
    private static boolean inShoals(final EntityType<?> type,
                                    final ServerLevelAccessor level,
                                    final EntitySpawnReason reason,
                                    final BlockPos pos, final RandomSource random) {
        return level.getLevel().dimension() == DeepSea.LEVEL
            && pos.getY() >= SHOAL_MIN_Y
            && level.getFluidState(pos).is(FluidTags.WATER);
    }

    /**
     * Keeps drowned out of the same band, AND'd onto their own rule so they
     * spawn exactly as before everywhere else.
     */
    private static boolean belowShoals(final EntityType<?> type,
                                       final ServerLevelAccessor level,
                                       final EntitySpawnReason reason,
                                       final BlockPos pos, final RandomSource random) {
        return level.getLevel().dimension() != DeepSea.LEVEL
            || pos.getY() < SHOAL_MIN_Y;
    }

    public static void spawnPlacements(SpawnPlacementRegisterEvent event) {
        event.register(SEA_DRAGON.get(), SpawnPlacementTypes.IN_WATER,
            Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, SeaDragon::checkSpawnRules,
            SpawnPlacementRegisterEvent.Operation.REPLACE);
        event.register(MERFOLK.get(), SpawnPlacementTypes.IN_WATER,
            Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Merfolk::checkSpawnRules,
            SpawnPlacementRegisterEvent.Operation.REPLACE);
        event.register(ELECTRIC_EEL.get(), SpawnPlacementTypes.IN_WATER,
            Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, ElectricEel::checkSpawnRules,
            SpawnPlacementRegisterEvent.Operation.REPLACE);
        event.register(SHARK.get(), SpawnPlacementTypes.IN_WATER,
            Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Shark::checkSpawnRules,
            SpawnPlacementRegisterEvent.Operation.REPLACE);
        // the crab walks the seabed rather than swimming over it
        event.register(CRAB.get(), ON_SEABED,
            Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Crab::checkSpawnRules,
            SpawnPlacementRegisterEvent.Operation.REPLACE);
        event.register(JELLYFISH.get(), SpawnPlacementTypes.IN_WATER,
            Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Jellyfish::checkSpawnRules,
            SpawnPlacementRegisterEvent.Operation.REPLACE);
        event.register(ANGLERFISH.get(), SpawnPlacementTypes.IN_WATER,
            Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Anglerfish::checkSpawnRules,
            SpawnPlacementRegisterEvent.Operation.REPLACE);
        event.register(BARRACUDA.get(), SpawnPlacementTypes.IN_WATER,
            Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Barracuda::checkSpawnRules,
            SpawnPlacementRegisterEvent.Operation.REPLACE);
        // the hermit crab walks the floor, and its shell wants something
        // to sit on for the disguise to work at all
        event.register(HERMIT_CRAB.get(), ON_SEABED,
            Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, HermitCrab::checkSpawnRules,
            SpawnPlacementRegisterEvent.Operation.REPLACE);
        event.register(COELACANTH.get(), SpawnPlacementTypes.IN_WATER,
            Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Coelacanth::checkSpawnRules,
            SpawnPlacementRegisterEvent.Operation.REPLACE);
        // it flies, so nothing about the floor applies
        event.register(TYPHOON_SPIRIT.get(), SpawnPlacementTypes.NO_RESTRICTIONS,
            Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, TyphoonSpirit::checkSpawnRules,
            SpawnPlacementRegisterEvent.Operation.REPLACE);
        // on the seabed, unlike the swimmers: it walks the floor
        event.register(TORTOISE.get(), ON_SEABED,
            Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Tortoise::checkSpawnRules,
            SpawnPlacementRegisterEvent.Operation.REPLACE);

        // The graveyard swims; the vent fields mostly walk.
        event.register(SKELETON_FISH.get(), SpawnPlacementTypes.IN_WATER,
            Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BoneSwimmer::checkSpawnRules,
            SpawnPlacementRegisterEvent.Operation.REPLACE);
        event.register(SKELETON_SHARK.get(), SpawnPlacementTypes.IN_WATER,
            Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BoneSwimmer::checkSpawnRules,
            SpawnPlacementRegisterEvent.Operation.REPLACE);
        event.register(SKELETON_WHALE.get(), SpawnPlacementTypes.IN_WATER,
            Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BoneSwimmer::checkSpawnRules,
            SpawnPlacementRegisterEvent.Operation.REPLACE);
        event.register(VENT_FEEDER.get(), SpawnPlacementTypes.IN_WATER,
            Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, VentFeeder::checkSpawnRules,
            SpawnPlacementRegisterEvent.Operation.REPLACE);
        // A lost soul is a drowned, and walks the floor the way one does.
        event.register(LOST_SOUL.get(), ON_SEABED,
            Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, LostSoul::checkSpawnRules,
            SpawnPlacementRegisterEvent.Operation.REPLACE);
        event.register(ROCK_GOLEM.get(), ON_SEABED,
            Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, StoneGolem::checkSpawnRules,
            SpawnPlacementRegisterEvent.Operation.REPLACE);
        event.register(LAVA_GOLEM.get(), ON_SEABED,
            Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, StoneGolem::checkSpawnRules,
            SpawnPlacementRegisterEvent.Operation.REPLACE);

        // Vanilla's own mobs, adjusted for the Deep Sea only: the fish widened
        // down to y 250, the drowned kept below it.
        event.register(EntityTypes.COD, EntityContent::inShoals,
            SpawnPlacementRegisterEvent.Operation.OR);
        event.register(EntityTypes.SALMON, EntityContent::inShoals,
            SpawnPlacementRegisterEvent.Operation.OR);
        event.register(EntityTypes.PUFFERFISH, EntityContent::inShoals,
            SpawnPlacementRegisterEvent.Operation.OR);
        event.register(EntityTypes.TROPICAL_FISH, EntityContent::inShoals,
            SpawnPlacementRegisterEvent.Operation.OR);
        event.register(EntityTypes.DROWNED, EntityContent::belowShoals,
            SpawnPlacementRegisterEvent.Operation.AND);
    }
}
