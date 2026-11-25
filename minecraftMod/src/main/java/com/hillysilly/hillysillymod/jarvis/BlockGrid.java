package com.hillysilly.hillysillymod.jarvis;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A box of blocks written out as text for Claude: a palette that gives each
 * block one character, then one grid per y level.
 *
 * <pre>
 * Blocks from (10, 64, -3) to (13, 65, -2): 4 x 2 x 2 (x by y by z).
 * Each layer is one y level. Rows run north to south (z rising), columns west to east (x rising).
 * Palette:
 * . air
 * a stone
 * b oak_stairs[facing=east,half=top]
 * y=64
 * aaaa
 * aaab
 * y=65: all air
 * </pre>
 *
 * <p>A palette entry is a block with its state, in the same syntax
 * {@code /setblock} and Jarvis's {@code build} tool take, so what Jarvis reads
 * it can write back. One entry per line, because states contain commas.
 *
 * <p>One character per block keeps a 32-cube near 33,000 characters, and the
 * grid is laid out the way the world is, so Claude can read positions straight
 * off it: the block at row r, column c of layer y is at
 * {@code (x1 + c, y, z1 + r)}. Nothing here touches Minecraft, so it can be
 * checked on its own.
 */
public final class BlockGrid {
    /** Air first, then the order a reader can tell apart most easily. */
    private static final String SYMBOLS =
        "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789#$%&*+=@^~!?<>/|";

    /** The block id at a position, e.g. "minecraft:stone"; air must be "minecraft:air". */
    @FunctionalInterface
    public interface Lookup {
        String blockAt(int x, int y, int z);
    }

    private BlockGrid() {}

    /**
     * Writes out the box between the two corners, inclusive. Returns null if
     * it holds more kinds of block than there are symbols; a smaller box will
     * hold fewer.
     */
    public static String format(int x1, int y1, int z1, int x2, int y2, int z2, Lookup lookup) {
        int dx = x2 - x1 + 1;
        int dy = y2 - y1 + 1;
        int dz = z2 - z1 + 1;
        Map<String, Character> palette = new LinkedHashMap<>();
        palette.put("air", '.');

        StringBuilder layers = new StringBuilder();
        for (int y = y1; y <= y2; y++) {
            StringBuilder layer = new StringBuilder();
            boolean empty = true;
            for (int z = z1; z <= z2; z++) {
                for (int x = x1; x <= x2; x++) {
                    String id = shortId(lookup.blockAt(x, y, z));
                    Character symbol = palette.get(id);
                    if (symbol == null) {
                        int next = palette.size() - 1;
                        if (next >= SYMBOLS.length()) {
                            return null;
                        }
                        symbol = SYMBOLS.charAt(next);
                        palette.put(id, symbol);
                    }
                    empty &= symbol == '.';
                    layer.append(symbol);
                }
                layer.append('\n');
            }
            // An all-air layer is a whole grid of dots; one line says the same.
            layers.append("y=").append(y).append(empty ? ": all air\n" : "\n" + layer);
        }

        StringBuilder out = new StringBuilder();
        out.append("Blocks from (").append(x1).append(", ").append(y1).append(", ").append(z1)
            .append(") to (").append(x2).append(", ").append(y2).append(", ").append(z2)
            .append("): ").append(dx).append(" x ").append(dy).append(" x ").append(dz)
            .append(" (x by y by z).\n")
            .append("Each layer is one y level. Rows run north to south (z rising), "
                + "columns west to east (x rising); row r, column c of layer y is the block at "
                + "(").append(x1).append(" + c, y, ").append(z1).append(" + r).\n")
            .append("Palette (symbol, then the block and its state):\n");
        for (Map.Entry<String, Character> entry : palette.entrySet()) {
            out.append(entry.getValue()).append(' ').append(entry.getKey()).append('\n');
        }
        return out.append(layers).toString();
    }

    /** "minecraft:stone" becomes "stone"; anything modded keeps its namespace. */
    private static String shortId(String id) {
        return id.startsWith("minecraft:") ? id.substring("minecraft:".length()) : id;
    }
}
