package com.hillysilly.hillysillymod.hub;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

import java.util.Objects;
import java.util.UUID;

/**
 * Keeps an orbital laser module's entry on its network true.
 *
 * <p>The network records its modules so Jarvis can tell it has one with the
 * module unloaded. This is what keeps that record honest: every few seconds
 * while loaded, the module finds the network it is connected to now, and if
 * that has changed (connected late, cut off, moved to another network's
 * blocks) it moves its entry; and when it is broken it takes the entry away.
 */
public class OrbitalLaserBlockEntity extends BlockEntity {
    private static final int RECHECK_TICKS = 100;

    private @Nullable UUID registeredTo;
    private int countdown;

    public OrbitalLaserBlockEntity(BlockPos pos, BlockState state) {
        super(HubContent.ORBITAL_LASER_ENTITY.get(), pos, state);
    }

    static void serverTick(Level level, BlockPos pos, BlockState state, OrbitalLaserBlockEntity module) {
        if (level instanceof ServerLevel server && --module.countdown <= 0) {
            module.countdown = RECHECK_TICKS;
            module.resync(server, NetworkPart.findNetwork(server, pos));
        }
    }

    private void resync(ServerLevel level, @Nullable UUID now) {
        HubNetworks networks = HubNetworks.of(level.getServer());
        GlobalPos here = GlobalPos.of(level.dimension(), this.worldPosition);
        HubNetwork current = networks.get(now);
        if (!Objects.equals(now, this.registeredTo)) {
            HubNetwork before = networks.get(this.registeredTo);
            if (before != null) {
                networks.setOrbital(before, here, false);
            }
            this.registeredTo = current == null ? null : now;
            setChanged();
        }
        if (current != null) {
            networks.setOrbital(current, here, true);
        }
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        super.preRemoveSideEffects(pos, state);
        if (this.level instanceof ServerLevel level) {
            resync(level, null);
        }
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        this.registeredTo = input.read("network", UUIDUtil.CODEC).orElse(null);
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.storeNullable("network", UUIDUtil.CODEC, this.registeredTo);
    }
}
