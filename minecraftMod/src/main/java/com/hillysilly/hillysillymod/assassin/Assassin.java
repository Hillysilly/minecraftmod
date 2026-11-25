package com.hillysilly.hillysillymod.assassin;

import com.hillysilly.hillysillymod.fakeplayer.FakePlayer;
import com.hillysilly.hillysillymod.fakeplayer.FightBrain;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.PropertyMap;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * A ring-3 assassin: a hidden fake player (no join message, not in the tab
 * list, not counted for sleeping) that hunts one player with the PvP brain on
 * normal. {@link Assassins} decides when one comes and goes.
 *
 * <p>Kit: full netherite with Protection IV, a netherite sword and axe with
 * Sharpness V, a shield, three stacks of cobblestone to build with and ten
 * golden apples. Killed by a real player, it drops everything it carries -
 * its kit, whatever it picked up - and an Assassin's Cloak. Any other death
 * or a despawn drops nothing.
 */
public final class Assassin extends FakePlayer {
    /** The player it was sent after. */
    final UUID quarry;

    private Assassin(MinecraftServer server, ServerLevel level, GameProfile profile, ClientInformation information,
                     UUID quarry) {
        super(server, level, profile, information);
        this.quarry = quarry;
    }

    @Override
    public boolean hidden() {
        return true;
    }

    /** A fresh assassin at full health and kit, already fighting {@code target}. */
    static Assassin spawn(MinecraftServer server, ServerLevel level, String name, Vec3 pos, float yRot,
                          ServerPlayer target) {
        GameProfile profile = new GameProfile(UUIDUtil.createOfflinePlayerUUID(name), name, PropertyMap.EMPTY);
        ClientInformation information = clientInformation(false);
        Assassin assassin = join(server, new Assassin(server, level, profile, information, target.getUUID()),
            information, pos, yRot, 0.0F, GameType.SURVIVAL, false);
        assassin.equip();
        assassin.fight(target, FightBrain.Difficulty.NORMAL);
        return assassin;
    }

    private void equip() {
        Inventory inventory = this.getInventory();
        inventory.clearContent();
        HolderLookup.RegistryLookup<Enchantment> enchantments =
            this.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        Holder<Enchantment> protection = enchantments.getOrThrow(Enchantments.PROTECTION);
        Holder<Enchantment> sharpness = enchantments.getOrThrow(Enchantments.SHARPNESS);
        this.setItemSlot(EquipmentSlot.HEAD, enchanted(Items.NETHERITE_HELMET, protection, 4));
        this.setItemSlot(EquipmentSlot.CHEST, enchanted(Items.NETHERITE_CHESTPLATE, protection, 4));
        this.setItemSlot(EquipmentSlot.LEGS, enchanted(Items.NETHERITE_LEGGINGS, protection, 4));
        this.setItemSlot(EquipmentSlot.FEET, enchanted(Items.NETHERITE_BOOTS, protection, 4));
        this.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        inventory.setItem(0, enchanted(Items.NETHERITE_SWORD, sharpness, 5));
        inventory.setItem(1, enchanted(Items.NETHERITE_AXE, sharpness, 5));
        for (int slot = 2; slot <= 4; slot++) {
            inventory.setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
        }
        inventory.setItem(5, new ItemStack(Items.GOLDEN_APPLE, 10));
        this.actions.hotbar(0);

        this.removeAllEffects();
        this.clearFire();
        this.setHealth(this.getMaxHealth());
        this.getFoodData().setFoodLevel(20);
        this.getFoodData().setSaturation(5.0F);
        this.resetFallDistance();
    }

    private static ItemStack enchanted(Item item, Holder<Enchantment> enchantment, int level) {
        ItemStack stack = new ItemStack(item);
        stack.enchant(enchantment, level);
        return stack;
    }

    @Override
    public void die(DamageSource source) {
        if (this.isRemoved() || this.dead) {
            return;
        }
        // Only a real player's kill pays out (a knock into lava still counts:
        // the kill credit is theirs). Anything else, and it takes it all with it.
        Entity killer = source.getEntity();
        if (!(killer instanceof ServerPlayer)) {
            killer = this.getKillCredit();
        }
        if (killer instanceof ServerPlayer player && !(player instanceof FakePlayer)) {
            this.getInventory().dropAll();
            this.drop(new ItemStack(AssassinContent.ASSASSIN_CLOAK.get()), true, false);
        } else {
            this.getInventory().clearContent();
        }
        super.die(source);
    }

    /** Gone without a trace: no drops, no message. What it picked up is lost with it. */
    void despawn() {
        this.getInventory().clearContent();
        this.leave(Component.literal("Assassin recalled"), false);
    }
}
