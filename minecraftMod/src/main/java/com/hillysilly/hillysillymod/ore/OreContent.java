package com.hillysilly.hillysillymod.ore;

import com.hillysilly.hillysillymod.HillysillyMod;
import com.hillysilly.hillysillymod.block.BlockContent;
import com.hillysilly.hillysillymod.food.FoodContent;
import com.hillysilly.hillysillymod.trophy.TrophyContent;
import com.hillysilly.hillysillymod.ability.Abilities;
import com.hillysilly.hillysillymod.ability.Ability;
import com.hillysilly.hillysillymod.ability.AbilityParams;
import com.hillysilly.hillysillymod.dimension.DeepSeaKeyItem;
import com.hillysilly.hillysillymod.survey.SurveyStaffItem;
import com.hillysilly.hillysillymod.weapon.BoomerangItem;
import com.hillysilly.hillysillymod.weapon.ElectricEelRod;
import com.hillysilly.hillysillymod.weapon.WeaponContent;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.HoeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.ShovelItem;
import net.minecraft.world.item.SmithingTemplateItem;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.Weapon;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAsset;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DropExperienceBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Registers a block, item, tool and armour set for every ore definition found
 * on the classpath.
 * <p>
 * This all happens in a static initialiser because Forge's deferred registers
 * have to be populated before the registry events fire, which is earlier than
 * any world or data pack exists. {@link HillysillyMod} touches this class from
 * its constructor to make that happen at a predictable moment.
 * <p>
 * The numbers come from the JSON; the attack damage and speed baselines below
 * are the vanilla diamond ones, so an ore's own {@code attack_damage_bonus} is
 * what sets it apart - the same way vanilla tiers differ from each other.
 */
public final class OreContent {
    private static final float SWORD_DAMAGE = 3.0F, SWORD_SPEED = -2.4F;
    private static final float PICKAXE_DAMAGE = 1.0F, PICKAXE_SPEED = -2.8F;
    private static final float AXE_DAMAGE = 5.0F, AXE_SPEED = -3.0F;
    private static final float SHOVEL_DAMAGE = 1.5F, SHOVEL_SPEED = -3.0F;
    private static final float HOE_DAMAGE = -3.0F, HOE_SPEED = 0.0F;
    // vanilla's trident is a flat 8.0, which is this baseline plus the 3.0
    // bonus a diamond-grade ore carries
    private static final float TRIDENT_DAMAGE = 5.0F, TRIDENT_SPEED = -2.9F;

    // The three weapon classes vanilla has no equivalent of. Their baselines
    // are set against the five above rather than invented, because that is the
    // only thing a player can compare them to.
    //
    // A scythe sits between a sword and an axe on both numbers - 1.3 swings a
    // second against 1.6 and 1.0 - which puts its damage per second between
    // theirs as well. It is the middle of a range that already existed.
    private static final float SCYTHE_DAMAGE = 4.0F, SCYTHE_SPEED = -2.7F;

    // A dagger gives up half a sword's bonus damage for the fastest swing rate
    // that is worth having. -2.0 is 2.0 swings a second, and that number is not
    // a taste: a hit sets invulnerableTime to 20 and a second hit is discarded
    // while that is above 10, so swings closer together than ten ticks land
    // inside the last one's invulnerability and do nothing at all. Anything
    // faster would read as "fast" on the tooltip and be strictly worse in a
    // fight - the same floor the electrocuted effect's interval runs into.
    private static final float DAGGER_DAMAGE = 1.5F, DAGGER_SPEED = -2.0F;

    // A boomerang is deliberately poor in the hand. What it is for happens
    // after it leaves - see BoomerangItem - and a club that was also a fine
    // sword would make the throw a formality.
    private static final float BOOMERANG_DAMAGE = 1.0F, BOOMERANG_SPEED = -2.8F;

