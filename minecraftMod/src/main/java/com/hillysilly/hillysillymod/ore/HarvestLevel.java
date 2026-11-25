package com.hillysilly.hillysillymod.ore;

import java.util.Locale;

/**
 * What a player must be holding for an ore block to drop anything.
 * <p>
 * Which tools actually qualify is decided entirely by block tags the generator
 * writes - {@code minecraft:needs_iron_tool} and friends, plus a
 * {@code hillysillymod:needs_<tier>_tool} for every level above diamond - so the
 * block itself only needs to know whether a correct tool is required at all.
 * Keeping it to that boolean is why a new tier needs no code change here.
 */
public final class HarvestLevel {
    /** The level meaning "any tool, or none at all, will do". */
    public static final String NONE = "none";

    private HarvestLevel() {}

    public static boolean requiresCorrectTool(String level) {
        return !NONE.equalsIgnoreCase(level.toLowerCase(Locale.ROOT));
    }
}
