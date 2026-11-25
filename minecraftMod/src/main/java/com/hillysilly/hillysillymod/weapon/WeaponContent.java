package com.hillysilly.hillysillymod.weapon;

import com.hillysilly.hillysillymod.HillysillyMod;
import com.hillysilly.hillysillymod.ability.Abilities;
import com.hillysilly.hillysillymod.ability.Ability;
import com.hillysilly.hillysillymod.ability.AbilityEvents;
import com.hillysilly.hillysillymod.ability.AbilityOwner;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SwingAnimationType;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import org.jspecify.annotations.Nullable;
import net.minecraft.world.item.component.Weapon;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Registers one item for every special weapon found on the classpath.
 *
 * <p>An ore's tools are a set: nine items sharing one material, so they are
 * built from a {@code ToolMaterial} and differ only by the baseline each kind
 * carries. A special weapon is one item answering to nothing, so its attributes
 * are assembled here from its own numbers - which is what lets the anchor be
 * slower and harder-hitting than anything a tier would allow.
 *
 * <p>Registration happens in a static initialiser for the same reason it does
 * in {@code OreContent}: the deferred register has to be full before the
 * registry events fire.
 */
public final class  WeaponContent {
    /**
     * Vanilla's baseline swing rate. A definition writes attack speed the way a
     * player reads it - swings per second - and the attribute wants the
     * difference from this.
     */
    static final float BASE_ATTACK_SPEED = 4.0F;

    public static final DeferredRegister<Item> ITEMS =
        DeferredRegister.create(ForgeRegistries.ITEMS, HillysillyMod.MODID);

    /**
     * A weapon may have a placed form - the staff standing in the world - and
     * so the weapon package owns a block register of its own. Kept apart from
     * {@code BlockContent}, which is the data-driven terrain blocks and has a
     * schema this would not fit.
     */
    public static final DeferredRegister<Block> BLOCKS =
        DeferredRegister.create(ForgeRegistries.BLOCKS, HillysillyMod.MODID);

    /**
     * Declared before {@link #ENTRIES} on purpose: static fields initialise in
     * source order, and {@code registerAll()} appends to this while building
     * that one. Below it, this is still null when the first placed weapon is
     * reached, and the mod dies in its constructor with an
     * {@code ExceptionInInitializerError} that names neither field.
     */
    private static final List<RegistryObject<Item>> PLACED = new ArrayList<>();

    private static final List<WeaponEntry> ENTRIES = registerAll();

    private WeaponContent() {}

    /** Every special weapon that loaded, in definition order. */
    public static List<WeaponEntry> entries() {
        return ENTRIES;
    }

    /**
     * One weapon, the item it became, and whatever behaviour it carries.
     *
     * <p>An ore owns a whole set of items carrying one list of abilities; this
     * owns exactly one item carrying its own. {@link AbilityEvents} does not
     * care which it is looking at, which is what {@link AbilityOwner} is for.
     */
    public record WeaponEntry(WeaponDefinition definition,
                              RegistryObject<Item> item,
                              Map<String, List<Ability>> abilities)
                              implements AbilityOwner {
        public WeaponEntry {
            abilities = Map.copyOf(abilities);
        }

        /** This weapon's abilities for one trigger, in definition order. */
        @Override
        public List<Ability> abilities(String trigger) {
            return abilities.getOrDefault(trigger, List.of());
        }
    }

    /** The placed forms, for the creative tab. */
    public static List<RegistryObject<Item>> placedItems() {
        return PLACED;
    }

    /** Look a registered weapon up by its definition name, or null. */
    public static @Nullable RegistryObject<Item> byName(String name) {
        for (WeaponEntry entry : ENTRIES) {
            if (entry.definition().name().equals(name)) {
                return entry.item();
            }
        }
        return null;
    }

    private static List<WeaponEntry> registerAll() {
        List<WeaponDefinition> definitions = WeaponDefinitions.loadAll();
        List<WeaponEntry> entries = new ArrayList<>(definitions.size());
        for (WeaponDefinition definition : definitions) {
            entries.add(new WeaponEntry(definition, register(definition),
                Abilities.build(definition.name(), definition.abilities())));
            if (definition.placed()) {
                PLACED.add(registerPlaced(definition));
            }
        }
        return List.copyOf(entries);
    }

