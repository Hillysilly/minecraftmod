package com.hillysilly.hillysillymod.client;

import com.hillysilly.hillysillymod.HillysillyMod;
import com.hillysilly.hillysillymod.nanotech.NanotechLaser;
import com.hillysilly.hillysillymod.nanotech.NanotechSuit;
import com.hillysilly.hillysillymod.transform.Transformation;
import com.hillysilly.hillysillymod.transform.Transformation.Form;
import com.hillysilly.hillysillymod.transform.TransformationContent;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.client.event.AddGuiOverlayLayersEvent;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.gui.overlay.ForgeLayer;
import net.minecraftforge.client.gui.overlay.ForgeLayeredDraw;
import net.minecraftforge.event.TickEvent;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * The ability bar: every ability the player can use right now, five at a
 * time, top right, on five keys.
 *
 * <p>Abilities come and go with what the player has: the nanotech suit's
 * appear when it is worn (deploy) and when it is out (beams, blade, missile);
 * the transformation's when they hold a form's effect (transform) and while
 * transformed (ki blast). The bar shows five of them; <b>Ctrl + scroll</b>
 * moves along the list (the hotbar does not scroll while Ctrl is held), and
 * the five slot keys use whatever is in their slot. Holding Ctrl also names
 * each slot.
 *
 * <p>An ability is either pressed (deploy, blade, missile, transform) or held
 * (the beams and the ki blast fire while their slot's key is down). A held
 * ability stops if its slot scrolls away from it, or a screen opens. Jarvis
 * keeps its own keys: he is talked to, not fired.
 *
 * <p>The keys only ask. What each does, and whether it is allowed, is still
 * the server's call in {@link NanotechSuit} and {@link Transformation}, so
 * the bar is purely how a player reaches them.
 */
final class AbilityBar implements ForgeLayer {
    private static final Identifier LAYER = Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "ability_bar");

    static final int SLOTS = 5;
    /** The slot keys, left to right. R, G, H, J and K are unbound in vanilla. */
    private static final KeyMapping[] KEYS = new KeyMapping[SLOTS];

    static {
        int[] defaults = {InputConstants.KEY_R, InputConstants.KEY_G, InputConstants.KEY_H,
            InputConstants.KEY_J, InputConstants.KEY_K};
        for (int i = 0; i < SLOTS; i++) {
            KEYS[i] = new KeyMapping("key." + HillysillyMod.MODID + ".ability_" + (i + 1), defaults[i],
                KeyMapping.Category.GAMEPLAY);
        }
    }

    /** What a press does. */
    private interface Press {
        void press(LocalPlayer player);
    }

    /**
     * One ability.
     *
     * @param id        its name's lang key, under {@code hud.hillysillymod.ability.}
     * @param icon      the item drawn for it
     * @param label     a letter drawn on the icon's corner, or null
     * @param available whether it is on the bar at all
     * @param usable    whether it would work now (drawn dimmed when not)
     * @param active    whether it is on or firing (drawn lit)
     * @param press     what a press does, for a pressed ability; null for a held one
     * @param hold      the held ability this is, for a held one; null for a pressed one
     */
    private record Ability(String id, Function<LocalPlayer, ItemStack> icon, @Nullable String label,
                           Predicate<LocalPlayer> available, Predicate<LocalPlayer> usable,
                           Predicate<LocalPlayer> active, @Nullable Press press, @Nullable Held hold) {
        Component name() {
            return Component.translatable("hud." + HillysillyMod.MODID + ".ability." + this.id);
        }
    }

    /** The held abilities: what the server was last told, so only changes are sent. */
    private enum Held {
        UNIBEAM(NanotechLaser.Emitter.CHEST),
        RIGHT_REPULSOR(NanotechLaser.Emitter.RIGHT_HAND),
        LEFT_REPULSOR(NanotechLaser.Emitter.LEFT_HAND),
        KI_BLAST(null);

        final NanotechLaser.@Nullable Emitter emitter;
        boolean sent;

        Held(NanotechLaser.@Nullable Emitter emitter) {
            this.emitter = emitter;
        }

        /** Whether it can fire at all right now, key aside. */
        boolean ready(LocalPlayer player) {
            return this.emitter != null ? NanotechSuit.canFire(player, this.emitter)
                : Transformation.shown(player) != null;
        }

        void send(boolean firing) {
            if (firing != this.sent) {
                this.sent = firing;
                if (this.emitter != null) {
                    NanotechSuit.requestLaser(this.emitter, firing);
                } else {
                    Transformation.requestKi(firing);
                }
            }
        }
    }

    private static final Predicate<LocalPlayer> SUIT_OUT = NanotechSuit::deployed;
    private static final Predicate<LocalPlayer> ALWAYS = player -> true;

    /** Every ability, in the order the bar lists them. */
    private static final List<Ability> ABILITIES = List.of(
        new Ability("suit", player -> new ItemStack(NanotechSuit.SUIT.get()), null,
            NanotechSuit::wearing, ALWAYS, NanotechSuit::deployed,
            player -> NanotechSuit.requestToggle(), null),
        held("unibeam", Items.BEACON, null, Held.UNIBEAM),
        held("right_repulsor", Items.BLAZE_POWDER, "R", Held.RIGHT_REPULSOR),
        held("left_repulsor", Items.BLAZE_POWDER, "L", Held.LEFT_REPULSOR),
        new Ability("blade", player -> new ItemStack(Items.IRON_SWORD), null,
            SUIT_OUT, player -> player.getMainHandItem().isEmpty() || blade(player),
            AbilityBar::blade, player -> NanotechSuit.requestBlade(), null),
        new Ability("missile", player -> new ItemStack(Items.FIREWORK_ROCKET), null,
            SUIT_OUT, ALWAYS, player -> false, player -> NanotechSuit.requestMissile(), null),
        new Ability("transform", AbilityBar::transformIcon, null,
            player -> Transformation.shown(player) != null || Transformation.highest(player) != null,
            ALWAYS, player -> Transformation.shown(player) != null,
            player -> Transformation.requestToggle(), null),
        new Ability("ki_blast", player -> new ItemStack(Items.FIRE_CHARGE), null,
            player -> Transformation.shown(player) != null, ALWAYS,
            player -> Held.KI_BLAST.sent, null, Held.KI_BLAST));

    private static Ability held(String id, net.minecraft.world.item.Item icon, @Nullable String label, Held hold) {
        Predicate<LocalPlayer> available = hold == Held.KI_BLAST
            ? player -> Transformation.shown(player) != null : SUIT_OUT;
        return new Ability(id, player -> new ItemStack(icon), label, available, hold::ready,
            player -> hold.sent, null, hold);
    }

    private static boolean blade(LocalPlayer player) {
        return NanotechSuit.blade(player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST)).deployed();
    }

    /** The potion of the form a press would go to, or of the form they are in. */
    private static ItemStack transformIcon(LocalPlayer player) {
        Form form = Transformation.shown(player);
        if (form == null) {
            form = Transformation.highest(player);
        }
        return TransformationContent.potion(form == null ? Form.SUPER_SAIYAN : form);
    }

    /** How far along the list of available abilities the bar's first slot is. */
    private static int offset;

    private AbilityBar() {}

    static void register() {
        RegisterKeyMappingsEvent.BUS.addListener(event -> {
            for (KeyMapping key : KEYS) {
                event.register(key);
            }
        });
        TickEvent.ClientTickEvent.Post.BUS.addListener(AbilityBar::onClientTick);
        InputEvent.MouseScrollingEvent.BUS.addListener((Predicate<InputEvent.MouseScrollingEvent>) AbilityBar::onScroll);
        AddGuiOverlayLayersEvent.BUS.addListener(event -> event.getLayeredDraw().addAbove(
            ForgeLayeredDraw.PRE_SLEEP_STACK, LAYER, ForgeLayeredDraw.POTION_EFFECTS, new AbilityBar()));
        ClientPlayerNetworkEvent.LoggingOut.BUS.addListener(event -> {
            offset = 0;
            for (Held hold : Held.values()) {
                hold.sent = false;
            }
        });
    }

    /** What the player can use now, in bar order. */
    private static List<Ability> available(LocalPlayer player) {
        List<Ability> list = new ArrayList<>();
        for (Ability ability : ABILITIES) {
            if (ability.available().test(player)) {
                list.add(ability);
            }
        }
        offset = Math.max(0, Math.min(offset, list.size() - SLOTS));
        return list;
    }

    /** The ability in this slot, or null if the slot is empty. */
    private static @Nullable Ability inSlot(List<Ability> available, int slot) {
        int index = offset + slot;
        return index < available.size() ? available.get(index) : null;
    }

    private static void onClientTick(TickEvent.ClientTickEvent.Post event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            for (KeyMapping key : KEYS) {
                while (key.consumeClick()) {
                    // dropped: there is no one to do it
                }
            }
            for (Held hold : Held.values()) {
                hold.sent = false;
            }
            return;
        }
        List<Ability> available = available(player);
        boolean[] holding = new boolean[Held.values().length];
        for (int i = 0; i < SLOTS; i++) {
            Ability ability = inSlot(available, i);
            while (KEYS[i].consumeClick()) {
                if (ability != null && ability.press() != null) {
                    ability.press().press(player);
                }
            }
            if (ability != null && ability.hold() != null && KEYS[i].isDown()) {
                holding[ability.hold().ordinal()] = true;
            }
        }
        // Only changes are sent. The keys read as up while a screen is open,
        // so opening the inventory mid-beam stops it.
        for (Held hold : Held.values()) {
            hold.send(holding[hold.ordinal()] && hold.ready(player));
        }
    }

    /** Ctrl + scroll moves the bar along; the hotbar is left alone while it does. */
    private static boolean onScroll(InputEvent.MouseScrollingEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.gui.screen() != null || !minecraft.hasControlDown()) {
            return false;
        }
        int count = available(player).size();
        if (count > SLOTS && event.getDeltaY() != 0.0) {
            offset = Math.max(0, Math.min(offset + (event.getDeltaY() < 0.0 ? 1 : -1), count - SLOTS));
        }
        return true;
    }

    // --- drawing ---------------------------------------------------------

    /** One slot's box, the gap between boxes, and the room left at the edge for the ">". */
    private static final int BOX = 22, GAP = 2, MARGIN = 9;

    @Override
    public void extract(GuiGraphicsExtractor graphics, DeltaTracker delta) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        // F1 hides it with the rest of the pre-sleep stack; the debug screen
        // has text in this corner
        if (player == null || minecraft.debugEntries.isOverlayVisible()) {
            return;
        }
        List<Ability> available = available(player);
        if (available.isEmpty()) {
            return;
        }
        Font font = minecraft.font;
        int shown = Math.min(SLOTS, available.size());
        int width = shown * BOX + (shown - 1) * GAP;
        int left = graphics.guiWidth() - MARGIN - width;
        int top = MARGIN + effectRows(player);
        boolean naming = minecraft.hasControlDown();
        for (int i = 0; i < shown; i++) {
            Ability ability = inSlot(available, i);
            if (ability == null) {
                continue;
            }
            int x = left + i * (BOX + GAP);
            boolean active = ability.active().test(player);
            boolean usable = ability.usable().test(player);
            graphics.fill(x, top, x + BOX, top + BOX, 0x90000000);
            graphics.outline(x, top, BOX, BOX, active ? 0xFFFFD21F : 0xFF5A5A5A);
            ItemStack icon = ability.icon().apply(player);
            graphics.fakeItem(icon, x + 3, top + 3);
            if (ability.label() != null) {
                graphics.itemDecorations(font, icon, x + 3, top + 3, ability.label());
            }
            if (!usable) {
                graphics.fill(x + 1, top + 1, x + BOX - 1, top + BOX - 1, 0x99000000);
            }
            // the slot's key under it
            String key = KEYS[i].getTranslatedKeyMessage().getString();
            graphics.text(font, key, x + (BOX - font.width(key)) / 2, top + BOX + 2, 0xFFFFFFFF, true);
            if (naming) {
                Component name = ability.name();
                int row = top + BOX + 12 + i * 10;
                graphics.text(font, Component.literal(key + ": ").append(name),
                    graphics.guiWidth() - MARGIN - font.width(key + ": ") - font.width(name), row, 0xFFFFFFFF, true);
            }
        }
        // more to scroll to, either side
        if (offset > 0) {
            graphics.text(font, "<", left - 7, top + (BOX - 8) / 2, 0xFFFFD21F, true);
        }
        if (offset + SLOTS < available.size()) {
            graphics.text(font, ">", left + width + 1, top + (BOX - 8) / 2, 0xFFFFD21F, true);
        }
    }

    /**
     * How far down vanilla's effect icons reach, so the bar sits under them:
     * a row for beneficial effects at the top, and one under it for harmful.
     */
    private static int effectRows(LocalPlayer player) {
        boolean good = false, bad = false;
        for (MobEffectInstance effect : player.getActiveEffects()) {
            if (!effect.showIcon()) {
                continue;
            }
            if (effect.getEffect().value().isBeneficial()) {
                good = true;
            } else {
                bad = true;
            }
        }
        return (good ? 25 : 0) + (bad ? 26 : 0);
    }
}
