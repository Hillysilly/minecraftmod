package com.hillysilly.hillysillymod.aiplayer.task;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import com.hillysilly.hillysillymod.aiplayer.AiPlayer;

import java.util.Locale;
import java.util.function.BiPredicate;

/**
 * One entry of an attack list, as Claude writes it: {@code #123} (the id a
 * world update gives an entity), a player's name, a kind of mob
 * ({@code zombie}), or {@code hostile} for any monster.
 */
public record Targets(String name, BiPredicate<AiPlayer, LivingEntity> test) {
    static Targets only(LivingEntity target) {
        return new Targets(target.getDisplayName().getString(), (bot, entity) -> entity == target);
    }

    public static Targets parse(String text) {
        String wanted = text.strip();
        if (wanted.startsWith("#")) {
            try {
                int id = Integer.parseInt(wanted.substring(1));
                return new Targets(wanted, (bot, entity) -> entity.getId() == id);
            } catch (NumberFormatException e) {
                throw new BadStep("\"" + text + "\" is not an entity id; they look like #123");
            }
        }
        if (wanted.isEmpty()) {
            throw new BadStep("an attack target can't be empty");
        }
        if (wanted.equalsIgnoreCase("hostile")) {
            return new Targets("hostile mob", (bot, entity) -> entity instanceof Enemy
                || entity instanceof Mob mob && mob.getTarget() == bot);
        }
        String kind = wanted.toLowerCase(Locale.ROOT).replace(' ', '_');
        String id = kind.contains(":") ? kind : "minecraft:" + kind;
        return new Targets(wanted, (bot, entity) -> entity instanceof Player player
            ? player.getGameProfile().name().equalsIgnoreCase(wanted)
            : BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString().equals(id));
    }

    /** The same for anything at all: an end crystal, a boat, a minecart. */
    boolean matchesAny(AiPlayer bot, Entity entity) {
        if (entity instanceof LivingEntity living) {
            return this.matches(bot, living);
        }
        if (this.name.startsWith("#")) {
            return entity.isAlive() && this.name.equals("#" + entity.getId());
        }
        String kind = this.name.toLowerCase(Locale.ROOT).replace(' ', '_');
        return entity.isAlive() && BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString()
            .equals(kind.contains(":") ? kind : "minecraft:" + kind);
    }

    public boolean matches(AiPlayer bot, LivingEntity entity) {
        if (entity == bot || !entity.isAlive() || entity.isRemoved()
            || entity instanceof Player player && (player.isCreative() || player.isSpectator())) {
            return false;
        }
        return this.test.test(bot, entity);
    }
}