    /**
     * What one hit in flight is worth, before the ore's own bonus.
     * <p>
     * Higher than the melee baseline and lower than a sword's, because it is
     * the whole of what the weapon does: a throw that hits three things is
     * worth more than a swing that hits one, and the per-hit number is what
     * keeps that from being simply better.
     */
    private static final float BOOMERANG_THROWN_DAMAGE = 2.5F;

    public static final DeferredRegister<Block> BLOCKS =
        DeferredRegister.create(ForgeRegistries.BLOCKS, HillysillyMod.MODID);
    public static final DeferredRegister<Item> ITEMS =
        DeferredRegister.create(ForgeRegistries.ITEMS, HillysillyMod.MODID);
    public static final DeferredRegister<CreativeModeTab> CREATIVE_MODE_TABS =
        DeferredRegister.create(Registries.CREATIVE_MODE_TAB, HillysillyMod.MODID);

    /**
     * The items that answer to no schema, in the order the creative tab shows
     * them.
     *
     * <p>Everything else in the tab arrives through a loop - every ore's gear,
     * every trophy, every cut of meat - so adding one is nothing anybody has to
     * remember. These five are each their own thing, and they used to be named
     * one at a time in the tab as well as registered one at a time above it.
     * Two lists of the same five is one list too many: acid glue went in with
     * the ritual, was registered, was craftable, had its texture and its model,
     * and was invisible in creative because the second list had not been
     * touched. So {@link #oneOff} does both, and the tab iterates this.
     *
     * <p>Declared <b>above</b> the fields that fill it, because static fields
     * initialise in source order and a list declared below them is still null
     * when the first one registers - the fault that took the mod down in its
     * own constructor once already.
     */
    private static final List<RegistryObject<Item>> ONE_OFFS = new ArrayList<>();

    /**
     * A debugging aid rather than ore content: left click clears rock so veins
     * are visible, right click tallies the ores around you. See
     * {@link SurveyStaffItem}.
     */
    public static final RegistryObject<Item> SURVEY_STAFF =
        oneOff("survey_staff", id -> new SurveyStaffItem(
            itemProperties(id).stacksTo(1)));

    /**
     * A fishing rod that carries a charge down its line - see
     * {@link ElectricEelRod}. Registered here beside the other one-off items
     * rather than in {@code weapondefs}: the weapon schema is about damage
     * and swing speed, and this has neither.
     */
    public static final RegistryObject<Item> ELECTRIC_EEL_ROD =
        oneOff("electric_eel_rod", id -> new ElectricEelRod(
            itemProperties(id).stacksTo(1).durability(160),
            ElectricEelRod.Charge.EEL));

    /**
     * The eel rod rebuilt in tungsten and titanium: 20 damage a second into
     * whatever it has hooked, a bobber thrown twice as fast, and ten thousand
     * uses. Drawn as a 3D model in the plate armour's metals - see
     * {@code orekit/eel_rod3d.py}.
     */
    public static final RegistryObject<Item> TUNGSTEN_TITANIUM_EEL_ROD =
        oneOff("tungsten_titanium_eel_rod", id -> new ElectricEelRod(
            itemProperties(id).stacksTo(1).durability(10000),
            ElectricEelRod.Charge.TUNGSTEN_TITANIUM));

    // Tungsten-titanium alloy and what it builds - the recipes and sprites
    // are in orekit/alloy.py. Both alloys and the reactor shrug off fire and
    // lava the way netherite does: there is ancient debris in all of them.

    /** Three of each metal and three ancient debris, crafted - not yet tempered. */
    public static final RegistryObject<Item> WEAK_TUNGSTEN_TITANIUM_ALLOY =
        oneOff("weak_tungsten_titanium_alloy", id -> new Item(
            itemProperties(id).fireResistant()));

    /** The weak alloy, tempered against an iron block on a smithing table. */
    public static final RegistryObject<Item> TUNGSTEN_TITANIUM_ALLOY =
        oneOff("tungsten_titanium_alloy", id -> new Item(
            itemProperties(id).fireResistant()));

