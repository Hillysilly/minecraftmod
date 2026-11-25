package com.hillysilly.hillysillymod.turtle;

import com.hillysilly.hillysillymod.HillysillyMod;
import com.mojang.logging.LogUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.EquipmentAsset;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.fml.LogicalSide;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Turning drowned mithril armour into turtle armour, on an armour stand.
 *
 * <p>Put one piece on a stand, right click it three times with an ancient scute
 * - the Deepshell Tortoise's trophy, and the piece visibly takes on shell as
 * you go - then once with acid glue, and five minutes later it is turtle
 * armour. Nothing here is a crafting recipe, because none of it fits in a grid:
 * it is a sequence with a state between each step and a wait at the end.
 *
 * <h2>Three decisions worth knowing about</h2>
 *
 * <p><b>Neither ingredient is equippable, and that is worth having.</b> This
 * was first built around vanilla's Turtle Shell, which is
 * {@code minecraft:turtle_helmet} - a helmet. {@code ArmorStand.interact} picks
 * the slot it is about to touch from {@code getEquipmentSlotForItem(itemStack)},
 * the <i>item's</i> own slot, so a turtle shell in hand always pointed at the
 * head however carefully you aimed at the boots, and every click taken here was
 * one a player could have spent wearing it. An ancient scute is a plain item
 * with no stand behaviour at all, so there is nothing to fight: both
 * ingredients can be taken every time and spent on saying why when the answer
 * is no.
 *
 * <p><b>The stand must still hold exactly one armour piece.</b> The scute
 * removed the collision but not the ambiguity - a click carries no slot of its
 * own, only a local hit vector whose vanilla thresholds are private - so there
 * is still no reading "which piece did you mean" off it. One piece is what
 * makes the ritual one piece at a time anyway.
 *
 * <p><b>The look advances by rewriting one component.</b>
 * {@code minecraft:equippable} carries the {@code assetId} that decides which
 * equipment asset a worn piece is drawn from, {@code HumanoidArmorLayer} reads
 * it off the stack, and the stack is already synchronised to every client that
 * can see the stand. So three part-shelled looks cost three generated assets
 * and no items, no renderer and no packets - the same bargain the Jingu Bang
 * makes with its attributes.
 *
 * <p><b>The piece cannot leave the stand while the glue is setting.</b> The
 * deadline rides on the stack, so a piece in a chest has a deadline that
 * nothing is watching; rather than scan inventories for it, taking a setting
 * piece off is refused. Break the stand and the piece drops with its deadline
 * intact, and putting it on a stand again finishes it - by then the five
 * minutes have usually passed, so it finishes at once.
 */
public final class TurtleRitual {
    private static final Logger LOGGER = LogUtils.getLogger();

    /**
     * How often the pending stands are looked at. A stand is not ticked by
     * anything this mod can hook - this Forge has no per-entity tick event, only
     * server, level, player, client and render - so the wait is checked from the
     * level tick instead. Once a second is far finer than a five minute timer
     * needs and keeps the check off nineteen ticks in twenty.
     */
    private static final int CHECK_INTERVAL = 20;

    /** The four slots a piece of armour can be in, in the order a tooltip reads. */
    private static final EquipmentSlot[] ARMOR_SLOTS = {
        EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET,
    };

    /** The base material's four armour items, once the registry has them. */
    private static Map<EquipmentSlot, Item> baseArmor = Map.of();
    /** The result material's four armour items. */
    private static Map<EquipmentSlot, Item> resultArmor = Map.of();
    private static Item shellItem;
    private static Item glueItem;

    private TurtleRitual() {}

    /** Subscribe to the events the ritual hangs off. Called from the mod constructor. */
    public static void register() {
        if (!ShellingConfig.get().isPresent()) {
            return;
        }
        PlayerInteractEvent.EntityInteractSpecific.BUS.addListener(TurtleRitual::onInteract);
        TickEvent.LevelTickEvent.Post.BUS.addListener(TurtleRitual::onLevelTick);
    }

