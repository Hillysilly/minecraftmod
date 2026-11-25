package com.hillysilly.hillysillymod.hub;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

import java.util.UUID;

/**
 * A hub's only state: which network it runs. Everything about the network
 * itself lives in {@link HubNetworks}.
 *
 * <p>The id travels with the block as an item component (as a shulker box
 * carries its contents): breaking the hub drops an item that remembers the
 * network, and placing that item brings the same network back.
 */
public class HubBlockEntity extends BlockEntity {
    private @Nullable UUID network;

    public HubBlockEntity(BlockPos pos, BlockState state) {
        super(HubContent.HUB_ENTITY.get(), pos, state);
    }

    public @Nullable UUID network() {
        return this.network;
    }

    void setNetwork(UUID network) {
        this.network = network;
        setChanged();
    }

    /** The block is going: this network has one hub fewer, wherever it stood. */
    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        super.preRemoveSideEffects(pos, state);
        if (this.level instanceof ServerLevel level) {
            HubNetworks networks = HubNetworks.of(level.getServer());
            HubNetwork running = networks.get(this.network);
            if (running != null) {
                networks.removeHub(running, GlobalPos.of(level.dimension(), pos));
            }
        }
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        this.network = input.read("network", UUIDUtil.CODEC).orElse(null);
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.storeNullable("network", UUIDUtil.CODEC, this.network);
    }

    @Override
    protected void applyImplicitComponents(DataComponentGetter components) {
        super.applyImplicitComponents(components);
        this.network = components.get(HubContent.NETWORK.get());
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        if (this.network != null) {
            components.set(HubContent.NETWORK.get(), this.network);
        }
    }
}
