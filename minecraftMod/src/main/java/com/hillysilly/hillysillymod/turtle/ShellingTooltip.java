package com.hillysilly.hillysillymod.turtle;

import com.hillysilly.hillysillymod.HillysillyMod;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;

/**
 * What a part-finished piece says about itself.
 *
 * <p>The ritual has three steps and a five minute wait, and nothing about it is
 * discoverable: a piece with two shells on it looks like a piece with two
 * shells on it, and a piece whose glue is setting looks finished. Without a
 * tooltip a player who walked away has no way to know whether to come back, and
 * no way to learn the third step exists.
 *
 * <p>It reads the two components straight off the stack, which is the whole
 * reason they live there (see {@link TurtleComponents}): the client is already
 * sent them, so the count and the deadline are answerable here with nothing
 * asked of the server. The remaining time is the deadline minus the client's
 * own game time, which is why the deadline is stored as an absolute rather than
 * a countdown - a countdown would have to be re-sent every tick to say this.
 */
public final class ShellingTooltip {
    /** Under a minute left, the line counts seconds rather than minutes. */
    private static final int SECONDS_ONLY = 60;

    private ShellingTooltip() {}

    public static void register() {
        if (ShellingConfig.get().isPresent()) {
            ItemTooltipEvent.BUS.addListener(ShellingTooltip::onTooltip);
        }
    }

    private static void onTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        Integer shells = stack.get(TurtleComponents.SHELLS.get());
        Long until = stack.get(TurtleComponents.BONDING_UNTIL.get());
        if (shells == null && until == null) {
            return;
        }
        ShellingConfig config = ShellingConfig.get();
        String prefix = "item." + HillysillyMod.MODID + ".shelling.";

        if (shells != null) {
            event.getToolTip().add(Component.translatable(prefix + "shells",
                shells, config.shells()).withStyle(ChatFormatting.GRAY));
        }
        if (until == null) {
            // Say what the next step is. A piece with every shell on it and no
            // glue is the one state that looks complete and is not.
            String key = shells != null && shells >= config.shells()
                ? "needs_glue" : "needs_shells";
            event.getToolTip().add(Component.translatable(prefix + key)
                .withStyle(ChatFormatting.DARK_GRAY));
            return;
        }

        Level level = event.getEntity() == null ? null : event.getEntity().level();
        if (level == null) {
            // No clock to measure against - a tooltip built outside a world, as
            // the recipe book and some mod screens do. Saying "setting" is
            // true and saying a time would not be.
            event.getToolTip().add(Component.translatable(prefix + "setting")
                .withStyle(ChatFormatting.AQUA));
            return;
        }
        long left = until - level.getGameTime();
        if (left <= 0) {
            // The deadline has passed but the piece is not on a stand, so
            // nothing has finished it. Saying so beats counting down past zero.
            event.getToolTip().add(Component.translatable(prefix + "ready")
                .withStyle(ChatFormatting.AQUA));
            return;
        }
        event.getToolTip().add(Component.translatable(prefix + "setting_for",
            remaining(left)).withStyle(ChatFormatting.AQUA));
    }

    /**
     * Ticks as a clock a player can act on.
     * <p>
     * Minutes and seconds while there are minutes left, seconds alone under
     * one. "4:07" for a long wait and "38s" for a short one, rather than
     * "0:38", because the leading zero reads as part of a longer wait.
     */
    private static String remaining(long ticks) {
        // Rounded up, so a piece with one tick left says 1s rather than 0s.
        // The threshold is then compared in seconds and not in ticks, or 1199
        // ticks rounds to sixty and prints "60s" where "1:00" was wanted.
        long seconds = (ticks + 19) / 20;
        if (seconds < SECONDS_ONLY) {
            return seconds + "s";
        }
        return String.format("%d:%02d", seconds / 60, seconds % 60);
    }
}