    /**
     * Resolve the item ids the generated index names.
     * <p>
     * Has to wait for the registries to be populated, so this runs in common
     * setup for the same reason {@code AbilityEvents.index} does. Anything
     * missing turns the ritual off rather than throwing later at a click: the
     * index and the definitions are written by the same generator run, so a
     * mismatch is a packaging fault worth one clear line in the log.
     */
    public static void index() {
        ShellingConfig config = ShellingConfig.get();
        if (!config.isPresent()) {
            return;
        }
        Map<EquipmentSlot, Item> base = new EnumMap<>(EquipmentSlot.class);
        Map<EquipmentSlot, Item> result = new EnumMap<>(EquipmentSlot.class);
        List<String> missing = new ArrayList<>();

        for (EquipmentSlot slot : ARMOR_SLOTS) {
            put(base, slot, config.base(), missing);
            put(result, slot, config.result(), missing);
        }
        shellItem = lookup(config.shellItem(), missing);
        glueItem = lookup(config.glueItem(), missing);

        if (!missing.isEmpty()) {
            LOGGER.error("The turtle-shell ritual is off: no such item(s) {}",
                String.join(", ", missing));
            return;
        }
        baseArmor = Map.copyOf(base);
        resultArmor = Map.copyOf(result);
        LOGGER.info("Turtle-shell ritual ready: {} armour + {} shell(s) -> {} armour",
            config.base(), config.shells(), config.result());
    }

    private static void put(Map<EquipmentSlot, Item> into, EquipmentSlot slot,
                            String material, List<String> missing) {
        String id = HillysillyMod.MODID + ":" + material + "_" + pieceName(slot);
        Item item = lookup(id, missing);
        if (item != null) {
            into.put(slot, item);
        }
    }

    private static Item lookup(String id, List<String> missing) {
        Identifier parsed = Identifier.parse(id);
        if (!BuiltInRegistries.ITEM.containsKey(parsed)) {
            missing.add(id);
            return null;
        }
        return BuiltInRegistries.ITEM.getValue(parsed);
    }

    /** Vanilla's own suffix for the armour item in a slot. */
    private static String pieceName(EquipmentSlot slot) {
        return switch (slot) {
            case HEAD -> "helmet";
            case CHEST -> "chestplate";
            case LEGS -> "leggings";
            case FEET -> "boots";
            default -> throw new IllegalArgumentException("not an armour slot: " + slot);
        };
    }

    // ------------------------------------------------------------------
    // the click
    // ------------------------------------------------------------------

