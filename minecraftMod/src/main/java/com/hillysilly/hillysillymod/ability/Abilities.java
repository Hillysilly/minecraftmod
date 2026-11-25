package com.hillysilly.hillysillymod.ability;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.hillysilly.hillysillymod.HillysillyMod;
import com.mojang.logging.LogUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Every ability the mod implements, and the table that gives each one its name.
 *
 * <p><b>Adding an ability is two edits.</b> Put an entry in
 * {@code python_scripts/abilities.json} saying what it is called, what it
 * hangs off and what it may be given; write the implementation here under the
 * same name and add it to {@link #IMPLEMENTATIONS}. Nothing else in the mod or
 * the generator has to change - an ore definition can name it immediately, and
 * its tooltip line comes from the catalog.
 *
 * <p><b>The two halves cannot drift apart.</b> The generator refuses an ore
 * naming an ability the catalog does not list, and {@link #checkCatalog} refuses
 * the reverse: a catalogue entry with nothing behind it here is reported at
 * startup, by name, rather than failing silently the first time a player puts
 * the armour on.
 *
 * <p>An implementation is a factory from settings to behaviour. Reading the
 * settings happens once, when the ore is registered, so the hooks themselves -
 * which run every tick, or on every hit - close over plain fields and do no
 * lookups of their own.
 */
public final class Abilities {
    private static final Logger LOGGER = LogUtils.getLogger();

    /**
     * How long a set-bonus effect is granted for, in ticks.
     * <p>
     * Long enough that the next tick always renews it before it lapses, short
     * enough that taking the armour off ends it almost at once. Vanilla's own
     * conduit power works the same way.
     */
    private static final int EFFECT_TICKS = 25;

    /** Builds one ability from the settings an ore gave it. */
    @FunctionalInterface
    public interface Factory {
        Ability create(AbilityParams params);
    }

    /**
     * The name in a definition, and what it does. This is the whole registry -
     * everything below the line is an implementation of one of these.
     */
    private static final Map<String, Factory> IMPLEMENTATIONS = Map.of(
        "set_effect", Abilities::setEffect,
        "set_attribute", Abilities::setAttribute,
        "ignite_on_hit", Abilities::igniteOnHit,
        "reflect_damage", Abilities::reflectDamage,
        "harpoon", Abilities::harpoon,
        "harpoon_teleport", Abilities::harpoonTeleport,
        "oathbound", Abilities::oathbound);

    private Abilities() {}

    /**
     * Turn the abilities a definition asked for into the behaviour behind them.
     * <p>
     * Grouped by trigger here, once, so that dispatching one costs a map lookup
     * rather than a scan. An ability that cannot be built - an unimplemented
     * name, an effect id nothing registered - is logged by {@link #create} and
     * left out, which costs that one ability and nothing else.
     *
     * @param owner   what to name in the log if one cannot be built
     * @param entries the abilities as the generator settled them
     */
    public static Map<String, List<Ability>> build(String owner,
                                                   List<AbilityEntry> entries) {
        Map<String, List<Ability>> byTrigger = new HashMap<>();
        for (AbilityEntry entry : entries) {
            Ability ability = create(owner, entry.id(),
                new AbilityParams(entry.id(), entry.params()));
            if (ability != null) {
                byTrigger.computeIfAbsent(entry.trigger(), key -> new ArrayList<>())
                    .add(ability);
            }
        }
        return byTrigger;
    }

    /**
     * Build one ability, or return null having said why.
     * <p>
     * A definition that names something unimplemented, or an effect id no mod
     * registered, costs that one ability - not the ore, and not the game.
     */
    public static Ability create(String ore, String id, AbilityParams params) {
        Factory factory = IMPLEMENTATIONS.get(id);
        if (factory == null) {
            LOGGER.error("Ore '{}' wants the ability '{}', which is not implemented "
                + "in Abilities.java (implemented: {})", ore, id,
                new TreeSet<>(IMPLEMENTATIONS.keySet()));
            return null;
        }
        try {
            return factory.create(params);
        } catch (RuntimeException exception) {
            LOGGER.error("Ore '{}' could not take the ability '{}': {}",
                ore, id, exception.getMessage());
            return null;
        }
    }

    /**
     * Check the catalog the generator shipped against what is written here.
     * <p>
     * The generator enforces one direction already - no ore can name an ability
     * the catalog does not list - so this is the other: an ability declared to
     * ore definitions that has no behaviour behind it, which happens when a
     * catalogue entry is added and the implementation forgotten, or when a jar
     * and its resources come from different builds.
     */
    public static void checkCatalog(JsonObject catalog) {
        Set<String> catalogued = catalog.keySet();
        Set<String> missing = new TreeSet<>(catalogued);
        missing.removeAll(IMPLEMENTATIONS.keySet());
        if (!missing.isEmpty()) {
            LOGGER.error("abilities.json declares {} with no implementation in "
                + "Abilities.java - any ore asking for one will go without", missing);
        }

        Set<String> unlisted = new TreeSet<>(IMPLEMENTATIONS.keySet());
        unlisted.removeAll(catalogued);
        if (!unlisted.isEmpty()) {
            LOGGER.warn("Abilities.java implements {}, which abilities.json does "
                + "not declare - no ore can ask for them", unlisted);
        }

        // An ability that swaps an item's texture names the component that
        // decides the swap. The generator wrote that name into the item
        // definitions; if nothing registers it, the model silently never
        // changes, which is the sort of failure that costs an afternoon.
        for (String name : catalogued) {
            JsonElement swap = catalog.getAsJsonObject(name).get("item_swap");
            if (swap == null || !swap.isJsonObject()) {
                continue;
            }
            JsonElement component = swap.getAsJsonObject().get("component");
            Identifier id = component == null
                ? null : Identifier.tryParse(component.getAsString());
            if (id == null || BuiltInRegistries.DATA_COMPONENT_TYPE.get(id).isEmpty()) {
                LOGGER.error("Ability '{}' swaps its item texture on the component "
                    + "{}, which nothing registers - the swap will never happen",
                    name, component);
            }
        }
    }

    // ------------------------------------------------------------------
    // the abilities
    // ------------------------------------------------------------------

    /**
     * A potion effect for as long as enough of the set is worn.
     * <p>
     * Granted rather than toggled: the effect is re-applied every tick with a
     * short duration, so it fades on its own when the armour comes off and
     * nothing has to remember that it was given.
     */
    private static Ability setEffect(AbilityParams params) {
        final Holder<MobEffect> effect = params.mobEffect("effect");
        final int amplifier = params.integer("amplifier");
        final int pieces = params.integer("pieces");
        final boolean showIcon = params.bool("show_icon");

        return new Ability() {
            @Override
            public void onArmorTick(Player player, int worn) {
                if (worn >= pieces) {
                    player.addEffect(new MobEffectInstance(
                        effect, EFFECT_TICKS, amplifier, true, false, showIcon));
                }
            }

            @Override
            public Component describe(ItemStack stack) {
                Component name = effect.value().getDisplayName();
                Component level = Component.translatable("potion.potency." + amplifier);
                return line("set_effect", setLabel(pieces),
                    Component.empty().append(name).append(" ").append(level));
            }
        };
    }

    /**
     * An attribute modifier for as long as enough of the set is worn.
     * <p>
     * This one does have to be taken back, so the modifier carries an id of the
     * ore's own making and the tick either adds it or removes it. That is also
     * why {@code onArmorTick} runs even at zero pieces: taking the last piece
     * off has to be seen, or the modifier would outlive the armour.
     */
    private static Ability setAttribute(AbilityParams params) {
        final Holder<Attribute> attribute = params.attribute("attribute");
        final float amount = params.number("amount");
        final AttributeModifier.Operation operation = params.operation("operation");
        final int pieces = params.integer("pieces");
        // one id per attribute and amount, so two ores granting the same
        // attribute do not quietly overwrite each other
        final Identifier modifierId = Identifier.fromNamespaceAndPath(
            HillysillyMod.MODID,
            "set_bonus/" + attribute.value().getDescriptionId().replace('.', '_')
                + "/" + Float.floatToIntBits(amount));

        return new Ability() {
            @Override
            public void onArmorTick(Player player, int worn) {
                AttributeInstance instance = player.getAttribute(attribute);
                if (instance == null) {
                    return;
                }
                if (worn >= pieces) {
                    if (!instance.hasModifier(modifierId)) {
                        instance.addTransientModifier(
                            new AttributeModifier(modifierId, amount, operation));
                    }
                } else {
                    instance.removeModifier(modifierId);
                }
            }

            @Override
            public Component describe(ItemStack stack) {
                return line("set_attribute", setLabel(pieces), signed(amount, operation),
                    Component.translatable(attribute.value().getDescriptionId()));
            }
        };
    }

    /** Sets whatever this ore's weapon hits on fire. */
    private static Ability igniteOnHit(AbilityParams params) {
        final float seconds = params.number("seconds");

        return new Ability() {
            @Override
            public void onMeleeHit(LivingEntity attacker, LivingEntity target, float damage) {
                target.igniteForSeconds(seconds);
            }

            @Override
            public Component describe(ItemStack stack) {
                return line("ignite_on_hit", number(seconds));
            }
        };
    }

    /**
     * Returns a share of any melee damage to whoever dealt it.
     * <p>
     * Thorns damage is skipped on the way in, so two wearers of reflecting
     * armour hitting each other trade one blow each rather than bouncing it
     * back and forth until the numbers run out.
     */
    private static Ability reflectDamage(AbilityParams params) {
        final float fraction = params.number("fraction");
        final int pieces = params.integer("pieces");

        return new Ability() {
            @Override
            public void onWearerHurt(LivingEntity wearer, LivingHurtEvent event, int worn) {
                if (worn < pieces || fraction <= 0.0F) {
                    return;
                }
                if (!(event.getSource().getEntity() instanceof LivingEntity attacker)
                    || attacker == wearer) {
                    return;
                }
                if (!(wearer.level() instanceof ServerLevel level)) {
                    return;
                }
                float returned = event.getAmount() * fraction;
                if (returned > 0.0F) {
                    attacker.hurtServer(level, level.damageSources().thorns(wearer), returned);
                }
            }

            @Override
            public Component describe(ItemStack stack) {
                return line("reflect_damage", setLabel(pieces),
                    number(fraction * 100.0F));
            }
        };
    }

    /**
     * A weapon that will not be swung at all, and kills whoever swings it.
     *
     * <p>Anything it lands on does it: a player, a mob, a wandering chicken.
     * The wielder does not get to pick a safe target, because there is no such
     * thing - landing the hit is the condition, and landing it is fatal.
     *
     * <p>Two details carry the whole thing.
     *
     * <p>The first is <b>generic_kill</b>, the damage type behind {@code
     * /kill}. It bypasses armour, resistance and protection, which spares this
     * from having to out-scale any of them: nothing the wielder is wearing or
     * drinking changes the outcome.
     *
     * <p>The second is that this runs <i>inside the target's own hurt event</i>,
     * which means killing the attacker starts a second one. It does not
     * recurse: the kill's damage source has no attacking entity, so the melee
     * dispatch in {@link AbilityEvents#onHurt} skips it on the way back
     * through. The target keeps the hit it was already taking - the sword goes
     * through with the swing and then turns on the hand, rather than the swing
     * being cancelled.
     */
    private static Ability oathbound(AbilityParams params) {
        final boolean warn = params.bool("warn");

        return new Ability() {
            @Override
            public void onMeleeHit(LivingEntity attacker, LivingEntity target,
                                   float damage) {
                if (!(attacker.level() instanceof ServerLevel level)) {
                    return;
                }
                attacker.hurtServer(level, level.damageSources().genericKill(),
                    Float.MAX_VALUE);
            }

            @Override
            public @Nullable Component describe(ItemStack stack) {
                // Null rather than an empty line: a tooltip with a blank row in
                // it is a bug the player can see, and the whole reason to turn
                // this off is that nothing should show.
                return warn ? line("oathbound") : null;
            }
        };
    }

    // ---- the harpoons ------------------------------------------------
    //
    // Two abilities share one mechanism: the thrown trident sticks in what it
    // hits and the thrower keeps the line. They differ only in what the line
    // is for - hauling the target to you, or you to the target - so attaching
    // and letting go are written once, here, and each ability supplies the bit
    // in between.

    /**
     * Take the trident out of the world and hand the thrower the line.
     * <p>
     * What comes back is the same stack, damage and enchantments and all,
     * carrying the target's id. The item definition swaps the slot to something
     * that is plainly not a trident while that component is set, which is the
     * only way a player can see the line is out.
     */
    private static void attach(LivingEntity thrower, LivingEntity target,
                               ThrownTrident trident) {
        if (!(thrower instanceof Player player)
            || target == thrower
            || !(thrower.level() instanceof ServerLevel level)) {
            return;
        }
        ItemStack stack = trident.getPickupItemStackOrigin().copy();
        if (stack.isEmpty() || stack.has(AbilityComponents.HARPOONED.get())) {
            return;
        }

        stack.set(AbilityComponents.HARPOONED.get(), target.getUUID());
        // What comes back is a line, not a trident, and should hit like one:
        // with no modifiers of its own the stack contributes nothing, so a
        // swing lands for the holder's bare-handed damage at bare-handed speed.
        // This also corrects the tooltip, which would otherwise keep promising
        // a trident's nine.
        stack.set(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
        if (!returnToHand(player, stack)) {
            player.drop(stack, false);
        }
        trident.discard();
        level.playSound(null, target, SoundEvents.TRIDENT_HIT_GROUND,
            SoundSource.PLAYERS, 1.0F, 1.4F);
    }

    /**
     * Put the line back where the trident was thrown from.
     * <p>
     * The projectile does not record which hand threw it, so this reads the
     * hole it left instead: throwing empties the slot it came from, and that
     * slot is still empty when the harpoon lands. The held slot is tried first
     * because that is how a trident is normally thrown, then the off hand,
     * then anywhere - {@code Inventory.add} alone would have dropped the line
     * into the first free slot, which is rarely the one the player was holding.
     *
     * @return false if there was nowhere to put it at all
     */
    private static boolean returnToHand(Player player, ItemStack stack) {
        Inventory inventory = player.getInventory();
        int held = inventory.getSelectedSlot();
        if (inventory.getItem(held).isEmpty()) {
            inventory.setItem(held, stack);
            return true;
        }
        if (player.getItemBySlot(EquipmentSlot.OFFHAND).isEmpty()) {
            player.setItemSlot(EquipmentSlot.OFFHAND, stack);
            return true;
        }
        return inventory.add(stack);
    }

    /**
     * Let the line go, and say what was on the end of it.
     * <p>
     * The component comes off whatever the answer is, so a line whose target
     * died, despawned or walked into another dimension gives the trident back
     * rather than stranding it. Null means there is nothing to do but that.
     */
    private static @Nullable Entity release(ServerLevel level, Player player,
                                            ItemStack stack, UUID id, float maxDistance) {
        stack.remove(AbilityComponents.HARPOONED.get());
        // Not remove(): on a component the item itself defines, that records
        // "this stack has none" rather than "this stack has the usual ones",
        // and the trident would come back permanently blunt. Setting the
        // prototype's own value back is what restores it.
        stack.set(DataComponents.ATTRIBUTE_MODIFIERS,
            stack.getPrototype().get(DataComponents.ATTRIBUTE_MODIFIERS));

        Entity target = level.getEntityInAnyDimension(id);
        boolean snapped = target == null || !target.isAlive() || target.level() != level
            || player.position().distanceTo(target.position()) > maxDistance;
        if (snapped) {
            level.playSound(null, player, SoundEvents.LEAD_BREAK,
                SoundSource.PLAYERS, 0.8F, 0.9F);
            return null;
        }
        return target;
    }

    /**
     * The thrown trident sticks in what it hits, on a line the thrower reels.
     *
     * <p>One pull, then the line is free. Reeling a mob to your feet and losing
     * the harpoon in the same motion is the trade; keeping the line attached
     * would make it a leash, which is a different thing entirely.
     */
    private static Ability harpoon(AbilityParams params) {
        final float pull = params.number("pull");
        final float lift = params.number("lift");
        final float maxDistance = params.number("max_distance");

        return new Ability() {
            @Override
            public void onTridentHit(LivingEntity thrower, LivingEntity target,
                                     ThrownTrident trident) {
                attach(thrower, target, trident);
            }

            @Override
            public boolean onUsed(Player player, ItemStack stack, InteractionHand hand) {
                UUID harpooned = stack.get(AbilityComponents.HARPOONED.get());
                if (harpooned == null) {
                    return false;           // no line out: throw it as usual
                }
                if (player.level() instanceof ServerLevel level) {
                    Entity target = release(level, player, stack, harpooned, maxDistance);
                    if (target != null) {
                        // A little lift with the yank, or a target on the ground
                        // just ploughs into it and stops.
                        Vec3 toThrower = player.position().subtract(target.position());
                        target.setDeltaMovement(
                            toThrower.normalize().scale(pull).add(0.0, lift, 0.0));
                        // without this the server keeps the new velocity to itself
                        target.hurtMarked = true;
                        level.playSound(null, player, SoundEvents.FISHING_BOBBER_RETRIEVE,
                            SoundSource.PLAYERS, 1.0F, 0.8F);
                    }
                }
                // Taken on both sides either way: the client must not start a
                // throw the server is not going to finish.
                return true;
            }

            @Override
            public Component describe(ItemStack stack) {
                return hasRiptide(stack) ? line("harpoon.riptide") : line("harpoon");
            }
        };
    }

    /**
     * The same line pulled from the other end: instead of hauling the target to
     * you, you arrive behind it, trident in hand.
     *
     * <p>Behind means behind from the target's point of view - the opposite of
     * the way it is facing - so a harpoon thrown at something's back closes the
     * distance without ever entering its view. If that spot is inside a wall the
     * arrival walks in towards the target until it finds room, and failing that
     * lands on the target itself, which is somewhere a body demonstrably fits.
     */
    private static Ability harpoonTeleport(AbilityParams params) {
        final float distance = params.number("distance");
        final float maxDistance = params.number("max_distance");

        return new Ability() {
            @Override
            public void onTridentHit(LivingEntity thrower, LivingEntity target,
                                     ThrownTrident trident) {
                attach(thrower, target, trident);
            }

            @Override
            public boolean onUsed(Player player, ItemStack stack, InteractionHand hand) {
                UUID harpooned = stack.get(AbilityComponents.HARPOONED.get());
                if (harpooned == null) {
                    return false;
                }
                if (player.level() instanceof ServerLevel level
                    && player instanceof ServerPlayer server) {
                    Entity target = release(level, player, stack, harpooned, maxDistance);
                    if (target != null) {
                        warpBehind(level, server, target);
                    }
                }
                return true;
            }

            private void warpBehind(ServerLevel level, ServerPlayer player, Entity target) {
                Vec3 arrival = behind(level, player, target);
                // the sound both ends of a teleport should make, as vanilla's
                // own pearls and endermen do
                level.playSound(null, player, SoundEvents.ENDERMAN_TELEPORT,
                    SoundSource.PLAYERS, 1.0F, 1.0F);
                player.teleportTo(level, arrival.x, arrival.y, arrival.z, Set.of(),
                    yawTowards(arrival, target.position()), player.getXRot(), true);
                player.resetFallDistance();
                level.playSound(null, player, SoundEvents.ENDERMAN_TELEPORT,
                    SoundSource.PLAYERS, 1.0F, 1.0F);
            }

            /** The first spot behind the target that a player actually fits in. */
            private Vec3 behind(ServerLevel level, ServerPlayer player, Entity target) {
                Vec3 back = target.getLookAngle().multiply(1.0, 0.0, 1.0);
                if (back.lengthSqr() < 1.0E-4) {
                    back = new Vec3(0.0, 0.0, 1.0);     // looking straight up or down
                }
                back = back.normalize();
                for (float step = distance; step > 0.0F; step -= 0.5F) {
                    Vec3 candidate = target.position().subtract(back.scale(step));
                    if (level.noCollision(player, player.getBoundingBox()
                            .move(candidate.subtract(player.position())))) {
                        return candidate;
                    }
                }
                return target.position();
            }

            @Override
            public Component describe(ItemStack stack) {
                return hasRiptide(stack)
                    ? line("harpoon_teleport.riptide") : line("harpoon_teleport");
            }
        };
    }

    /** The yaw that looks from one place towards another. */
    private static float yawTowards(Vec3 from, Vec3 to) {
        Vec3 delta = to.subtract(from);
        return (float) (Mth.atan2(delta.z, delta.x) * (180.0 / Math.PI)) - 90.0F;
    }
    // ------------------------------------------------------------------
    // tooltip helpers
    // ------------------------------------------------------------------

    /**
     * Whether this stack can riptide.
     * <p>
     * Asked of the enchantments on the item rather than through
     * {@code EnchantmentHelper}, which wants a holder to roll against; a
     * tooltip has an item and often no one holding it.
     */
    private static boolean hasRiptide(ItemStack stack) {
        ItemEnchantments enchantments =
            stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
        for (Holder<Enchantment> enchantment : enchantments.keySet()) {
            if (enchantment.is(Enchantments.RIPTIDE)) {
                return true;
            }
        }
        return false;
    }

    /**
     * One tooltip line. The format string is the catalog's, written into the
     * language file by the generator, so the wording of an ability lives beside
     * its declaration rather than in here.
     */
    private static Component line(String ability, Object... args) {
        return Component.translatable("ability." + HillysillyMod.MODID + "." + ability, args)
            .withStyle(ChatFormatting.BLUE);
    }

    /** "Full set bonus", or "Set bonus (2 pieces)" when less will do. */
    private static Component setLabel(int pieces) {
        String key = "ability." + HillysillyMod.MODID + (pieces >= 4 ? ".full_set" : ".pieces");
        return pieces >= 4
            ? Component.translatable(key)
            : Component.translatable(key, pieces);
    }

    /** A number without a trailing ".0" on the whole ones. */
    private static String number(float value) {
        return value == Math.rint(value)
            ? String.valueOf((int) value)
            : String.format(Locale.ROOT, "%.2f", value);
    }

    /** A modifier's amount as a player reads it: "+2", "-0.15", "+20%". */
    private static String signed(float amount, AttributeModifier.Operation operation) {
        boolean percent = operation != AttributeModifier.Operation.ADD_VALUE;
        float shown = percent ? amount * 100.0F : amount;
        return (shown < 0.0F ? "" : "+") + number(shown) + (percent ? "%" : "");
    }
}
