package com.hillysilly.hillysillymod.survey;

import com.hillysilly.hillysillymod.ExtendedArmor;
import com.hillysilly.hillysillymod.HillysillyMod;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A debugging staff for checking that ore generation actually works in-world.
 * <p>
 * <b>Left click</b> strips a {@value #CLEAR_SIZE} cube of rock, soil and fluid
 * down to air, leaving ore blocks floating where they are, so a vein can be seen
 * rather than guessed at.
 * <p>
 * <b>Right click</b> counts every ore in a {@value #SURVEY_SIZE} cube around you
 * and prints the tally, which is the quickest way to confirm an ore's
 * {@code veins_per_chunk} and height band are doing what its JSON says.
 * <p>
 * Neither action is meant for survival play; the staff exists to answer "did my
 * ore actually generate, and how much of it?" without leaving the game.
 */
public class SurveyStaffItem extends Item {
    /** Edge length of the cube left click clears. */
    public static final int CLEAR_SIZE = 20;
    /** Edge length of the cube right click surveys. */
    public static final int SURVEY_SIZE = 100;

    /** Blocks whose id ends in this are treated as ore and always preserved. */
    private static final String ORE_SUFFIX = "_ore";

    /** A Warden's melee damage, used as the reference hit when reporting armour. */
    private static final float WARDEN_MELEE = 30.0F;

    public SurveyStaffItem(Properties properties) {
        super(properties);
    }

    // ------------------------------------------------------------------
    // left click - clear the rock away
    // ------------------------------------------------------------------

    @Override
    public boolean onBlockStartBreak(ItemStack stack, BlockPos pos, Player player) {
        Level level = player.level();
        if (!level.isClientSide()) {
            int cleared = clear(level, pos);
            player.sendSystemMessage(Component.literal(
                "Cleared " + cleared + " block(s) in a " + CLEAR_SIZE + "³ cube; "
                    + "ores left in place.").withStyle(ChatFormatting.AQUA));
        }
        return true;      // never actually break the block that was clicked
    }

    /** Replace everything but air, bedrock and ore with air. */
    private static int clear(Level level, BlockPos centre) {
        // an even-sided cube cannot be centred exactly, so bias it low
        int low = -(CLEAR_SIZE / 2);
        int high = low + CLEAR_SIZE - 1;

        BlockState air = Blocks.AIR.defaultBlockState();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int cleared = 0;

        for (int dx = low; dx <= high; dx++) {
            for (int dy = low; dy <= high; dy++) {
                for (int dz = low; dz <= high; dz++) {
                    pos.set(centre.getX() + dx, centre.getY() + dy, centre.getZ() + dz);
                    if (!level.isInsideBuildHeight(pos) || !level.isLoaded(pos)) {
                        continue;
                    }
                    BlockState state = level.getBlockState(pos);
                    if (state.isAir() || state.is(Blocks.BEDROCK) || isOre(state)) {
                        continue;
                    }
                    // UPDATE_CLIENTS keeps players in sync; leaving out
                    // UPDATE_NEIGHBOURS stops the fluids at the edge from
                    // immediately flowing back in behind us
                    level.setBlock(pos, air, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                    cleared++;
                }
            }
        }
        return cleared;
    }

    // ------------------------------------------------------------------
    // right click - count what is around
    // ------------------------------------------------------------------

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (!level.isClientSide()) {
            reportArmor(player);
            report(player, survey(level, player.blockPosition()));
        }
        return InteractionResult.SUCCESS;
    }

    /** Tally every ore block in the survey cube, keyed by block id. */
    private static Map<Identifier, Integer> survey(Level level, BlockPos centre) {
        int low = -(SURVEY_SIZE / 2);
        int high = low + SURVEY_SIZE - 1;

        int minX = centre.getX() + low, maxX = centre.getX() + high;
        int minZ = centre.getZ() + low, maxZ = centre.getZ() + high;
        int minY = Math.max(centre.getY() + low, level.getMinY());
        int maxY = Math.min(centre.getY() + high, level.getMaxY());

        Map<Identifier, Integer> counts = new HashMap<>();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        // Walk chunk by chunk so an unloaded chunk costs one check rather than
        // one per block, and so we never force chunks to generate just by looking.
        for (int chunkX = minX >> 4; chunkX <= maxX >> 4; chunkX++) {
            for (int chunkZ = minZ >> 4; chunkZ <= maxZ >> 4; chunkZ++) {
                if (!level.hasChunk(chunkX, chunkZ)) {
                    continue;
                }
                int fromX = Math.max(minX, chunkX << 4);
                int toX = Math.min(maxX, (chunkX << 4) + 15);
                int fromZ = Math.max(minZ, chunkZ << 4);
                int toZ = Math.min(maxZ, (chunkZ << 4) + 15);

                for (int x = fromX; x <= toX; x++) {
                    for (int z = fromZ; z <= toZ; z++) {
                        for (int y = minY; y <= maxY; y++) {
                            pos.set(x, y, z);
                            BlockState state = level.getBlockState(pos);
                            if (state.isAir() || !isOre(state)) {
                                continue;
                            }
                            Identifier id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
                            if (id != null) {
                                counts.merge(id, 1, Integer::sum);
                            }
                        }
                    }
                }
            }
        }
        return counts;
    }

    /**
     * What the player's armour is actually worth, vanilla's ceiling included.
     * The Warden's 30-damage melee is the reference hit because it is the one
     * that makes the 20-point clamp obvious: in vanilla it lands for exactly 3
     * hearts however much armour you stack.
     */
    private static void reportArmor(Player player) {
        float armor = player.getArmorValue();
        float toughness = (float) player.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
        float warden = ExtendedArmor.predictDamage(player, WARDEN_MELEE);

        player.sendSystemMessage(Component.literal(String.format(
            "Armour %.0f (toughness %.1f) - vanilla counts only the first %.0f",
            armor, toughness, CombatRules.MAX_ARMOR)).withStyle(ChatFormatting.AQUA));
        player.sendSystemMessage(Component.literal(String.format(
            "  a Warden melee (%.0f) would land for %.2f = %.2f hearts",
            WARDEN_MELEE, warden, warden / 2.0F)).withStyle(ChatFormatting.GRAY));
    }

    private static void report(Player player, Map<Identifier, Integer> counts) {
        player.sendSystemMessage(Component.literal(
            "Ores within " + SURVEY_SIZE + "³:").withStyle(ChatFormatting.AQUA));

        if (counts.isEmpty()) {
            player.sendSystemMessage(Component.literal("  none found")
                .withStyle(ChatFormatting.GRAY));
            return;
        }

        List<Map.Entry<Identifier, Integer>> ordered = new ArrayList<>(counts.entrySet());
        // biggest first, then alphabetically so repeat runs read the same way
        ordered.sort(Comparator
            .comparing(Map.Entry<Identifier, Integer>::getValue).reversed()
            .thenComparing(entry -> entry.getKey().toString()));

        int total = 0;
        for (Map.Entry<Identifier, Integer> entry : ordered) {
            total += entry.getValue();
            boolean ours = HillysillyMod.MODID.equals(entry.getKey().getNamespace());
            player.sendSystemMessage(Component.literal(
                String.format("  %-44s %d", entry.getKey(), entry.getValue()))
                .withStyle(ours ? ChatFormatting.GREEN : ChatFormatting.DARK_GRAY));
        }
        player.sendSystemMessage(Component.literal(
            "  " + ordered.size() + " kind(s), " + total + " block(s)")
            .withStyle(ChatFormatting.GRAY));
    }

    // ------------------------------------------------------------------

    private static boolean isOre(BlockState state) {
        Identifier id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return id != null && id.getPath().endsWith(ORE_SUFFIX);
    }
}
