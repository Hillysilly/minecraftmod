package com.hillysilly.hillysillymod.transform;

import com.hillysilly.hillysillymod.HillysillyMod;
import com.hillysilly.hillysillymod.effect.HillysillyEffects;
import com.hillysilly.hillysillymod.transform.Transformation.Form;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionBrewing;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraftforge.event.brewing.BrewingRecipeRegisterEvent;
import net.minecraftforge.eventbus.api.bus.BusGroup;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * What it takes to transform: one effect per form, and the potions that give it.
 *
 * <p>Each form's effect does nothing yet. Holding it is what lets the
 * transform key work, and the highest one held decides the form (see
 * {@link Transformation}). The buffs will hang off these effects or off the
 * form, later.
 *
 * <p>Every form has three potions, as vanilla has a long version: 10 minutes,
 * 30 with redstone, and 60 with a block of redstone. They are brewed in a
 * chain, each from the one below:
 *
 * <pre>
 * awkward potion   + gold block    -> Super Saiyan
 * Super Saiyan     + enhanced glowstone -> Super Saiyan 2
 * Super Saiyan 2   + diamond block -> Super Saiyan Blue
 * Super Saiyan Blue + nether star  -> Ultra Instinct
 * </pre>
 *
 * Only the 10-minute potion moves up the chain, as only vanilla's base potions
 * can be turned into another kind.
 */
public final class TransformationContent {
    public static final DeferredRegister<MobEffect> EFFECTS =
        DeferredRegister.create(Registries.MOB_EFFECT, HillysillyMod.MODID);
    public static final DeferredRegister<Potion> POTIONS =
        DeferredRegister.create(Registries.POTION, HillysillyMod.MODID);
    private static final DeferredRegister<SoundEvent> SOUNDS =
        DeferredRegister.create(Registries.SOUND_EVENT, HillysillyMod.MODID);
    private static final DeferredRegister<EntityType<?>> ENTITIES =
        DeferredRegister.create(Registries.ENTITY_TYPE, HillysillyMod.MODID);
    private static final DeferredRegister<Item> ITEMS =
        DeferredRegister.create(Registries.ITEM, HillysillyMod.MODID);

    /**
     * Glowstone dust ringed by four diamonds, on a crafting table: what turns
     * the Super Saiyan potion into Super Saiyan 2. Plain glowstone would read
     * as vanilla's strengthening, which these potions do not have.
     */
    public static final RegistryObject<Item> ENHANCED_GLOWSTONE = ITEMS.register("enhanced_glowstone",
        () -> new Item(new Item.Properties().setId(ITEMS.key("enhanced_glowstone")).rarity(Rarity.UNCOMMON)));

    /** What the creative tab should show. */
    public static List<RegistryObject<Item>> tabItems() {
        return List.of(ENHANCED_GLOWSTONE);
    }

    /** A transformed player's ki blast - see {@link KiBeam}. Never saved, built as the unibeam is. */
    public static final RegistryObject<EntityType<KiBeam>> KI_BEAM =
        ENTITIES.register("ki_blast", () -> EntityType.Builder
            .<KiBeam>of(KiBeam::new, MobCategory.MISC)
            .sized(0.2F, 0.2F)
            .noSave()
            .noSummon()
            .fireImmune()
            .clientTrackingRange(8)
            .updateInterval(1)
            .build(ResourceKey.create(Registries.ENTITY_TYPE,
                Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "ki_blast"))));

    /**
     * The surge of energy on transforming. The file is
     * {@code sounds/transform.ogg}, listed in {@code sounds.json}; replace it
     * and the new one plays with no code change.
     */
    public static final RegistryObject<SoundEvent> TRANSFORM_SOUND = SOUNDS.register("transform",
        () -> SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "transform")));

    /** Ticks: 10, 30 and 60 minutes. */
    private static final int BASE = 10 * 60 * 20, LONG = 30 * 60 * 20, EXTENDED = 60 * 60 * 20;

    /** One form's effect and its three potions. */
    record Kit(RegistryObject<MobEffect> effect, RegistryObject<Potion> base,
               RegistryObject<Potion> long_, RegistryObject<Potion> extended) {}

    private static final Map<Form, Kit> KITS = new EnumMap<>(Form.class);

    static {
        for (Form form : Form.values()) {
            RegistryObject<MobEffect> effect = EFFECTS.register(form.id, () -> new Power(form.aura));
            KITS.put(form, new Kit(effect,
                potion(form.id, form, effect, BASE),
                potion("long_" + form.id, form, effect, LONG),
                potion("extended_" + form.id, form, effect, EXTENDED)));
        }
    }

    /**
     * A potion named after its form, as vanilla names {@code long_swiftness}
     * "swiftness": all three share one display name, and the tooltip's
     * duration tells them apart.
     */
    private static RegistryObject<Potion> potion(String id, Form form, RegistryObject<MobEffect> effect,
                                                 int ticks) {
        return POTIONS.register(id, () -> new Potion(form.id,
            new MobEffectInstance(HillysillyEffects.holderOf(effect), ticks)));
    }

    private TransformationContent() {}

    public static void register(BusGroup modBusGroup) {
        EFFECTS.register(modBusGroup);
        POTIONS.register(modBusGroup);
        SOUNDS.register(modBusGroup);
        ENTITIES.register(modBusGroup);
        ITEMS.register(modBusGroup);
        BrewingRecipeRegisterEvent.BUS.addListener(TransformationContent::brewing);
    }

    /** The effect that unlocks this form. */
    public static Holder<MobEffect> effect(Form form) {
        return HillysillyEffects.holderOf(KITS.get(form).effect());
    }

    /** A bottle of this form's 10-minute potion, for showing it (the ability bar's icon). */
    public static ItemStack potion(Form form) {
        return PotionContents.createItemStack(Items.POTION, holder(KITS.get(form).base()));
    }

    /** What brews each form's potion from the one below it, in {@link Form} order. */
    public static Item ingredient(Form form) {
        return switch (form) {
            case SUPER_SAIYAN -> Items.GOLD_BLOCK;
            case SUPER_SAIYAN_2 -> ENHANCED_GLOWSTONE.get();
            case SUPER_SAIYAN_BLUE -> Items.DIAMOND_BLOCK;
            case ULTRA_INSTINCT -> Items.NETHER_STAR;
        };
    }

    private static void brewing(BrewingRecipeRegisterEvent event) {
        PotionBrewing.Builder builder = event.getBuilder();
        Holder<Potion> below = Potions.AWKWARD;
        for (Form form : Form.values()) {
            Kit kit = KITS.get(form);
            Holder<Potion> base = holder(kit.base());
            Holder<Potion> long_ = holder(kit.long_());
            Holder<Potion> extended = holder(kit.extended());
            builder.addMix(below, ingredient(form), base);
            builder.addMix(base, Items.REDSTONE, long_);
            builder.addMix(base, Items.REDSTONE_BLOCK, extended);
            builder.addMix(long_, Items.REDSTONE_BLOCK, extended);
            below = base;
        }
    }

    private static Holder<Potion> holder(RegistryObject<Potion> potion) {
        return potion.getHolder().orElseThrow(() -> new IllegalStateException(
            "potion " + potion.getId() + " was asked for before it was registered"));
    }

    /** A form's effect: a mark that the form is in reach, in the form's colour. */
    private static final class Power extends MobEffect {
        Power(int color) {
            super(MobEffectCategory.BENEFICIAL, color);
        }
    }
}
