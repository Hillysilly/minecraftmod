package com.hillysilly.hillysillymod.aiplayer;

import com.hillysilly.hillysillymod.fakeplayer.ActionPack;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

import java.util.List;

/** What it looks at with nothing to do: people first, then animals and monsters, then nothing in particular. */
final class Gaze {
    private static final double NEAR = 12.0;

    private final AiPlayer bot;
    private @Nullable LivingEntity at;
    private float yaw;
    private float pitch;
    private int until;

    Gaze(AiPlayer bot) {
        this.bot = bot;
    }

    void tick() {
        if (this.bot.tickCount >= this.until || this.at != null && (!this.at.isAlive()
            || this.bot.distanceTo(this.at) > NEAR + 4.0)) {
            this.choose();
        }
        if (this.at != null) {
            this.bot.actions.turnTo(this.at.getEyePosition(), ActionPack.Turn.EASY);
        } else {
            this.bot.actions.turnTo(this.yaw, this.pitch, ActionPack.Turn.EASY);
        }
    }

    private void choose() {
        RandomSource random = this.bot.getRandom();
        this.until = this.bot.tickCount + 30 + random.nextInt(90);
        this.at = null;
        if (random.nextFloat() < 0.6F) {
            List<LivingEntity> near = this.bot.level().getEntitiesOfClass(LivingEntity.class,
                this.bot.getBoundingBox().inflate(NEAR), entity -> entity != this.bot && !entity.isInvisible()
                    && this.bot.hasLineOfSight(entity));
            List<LivingEntity> people = near.stream().filter(entity -> entity instanceof Player).toList();
            List<LivingEntity> from = people.isEmpty() ? near : people;
            if (!from.isEmpty()) {
                this.at = from.get(random.nextInt(from.size()));
                return;
            }
        }
        this.yaw = this.bot.getYRot() + (float) random.nextGaussian() * 45.0F;
        this.pitch = Mth.clamp(4.0F + (float) random.nextGaussian() * 9.0F, -30.0F, 35.0F);
    }
}
