package com.hillysilly.hillysillymod.aiplayer.path;

/**
 * What a path may do to the world on its way.
 *
 * @param mayBreak mine through what is in the way
 * @param mayPlace bridge and pillar with cheap blocks it carries
 */
public record PathOptions(boolean mayBreak, boolean mayPlace) {
    /** Walks, jumps, falls and swims, and leaves the world as it was. */
    public static final PathOptions WALK_ONLY = new PathOptions(false, false);
    /** Builds itself a way up or across, but breaks nothing: for working on something it is building. */
    public static final PathOptions CLIMB = new PathOptions(false, true);
    public static final PathOptions ANYTHING = new PathOptions(true, true);
    /** Mines its way, but builds nothing: after what hovers over a drop, a bridge ends in mid-air. */
    public static final PathOptions DIG = new PathOptions(true, false);

}
