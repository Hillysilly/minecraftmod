package com.hillysilly.hillysillymod.aiplayer.path;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.projectile.hurtingprojectile.DragonFireball;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Harmful clouds, such as dragon's breath and what is left of a thrown
 * potion, and where the next ones are about to be. A path goes round them,
 * and waits outside rather than walk in.
 */
public final class Clouds {
    public static final Clouds NONE = new Clouds(List.of());

    private static final double RANGE = 32.0;
    /** Further up or down than this it does no harm. */
    private static final double LEVEL = 3.0;
    private static final double MARGIN = 0.8;
    /** Ticks of detour a step inside is worth: a second in there costs about a third of its health. */
    private static final double COST = 120.0;
    /** What a dragon's fireball leaves behind, a little generously. */
    private static final double SPLASH = 4.0;

    /** One of them, with the room round it that is to be kept. */
    private record Cloud(Vec3 pos, double radius) {
        boolean holds(double x, double y, double z) {
            return Math.abs(this.pos.y - y) < LEVEL && Math.hypot(this.pos.x - x, this.pos.z - z) < this.radius;
        }
    }

    private final List<Cloud> clouds;

    private Clouds(List<Cloud> clouds) {
        this.clouds = clouds;
    }

    public static Clouds near(AiPlayer bot) {
        List<Cloud> clouds = new ArrayList<>();
        for (AreaEffectCloud cloud : bot.level().getEntitiesOfClass(AreaEffectCloud.class, bot.getBoundingBox().inflate(RANGE),
                cloud -> cloud.getOwner() != bot)) {
            clouds.add(new Cloud(cloud.position(), cloud.getRadius() + MARGIN));
        }
        for (DragonFireball ball : bot.level().getEntitiesOfClass(DragonFireball.class, bot.getBoundingBox().inflate(48.0))) {
            Vec3 flight = ball.getDeltaMovement();
            if (flight.y < -0.01) {
                clouds.add(new Cloud(ball.position().add(flight.scale((bot.getY() - ball.getY()) / flight.y)), SPLASH + MARGIN));
            }
        }
        return clouds.isEmpty() ? NONE : new Clouds(clouds);
    }

    public boolean isEmpty() {
        return this.clouds.isEmpty();
    }

    public boolean at(Vec3 pos) {
        return this.clouds.stream().anyMatch(cloud -> cloud.holds(pos.x, pos.y, pos.z));
    }

    boolean at(BlockPos pos) {
        return this.at(Vec3.atBottomCenterOf(pos));
    }

    double cost(int x, int y, int z) {
        return this.at(new Vec3(x + 0.5, y, z + 0.5)) ? COST : 0.0;
    }

    /** The middles of those that somebody here is in, or would be with one more step. */
    public List<Vec3> round(Vec3 pos) {
        return this.clouds.stream().filter(cloud -> cloud.holds(pos.x, pos.y, pos.z)).map(Cloud::pos).toList();
    }
}
