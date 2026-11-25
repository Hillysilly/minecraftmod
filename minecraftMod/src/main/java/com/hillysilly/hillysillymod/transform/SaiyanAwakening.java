package com.hillysilly.hillysillymod.transform;

import com.hillysilly.hillysillymod.HillysillyMod;
import com.hillysilly.hillysillymod.transform.Transformation.Form;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.inventory.BrewingStandMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.fml.LogicalSide;
import org.jspecify.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * How each form is unlocked, and the lock on brewing it.
 *
 * <p>Each locked form has an advancement in the Saiyan tab
 * ({@code data/hillysillymod/advancement/saiyan/}), whose root is taming an
 * animal. Until a player has a form's advancement, a brewing stand will not
 * take that form's ingredient from them: put it in and it goes back to their
 * inventory with a message. Creative players are not stopped.
 *
 * <p>Super Saiyan is awakened by grief: the first time a player's pet is
 * killed, they transform on the spot - the effect for a potion's 10 minutes,
 * with the sound and the aura - and earn the advancement, which unlocks the
 * potion. Only the first time: after that the potion is theirs to brew.
 *
 * <p>Super Saiyan 2 is unlocked by the same advancement. Blue and Ultra
 * Instinct are not locked yet; their unlocks are still to be decided. Each is
 * one entry in {@link #UNLOCKS} once they are. They are brewed from the
 * potions below them, so they sit behind those locks already.
 *
 * <p>The lock is on the brewing stand's screen, so a stand fed by a hopper,
 * or a potion someone else brewed, gets round it.
 */
public final class SaiyanAwakening {
    /** The advancement each locked form needs. A form not here is unlocked. */
    private static final Map<Form, Identifier> UNLOCKS = new EnumMap<>(Form.class);

    static {
        UNLOCKS.put(Form.SUPER_SAIYAN, id("saiyan/super_saiyan"));
        // the same awakening opens the next step
        UNLOCKS.put(Form.SUPER_SAIYAN_2, id("saiyan/super_saiyan"));
    }

    private static final Identifier ROOT = id("saiyan/root");
    /** How long the awakening lasts: the base potion's 10 minutes. */
    private static final int AWAKENING_TICKS = 10 * 60 * 20;

    private SaiyanAwakening() {}

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(HillysillyMod.MODID, path);
    }

    static void register() {
        LivingDeathEvent.BUS.addListener((Consumer<LivingDeathEvent>) SaiyanAwakening::onDeath);
        TickEvent.PlayerTickEvent.Post.BUS.addListener(SaiyanAwakening::onPlayerTick);
    }

    /**
     * A pet has died: if it was this owner's first loss, the rage awakens.
     * Any tamed animal with an owner online counts (a dog, a cat, a parrot, a
     * horse), killed by anything.
     */
    private static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof OwnableEntity pet)
            || !(pet.getOwner() instanceof ServerPlayer owner)
            || !owner.isAlive() || unlocked(owner, Form.SUPER_SAIYAN)) {
            return;
        }
        award(owner, ROOT);
        award(owner, UNLOCKS.get(Form.SUPER_SAIYAN));
        owner.addEffect(new MobEffectInstance(TransformationContent.effect(Form.SUPER_SAIYAN), AWAKENING_TICKS));
        if (Transformation.of(owner) == null) {
            Transformation.transform(owner, Form.SUPER_SAIYAN);
        }
    }

    /** Whether this player may brew this form: it is unlocked, or they have its advancement. */
    public static boolean unlocked(ServerPlayer player, Form form) {
        Identifier id = UNLOCKS.get(form);
        if (id == null) {
            return true;
        }
        AdvancementHolder advancement = advancement(player, id);
        return advancement == null || player.getAdvancements().getOrStartProgress(advancement).isDone();
    }

    /** Every criterion of it, so it completes whatever its criteria are. */
    private static void award(ServerPlayer player, Identifier id) {
        AdvancementHolder advancement = advancement(player, id);
        if (advancement != null) {
            for (String criterion : player.getAdvancements().getOrStartProgress(advancement).getRemainingCriteria()) {
                player.getAdvancements().award(advancement, criterion);
            }
        }
    }

    private static @Nullable AdvancementHolder advancement(ServerPlayer player, Identifier id) {
        return player.level().getServer().getAdvancements().get(id);
    }

    /**
     * The brewing lock: while a player has a brewing stand open, a locked
     * form's ingredient in its ingredient slot goes back to them. Checked each
     * tick rather than at each way of putting it there (a click, a shift-click,
     * a drag, a number key), since this catches all of them.
     */
    private static void onPlayerTick(TickEvent.PlayerTickEvent.Post event) {
        if (event.side() != LogicalSide.SERVER || !(event.player() instanceof ServerPlayer player)
            || !(player.containerMenu instanceof BrewingStandMenu menu) || player.isCreative()) {
            return;
        }
        Slot slot = menu.getSlot(3);    // the ingredient
        ItemStack stack = slot.getItem();
        if (stack.isEmpty()) {
            return;
        }
        for (Form form : UNLOCKS.keySet()) {
            if (stack.is(TransformationContent.ingredient(form)) && !unlocked(player, form)) {
                slot.set(ItemStack.EMPTY);
                player.getInventory().placeItemBackInInventory(stack);
                player.sendOverlayMessage(Component.translatable(
                    "message." + HillysillyMod.MODID + ".transform.locked",
                    Component.translatable("effect." + HillysillyMod.MODID + "." + form.id)));
                return;
            }
        }
    }
}
