package com.hillysilly.hillysillymod.client;

import com.hillysilly.hillysillymod.jarvis.JarvisCombat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;

/**
 * The client half of Jarvis's fight assist (see {@code jarvis/JarvisCombat}):
 * for as long as the server said, the player's aim is held on the target, and
 * a full-strength hit is thrown whenever one would land.
 *
 * <p>Aim is set every frame, just before the frame is drawn, so it tracks
 * smoothly and the mouse cannot pull it away. Both the current and previous
 * rotations are set, so nothing interpolates back toward where the mouse was.
 *
 * <p>Hits go through {@code gameMode.attack}, the same call a click makes, and
 * only when the crosshair's own ray says it is on the target, the target is in
 * the player's interaction range (3 blocks in survival) and the attack cooldown
 * is full. So every hit is a real, full-damage, in-reach hit; the server
 * checks reach as for any other.
 */
final class FightAssistClient {
    /** Gives up on a target that gets this far away. */
    private static final double LOST_RANGE = 32.0;

    private static int targetId = -1;
    private static int ticksLeft;

    private FightAssistClient() {}

    static void register() {
        JarvisCombat.setClientHandler(assist -> {
            targetId = assist.targetId();
            ticksLeft = assist.ticks();
        });
        TickEvent.RenderTickEvent.Pre.BUS.addListener(FightAssistClient::onFrame);
        TickEvent.ClientTickEvent.Post.BUS.addListener(FightAssistClient::onTick);
    }

    private static void onFrame(TickEvent.RenderTickEvent.Pre event) {
        if (ticksLeft <= 0) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        LocalPlayer player = client.player;
        LivingEntity target = target(client);
        if (player == null || target == null) {
            return;
        }
        float partial = event.timer().getGameTimeDeltaPartialTick(true);
        // the middle of the target's body, where it is this frame
        Vec3 aim = target.getPosition(partial).add(0.0, target.getBbHeight() * 0.5, 0.0);
        Vec3 look = aim.subtract(player.getEyePosition(partial));
        float yaw = (float) (Math.toDegrees(Math.atan2(look.z, look.x)) - 90.0);
        float pitch = (float) -Math.toDegrees(Math.atan2(look.y, Math.hypot(look.x, look.z)));
        player.setYRot(yaw);
        player.setXRot(pitch);
        player.yRotO = yaw;
        player.xRotO = pitch;
        player.setYHeadRot(yaw);
    }

    private static void onTick(TickEvent.ClientTickEvent.Post event) {
        if (ticksLeft <= 0) {
            return;
        }
        ticksLeft--;
        Minecraft client = Minecraft.getInstance();
        LocalPlayer player = client.player;
        LivingEntity target = target(client);
        if (player == null || !player.isAlive() || target == null
            || player.distanceTo(target) > LOST_RANGE) {
            stop();
            return;
        }
        boolean onTarget = client.hitResult instanceof EntityHitResult hit && hit.getEntity() == target;
        if (onTarget && client.gui.screen() == null && !player.isUsingItem()
            && player.getAttackStrengthScale(0.5F) >= 1.0F
            && player.isWithinEntityInteractionRange(target, 0.0)) {
            client.gameMode.attack(player, target);
            player.swing(InteractionHand.MAIN_HAND);
        }
        if (ticksLeft <= 0) {
            stop();
        }
    }

    private static LivingEntity target(Minecraft client) {
        if (client.level == null || targetId < 0) {
            return null;
        }
        Entity entity = client.level.getEntity(targetId);
        return entity instanceof LivingEntity living && living.isAlive() && !living.isRemoved()
            ? living : null;
    }

    private static void stop() {
        targetId = -1;
        ticksLeft = 0;
    }
}
