package com.hillysilly.hillysillymod.sea;

import com.hillysilly.hillysillymod.HillysillyMod;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;

/**
 * What a piece of armour says about how deep it will let you go.
 *
 * <p>The crushing depth is the one mechanic in the mod with no tell at all.
 * The damage arrives with no warning and no cause a player can see, and the
 * thing that fixes it is a specific material - so without this, working out
 * that sunken silver buys you seventy-five blocks and drowned mithril another
 * ninety-five means dying at each of them and guessing. The numbers are the
 * progression; they may as well be legible.
 *
 * <p>Read straight off {@link SeaBands#crush()}, which is loaded from the same
 * index on both sides, so this costs the server nothing and needs no component
 * on the stack.
 */
public final class CrushTooltip {
    private CrushTooltip() {}

    public static void register() {
        // A pack with no crush table has nothing to say here.
        if (SeaBands.crush() != null) {
            ItemTooltipEvent.BUS.addListener(CrushTooltip::onTooltip);
        }
    }

    private static void onTooltip(ItemTooltipEvent event) {
        CrushTable table = SeaBands.crush();
        if (table == null) {
            return;
        }
        // Only armour matches: materialOf reads the piece suffix off the id,
        // so a sword of the same material answers null and says nothing.
        String material = CrushTable.materialOf(event.getItemStack());
        if (material == null) {
            return;
        }
        Integer safe = table.safeY().get(material);
        if (safe == null) {
            return;
        }

        String prefix = "item." + HillysillyMod.MODID + ".crush.";
        event.getToolTip().add(Component.translatable(prefix + "depth", safe)
            .withStyle(ChatFormatting.AQUA));
        // Said plainly, because a quarter of a set being worth a quarter of
        // the depth is not something anyone would assume.
        event.getToolTip().add(Component.translatable(prefix + "partial")
            .withStyle(ChatFormatting.DARK_GRAY));
    }
}
