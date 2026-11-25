package com.hillysilly.hillysillymod.hub;

import com.mojang.serialization.MapCodec;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

/**
 * The Network Controller: the block a network belongs to. (Registered as
 * {@code network_hub}, its name before the split into controller, drone hub
 * and suit station, so controllers already placed in worlds keep working.)
 *
 * <ul>
 *   <li>Placed fresh, it starts a new network owned by whoever placed it.
 *       Placed from an item that remembers a network, it runs that network
 *       again, if the placer is on it; anyone else gets a new network of their
 *       own rather than someone else's.</li>
 *   <li>Right-clicked by a member, it opens the network screen: name, owner,
 *       allies, and a summary of the drones.</li>
 * </ul>
 *
 * <p>Devices (the drone hub, the suit station) work off the controller they
 * touch, directly or through other network blocks; see {@link NetworkPart}.
 * A multiblock would make this its core and check the structure around it,
 * and the network would not change.
 */
public class HubBlock extends BaseEntityBlock implements NetworkPart {
    private static final MapCodec<HubBlock> CODEC = simpleCodec(HubBlock::new);

    public HubBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new HubBlockEntity(pos, state);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer,
                            ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!(level instanceof ServerLevel server) || !(placer instanceof Player player)
            || !(level.getBlockEntity(pos) instanceof HubBlockEntity hub)) {
            return;
        }
        HubNetworks networks = HubNetworks.of(server.getServer());
        // the item's network, already copied onto the block from its component
        HubNetwork network = networks.get(hub.network());
        if (network == null || !network.isMember(player.getUUID())) {
            network = networks.create(player);
            player.sendSystemMessage(Component.literal("Started a new network: " + network.name())
                .withStyle(ChatFormatting.AQUA));
        } else {
            player.sendSystemMessage(Component.literal("Hub placed for " + network.name())
                .withStyle(ChatFormatting.AQUA));
        }
        hub.setNetwork(network.id);
        networks.addHub(network, GlobalPos.of(level.dimension(), pos));
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (level instanceof ServerLevel server && player instanceof ServerPlayer viewer
            && level.getBlockEntity(pos) instanceof HubBlockEntity hub) {
            HubNetwork network = HubNetworks.of(server.getServer()).get(hub.network());
            if (network == null) {
                viewer.sendOverlayMessage(Component.literal("This hub runs no network")
                    .withStyle(ChatFormatting.RED));
            } else if (!network.isMember(viewer.getUUID())) {
                viewer.sendOverlayMessage(Component.literal("This hub belongs to " + network.ownerName())
                    .withStyle(ChatFormatting.RED));
            } else {
                HubSync.show(viewer, network, HubSync.View.CONTROLLER);
            }
        }
        return InteractionResult.SUCCESS;
    }
}
