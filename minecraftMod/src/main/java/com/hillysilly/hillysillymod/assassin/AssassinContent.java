package com.hillysilly.hillysillymod.assassin;

import com.hillysilly.hillysillymod.HillysillyMod;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorMaterials;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraftforge.eventbus.api.bus.BusGroup;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.List;
import java.util.function.Consumer;

/**
 * The Assassin's Cloak, dropped by a ring-3 assassin killed by a player (see
 * {@link Assassins}). Worn, it keeps assassins away. Otherwise it is an iron
 * helmet: the same material (durability, armour, enchantability, sound,
 * repair with iron), with its own look - a dark hood, painted by the
 * generator ({@code orekit/assassin.py}).
 */
public final class AssassinContent {
    public static final String CLOAK = "assassin_cloak";

    public static final DeferredRegister<Item> ITEMS =
        DeferredRegister.create(ForgeRegistries.ITEMS, HillysillyMod.MODID);

    private static final ArmorMaterial CLOAK_MATERIAL;

    static {
        ArmorMaterial iron = ArmorMaterials.IRON;
        CLOAK_MATERIAL = new ArmorMaterial(iron.durability(), iron.defense(), iron.enchantmentValue(),
            iron.equipSound(), iron.toughness(), iron.knockbackResistance(), iron.repairIngredient(),
            ResourceKey.create(EquipmentAssets.ROOT_ID, Identifier.fromNamespaceAndPath(HillysillyMod.MODID, CLOAK)));
    }

    public static final RegistryObject<Item> ASSASSIN_CLOAK = ITEMS.register(CLOAK, () -> new Item(
        new Item.Properties().setId(ITEMS.key(CLOAK)).humanoidArmor(CLOAK_MATERIAL, ArmorType.HELMET)) {
        @Override
        @SuppressWarnings("deprecation")
        public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display,
                                    Consumer<Component> builder, TooltipFlag flag) {
            builder.accept(Component.translatable("item." + HillysillyMod.MODID + "." + CLOAK + ".hint")
                .withStyle(ChatFormatting.GRAY));
        }
    });

    private AssassinContent() {}

    /** What the creative tab should show. */
    public static List<RegistryObject<Item>> tabItems() {
        return List.of(ASSASSIN_CLOAK);
    }

    public static boolean wearsCloak(Player player) {
        return player.getItemBySlot(EquipmentSlot.HEAD).is(ASSASSIN_CLOAK.get());
    }

    public static void register(BusGroup modBusGroup) {
        ITEMS.register(modBusGroup);
        if (!com.hillysilly.hillysillymod.AiOnly.ON) {
            Assassins.register();
        }
    }
}
