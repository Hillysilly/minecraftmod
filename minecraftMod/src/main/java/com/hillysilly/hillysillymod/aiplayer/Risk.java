package com.hillysilly.hillysillymod.aiplayer;

import com.hillysilly.hillysillymod.aiplayer.task.ItemFilter;
import com.hillysilly.hillysillymod.fakeplayer.FightBrain;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * What any player asks before going somewhere: am I fit for that? One number
 * for how much it can take as it is now, one for what each sort of place tends
 * to deal out. It knows nothing of the plan, and it only advises: whoever
 * gives the order can go anyway.
 */
public final class Risk {
    /** Food past this many meals makes no difference to one trip. */
    private static final int MEALS = 8;
    /** Damage a second of a stone sword, the least to go looking for trouble with. */
    private static final double STONE_SWORD = 8.0;
    private static final double SHIELD = 1.3;
    /** With less health than this nobody goes out into the night, whatever he wears. */
    private static final float HURT = 14.0F;

    /** Sorts of places, with roughly the health a trip there costs somebody without armour. */
    public enum Place {
        NIGHT("a long way outside at night", 22.0),
        CAVES("caves", 22.0),
        DEEP("the deep caves, below y=0", 34.0),
        NETHER("the Nether", 60.0),
        END("the End", 90.0);

        private final String name;
        private final double harm;

        Place(String name, double harm) {
            this.name = name;
            this.harm = harm;
        }
    }

    private Risk() {
    }

    /** The caves it can walk into from here. */
    public static Place cavesAt(BlockPos pos) {
        return pos.getY() < 0 ? Place.DEEP : Place.CAVES;
    }

    public static boolean isNight(ServerLevel level) {
        long time = Math.floorMod(level.getDefaultClockTime(), 24000L);
        return level.dimension() == Level.OVERWORLD && time > 12300 && time < 23000;
    }

    /** Why it had better not leave the Nether now, or null: it is night out there, and it is in no state for that. */
    public static @Nullable String nightOutside(AiPlayer bot) {
        ServerLevel outside = bot.level().getServer().overworld();
        if (bot.level().dimension() != Level.NETHER || !isNight(outside)) {
            return null;
        }
        String against = bot.getHealth() < HURT ? String.format(Locale.ROOT, "it has only %.0f health and carries %d meals",
            bot.getHealth(), meals(bot)) : against(bot, Place.NIGHT);
        return against == null ? null : against + ", and it is night out there for another "
            + Math.max(1, Math.round((23000 - Math.floorMod(outside.getDefaultClockTime(), 24000L)) / 1200.0)) + " min";
    }

    /** How much it can take before it is dead: health and food, stretched by armour, shield and a weapon. */
    static double toughness(AiPlayer bot) {
        return toughness(bot, bot.getHealth(), meals(bot), bot.getArmorValue(), hasShield(bot), weapon(bot));
    }

    private static double toughness(AiPlayer bot, double health, int meals, int armour, boolean shield, double weapon) {
        return (health + Math.min(MEALS, meals)) / (1.0 - 0.04 * Math.min(20, armour)) * (shield ? SHIELD : 1.0)
            * Math.clamp(weapon / STONE_SWORD, 0.5, 1.3);
    }

    /** Null if it is fit for that; else why not, and what would help most. */
    public static @Nullable String against(AiPlayer bot, Place place) {
        double has = toughness(bot);
        if (has >= place.harm) {
            return null;
        }
        return String.format(Locale.ROOT, "not fit for %s (%.0f of %.0f)%s", place.name, has, place.harm, helps(bot));
    }

    private static String helps(AiPlayer bot) {
        List<String> helps = new ArrayList<>();
        if (bot.getHealth() < bot.getMaxHealth() - 4.0F) {
            helps.add("healing first");
        }
        if (weapon(bot) < STONE_SWORD) {
            helps.add("a sword");
        }
        if (!hasShield(bot)) {
            helps.add("a shield (1 iron, 6 planks)");
        }
        if (bot.getArmorValue() < 15) {
            helps.add(bot.getArmorValue() == 0 ? "armour" : "more armour (it has " + bot.getArmorValue() + " of 15 for all iron)");
        }
        if (meals(bot) < MEALS) {
            helps.add("food (it carries " + meals(bot) + ")");
        }
        return helps.isEmpty() ? "" : "; what would help: " + String.join(", ", helps);
    }

    /** One line for the update: what it is fit for as it stands, so that the plan can go by it. */
    static String describe(AiPlayer bot) {
        List<String> fit = new ArrayList<>();
        List<String> unfit = new ArrayList<>();
        double has = toughness(bot);
        for (Place place : Place.values()) {
            (has >= place.harm ? fit : unfit).add(place.name);
        }
        return (fit.isEmpty() ? "nothing dangerous yet" : String.join(", ", fit))
            + (unfit.isEmpty() ? "" : ". NOT yet for: " + String.join(", ", unfit) + helps(bot));
    }

    /** What anybody carries at all times, and what of it is running out. Empty if nothing is. */
    static String shortages(AiPlayer bot) {
        List<String> low = new ArrayList<>();
        int meals = meals(bot);
        if (meals < 6) {
            low.add("food (" + meals + " left, keep 8 or more)");
        }
        int blocks = Kit.throwaways(bot);
        if (blocks < 32) {
            low.add("cheap blocks (" + blocks + ", keep 64)");
        }
        int uses = 0;
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            ItemStack stack = bot.getInventory().getItem(slot);
            uses += stack.is(ItemTags.PICKAXES) ? stack.getMaxDamage() - stack.getDamageValue() : 0;
        }
        if (uses < 100) {
            low.add(uses == 0 ? "no pickaxe" : "pickaxes (" + uses + " blocks left in them)");
        }
        if (weapon(bot) < STONE_SWORD) {
            low.add("no sword");
        }
        if (bot.level().dimension() == Level.OVERWORLD && Kit.find(bot, stack -> stack.is(ItemTags.BEDS)) < 0) {
            low.add("no bed on you (3 wool and 3 planks; it skips nights and is where you come back to)");
        }
        return String.join(", ", low);
    }

    /** Things to eat, cooked or not, leaving out what makes ill. */
    public static int meals(AiPlayer bot) {
        return Kit.count(bot, stack -> stack.has(DataComponents.FOOD) && !stack.is(Items.ROTTEN_FLESH)
            && !stack.is(Items.SPIDER_EYE) && !stack.is(Items.POISONOUS_POTATO) && !stack.is(Items.PUFFERFISH)
            && !ItemFilter.id(stack.getItem()).equals("chicken"));
    }

    private static boolean hasShield(AiPlayer bot) {
        return bot.getOffhandItem().is(Items.SHIELD) || Kit.find(bot, stack -> stack.is(Items.SHIELD)) >= 0;
    }

    private static double weapon(AiPlayer bot) {
        double best = 0.0;
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            best = Math.max(best, FightBrain.damagePerSecond(bot.getInventory().getItem(slot)));
        }
        return best;
    }
}