    /**
     * The block form, and the item that places it.
     *
     * <p>No recipe and no loot table, so it is creative-only until something
     * generates it - which is the intended way to meet it. Indestructible, so
     * that the only way it ever comes up is {@link PlacedJinguBang}'s
     * judgement.
     */
    private static RegistryObject<Item> registerPlaced(WeaponDefinition definition) {
        String id = "placed_" + definition.name();
        // It stands at its longest, which is the only size worth finding one
        // at. A weapon with no scaling has no longest, so it stands one tall.
        int height = definition.scaling() == null ? 1 : definition.scaling().maxLength();
        RegistryObject<Block> block = BLOCKS.register(id, () -> new PlacedJinguBang(
            BlockBehaviour.Properties.of()
                .setId(BLOCKS.key(id))
                .mapColor(MapColor.COLOR_RED)
                .sound(SoundType.METAL)
                .strength(-1.0F, 3600000.0F)   // bedrock's own numbers
                .noOcclusion(),
            definition.name(), height));
        return ITEMS.register(id, () -> new BlockItem(block.get(),
            new Item.Properties().setId(ITEMS.key(id)).useBlockDescriptionPrefix()));
    }

    private static RegistryObject<Item> register(WeaponDefinition definition) {
        String id = definition.name();
        return ITEMS.register(id, () -> {
            Item.Properties properties = new Item.Properties()
                .setId(ITEMS.key(id))
                .durability(definition.durability())
                .attributes(attributes(definition))   // replaced below if scaling
                .component(DataComponents.WEAPON, new Weapon(1))
                .enchantable(definition.enchantmentValue());

            // A repair material may be one item or a whole tag of them; which
            // one it is comes from whether the definition wrote a leading '#'.
            Identifier repair = definition.repairId();
            if (repair != null) {
                if (definition.repairIsTag()) {
                    properties.repairable(TagKey.create(Registries.ITEM, repair));
                } else {
                    net.minecraft.core.registries.BuiltInRegistries.ITEM.get(repair)
                        .ifPresent(held -> properties.repairable(held.value()));
                }
            }
            if (definition.scaling() != null) {
                // The attributes written here are the ones it starts at; the
                // item rewrites them onto the stack whenever its length
                // changes. See ScalingWeaponItem.
                properties.attributes(ScalingWeaponItem.attributesFor(
                    definition, definition.scaling().length()));
                properties.component(WeaponComponents.LENGTH.get(),
                    definition.scaling().length());
                return new ScalingWeaponItem(properties, definition);
            }
            if (definition.combo()) {
                // Vanilla's chop is switched off so it doesn't stack on top
                // of the combo's own moves, and each swing lasts a little
                // longer than vanilla's 6 ticks so each move can be seen.
                properties.component(DataComponents.SWING_ANIMATION,
                    new SwingAnimation(SwingAnimationType.NONE, ComboSwordItem.SWING_TICKS));
                if (definition.charge()) {
                    ComboSwordItem.charge(properties);
                }
                return new ComboSwordItem(properties, definition.charge());
            }
            return new Item(properties);
        });
    }

    /**
     * The three numbers a swing is made of.
     * <p>
     * Knockback is left out entirely when a weapon does not ask for it, rather
     * than added as zero: a modifier of nothing still shows up in the tooltip,
     * and a line saying a weapon grants no extra knockback is worse than no line.
     */
    private static ItemAttributeModifiers attributes(WeaponDefinition definition) {
        ItemAttributeModifiers.Builder builder = ItemAttributeModifiers.builder()
            .add(Attributes.ATTACK_DAMAGE,
                 new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID, definition.damage(),
                                       AttributeModifier.Operation.ADD_VALUE),
                 EquipmentSlotGroup.MAINHAND)
            .add(Attributes.ATTACK_SPEED,
                 new AttributeModifier(Item.BASE_ATTACK_SPEED_ID,
                                       definition.attackSpeed() - BASE_ATTACK_SPEED,
                                       AttributeModifier.Operation.ADD_VALUE),
                 EquipmentSlotGroup.MAINHAND);

        if (definition.knockback() > 0.0F) {
            builder.add(Attributes.ATTACK_KNOCKBACK,
                new AttributeModifier(
                    Identifier.fromNamespaceAndPath(HillysillyMod.MODID,
                        "weapon/" + definition.name() + "/knockback"),
                    definition.knockback(), AttributeModifier.Operation.ADD_VALUE),
                EquipmentSlotGroup.MAINHAND);
        }
        return builder.build();
    }
}
