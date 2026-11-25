package com.hillysilly.hillysillymod.reef;

/**
 * The two animals that hide as blocks, and the numbers that differ between
 * them. Everything else about them is shared - see {@link DormantBlock} and
 * {@link ReefCreature}.
 */
public enum ReefKind {
    /** Crawls off slowly once it is up. */
    STARFISH("starfish"),
    /** Barely moves, and is worth opening. */
    CLAM("clam");

    private final String id;

    ReefKind(String id) {
        this.id = id;
    }

    public String id() {
        return this.id;
    }
}