    /** A titanium ingot with gold worked into it on a smithing table. */
    public static final RegistryObject<Item> GOLD_TITANIUM_ALLOY =
        oneOff("gold_titanium_alloy", id -> new Item(itemProperties(id)));

    /** Sunken silver on wood, a copper chip and two redstone torches. */
    public static final RegistryObject<Item> SILVER_CIRCUIT =
        oneOff("silver_circuit", id -> new Item(itemProperties(id)));

    /** A nether star in a housing of alloy, wired up by four circuits. */
    public static final RegistryObject<Item> NETHER_STAR_REACTOR =
        oneOff("nether_star_reactor", id -> new Item(
            itemProperties(id).fireResistant().rarity(net.minecraft.world.item.Rarity.RARE)));

    /** A redstone block between two sticky pistons, cased in six sunken silver. */
    public static final RegistryObject<Item> MOTOR =
        oneOff("motor", id -> new Item(itemProperties(id)));

    /** Three typhoon rods down a column of copper: the storm, bottled. */
    public static final RegistryObject<Item> TYPHOON_COOLANT =
        oneOff("typhoon_coolant", id -> new Item(itemProperties(id)));

    /** Two eyes of ender set in seven enderite: the Mechanical helmet's sight. */
    public static final RegistryObject<Item> ENDER_GOGGLES =
        oneOff("ender_goggles", id -> new Item(itemProperties(id)));

    /**
     * Dropped by half the elder guardians that die - see
     * {@code com.hillysilly.hillysillymod.loot.AddItemModifier} - and the one
     * ingredient of the {@link #DEEP_SEA_KEY} that cannot be farmed.
     */
    public static final RegistryObject<Item> ELDER_GUARDIAN_EYE =
        oneOff("elder_guardian_eye", id -> new Item(itemProperties(id)));

    /**
     * Slime and a jellyfish's venom sac. The fourth step of the turtle-shell
     * ritual - see
     * {@link com.hillysilly.hillysillymod.turtle.TurtleRitual} - and nothing
     * else: it has no use in hand and no recipe it is an ingredient of.
     * Registered here with the other one-off items for the reason the eel rod
     * is, which is that no existing schema has anything to say about it.
     */
    public static final RegistryObject<Item> ACID_GLUE =
        oneOff("acid_glue", id -> new Item(itemProperties(id)));

    /**
     * Crafted from a heart of the sea, seven gold blocks and an elder
     * guardian's eye. Right click to cross into the underwater dimension and
     * back out again - see {@link DeepSeaKeyItem}.
     */
    /**
     * What a clam is worth opening. Dropped by nothing else - see
     * {@code data/hillysillymod/loot_table/entities/clam.json} - and used by
     * nothing else either, for now: it is the reef's souvenir.
     */
    public static final RegistryObject<Item> PEARL =
        oneOff("pearl", id -> new Item(itemProperties(id)));

    /**
     * Reads the seafloor's y off the world - the number every rung of the
     * armour ladder is written as. See {@link
     * com.hillysilly.hillysillymod.sea.DepthMeterItem}.
     */
    public static final RegistryObject<Item> DEPTH_METER =
        oneOff("depth_meter", id -> new com.hillysilly.hillysillymod.sea
            .DepthMeterItem(itemProperties(id).stacksTo(1)));

    public static final RegistryObject<Item> DEEP_SEA_KEY =
        oneOff("deep_sea_key", id -> new DeepSeaKeyItem(
            itemProperties(id).stacksTo(1).rarity(Rarity.RARE)));

    private static final List<OreEntry> ENTRIES = registerAll();

