package com.hillysilly.hillysillymod.ability;

import com.hillysilly.hillysillymod.entity.BoomerangProjectile;
import com.hillysilly.hillysillymod.ore.OreEntry;
import com.hillysilly.hillysillymod.weapon.WeaponContent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TridentItem;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.fml.LogicalSide;
import net.minecraftforge.registries.RegistryObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Where abilities meet the game: the three hooks, and the lookup that decides
 * whose abilities a given piece of gear carries.
 *
 * <p>Adding a new kind of ability means a default method on {@link Ability} and
 * one more dispatch here. The abilities themselves never see an event.
 *
 * <p>Nothing is scanned by name. {@link #index} is handed the registered ores
 * once, after the registries are frozen, and builds item-to-ore maps holding
 * only the gear that actually carries an ability - so an ore without abilities
 * costs nothing at all, and a player wearing none is two map lookups a tick.
 */
public final class AbilityEvents {
    /** The trigger names, as the catalog spells them. */
    public static final String WORN = "worn";
    public static final String HURT = "hurt";
    public static final String MELEE_HIT = "melee_hit";
    public static final String TRIDENT = "trident";

    /** The triggers that ride on something you swing or throw. */
    private static final String[] WEAPON_TRIGGERS = {MELEE_HIT, TRIDENT};

    private static final EquipmentSlot[] ARMOR_SLOTS = {
        EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private static Map<Item, AbilityOwner> armorOwners = Map.of();
    private static Map<Item, AbilityOwner> weaponOwners = Map.of();

    /**
     * Ores with a {@code worn} ability, which are ticked whether or not their
     * armour is on - see {@link Ability#onArmorTick}, which has to be told about
     * the tick where the last piece came off.
     */
    private static List<AbilityOwner> wornOres = List.of();

    private AbilityEvents() {}

    /** Subscribe to the events abilities hang off. Called from the mod constructor. */
    public static void register() {
        TickEvent.PlayerTickEvent.Post.BUS.addListener(AbilityEvents::onPlayerTick);
        LivingHurtEvent.BUS.addListener(AbilityEvents::onHurt);
        ItemTooltipEvent.BUS.addListener(AbilityEvents::onTooltip);
        // a predicate listener: returning true cancels, which is how an
        // ability takes a click away from the item's own use
        PlayerInteractEvent.RightClickItem.BUS.addListener(AbilityEvents::onRightClick);
    }

    /**
     * Work out which items carry which abilities.
     * <p>
     * Has to wait until the item registry is populated, so this runs in common
     * setup rather than in the constructor: {@code RegistryObject.get()} is only
     * answerable once registration has happened.
     */
    public static void index(List<OreEntry> entries,
                             List<WeaponContent.WeaponEntry> arms) {
        Map<Item, AbilityOwner> armor = new IdentityHashMap<>();
        Map<Item, AbilityOwner> weapons = new IdentityHashMap<>();
        List<AbilityOwner> worn = new ArrayList<>();

        for (OreEntry entry : entries) {
            if (entry.abilities().isEmpty()) {
                continue;
            }
            if (!entry.abilities(WORN).isEmpty()) {
                worn.add(entry);
            }
            if (!entry.abilities(WORN).isEmpty() || !entry.abilities(HURT).isEmpty()) {
                put(armor, entry.armorItems(), entry);
            }
            if (!entry.abilities(MELEE_HIT).isEmpty()
                || !entry.abilities(TRIDENT).isEmpty()) {
                put(weapons, entry.weaponItems(), entry);
            }
        }

        // A special weapon is one item carrying its own abilities, so it needs
        // none of the splitting above - there is no armour to count pieces of
        // and no set to belong to. It joins the same weapon table all the same,
        // and from there the dispatch cannot tell the two apart.
        for (WeaponContent.WeaponEntry arm : arms) {
            if (arm.abilities().isEmpty()) {
                continue;
            }
            weapons.put(arm.item().get(), arm);
        }

        armorOwners = Map.copyOf(armor);
        weaponOwners = Map.copyOf(weapons);
        wornOres = List.copyOf(worn);
    }

    private static void put(Map<Item, AbilityOwner> owners,
                            List<RegistryObject<Item>> items, OreEntry entry) {
        for (RegistryObject<Item> item : items) {
            owners.put(item.get(), entry);
        }
    }

    // ------------------------------------------------------------------
    // dispatch
    // ------------------------------------------------------------------

    /**
     * Set bonuses, every tick, server side. The client is told about effects
     * and attribute modifiers by the server, so running this on both sides
     * would grant everything twice and disagree about the second copy.
     */
    private static void onPlayerTick(TickEvent.PlayerTickEvent.Post event) {
        if (wornOres.isEmpty() || event.side() != LogicalSide.SERVER) {
            return;
        }
        Player player = event.player();
        Map<AbilityOwner, Integer> worn = countArmor(player);
        for (AbilityOwner entry : wornOres) {
            int pieces = worn.getOrDefault(entry, 0);
            for (Ability ability : entry.abilities(WORN)) {
                ability.onArmorTick(player, pieces);
            }
        }
    }

    /**
     * Both halves of a hit: what the attacker's weapon does to the target, and
     * what the target's armour does back.
     * <p>
     * A swing counts when the hit's direct entity is the attacker themselves,
     * so an arrow does not set things alight from across the map. The two
     * projectiles this mod makes out of its own gear are handled by name after
     * it, each carrying the abilities its weapon actually has.
     */
    private static void onHurt(LivingHurtEvent event) {
        DamageSource source = event.getSource();
        LivingEntity victim = event.getEntity();

        if (source.getEntity() instanceof LivingEntity attacker
            && source.getDirectEntity() == attacker) {
            AbilityOwner entry = weaponOwners.get(attacker.getMainHandItem().getItem());
            if (entry != null) {
                for (Ability ability : entry.abilities(MELEE_HIT)) {
                    ability.onMeleeHit(attacker, victim, event.getAmount());
                }
            }
        }

        // A thrown boomerang is still this ore's weapon hitting something, so
        // it runs the same abilities a swing would. Without this the emberglass
        // boomerang would carry "sets what it hits on fire" on its tooltip and
        // keep the promise only half the time - when swung, which is the half
        // nobody uses it for.
        if (source.getDirectEntity() instanceof BoomerangProjectile boomerang
            && source.getEntity() instanceof LivingEntity thrower) {
            AbilityOwner entry = weaponOwners.get(boomerang.getItem().getItem());
            if (entry != null) {
                for (Ability ability : entry.abilities(MELEE_HIT)) {
                    ability.onMeleeHit(thrower, victim, event.getAmount());
                }
            }
        }

        if (source.getDirectEntity() instanceof ThrownTrident trident
            && source.getEntity() instanceof LivingEntity thrower) {
            AbilityOwner entry = weaponOwners.get(
                trident.getPickupItemStackOrigin().getItem());
            if (entry != null) {
                for (Ability ability : entry.abilities(TRIDENT)) {
                    ability.onTridentHit(thrower, victim, trident);
                }
            }
        }

        // Damage that armour already sent back is not itself reflected, or two
        // sets of reflecting armour would trade the same hit until it rounds away.
        if (armorOwners.isEmpty() || source.is(DamageTypes.THORNS)) {
            return;
        }
        Map<AbilityOwner, Integer> worn = countArmor(victim);
        for (Map.Entry<AbilityOwner, Integer> hurt : worn.entrySet()) {
            for (Ability ability : hurt.getKey().abilities(HURT)) {
                ability.onWearerHurt(victim, event, hurt.getValue());
            }
        }
    }

    /**
     * Offer a right click to the abilities on the weapon being held.
     *
     * @return true to cancel, which stops the item's own use from happening -
     *         a trident that is reeling a line in must not also be thrown
     */
    private static boolean onRightClick(PlayerInteractEvent.RightClickItem event) {
        ItemStack stack = event.getItemStack();
        AbilityOwner entry = weaponOwners.get(stack.getItem());
        if (entry == null) {
            return false;
        }
        for (String trigger : WEAPON_TRIGGERS) {
            for (Ability ability : entry.abilities(trigger)) {
                if (ability.onUsed(event.getEntity(), stack, event.getHand())) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Put a set bonus on the tooltip of the gear that grants it. A bonus a
     * player cannot find out about is not much of a bonus.
     */
    private static void onTooltip(ItemTooltipEvent event) {
        Item item = event.getItemStack().getItem();
        List<Component> tooltip = event.getToolTip();

        ItemStack stack = event.getItemStack();

        AbilityOwner armor = armorOwners.get(item);
        if (armor != null) {
            describe(tooltip, stack, armor.abilities(WORN));
            describe(tooltip, stack, armor.abilities(HURT));
        }
        AbilityOwner weapon = weaponOwners.get(item);
        if (weapon != null) {
            describe(tooltip, stack, weapon.abilities(MELEE_HIT));
            // a trident ability rides on the trident alone, not the five tools
            if (item instanceof TridentItem) {
                describe(tooltip, stack, weapon.abilities(TRIDENT));
            }
        }
    }

    private static void describe(List<Component> tooltip, ItemStack stack,
                                 List<Ability> abilities) {
        for (Ability ability : abilities) {
            Component line = ability.describe(stack);
            // null is an ability choosing to stay quiet - see Ability#describe
            if (line != null) {
                tooltip.add(line);
            }
        }
    }

    // ------------------------------------------------------------------
    // helpers
    // ------------------------------------------------------------------

    /**
     * How many pieces of each ore's armour this entity is wearing.
     * <p>
     * One pass over the four slots however many ores have abilities, rather
     * than four slot reads per ore. An entity wearing nothing of ours - which
     * is almost every entity, almost always - allocates nothing.
     */
    private static Map<AbilityOwner, Integer> countArmor(LivingEntity entity) {
        Map<AbilityOwner, Integer> worn = null;
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            ItemStack stack = entity.getItemBySlot(slot);
            if (stack.isEmpty()) {
                continue;
            }
            AbilityOwner entry = armorOwners.get(stack.getItem());
            if (entry == null) {
                continue;
            }
            if (worn == null) {
                worn = new HashMap<>(4);
            }
            worn.merge(entry, 1, Integer::sum);
        }
        return worn == null ? Map.of() : worn;
    }
}
