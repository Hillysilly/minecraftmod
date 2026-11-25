package com.hillysilly.hillysillymod.jarvis;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.serialization.Codec;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.level.gamerules.GameRule;
import net.minecraft.world.level.gamerules.GameRuleCategory;
import net.minecraft.world.level.gamerules.GameRuleType;
import net.minecraft.world.level.gamerules.GameRuleTypeVisitor;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

/**
 * {@code /gamerule creativejarvis true}: lets every player's Jarvis run
 * Minecraft commands for them ({@code run_command} in {@link JarvisMcp}).
 * Off by default, and setting it takes a player who could run commands
 * anyway.
 *
 * <p>Registered in the {@code minecraft} namespace on purpose. Gamerules are
 * a registry now, and {@code /gamerule} names a rule by its short id: just
 * the path for minecraft's own, {@code namespace:path} for anyone else's. So
 * under the mod's namespace this would have to be typed
 * {@code /gamerule hillysillymod:creativejarvis}.
 */
public final class JarvisRules {
    public static final DeferredRegister<GameRule<?>> RULES =
        DeferredRegister.create(Registries.GAME_RULE, "minecraft");

    public static final RegistryObject<GameRule<Boolean>> CREATIVE_JARVIS = flag("creativejarvis");

    /**
     * {@code /gamerule jarvismax true}: the tools that cost far more tokens per
     * call, a screenshot ({@code take_screenshot}) and a block map of a region
     * ({@code get_blocks}). Off by default, independent of creativejarvis.
     */
    public static final RegistryObject<GameRule<Boolean>> JARVIS_MAX = flag("jarvismax");

    private JarvisRules() {}

    /** An off-by-default boolean, built the way vanilla's {@code GameRules.registerBoolean} builds one. */
    private static RegistryObject<GameRule<Boolean>> flag(String name) {
        return RULES.register(name, () -> new GameRule<>(GameRuleCategory.MISC,
            GameRuleType.BOOL, BoolArgumentType.bool(), GameRuleTypeVisitor::visitBoolean,
            Codec.BOOL, on -> on ? 1 : 0, false, FeatureFlagSet.of()));
    }
}
