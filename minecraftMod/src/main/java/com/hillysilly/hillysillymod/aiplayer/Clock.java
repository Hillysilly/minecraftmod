package com.hillysilly.hillysillymod.aiplayer;

import com.hillysilly.hillysillymod.aiplayer.task.Task;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * How long its order has been running, and when it last got something worth
 * having. Claude can't feel time go by: Haiku once called a hunt off for having
 * brought nothing "for many minutes", 65 seconds after the last pearl.
 */
final class Clock {
    static final int EVERY = 20;
    private static final int LISTED = 4;
    /** Older than this it says nothing about how things are going. */
    private static final int OLD = 20 * 60 * 20;

    private final Map<Item, Integer> had = new HashMap<>();
    private final Map<Item, Integer> gainedAt = new HashMap<>();
    @Nullable private AiPlayer body;
    @Nullable private Task task;
    private int taskAt;

    void tick(AiPlayer bot) {
        int now = bot.level().getServer().getTickCount();
        this.follow(bot, now);
        Map<Item, Integer> has = new HashMap<>();
        for (int slot = 0; slot < bot.getInventory().getContainerSize(); slot++) {
            ItemStack stack = bot.getInventory().getItem(slot);
            if (!stack.isEmpty() && (Kit.isGood(stack) || stack.has(DataComponents.FOOD))) {
                has.merge(stack.getItem(), stack.getCount(), Integer::sum);
            }
        }
        // What it has on coming into the world isn't news.
        if (this.body == bot) {
            has.forEach((item, count) -> {
                if (count > this.had.getOrDefault(item, 0)) {
                    this.gainedAt.put(item, now);
                }
            });
        }
        this.body = bot;
        this.had.clear();
        this.had.putAll(has);
    }

    private void follow(AiPlayer bot, int now) {
        if (bot.order() != this.task) {
            this.task = bot.order();
            this.taskAt = now;
        }
    }

    String describe(AiPlayer bot) {
        int now = bot.level().getServer().getTickCount();
        this.follow(bot, now);
        List<String> gains = this.gainedAt.entrySet().stream().filter(gain -> now - gain.getValue() < OLD)
            .sorted(Map.Entry.<Item, Integer>comparingByValue().reversed()).limit(LISTED)
            .map(gain -> BuiltInRegistries.ITEM.getKey(gain.getKey()).getPath() + " " + time(now - gain.getValue()) + " ago (has "
                + this.had.getOrDefault(gain.getKey(), 0) + ")").toList();
        return (this.task == null ? "without an order" : "this order has run") + " for " + time(now - this.taskAt)
            + (gains.isEmpty() ? "" : "; last got " + String.join(", ", gains));
    }

    private static String time(int ticks) {
        int seconds = ticks / 20;
        return seconds < 120 ? seconds + " s" : seconds / 60 + " min";
    }
}
