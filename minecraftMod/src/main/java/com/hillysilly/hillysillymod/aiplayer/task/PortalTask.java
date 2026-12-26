package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import com.hillysilly.hillysillymod.fakeplayer.ActionPack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Walks into the nearest portal and stands there until it is somewhere else.
 * Paths keep out of portals, or it would end up in one by accident, so going
 * through on purpose is an order of its own.
 */
public final class PortalTask extends Task {
    private static final int FAR = 48;
    /** Longest it takes from the doorstep: a Nether portal needs four seconds of standing in it. */
    private static final int LIMIT = 300;

    private final ServerLevel from;
    private final List<BlockPos> portal = new ArrayList<>();
    private final PathFollower path;
    private boolean there;
    private int ticks;

    public PortalTask(AiPlayer bot) {
        super(bot);
        this.from = bot.level();
        BlockPos here = bot.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(here.offset(-FAR, -24, -FAR), here.offset(FAR, 24, FAR))) {
            if (isPortal(pos) && !isPortal(pos.below())) {
                this.portal.add(pos.immutable());
            }
        }
        BlockPos nearest = this.portal.stream()
            .min((a, b) -> Double.compare(a.distSqr(here), b.distSqr(here))).orElse(here);
        // Only the one it belongs to, or the way to it could lead past to another.
        this.portal.removeIf(pos -> pos.distSqr(nearest) > 16.0);
        Goal near = Goal.near(nearest, 1.0);
        this.path = new PathFollower(bot, new Goal() {
            @Override
            public boolean reached(int x, int y, int z) {
                for (BlockPos pos : PortalTask.this.portal) {
                    int up = y - pos.getY();
                    if (Math.abs(x - pos.getX()) + Math.abs(z - pos.getZ()) == 1 && up >= -1 && up <= 1
                        && !isPortal(new BlockPos(x, y, z))) {
                        return true;
                    }
                }
                return false;
            }

            @Override
            public double heuristic(int x, int y, int z) {
                return near.heuristic(x, y, z);
            }
        }, PathOptions.ANYTHING);
    }

    private boolean isPortal(BlockPos pos) {
        return this.from.isLoaded(pos) && (this.from.getBlockState(pos).is(Blocks.NETHER_PORTAL)
            || this.from.getBlockState(pos).is(Blocks.END_PORTAL));
    }

    @Override
    public Status tick() {
        if (this.bot.level() != this.from) {
            this.bot.actions.stopAll();
            return this.done("it is in " + this.bot.level().dimension().identifier().getPath() + " now, at "
                + this.bot.blockPosition().toShortString());
        }
        if (this.portal.isEmpty()) {
            return this.failed("there is no lit portal within " + FAR + " blocks");
        }
        if (isPortal(this.bot.blockPosition()) || this.there) {
            this.there = true;
            return this.stepIn();
        }
        return switch (this.path.tick()) {
            case MOVING -> Status.RUNNING;
            case FAILED -> this.failed("it can't get to the portal: " + this.path.problem());
            case ARRIVED -> {
                this.there = true;
                yield Status.RUNNING;
            }
        };
    }

    private Status stepIn() {
        if (++this.ticks > LIMIT) {
            return this.failed("nothing happened in the portal");
        }
        ActionPack actions = this.bot.actions;
        if (isPortal(this.bot.blockPosition()) && this.bot.portalProcess != null) {
            actions.stopAll();
            return Status.RUNNING;
        }
        BlockPos in = this.portal.getFirst();
        for (BlockPos pos : this.portal) {
            if (pos.distToCenterSqr(this.bot.position()) < in.distToCenterSqr(this.bot.position())) {
                in = pos;
            }
        }
        actions.lookAt(Vec3.atCenterOf(in));
        actions.setForward(1.0F);
        BlockPos ahead = this.bot.blockPosition().relative(Direction.getApproximateNearest(
            in.getX() + 0.5 - this.bot.getX(), 0.0, in.getZ() + 0.5 - this.bot.getZ()));
        boolean step = !this.from.getBlockState(ahead).getCollisionShape(this.from, ahead).isEmpty();
        if (this.bot.onGround() && (step || this.bot.getY() < in.getY() - 0.5)) {
            actions.start(ActionPack.Type.JUMP, ActionPack.Action.once());
        }
        return Status.RUNNING;
    }

    @Override
    public void resume() {
        this.there = false;
        this.ticks = 0;
        this.path.replan();
    }

    @Override
    public String describe() {
        return "going through the portal";
    }
}