    /** One tab holding every ore's blocks, drops, tools and armour. */
    public static final RegistryObject<CreativeModeTab> ORE_TAB =
        CREATIVE_MODE_TABS.register("ores", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup." + HillysillyMod.MODID + ".ores"))
            .icon(() -> ENTRIES.isEmpty()
                ? Items.STONE.getDefaultInstance()
                : ENTRIES.getFirst().icon().get().getDefaultInstance())
            .displayItems((parameters, output) -> {
                // Every one of these arrives through a loop, so nothing here
                // has to be kept in step with a registration by hand.
                for (RegistryObject<Item> item : ONE_OFFS) {
                    output.accept(item.get());
                }
                for (var weapon : WeaponContent.entries()) {
                    output.accept(weapon.item().get());
                }
                for (var placed : WeaponContent.placedItems()) {
                    output.accept(placed.get());
                }
                for (var block : BlockContent.entries()) {
                    output.accept(block.item().get());
                }
                for (var trophy : TrophyContent.entries()) {
                    output.accept(trophy.get());
                }
                for (var cut : FoodContent.entries()) {
                    output.accept(cut.item().get());
                }
                for (var reef : com.hillysilly.hillysillymod.reef.ReefContent.tabItems()) {
                    output.accept(reef.get());
                }
                for (var deep : com.hillysilly.hillysillymod.deep.DeepContent.tabItems()) {
                    output.accept(deep.get());
                }
                for (var fluid : com.hillysilly.hillysillymod.fluid.FluidContent.tabItems()) {
                    output.accept(fluid.get());
                }
                for (var plate : com.hillysilly.hillysillymod.armor.PlateArmorContent.tabItems()) {
                    output.accept(plate.get());
                }
                for (var cloak : com.hillysilly.hillysillymod.assassin.AssassinContent.tabItems()) {
                    output.accept(cloak.get());
                }
                for (var hub : com.hillysilly.hillysillymod.hub.HubContent.tabItems()) {
                    output.accept(hub.get());
                }
                for (var transform : com.hillysilly.hillysillymod.transform.TransformationContent.tabItems()) {
                    output.accept(transform.get());
                }
                for (var print : com.hillysilly.hillysillymod.blueprint.BlueprintContent.tabItems()) {
                    output.accept(print.get());
                }
                for (OreEntry entry : ENTRIES) {
                    for (RegistryObject<Item> item : entry.tabItems()) {
                        output.accept(item.get());
                    }
                }
            })
            .build());

    private OreContent() {}

    /** Every ore that loaded successfully, in definition order. */
    public static List<OreEntry> entries() {
        return ENTRIES;
    }

    // ------------------------------------------------------------------
    // registration
    // ------------------------------------------------------------------

    private static List<OreEntry> registerAll() {
        List<OreDefinition> definitions = OreDefinitions.loadAll();
        List<OreEntry> entries = new ArrayList<>(definitions.size());
        for (OreDefinition definition : definitions) {
            entries.add(register(definition));
        }
        return List.copyOf(entries);
    }

