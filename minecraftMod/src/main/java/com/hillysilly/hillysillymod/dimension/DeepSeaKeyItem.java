package com.hillysilly.hillysillymod.dimension;

import net.minecraft.ChatFormatting;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;

/**
 * Right click to cross into the {@link DeepSea}, right click again to come
 * back. The key is not consumed and has no cooldown; it is the only way in or
 * out, so taking it away would strand whoever used it.
 * <p>
 * Where you land depends on which way you are going. Leaving puts you on top of
 * whatever the overworld has at your coordinates; arriving puts you just under
 * the ocean's surface, unless an island or a volcano happens to break the
 * surface there, in which case you arrive standing on it.
 */
public class DeepSeaKeyItem extends Item {
    /**
     * The Deep Sea's sea level. Must match {@code sea_level} in
     * worldgen/noise_settings/deep_sea.json.
     * <p>
     * It is the build height, so the dimension is water from the bedrock to
     * the top and there is no sky to arrive in. The island check below cannot
     * fire - the floor clamps at 295 - and arriving always means arriving
     * {@link #ARRIVAL_DEPTH} under the surface.
     */
    private static final int SEA_LEVEL = 320;

    /** How far below the surface an arriving player lands. */
    private static final int ARRIVAL_DEPTH = 6;

    public DeepSeaKeyItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResult.SUCCESS;
        }

        boolean leaving = level.dimension().equals(DeepSea.LEVEL);
        ResourceKey<Level> wanted = leaving ? Level.OVERWORLD : DeepSea.LEVEL;
        ServerLevel destination = serverPlayer.level().getServer().getLevel(wanted);
        if (destination == null) {
            // the datapack entry failed to load, or another pack removed it
            serverPlayer.sendSystemMessage(Component.literal(
                "The Deep Sea Key turns, but there is nothing on the other side.")
                .withStyle(ChatFormatting.RED));
            return InteractionResult.FAIL;
        }

        serverPlayer.teleport(new TeleportTransition(
            destination,
            arrival(destination, serverPlayer, leaving),
            Vec3.ZERO,
            serverPlayer.getYRot(),
            serverPlayer.getXRot(),
            // the ticket keeps the destination chunk loaded across the hop
            TeleportTransition.PLACE_PORTAL_TICKET.then(
                TeleportTransition.PLAY_PORTAL_SOUND)));
        return InteractionResult.SUCCESS;
    }

    /**
     * Where to put the player: the origin, whichever way they are going.
     *
     * <p>It used to be the coordinates they left from, which made the key a
     * door wherever you stood. It is the End's model now instead - one way in
     * and one way out, both at 0,0 - because the Deep Sea has a spawn island
     * there and arriving anywhere else would mean never seeing it.
     *
     * <p>That also means the key is no longer a way to travel. Going in at one
     * place and out at another was a side effect of the old behaviour rather
     * than a designed one, but it did work, and this removes it.
     */
    private static Vec3 arrival(ServerLevel destination, Player player, boolean leaving) {
        int x = 0;
        int z = 0;
        if (!leaving) {
            // Islands and volcanoes break the surface, so there is somewhere
            // dry to arrive at some coordinates and not at others.
            // MOTION_BLOCKING_NO_LEAVES rather than OCEAN_FLOOR: the spawn
            // island grows trees, and OCEAN_FLOOR counts a canopy as the
            // floor - it put the player on top of the leaves at y=356.
            // This one ignores leaves and, because it does count fluids,
            // reads open water as the surface rather than the seabed, which
            // is what sends everywhere else down the underwater branch.
            int ground = surfaceAt(destination, x, z,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                Heightmap.Types.OCEAN_FLOOR_WG);
            if (ground > SEA_LEVEL) {
                // dry land here: stand on it rather than inside it
                return new Vec3(x + 0.5D, ground, z + 0.5D);
            }
            return new Vec3(x + 0.5D, SEA_LEVEL - ARRIVAL_DEPTH, z + 0.5D);
        }

        return new Vec3(x + 0.5D,
            surfaceAt(destination, x, z, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                      Heightmap.Types.WORLD_SURFACE_WG),
            z + 0.5D);
    }

    /**
     * How high the ground is at a coordinate in a level that has almost
     * certainly never generated it.
     *
     * <p>This used to call {@code destination.getChunk(...)} and then
     * {@code getHeight}, because {@link net.minecraft.world.level.Level#getHeight}
     * answers with the bottom of the world for a chunk it has not got loaded,
     * and the far side of a portal is never loaded while the player is still
     * standing on this side. That was correct and it was the freeze: a cold
     * chunk is generated synchronously, on the server thread, with the client
     * sitting waiting for the teleport to come back. Measured in this
     * workspace, one cold chunk in the Deep Sea costs <b>531 ms</b> against
     * <b>1 ms</b> for the call below - and a slower machine, or a world with
     * nothing generated nearby to help, is worse.
     *
     * <p>{@link net.minecraft.world.level.chunk.ChunkGenerator#getBaseHeight}
     * is what vanilla structure placement asks instead. It runs the density
     * functions down one column and answers the same question without a chunk
     * existing at all. The one thing it cannot see is features - a tree, a
     * coral pillar - so an arriving player stands on the terrain rather than
     * on top of whatever grew on it, which is the right answer here anyway:
     * the check this feeds is "did an island break the surface", and an island
     * is terrain.
     */
    private static int surfaceAt(ServerLevel level, int x, int z,
                                 Heightmap.Types live, Heightmap.Types worldgen) {
        int chunkX = SectionPos.blockToSectionCoord(x);
        int chunkZ = SectionPos.blockToSectionCoord(z);
        if (level.hasChunk(chunkX, chunkZ)) {
            // Already loaded, so reading the live heightmap costs nothing and
            // knows about anything built or grown here since. That matters for
            // the way back in particular: a player who has put a platform at
            // their entry point should land on it.
            return level.getHeight(live, x, z);
        }
        return level.getChunkSource().getGenerator().getBaseHeight(
            x, z, worldgen, level, level.getChunkSource().randomState());
    }
}
