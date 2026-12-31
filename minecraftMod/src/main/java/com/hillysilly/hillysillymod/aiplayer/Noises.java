package com.hillysilly.hillysillymod.aiplayer;

import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What it has heard of late from things it can't see: the very sounds the
 * game would have sent to a player standing there, and no more than a player
 * could tell from them, which is what it was, which way, and roughly how far.
 * Server thread only.
 */
final class Noises {
    private static final int LASTS = 200;
    private static final int KEPT = 80;
    private static final int LISTED = 6;
    /** Whatever makes a noise as near as this is itself. */
    private static final double OWN = 1.5;
    private static final Set<SoundSource> TELLING =
        Set.of(SoundSource.HOSTILE, SoundSource.NEUTRAL, SoundSource.BLOCKS, SoundSource.PLAYERS);

    private record Noise(String what, Vec3 at, int tick) {
    }

    private final Deque<Noise> noises = new ArrayDeque<>();

    void hear(AiPlayer bot, String sound, SoundSource source, Vec3 at) {
        if (!TELLING.contains(source) || at.closerThan(bot.position(), OWN)) {
            return;
        }
        if (this.noises.size() >= KEPT) {
            this.noises.removeFirst();
        }
        this.noises.addLast(new Noise(name(sound), at, bot.tickCount));
    }

    /** entity.blaze.ambient: blaze; block.stone.step: footsteps; entity.zombie.hurt: zombie hurt. */
    private static String name(String sound) {
        if (sound.endsWith(".step")) {
            return "footsteps";
        }
        String name = sound.startsWith("entity.") ? sound.substring("entity.".length())
            : sound.startsWith("block.") ? sound.substring("block.".length()) : sound;
        return (name.endsWith(".ambient") ? name.substring(0, name.length() - ".ambient".length()) : name)
            .replace("generic.", "").replace('.', ' ');
    }

    String describe(AiPlayer bot) {
        this.noises.removeIf(noise -> bot.tickCount - noise.tick > LASTS);
        Map<String, Integer> counts = new LinkedHashMap<>();
        Map<String, Vec3> last = new LinkedHashMap<>();
        for (Noise noise : this.noises) {
            if (!inView(bot, noise.at)) {
                counts.merge(noise.what, 1, Integer::sum);
                last.put(noise.what, noise.at);
            }
        }
        List<String> lines = new ArrayList<>();
        last.forEach((what, at) -> {
            if (lines.size() < LISTED) {
                lines.add(what + (counts.get(what) > 1 ? " x" + counts.get(what) : "") + " " + roughly(bot, at));
            }
        });
        return String.join("; ", lines);
    }

    /** Whether it sees who made it: then the update has told of them already. */
    private static boolean inView(AiPlayer bot, Vec3 at) {
        return !bot.level().getEntitiesOfClass(LivingEntity.class, AABB.ofSize(at, 5.0, 5.0, 5.0),
            maker -> maker != bot && bot.hasLineOfSight(maker)).isEmpty();
    }

    private static String roughly(AiPlayer bot, Vec3 at) {
        Vec3 to = at.subtract(bot.position());
        double far = to.length();
        return (far < 6.0 ? "very near" : far < 12.0 ? "near" : far < 24.0 ? "some way off" : "far off") + ", "
            + (to.horizontalDistance() < 2.0 ? "" : WorldUpdate.compass(to))
            + (to.y > 3.0 ? " above" : to.y < -3.0 ? " below" : "");
    }
}