    private static OreEntry register(OreDefinition definition) {
        String name = definition.name();
        OreDefinition.OreBlock ore = definition.ore();
        List<RegistryObject<Item>> tab = new ArrayList<>();
        // the same items again, split the way abilities are dispatched
        List<RegistryObject<Item>> armorItems = new ArrayList<>();
        List<RegistryObject<Item>> weaponItems = new ArrayList<>();

        UniformInt experience = UniformInt.of(ore.experienceMin(), ore.experienceMax());

        // An alloy-only material has no ore block at all - it is crafted, not mined.
        if (ore.enabled()) {
            RegistryObject<Block> oreBlock = BLOCKS.register(name + "_ore",
                () -> new DropExperienceBlock(experience,
                    oreProperties(name + "_ore", ore, false)));
            tab.add(registerBlockItem(name + "_ore", oreBlock));
        }

        if (ore.deepslateVariant()) {
            String id = "deepslate_" + name + "_ore";
            RegistryObject<Block> deepslate = BLOCKS.register(id,
                () -> new DropExperienceBlock(experience, oreProperties(id, ore, true)));
            tab.add(registerBlockItem(id, deepslate));
        }

        if (definition.storageBlock().enabled()) {
            String id = name + "_block";
            OreDefinition.StorageBlock storage = definition.storageBlock();
            RegistryObject<Block> block = BLOCKS.register(id, () -> {
                BlockBehaviour.Properties properties = BlockBehaviour.Properties.of()
                    .setId(BLOCKS.key(id))
                    .mapColor(MapColor.METAL)
                    .instrument(NoteBlockInstrument.BASEDRUM)
                    .sound(SoundType.METAL)
                    .strength(storage.hardness(), storage.blastResistance());
                if (HarvestLevel.requiresCorrectTool(storage.harvestLevel())) {
                    properties.requiresCorrectToolForDrops();
                }
                return new Block(properties);
            });
            tab.add(registerBlockItem(id, block));
        }

        RegistryObject<Item> drop = registerItem(name);
        tab.add(drop);
        if (ore.rawItem()) {
            tab.add(registerItem("raw_" + name));
        }

        // tools and armour share a repair/crafting tag, written by the generator
        TagKey<Item> materials = itemTag(name + "_tool_materials");

        if (definition.tools().enabled()) {
            OreDefinition.Tools tools = definition.tools();
            ToolMaterial material = new ToolMaterial(
                MiningLevel.incorrectForDrops(tools.miningLevel()),
                tools.durability(),
                tools.miningSpeed(),
                tools.attackDamageBonus(),
                tools.enchantmentValue(),
                materials);

            weaponItems.add(ITEMS.register(name + "_sword", () -> new Item(
                itemProperties(name + "_sword").sword(material, SWORD_DAMAGE, SWORD_SPEED))));
            weaponItems.add(ITEMS.register(name + "_pickaxe", () -> new Item(
                itemProperties(name + "_pickaxe").pickaxe(material, PICKAXE_DAMAGE, PICKAXE_SPEED))));
            weaponItems.add(ITEMS.register(name + "_axe", () -> new AxeItem(
                material, AXE_DAMAGE, AXE_SPEED, itemProperties(name + "_axe"))));
            weaponItems.add(ITEMS.register(name + "_shovel", () -> new ShovelItem(
                material, SHOVEL_DAMAGE, SHOVEL_SPEED, itemProperties(name + "_shovel"))));
            weaponItems.add(ITEMS.register(name + "_hoe", () -> new HoeItem(
                material, HOE_DAMAGE, HOE_SPEED, itemProperties(name + "_hoe"))));

            // The weapon classes this pack adds. A scythe and a dagger are
            // built with sword(...) rather than by hand: it is the helper that
            // sets the tool, weapon and attribute components together, and
            // being sword-shaped is exactly what they are - the generator
            // names them into #swords for the same reason, which is what makes
            // Sharpness and Fire Aspect reach them.
            if (tools.scythe()) {
                weaponItems.add(ITEMS.register(name + "_scythe", () -> new Item(
                    itemProperties(name + "_scythe")
                        .sword(material, SCYTHE_DAMAGE, SCYTHE_SPEED))));
            }
            if (tools.dagger()) {
                weaponItems.add(ITEMS.register(name + "_dagger", () -> new Item(
                    itemProperties(name + "_dagger")
                        .sword(material, DAGGER_DAMAGE, DAGGER_SPEED))));
            }
            // The boomerang is the one that needs a class of its own, because
            // the interesting half of it is what right click does. Registered
            // into weaponItems all the same, so a melee ability still rides it
            // when one is swung - see AbilityEvents.
            if (tools.boomerang()) {
                weaponItems.add(ITEMS.register(name + "_boomerang", () -> new BoomerangItem(
                    itemProperties(name + "_boomerang")
                        .sword(material, BOOMERANG_DAMAGE, BOOMERANG_SPEED),
                    BOOMERANG_THROWN_DAMAGE + tools.attackDamageBonus())));
            }

            // The sixth tool, and the only one with no crafting recipe: the
            // generator writes a smithing recipe for it and nothing else.
            if (tools.trident()) {
                weaponItems.add(registerTrident(name, tools, materials));
            }
            tab.addAll(weaponItems);
        }

        if (definition.armor().enabled()) {
            OreDefinition.Armor armor = definition.armor();
            // points at assets/hillysillymod/equipment/<name>.json, which the
            // generator writes alongside the worn-armour layer textures
            ResourceKey<EquipmentAsset> asset = ResourceKey.create(
                EquipmentAssets.ROOT_ID, Identifier.fromNamespaceAndPath(HillysillyMod.MODID, name));
            ArmorMaterial material = new ArmorMaterial(
                armor.durabilityMultiplier(),
                armor.defense(),
                armor.enchantmentValue(),
                armor.equipSound().sound(),
                armor.toughness(),
                armor.knockbackResistance(),
                materials,
                asset);

            for (ArmorType type : new ArmorType[]{
                ArmorType.HELMET, ArmorType.CHESTPLATE, ArmorType.LEGGINGS, ArmorType.BOOTS}) {
                String id = name + "_" + type.getName();
                armorItems.add(ITEMS.register(id, () -> new Item(
                    itemProperties(id).humanoidArmor(material, type))));
            }
            tab.addAll(armorItems);
        }

        // Gear that is upgraded rather than crafted needs the template that
        // unlocks the upgrade; the recipes using it are data the generator wrote.
        if (definition.smithing().template()) {
            tab.add(registerSmithingTemplate(definition));
        }

        return new OreEntry(definition, drop, tab, armorItems, weaponItems,
            buildAbilities(definition));
    }