    /**
     * @return true to cancel, which stops {@code ArmorStand.interact} running -
     *         it would otherwise try to wear the turtle shell as a helmet
     *
     * <p>Both ingredients are plain items that an armour stand has no use for,
     * so taking their clicks costs a player nothing and every refusal below can
     * be spent on saying why. An empty hand is the one case still handed back
     * to vanilla, except while something on the stand is setting - off the
     * stand nothing is watching its deadline.
     */
    private static boolean onInteract(PlayerInteractEvent.EntityInteractSpecific event) {
        if (baseArmor.isEmpty() || !(event.getTarget() instanceof ArmorStand stand)
                || stand.isMarker()) {
            return false;
        }
        Player player = event.getEntity();
        ItemStack held = event.getItemStack();
        boolean shell = held.is(shellItem);
        boolean glue = held.is(glueItem);

        // An empty hand is vanilla's "take it off", and off the stand nothing
        // is watching a deadline. Every slot is checked rather than just the
        // single one, because a stand can be given a second piece after the
        // glue has gone on and vanilla picks which slot to strip by where you
        // aimed - so the conservative answer is to refuse while anything on
        // this stand is setting.
        if (held.isEmpty()) {
            if (bonding(stand) != null) {
                refuse(event, player, "still_setting");
                return true;
            }
            return false;
        }
        if (!shell && !glue) {
            return false;
        }

        // Occupied armour slots, whatever is in them. Every slot rather than
        // only the eligible ones, so that a stand wearing a full set can be
        // told apart from one wearing the wrong thing.
        List<EquipmentSlot> worn = new ArrayList<>(1);
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            if (!stand.getItemBySlot(slot).isEmpty()) {
                worn.add(slot);
            }
        }
        if (worn.size() != 1) {
            refuse(event, player,
                worn.isEmpty() ? "nothing_on_stand" : "one_piece_only");
            return true;
        }
        EquipmentSlot only = worn.getFirst();
        ItemStack piece = stand.getItemBySlot(only);
        if (piece.getItem() != baseArmor.get(only)) {
            refuse(event, player, "wrong_armor");
            return true;
        }
        if (event.getLevel().isClientSide()) {
            // The work is the server's; the client only needs an answer good
            // enough to swing the arm. The same split ArmorStand.interact makes.
            event.setCancellationResult(InteractionResult.SUCCESS);
            return true;
        }
        if (shell) {
            fitShell(event, player, stand, only, piece, held);
        } else {
            applyGlue(event, player, stand, only, piece, held);
        }
        return true;
    }

    private static void fitShell(PlayerInteractEvent.EntityInteractSpecific event,
                                 Player player, ArmorStand stand,
                                 EquipmentSlot slot, ItemStack piece,
                                 ItemStack held) {
        ShellingConfig config = ShellingConfig.get();
        if (piece.has(TurtleComponents.BONDING_UNTIL.get())) {
            refuse(event, player, "still_setting");
            return;
        }
        int fitted = fittedShells(piece);
        if (fitted >= config.shells()) {
            refuse(event, player, "shells_full");
            return;
        }
        fitted++;

        ItemStack shelled = piece.copy();
        shelled.set(TurtleComponents.SHELLS.get(), fitted);
        wearAsset(shelled, config.stageAsset(fitted));
        stand.setItemSlot(slot, shelled);
        if (!player.hasInfiniteMaterials()) {
            held.shrink(1);
        }
        // A plate being fitted, not armour being worn.
        stand.level().playSound(null, stand.blockPosition(),
            SoundEvents.ARMOR_EQUIP_TURTLE.value(), SoundSource.NEUTRAL, 1.0F,
            // rising by a third each time, so the ear knows how far in it is
            0.8F + 0.2F * fitted);
        event.setCancellationResult(InteractionResult.SUCCESS_SERVER);
    }

    private static void applyGlue(PlayerInteractEvent.EntityInteractSpecific event,
                                  Player player, ArmorStand stand,
                                  EquipmentSlot slot, ItemStack piece,
                                  ItemStack held) {
        ShellingConfig config = ShellingConfig.get();
        if (piece.has(TurtleComponents.BONDING_UNTIL.get())) {
            refuse(event, player, "still_setting");
            return;
        }
        if (fittedShells(piece) < config.shells()) {
            refuse(event, player, "needs_shells");
            return;
        }
        ItemStack glued = piece.copy();
        glued.set(TurtleComponents.BONDING_UNTIL.get(),
            stand.level().getGameTime() + config.bondingTicks());
        stand.setItemSlot(slot, glued);
        if (!player.hasInfiniteMaterials()) {
            held.shrink(1);
        }
        stand.level().playSound(null, stand.blockPosition(),
            SoundEvents.SLIME_BLOCK_PLACE, SoundSource.NEUTRAL, 1.0F, 0.7F);
        // Nothing to register. The deadline is on the stack and the level tick
        // finds it by asking the level for its armour stands, so a glued piece
        // is picked up wherever it ends up - including one that was carried
        // off a broken stand and put on another.
        event.setCancellationResult(InteractionResult.SUCCESS_SERVER);
    }

    /**
     * Put a different worn look on a stack.
     *
     * <p>Rebuilt from the old component field by field rather than from a
     * builder, and deliberately so: {@code Equippable} is an eleven-field
     * record carrying the equip sound, whether the piece takes damage when its
     * wearer is hurt, whether it can be sheared and more. Building a fresh one
     * from only what is being changed would quietly drop the rest, which is the
     * mistake the vanilla overrides had to be careful of with armour's own
     * attribute component. Written this way, a field added by Mojang is a
     * compile error here rather than a silent loss in play.
     */
    private static void wearAsset(ItemStack stack, ResourceKey<EquipmentAsset> asset) {
        Equippable old = stack.get(DataComponents.EQUIPPABLE);
        if (old == null) {
            // Not armour. Nothing upstream can reach this - the piece has
            // already been matched against the base material's own items - but
            // the alternative is a null dereference three lines down.
            return;
        }
        stack.set(DataComponents.EQUIPPABLE, new Equippable(
            old.slot(), old.equipSound(), java.util.Optional.of(asset),
            old.cameraOverlay(), old.allowedEntities(), old.dispensable(),
            old.swappable(), old.damageOnHurt(), old.equipOnInteract(),
            old.canBeSheared(), old.shearingSound()));
    }

    private static int fittedShells(ItemStack piece) {
        return piece.getOrDefault(TurtleComponents.SHELLS.get(), 0);
    }

    /**
     * Say no, above the hotbar rather than in chat.
     * <p>
     * The same slot the Jingu Bang refuses in, and for the same reason: a
     * refusal is about what you just tried to do, and chat is where lasting
     * things are said.
     */
    private static void refuse(PlayerInteractEvent.EntityInteractSpecific event,
                               Player player, String reason) {
        // The two-argument form - the one that puts the line above the hotbar
        // rather than in chat - is ServerPlayer's, which doubles as the guard
        // against saying it twice on a single-player game.
        if (player instanceof ServerPlayer sent) {
            sent.sendSystemMessage(Component.translatable(
                "message." + HillysillyMod.MODID + ".shelling." + reason)
                .withStyle(ChatFormatting.GRAY), true);
        }
        event.setCancellationResult(InteractionResult.SUCCESS);
    }

    // ------------------------------------------------------------------
    // the wait
    // ------------------------------------------------------------------

    /** The slot holding a piece whose glue is setting, or null if there is none. */
    private static EquipmentSlot bonding(ArmorStand stand) {
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            if (stand.getItemBySlot(slot).has(TurtleComponents.BONDING_UNTIL.get())) {
                return slot;
            }
        }
        return null;
    }

    /**
     * Finish anything whose glue has set.
     *
     * <p>This was a set of stand ids, kept up to date from
     * {@code EntityJoinLevelEvent} and {@code EntityLeaveLevelEvent} so that
     * the tick only had a handful of UUIDs to resolve. It was cheaper and it
     * did not work: a glued piece would sit on its stand past its deadline
     * for ever, while the piece itself was correct - break the stand and it
     * still said "bonded", because nothing had ever come back to finish it.
     * A stand that left the set without a matching join was gone from it
     * permanently, and {@code onTrackingEnd} fires in more cases than chunk
     * unload.
     *
     * <p><b>Bookkeeping that can silently lose an entry is worse than the
     * scan it was avoiding.</b> An {@code EntityType} is its own
     * {@code EntityTypeTest}, so asking a level for its armour stands goes
     * through the entity lookup's type index rather than walking everything -
     * and it happens once a second, not once a tick. That is a different order
     * of thing from the per-tick box scan §6.1 complains about, and it has no
     * state of its own to be wrong.
     */
    private static void onLevelTick(TickEvent.LevelTickEvent.Post event) {
        if (event.side() != LogicalSide.SERVER
                || !(event.level() instanceof ServerLevel level)) {
            return;
        }
        long now = level.getGameTime();
        if (now % CHECK_INTERVAL != 0) {
            return;
        }
        List<? extends ArmorStand> stands = level.getEntities(
            EntityTypes.ARMOR_STAND, stand -> bonding(stand) != null);
        for (ArmorStand stand : stands) {
            EquipmentSlot slot = bonding(stand);
            if (slot == null) {
                continue;
            }
            ItemStack piece = stand.getItemBySlot(slot);
            Long until = piece.get(TurtleComponents.BONDING_UNTIL.get());
            if (until != null && now >= until) {
                finish(level, stand, slot, piece);
            }
        }
    }

    /**
     * Swap the finished piece in.
     *
     * <p>Enchantments and a custom name come across, because the ritual is an
     * upgrade and vanilla's own upgrade - smithing - keeps both. Damage does
     * not: the shell is new material bonded over the old, and a piece that came
     * out of the ritual still half broken would be a strange reward for five
     * minutes. Nothing carries over the two ritual components, since the new
     * stack is built from the result item rather than copied.
     */
    private static void finish(ServerLevel level, ArmorStand stand,
                               EquipmentSlot slot, ItemStack piece) {
        Item into = resultArmor.get(slot);
        if (into == null) {
            LOGGER.error("No {} armour for slot {}, so a bonded piece is stuck",
                ShellingConfig.get().result(), slot);
            return;
        }
        ItemStack done = new ItemStack(into);
        copy(piece, done, DataComponents.ENCHANTMENTS);
        copy(piece, done, DataComponents.CUSTOM_NAME);
        stand.setItemSlot(slot, done);
        level.playSound(null, stand.blockPosition(),
            SoundEvents.ARMOR_EQUIP_TURTLE.value(), SoundSource.NEUTRAL, 1.0F, 1.4F);
    }

    private static <T> void copy(ItemStack from, ItemStack to,
                                 net.minecraft.core.component.DataComponentType<T> type) {
        T value = from.get(type);
        if (value != null) {
            to.set(type, value);
        }
    }
}
