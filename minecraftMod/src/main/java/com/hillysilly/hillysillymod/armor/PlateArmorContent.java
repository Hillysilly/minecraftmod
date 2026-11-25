package com.hillysilly.hillysillymod.armor;

import com.hillysilly.hillysillymod.HillysillyMod;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAsset;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.bus.BusGroup;
import net.minecraftforge.fml.LogicalSide;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Mechanical armour - tungsten-titanium plate: the first armour here with a
 * shape of its own rather than vanilla's boxes in a new paint - bigger
 * shoulders, a bigger chest. See {@code orekit/plate_armor.py} for the shape and the paint, and
 * {@link PlateArmorItem} for how the game is told to use it.
 *
 * <p>Two points more than netherite on every piece - 5, 10, 8, 5 - with
 * toughness 3.5 and a little knockback resistance.
 * The two metals it is named for each make a set of eighteen-durability
 * armour on their own; the alloy lasts two and a half times as long.
 *
 * <p>The whole set worn gives night vision, strength, haste and fire
 * resistance - see {@link #SET_EFFECTS}.
 *
 * <p>Every piece is crafted from the tungsten piece it replaces; the recipes
 * are written by the generator ({@code emit_plate_armor}). Either ingot mends it, through
 * {@code #hillysillymod:tungsten_titanium_repair}, which the generator writes.
 */
public final class PlateArmorContent {
    public static final String SET = "tungsten_titanium";

    public static final DeferredRegister<Item> ITEMS =
        DeferredRegister.create(ForgeRegistries.ITEMS, HillysillyMod.MODID);

    private static final ArmorMaterial MATERIAL = new ArmorMaterial(
        45,
        defense(),
        15,
        SoundEvents.ARMOR_EQUIP_NETHERITE,
        3.5F,
        0.15F,
        TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(HillysillyMod.MODID, SET + "_repair")),
        ResourceKey.create(EquipmentAssets.ROOT_ID, Identifier.fromNamespaceAndPath(HillysillyMod.MODID, SET)));

    private static final List<RegistryObject<Item>> PIECES = new ArrayList<>();

    /** What the full set gives, each at level I. */
    public static final List<Holder<MobEffect>> SET_EFFECTS =
        List.of(MobEffects.NIGHT_VISION, MobEffects.STRENGTH, MobEffects.HASTE,
            MobEffects.FIRE_RESISTANCE);

    /**
     * How long each grant lasts; it is renewed every tick the set is worn.
     * Night vision needs more than the rest: with ten seconds or less left it
     * starts to flicker, so it is kept a second past that. The others can run
     * short, and fade on their own a moment after a piece comes off.
     */
    private static final int NIGHT_VISION_TICKS = 220;
    private static final int EFFECT_TICKS = 25;

    private static final EquipmentSlot[] SLOTS = {
        EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    static {
        for (ArmorType type : new ArmorType[]{
            ArmorType.HELMET, ArmorType.CHESTPLATE, ArmorType.LEGGINGS, ArmorType.BOOTS}) {
            String id = SET + "_" + type.getName();
            PIECES.add(ITEMS.register(id, () -> new PlateArmorItem(
                new Item.Properties().setId(ITEMS.key(id)).humanoidArmor(MATERIAL, type))));
        }
    }

    private PlateArmorContent() {}

    private static Map<ArmorType, Integer> defense() {
        Map<ArmorType, Integer> defense = new EnumMap<>(ArmorType.class);
        defense.put(ArmorType.HELMET, 5);
        defense.put(ArmorType.CHESTPLATE, 10);
        defense.put(ArmorType.LEGGINGS, 8);
        defense.put(ArmorType.BOOTS, 5);
        return defense;
    }

    /** What the creative tab should show. */
    public static List<RegistryObject<Item>> tabItems() {
        return List.copyOf(PIECES);
    }

    public static void register(BusGroup modBusGroup) {
        ITEMS.register(modBusGroup);
        TickEvent.PlayerTickEvent.Post.BUS.addListener(PlateArmorContent::onPlayerTick);
    }

    private static void onPlayerTick(TickEvent.PlayerTickEvent.Post event) {
        if (event.side() != LogicalSide.SERVER) {
            return;
        }
        Player player = event.player();
        if (wearsFullSet(player)) {
            for (Holder<MobEffect> effect : SET_EFFECTS) {
                int ticks = effect.is(MobEffects.NIGHT_VISION) ? NIGHT_VISION_TICKS : EFFECT_TICKS;
                player.addEffect(new MobEffectInstance(effect, ticks, 0, true, false, true));
            }
            return;
        }
        // Night vision was granted long, so it would outlast the set by eleven
        // seconds; take back the set's own grant - ambient, no particles, no
        // more than it was given - and leave a potion's alone.
        MobEffectInstance sight = player.getEffect(MobEffects.NIGHT_VISION);
        if (sight != null && sight.isAmbient() && !sight.isVisible()
            && sight.getDuration() <= NIGHT_VISION_TICKS) {
            player.removeEffect(MobEffects.NIGHT_VISION);
        }
    }

    private static boolean wearsFullSet(Player player) {
        for (EquipmentSlot slot : SLOTS) {
            if (!(player.getItemBySlot(slot).getItem() instanceof PlateArmorItem)) {
                return false;
            }
        }
        return true;
    }
}
