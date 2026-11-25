package com.hillysilly.hillysillymod.sea;

import com.hillysilly.hillysillymod.HillysillyMod;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Right click to be told how deep the sea is under you.
 *
 * <p>It lives beside the crushing depth rather than with the survey staff
 * because that is what the number is <em>for</em>. Every rung of the armour
 * ladder is written as a y - sunken silver reaches 175, drowned mithril 80,
 * aquamarine -30 - and without a way to read a y off the world those numbers
 * are something you learn by dying at them. See {@link CrushTable}.
 *
 * <p>It reports two numbers, because "depth" on its own is ambiguous in a
 * dimension three hundred blocks deep: the <strong>y of the seafloor</strong>,
 * which is the one the armour is rated against, and <strong>how far below you
 * it is</strong>, which is the one that tells you whether the swim down is
 * worth starting. Said on the action bar rather than in chat, because this is
 * a thing you check repeatedly on the way down and chat would fill with it.
 */
public class DepthMeterItem extends Item {

    private static final String PREFIX = "item." + HillysillyMod.MODID + ".depth_meter.";

    public DepthMeterItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }

        int x = player.getBlockX();
        int z = player.getBlockZ();
        // OCEAN_FLOOR rather than OCEAN_FLOOR_WG: the _WG pair is only
        // maintained while a chunk is being generated, and by the time
        // somebody is standing here holding this it is long finished. This one
        // also ignores fluids, which is the whole point - it finds the bed of
        // the sea and not its surface.
        int floor = level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 1;
        if (floor < level.getMinY()) {
            say(player, PREFIX + "unknown");
            return InteractionResult.SUCCESS;
        }

        int feet = player.getBlockY();
        if (feet > floor + 1) {
            say(player, PREFIX + "below", floor, feet - floor - 1);
        } else if (feet <= floor) {
            // Inside a cave, or under an overhang: the seabed is overhead.
            say(player, PREFIX + "above", floor, floor - feet + 1);
        } else {
            say(player, PREFIX + "here", floor);
        }
        return InteractionResult.SUCCESS;
    }

    private static void say(Player player, String key, Object... args) {
        player.sendOverlayMessage(
            Component.translatable(key, args).withStyle(ChatFormatting.AQUA));
    }
}
