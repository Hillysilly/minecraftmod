package com.hillysilly.hillysillymod.hub;

import com.mojang.serialization.MapCodec;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

/**
 * The Network Orbital Laser module: gives its network an orbital strike,
 * which only Jarvis can call ({@code orbital_strike}; see
 * {@link HubJarvis#orbitalStrike}). It has no screen. Connected by touching,
 * like every network device ({@link NetworkPart}).
 */
public class OrbitalLaserBlock extends BaseEntityBlock implements NetworkPart {
    private static final MapCodec<OrbitalLaserBlock> CODEC = simpleCodec(OrbitalLaserBlock::new);

    public OrbitalLaserBlock(Properties properties) {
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
        return new OrbitalLaserBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state,
                                                                             BlockEntityType<T> type) {
        return level.isClientSide() ? null
            : createTickerHelper(type, HubContent.ORBITAL_LASER_ENTITY.get(), OrbitalLaserBlockEntity::serverTick);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (!level.isClientSide()) {
            player.sendOverlayMessage(Component.literal(
                "Controlled by Jarvis: link your suit, then say \"orbital strike ...\"").withStyle(ChatFormatting.RED));
        }
        return InteractionResult.SUCCESS;
    }
}
