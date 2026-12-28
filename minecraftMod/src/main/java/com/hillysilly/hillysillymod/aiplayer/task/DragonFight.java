package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import com.hillysilly.hillysillymod.fakeplayer.FightBrain;
import net.minecraft.core.BlockPos;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Fighting the Ender Dragon, which the fight brain can't: it flies, it is
 * made of parts, and it can only be reached while it perches. So: arrows
 * while it flies, if there are any, and the sword to its head (four times the
 * damage of anywhere else) when it sits down. Out of its breath either way.
 */
final class DragonFight {
    private static final double REACH = 3.0;
    /** How far from the middle it waits for the dragon to come down. */
    private static final double WAIT = 9.0;
    /** Below this health it keeps out of breath even if that means giving up a hit. */
    private static final float CAREFUL = 13.0F;

    private final AiPlayer bot;
    private final EnderDragon dragon;
    private @Nullable PathFollower path;
    private @Nullable PathFollower down;

    private BlockPos aimed = BlockPos.ZERO;
    private @Nullable UseItemTask shot;
    private int cooldown;

    DragonFight(AiPlayer bot, EnderDragon dragon) {
        this.bot = bot;
        this.dragon = dragon;
    }

    void tick() {
        List<Vec3> breath = this.breath();
        // Its head within reach is worth a burn; an arrow can be shot from anywhere.
        if (!breath.isEmpty() && (this.bot.getHealth() < CAREFUL
            || !this.dragon.getPhaseManager().getCurrentPhase().isSitting())) {
            this.endShot();
            this.walk(Goal.away(breath, 7.0), this.bot.blockPosition());
            return;
        }
        if (this.comeDown()) {
            return;
        }
        if (this.dragon.getPhaseManager().getCurrentPhase().isSitting()) {
            this.endShot();
            this.strike();
        } else if (!this.shoot()) {
            this.wait(breath);
        }
    }

    /** Off whatever it shot the crystals from: up there one flap of a wing is a deadly fall. True until it is down. */
    private boolean comeDown() {
        BlockPos middle = this.ground(this.dragon.getFightOrigin().getX(), this.dragon.getFightOrigin().getZ());
        if (this.down == null && this.bot.getY() > middle.getY() + 5.0) {
            this.endShot();
            this.path = null;
            Goal near = Goal.near(middle, WAIT);
            this.down = new PathFollower(this.bot, new Goal() {
                @Override
                public boolean reached(int x, int y, int z) {
                    return y <= middle.getY() + 1;
                }

                @Override
                public double heuristic(int x, int y, int z) {
                    return near.heuristic(x, y, z);
                }
            }, PathOptions.ANYTHING).bold();
        }
        if (this.down != null && this.down.tick() != PathFollower.Status.MOVING) {
            this.down = null;
        }
        return this.down != null;
    }

    void stop() {
        this.endShot();
        this.bot.actions.stopAll();
    }

    /** The clouds it is in or about to be in. */
    private List<Vec3> breath() {
        return LeaveCloudTask.clouds(this.bot);
    }

    private void strike() {
        holdSword(this.bot);
        Entity part = this.dragon.head;
        Vec3 eyes = this.bot.getEyePosition();
        if (part.getBoundingBox().distanceToSqr(eyes) > REACH * REACH) {
            // Not the head, then: anything in reach is better than nothing.
            for (Entity other : this.dragon.getSubEntities()) {
                if (other.getBoundingBox().distanceToSqr(eyes) <= REACH * REACH) {
                    part = other;
                }
            }
        }
        if (part.getBoundingBox().distanceToSqr(eyes) <= REACH * REACH
            && this.bot.getAttackStrengthScale(0.5F) >= 1.0F) {
            this.bot.actions.lookAt(part.getBoundingBox().getCenter());
            this.bot.actions.hit(part);
        }
        Vec3 head = this.dragon.head.position();
        BlockPos under = this.ground(head.x, head.z);
        if (this.dragon.head.getBoundingBox().distanceToSqr(eyes) > (REACH - 0.5) * (REACH - 0.5)) {
            this.walk(Goal.near(under, 1.0), under);
        } else {
            this.bot.actions.setForward(0.0F);
        }
    }

    /** An arrow at it, over and over. False without a bow, arrows or a view of it. */
    private boolean shoot() {
        if (this.shot == null) {
            if (--this.cooldown > 0 || this.bot.distanceTo(this.dragon) > 60.0F || !this.bot.onGround()
                || Kit.find(this.bot, stack -> stack.is(Items.BOW)) < 0
                || Kit.find(this.bot, stack -> stack.is(Items.ARROW)) < 0
                || !this.bot.hasLineOfSight(this.dragon)) {
                return false;
            }
            this.path = null;
            this.shot = new UseItemTask(this.bot, new ItemFilter("bow"), null, null, null, Targets.only(this.dragon), null,
                0, 1);
        }
        if (this.shot.tick() != Task.Status.RUNNING) {
            this.endShot();
        }
        return true;
    }

    private void endShot() {
        if (this.shot != null) {
            this.shot.stop();
            this.shot = null;
            this.cooldown = 5;
        }
    }

    private void wait(List<Vec3> breath) {
        if (!breath.isEmpty()) {
            this.walk(Goal.away(breath, 7.0), this.bot.blockPosition());
            return;
        }
        BlockPos middle = this.ground(this.dragon.getFightOrigin().getX(), this.dragon.getFightOrigin().getZ());
        if (Math.hypot(this.bot.getX() - middle.getX(), this.bot.getZ() - middle.getZ()) > WAIT + 3.0) {
            this.walk(Goal.column(middle.getX(), middle.getZ(), WAIT), middle);
        } else {
            this.bot.actions.stopAll();
            this.path = null;
        }
    }

    private BlockPos ground(double x, double z) {
        BlockPos column = BlockPos.containing(x, 0.0, z);
        int y = Math.min(this.bot.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.getX(),
            column.getZ()), this.bot.blockPosition().getY() + 4);
        return column.atY(y);
    }

    private void walk(Goal goal, BlockPos to) {
        if (this.path == null || to.distSqr(this.aimed) > 4.0) {
            this.aimed = to;
            this.path = new PathFollower(this.bot, goal, PathOptions.WALK_ONLY).bold();
        }
        if (this.path.tick() != PathFollower.Status.MOVING) {
            this.path = null;
        }
    }

    static void holdSword(AiPlayer bot) {
        int best = -1;
        double most = FightBrain.damagePerSecond(ItemStack.EMPTY);
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            double damage = FightBrain.damagePerSecond(bot.getInventory().getItem(slot));
            if (damage > most) {
                most = damage;
                best = slot;
            }
        }
        Kit.hold(bot, best);
    }
}