    // ------------------------------------------------------------------
    // helpers
    // ------------------------------------------------------------------

    /**
     * Turn the abilities a definition asked for into the behaviour behind them.
     * <p>
     * Grouped by trigger here, once, so that dispatching one costs a map lookup
     * rather than a scan. An ability that cannot be built - an unimplemented
     * name, an effect id nothing registered - is logged by
     * {@link Abilities#create} and left out, which costs that one ability and
     * nothing else.
     */
    private static Map<String, List<Ability>> buildAbilities(OreDefinition definition) {
        return Abilities.build(definition.name(), definition.abilities());
    }

    /**
     * A trident in this ore's colour, built the way vanilla builds its own but
     * with the ore's numbers.
     * <p>
     * There is no {@code Item.Properties.trident(...)} helper the way there is
     * for the crafted tools, so the components are assembled here: the tool and
     * weapon components come from {@link TridentItem} itself, and the attack
     * damage is the ore's bonus on top of a baseline chosen so that a
     * diamond-grade ore lands exactly on vanilla's 8.
     */
    private static RegistryObject<Item> registerTrident(String name,
                                                        OreDefinition.Tools tools,
                                                        TagKey<Item> materials) {
        String id = name + "_trident";
        return ITEMS.register(id, () -> new TridentItem(itemProperties(id)
            .durability(tools.durability())
            .attributes(tridentAttributes(tools.attackDamageBonus()))
            .component(DataComponents.TOOL, TridentItem.createToolProperties())
            .component(DataComponents.WEAPON, new Weapon(1))
            .enchantable(tools.enchantmentValue())
            .repairable(materials)));
    }

    private static ItemAttributeModifiers tridentAttributes(float attackDamageBonus) {
        return ItemAttributeModifiers.builder()
            .add(Attributes.ATTACK_DAMAGE,
                 new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID,
                                       TRIDENT_DAMAGE + attackDamageBonus,
                                       AttributeModifier.Operation.ADD_VALUE),
                 EquipmentSlotGroup.MAINHAND)
            .add(Attributes.ATTACK_SPEED,
                 new AttributeModifier(Item.BASE_ATTACK_SPEED_ID, TRIDENT_SPEED,
                                       AttributeModifier.Operation.ADD_VALUE),
                 EquipmentSlotGroup.MAINHAND)
            .build();
    }

    /**
     * The template an ore's smithing upgrades ask for.
     * <p>
     * Every line of the tooltip is a translation key the generator wrote into
     * en_us.json, because only the generator knows what the upgrade applies to:
     * the base material it starts from lives in the recipes, not here. The
     * empty-slot icons are vanilla's own, narrowed to the half of the gear set
     * this template actually upgrades.
     */
    private static RegistryObject<Item> registerSmithingTemplate(OreDefinition definition) {
        String name = definition.name();
        String id = name + "_upgrade_smithing_template";
        String prefix = "item." + HillysillyMod.MODID + ".smithing_template." + name + "_upgrade.";

        List<Identifier> icons = new ArrayList<>();
        if (definition.smithing().tools()) {
            for (String slot : new String[]{"sword", "pickaxe", "axe", "shovel", "hoe"}) {
                icons.add(emptySlot(slot));
            }
        }
        if (definition.smithing().armor()) {
            for (String slot : new String[]{"helmet", "chestplate", "leggings", "boots"}) {
                icons.add(emptySlot(slot));
            }
        }
        if (definition.tools().trident()) {
            // vanilla ships no trident silhouette; the spear is the one it uses
            // for the same shape of weapon
            icons.add(emptySlot("spear"));
        }
        List<Identifier> baseSlotIcons = List.copyOf(icons);

        return ITEMS.register(id, () -> new SmithingTemplateItem(
            Component.translatable(prefix + "applies_to").withStyle(ChatFormatting.BLUE),
            Component.translatable(prefix + "ingredients").withStyle(ChatFormatting.BLUE),
            Component.translatable(prefix + "base_slot_description"),
            Component.translatable(prefix + "additions_slot_description"),
            baseSlotIcons,
            List.of(emptySlot("ingot")),
            itemProperties(id)));
    }

    /** The grey silhouette a smithing table draws in an empty slot. */
    private static Identifier emptySlot(String kind) {
        return Identifier.withDefaultNamespace("container/slot/" + kind);
    }

    private static BlockBehaviour.Properties oreProperties(String id,
                                                           OreDefinition.OreBlock ore,
                                                           boolean deepslate) {
        BlockBehaviour.Properties properties = BlockBehaviour.Properties.of()
            .setId(BLOCKS.key(id))
            .mapColor(deepslate ? MapColor.DEEPSLATE : MapColor.STONE)
            .instrument(NoteBlockInstrument.BASEDRUM)
            .strength(deepslate ? ore.deepslateHardness() : ore.hardness(),
                      ore.blastResistance());
        if (deepslate) {
            properties.sound(SoundType.DEEPSLATE);
        }
        if (HarvestLevel.requiresCorrectTool(ore.harvestLevel())) {
            properties.requiresCorrectToolForDrops();
        }
        return properties;
    }

    private static Item.Properties itemProperties(String id) {
        return new Item.Properties().setId(ITEMS.key(id));
    }

    private static RegistryObject<Item> registerItem(String id) {
        return ITEMS.register(id, () -> new Item(itemProperties(id)));
    }

    /**
     * Register an item that answers to no schema, and show it in the tab.
     * <p>
     * The factory takes the id rather than closing over it, so that the id is
     * written once per item instead of twice - it was already being repeated
     * into {@code itemProperties} at every call site, which is the same kind of
     * second copy as the tab list this replaces.
     */
    private static RegistryObject<Item> oneOff(String id,
                                               Function<String, Item> factory) {
        RegistryObject<Item> item = ITEMS.register(id, () -> factory.apply(id));
        ONE_OFFS.add(item);
        return item;
    }

    private static RegistryObject<Item> registerBlockItem(String id, RegistryObject<Block> block) {
        return ITEMS.register(id, () -> new BlockItem(block.get(),
            itemProperties(id).useBlockDescriptionPrefix()));
    }

    private static TagKey<Item> itemTag(String path) {
        return TagKey.create(Registries.ITEM,
            Identifier.fromNamespaceAndPath(HillysillyMod.MODID, path));
    }
}
