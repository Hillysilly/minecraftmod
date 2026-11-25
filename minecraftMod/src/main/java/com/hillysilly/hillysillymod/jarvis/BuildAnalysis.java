package com.hillysilly.hillysillymod.jarvis;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * What a build is made of, as space rather than blocks: which air is outside
 * and which is inside, how the inside divides into rooms, where the doors and
 * windows are and which way they face, and how the outside walls lie. A
 * model reads this far better than it can work it out from a grid of
 * characters, and it is what Jarvis needs to furnish a room or dress a
 * facade.
 *
 * <h2>Inside and outside</h2>
 *
 * <p>Air reachable from beyond the box is outside. The fill cannot simply run
 * through every air cell, though, or one open doorway would make the whole
 * house "outside". So it does not pass through gaps: an air cell with a roof
 * over it (something solid within {@link #COVER} blocks above) and walls on
 * both sides along x or along z, at most {@link #GAP} apart. That is a
 * doorway or an unglazed window, which is exactly where the fill should stop.
 * Open sky between two houses is not covered, so the fill still goes down an
 * alley.
 *
 * <p>Afterwards a gap cell next to the outside and next to the inside is an
 * opening. One next to the outside only (under the eaves, between two
 * pillars) counts as outside. Doors and fence gates, and glass, panes and
 * bars, are walls to the fill and openings in the report.
 *
 * <p>Rooms are the connected pockets of inside air. A closed door separates
 * two rooms, an empty doorway does not, so doors between rooms make cleaner
 * rooms. Pockets under {@link #MIN_ROOM} cells (under a stair, inside a
 * wall) are counted, not listed.
 *
 * <p>Nothing here touches Minecraft: the world comes in through {@link Cells},
 * so this can be tested on its own.
 */
public final class BuildAnalysis {
    /** What a cell is, for this purpose. */
    public enum Kind {
        /** Nothing to bump into: air, torches, flowers, carpet-free floor space, water. */
        OPEN,
        /** A wall, floor or anything else solid. */
        SOLID,
        /** A door or fence gate: a wall to the fill, a door in the report. */
        DOOR,
        /** Glass, panes or bars: a wall to the fill, a window in the report. */
        WINDOW
    }

    /** The world, read through this. */
    public interface Cells {
        Kind kind(int x, int y, int z);

        /** Block light at an open cell, 0 to 15. */
        int light(int x, int y, int z);

        /**
         * Whether a solid cell is the land rather than the build: dirt, stone,
         * sand, ore, wild leaves. The depth and ground checks look past it.
         */
        default boolean natural(int x, int y, int z) {
            return false;
        }

        /** The block's id, to say what a flat patch is made of. */
        default String block(int x, int y, int z) {
            return "";
        }
    }

    /** Roof must be this close above a gap for it to count as one. */
    static final int COVER = 4;
    /** The widest gap the fill will not pass, in blocks. */
    static final int GAP = 3;
    /** Smaller pockets of inside air are not listed as rooms. */
    static final int MIN_ROOM = 8;
    /** A floor cell with less block light than this is dark (mobs can spawn at 0). */
    static final int DARK = 8;
    /** A flat patch is reported from this many blocks of one plane... */
    static final int FLAT_AREA = 20;
    /** ...when it is at least this wide and this high. */
    static final int FLAT_SIDE = 4;
    /** At most this many flat patches are listed per side. */
    static final int FLAT_LISTED = 4;
    /** A door with a longer drop than this in front of it needs steps. */
    static final int DOOR_DROP = 1;

    private static final int OUTSIDE = 1;
    private static final int INSIDE = 2;
    private static final int[][] HORIZONTAL = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    private static final String[] FACING = {"east", "west", "south", "north"};

    private final int x0;
    private final int y0;
    private final int z0;
    private final int sx;
    private final int sy;
    private final int sz;
    private final Kind[] kind;
    private final boolean[] natural;
    private final boolean[] gap;
    private final byte[] side;
    private final int[] room;
    private final Cells cells;

    private BuildAnalysis(int x1, int y1, int z1, int x2, int y2, int z2, Cells cells) {
        // One cell of padding all round, which is outside by definition.
        this.x0 = x1 - 1;
        this.y0 = y1 - 1;
        this.z0 = z1 - 1;
        this.sx = x2 - x1 + 3;
        this.sy = y2 - y1 + 3;
        this.sz = z2 - z1 + 3;
        this.cells = cells;
        int n = this.sx * this.sy * this.sz;
        this.kind = new Kind[n];
        this.natural = new boolean[n];
        this.gap = new boolean[n];
        this.side = new byte[n];
        this.room = new int[n];
        for (int x = 0; x < this.sx; x++) {
            for (int y = 0; y < this.sy; y++) {
                for (int z = 0; z < this.sz; z++) {
                    boolean pad = x == 0 || y == 0 || z == 0 || x == this.sx - 1 || y == this.sy - 1
                        || z == this.sz - 1;
                    int i = index(x, y, z);
                    this.kind[i] = pad ? Kind.OPEN : cells.kind(this.x0 + x, this.y0 + y, this.z0 + z);
                    this.natural[i] = this.kind[i] == Kind.SOLID
                        && cells.natural(this.x0 + x, this.y0 + y, this.z0 + z);
                }
            }
        }
    }

    /** The report for the box between two corners, inclusive. */
    public static String analyze(int x1, int y1, int z1, int x2, int y2, int z2, Cells cells) {
        BuildAnalysis analysis = new BuildAnalysis(Math.min(x1, x2), Math.min(y1, y2), Math.min(z1, z2),
            Math.max(x1, x2), Math.max(y1, y2), Math.max(z1, z2), cells);
        analysis.findGaps();
        analysis.fillOutside();
        analysis.settleGaps();
        return analysis.report();
    }

    private int index(int x, int y, int z) {
        return (x * this.sy + y) * this.sz + z;
    }

    private boolean inBounds(int x, int y, int z) {
        return x >= 0 && y >= 0 && z >= 0 && x < this.sx && y < this.sy && z < this.sz;
    }

    private boolean open(int x, int y, int z) {
        return !inBounds(x, y, z) || this.kind[index(x, y, z)] == Kind.OPEN;
    }

    // --- the fill -----------------------------------------------------------

    private void findGaps() {
        for (int x = 1; x < this.sx - 1; x++) {
            for (int y = 1; y < this.sy - 1; y++) {
                for (int z = 1; z < this.sz - 1; z++) {
                    if (open(x, y, z) && covered(x, y, z)
                        && (span(x, y, z, 1, 0) <= GAP || span(x, y, z, 0, 1) <= GAP)) {
                        this.gap[index(x, y, z)] = true;
                    }
                }
            }
        }
    }

    private boolean covered(int x, int y, int z) {
        for (int up = 1; up <= COVER; up++) {
            if (!open(x, y + up, z)) {
                return true;
            }
        }
        return false;
    }

    /** How wide the open run through this cell is along (dx, dz), or more than GAP. */
    private int span(int x, int y, int z, int dx, int dz) {
        int a = 1;
        while (a <= GAP && open(x - dx * a, y, z - dz * a)) {
            a++;
        }
        int b = 1;
        while (b <= GAP && open(x + dx * b, y, z + dz * b)) {
            b++;
        }
        return a > GAP || b > GAP ? GAP + 1 : a + b - 1;
    }

    private void fillOutside() {
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        for (int x = 0; x < this.sx; x++) {
            for (int y = 0; y < this.sy; y++) {
                for (int z = 0; z < this.sz; z++) {
                    if (x == 0 || y == 0 || z == 0 || x == this.sx - 1 || y == this.sy - 1 || z == this.sz - 1) {
                        this.side[index(x, y, z)] = OUTSIDE;
                        queue.add(new int[] {x, y, z});
                    }
                }
            }
        }
        int[][] steps = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        while (!queue.isEmpty()) {
            int[] c = queue.poll();
            for (int[] s : steps) {
                int x = c[0] + s[0], y = c[1] + s[1], z = c[2] + s[2];
                if (!inBounds(x, y, z)) {
                    continue;
                }
                int i = index(x, y, z);
                if (this.side[i] == 0 && this.kind[i] == Kind.OPEN && !this.gap[i]) {
                    this.side[i] = OUTSIDE;
                    queue.add(new int[] {x, y, z});
                }
            }
        }
        for (int i = 0; i < this.side.length; i++) {
            if (this.side[i] == 0 && this.kind[i] == Kind.OPEN) {
                this.side[i] = INSIDE;
            }
        }
    }

    /**
     * A gap cell touching the outside is an opening if it also touches the
     * inside, and outside if not. Repeated, because a gap two cells deep (a
     * thick wall) only settles once its outer cell has.
     */
    private void settleGaps() {
        boolean changed = true;
        while (changed) {
            changed = false;
            for (int x = 1; x < this.sx - 1; x++) {
                for (int y = 1; y < this.sy - 1; y++) {
                    for (int z = 1; z < this.sz - 1; z++) {
                        int i = index(x, y, z);
                        if (this.gap[i] && this.side[i] == INSIDE && touches(x, y, z, OUTSIDE)
                            && !touchesInsideNonGap(x, y, z)) {
                            this.side[i] = OUTSIDE;
                            changed = true;
                        }
                    }
                }
            }
        }
    }

    private boolean touches(int x, int y, int z, int which) {
        for (int[] h : HORIZONTAL) {
            int nx = x + h[0], nz = z + h[1];
            if (inBounds(nx, y, nz) && this.side[index(nx, y, nz)] == which) {
                return true;
            }
        }
        return false;
    }

    private boolean touchesInsideNonGap(int x, int y, int z) {
        for (int[] h : HORIZONTAL) {
            int nx = x + h[0], nz = z + h[1];
            if (inBounds(nx, y, nz)) {
                int j = index(nx, y, nz);
                if (this.side[j] == INSIDE && (!this.gap[j] || !touches(nx, y, nz, OUTSIDE))) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Whether this cell is an opening, and if so which way it faces (the index
     * into {@link #FACING} of the step from inside to outside), else -1.
     */
    private int openingFacing(int x, int y, int z) {
        int i = index(x, y, z);
        boolean candidate = this.kind[i] == Kind.DOOR || this.kind[i] == Kind.WINDOW
            || this.gap[i] && this.side[i] == INSIDE;
        if (!candidate) {
            return -1;
        }
        for (int d = 0; d < 4; d++) {
            int ox = x + HORIZONTAL[d][0], oz = z + HORIZONTAL[d][1];
            int ix = x - HORIZONTAL[d][0], iz = z - HORIZONTAL[d][1];
            if (inBounds(ox, y, oz) && inBounds(ix, y, iz)
                && this.side[index(ox, y, oz)] == OUTSIDE && this.side[index(ix, y, iz)] == INSIDE) {
                return d;
            }
        }
        return -1;
    }

    // --- the report ---------------------------------------------------------

    private record Opening(boolean door, int facing, int[] min, int[] max, int room) {}

    private String report() {
        // Rooms: connected inside cells, openings excluded so a doorway's own cell
        // belongs to no room.
        List<int[]> roomCells = new ArrayList<>();
        List<List<int[]>> rooms = new ArrayList<>();
        int pockets = 0;
        int next = 1;
        for (int x = 1; x < this.sx - 1; x++) {
            for (int y = 1; y < this.sy - 1; y++) {
                for (int z = 1; z < this.sz - 1; z++) {
                    int i = index(x, y, z);
                    if (this.side[i] != INSIDE || this.room[i] != 0 || openingFacing(x, y, z) >= 0) {
                        continue;
                    }
                    List<int[]> found = flood(x, y, z, next);
                    if (found.size() >= MIN_ROOM) {
                        rooms.add(found);
                        next++;
                    } else {
                        for (int[] c : found) {
                            this.room[index(c[0], c[1], c[2])] = -1;
                        }
                        pockets++;
                    }
                }
            }
        }

        List<Opening> openings = findOpenings();
        StringBuilder out = new StringBuilder();
        out.append(String.format(Locale.ROOT, "Analysis of (%d, %d, %d) to (%d, %d, %d).%n",
            this.x0 + 1, this.y0 + 1, this.z0 + 1, this.x0 + this.sx - 2, this.y0 + this.sy - 2,
            this.z0 + this.sz - 2));
        int[] solid = solidBounds();
        if (solid == null) {
            return out.append("There is nothing solid in the box.\n").toString();
        }
        out.append(String.format(Locale.ROOT, "Solid blocks span (%d, %d, %d) to (%d, %d, %d).%n",
            solid[0], solid[1], solid[2], solid[3], solid[4], solid[5]));

        if (rooms.isEmpty()) {
            out.append("No enclosed rooms: all the air is outside");
            out.append(pockets > 0 ? " (apart from " + pockets + " tiny pocket(s)).\n" : ".\n");
        }
        for (int r = 0; r < rooms.size(); r++) {
            describeRoom(out, r + 1, rooms.get(r), openings);
        }
        if (!rooms.isEmpty() && pockets > 0) {
            out.append(pockets).append(" pocket(s) of enclosed air under ").append(MIN_ROOM)
                .append(" blocks are not listed.\n");
        }
        describeInnerDoors(out);
        describeFacades(out, openings);
        describeGround(out, openings);
        return out.toString();
    }

    private List<int[]> flood(int x, int y, int z, int id) {
        List<int[]> found = new ArrayList<>();
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        this.room[index(x, y, z)] = id;
        queue.add(new int[] {x, y, z});
        int[][] steps = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        while (!queue.isEmpty()) {
            int[] c = queue.poll();
            found.add(c);
            for (int[] s : steps) {
                int nx = c[0] + s[0], ny = c[1] + s[1], nz = c[2] + s[2];
                if (!inBounds(nx, ny, nz)) {
                    continue;
                }
                int j = index(nx, ny, nz);
                if (this.side[j] == INSIDE && this.room[j] == 0 && openingFacing(nx, ny, nz) < 0) {
                    this.room[j] = id;
                    queue.add(new int[] {nx, ny, nz});
                }
            }
        }
        return found;
    }

    /** Opening cells grouped into doors and windows. */
    private List<Opening> findOpenings() {
        boolean[] seen = new boolean[this.kind.length];
        List<Opening> openings = new ArrayList<>();
        for (int x = 1; x < this.sx - 1; x++) {
            for (int y = 1; y < this.sy - 1; y++) {
                for (int z = 1; z < this.sz - 1; z++) {
                    int facing = openingFacing(x, y, z);
                    if (facing < 0 || seen[index(x, y, z)]) {
                        continue;
                    }
                    // Group with neighbours facing the same way, in the wall's plane.
                    int[] min = {x, y, z};
                    int[] max = {x, y, z};
                    boolean doorBlock = false;
                    int roomId = 0;
                    ArrayDeque<int[]> queue = new ArrayDeque<>();
                    queue.add(new int[] {x, y, z});
                    seen[index(x, y, z)] = true;
                    while (!queue.isEmpty()) {
                        int[] c = queue.poll();
                        for (int a = 0; a < 3; a++) {
                            min[a] = Math.min(min[a], c[a]);
                            max[a] = Math.max(max[a], c[a]);
                        }
                        doorBlock |= this.kind[index(c[0], c[1], c[2])] == Kind.DOOR;
                        int ix = c[0] - HORIZONTAL[facing][0], iz = c[2] - HORIZONTAL[facing][1];
                        int inner = this.room[index(ix, c[1], iz)];
                        if (inner > 0) {
                            roomId = inner;
                        }
                        int[][] plane = HORIZONTAL[facing][0] != 0
                            ? new int[][] {{0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}}
                            : new int[][] {{0, 1, 0}, {0, -1, 0}, {1, 0, 0}, {-1, 0, 0}};
                        for (int[] s : plane) {
                            int nx = c[0] + s[0], ny = c[1] + s[1], nz = c[2] + s[2];
                            if (inBounds(nx, ny, nz) && !seen[index(nx, ny, nz)]
                                && openingFacing(nx, ny, nz) == facing) {
                                seen[index(nx, ny, nz)] = true;
                                queue.add(new int[] {nx, ny, nz});
                            }
                        }
                    }
                    // A door: a door block, or an empty opening at least 2 high standing on the floor.
                    boolean onFloor = !open(min[0], min[1] - 1, min[2]);
                    boolean door = doorBlock || max[1] - min[1] >= 1 && onFloor
                        && this.kind[index(min[0], min[1], min[2])] != Kind.WINDOW;
                    openings.add(new Opening(door, facing, world(min), world(max), roomId));
                }
            }
        }
        return openings;
    }

    private void describeRoom(StringBuilder out, int id, List<int[]> cellsOfRoom, List<Opening> openings) {
        int[] min = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE};
        int[] max = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        Map<Integer, Integer> floorsAt = new TreeMap<>();
        int dark = 0;
        int floor = 0;
        int[] darkExample = null;
        for (int[] c : cellsOfRoom) {
            for (int a = 0; a < 3; a++) {
                min[a] = Math.min(min[a], c[a]);
                max[a] = Math.max(max[a], c[a]);
            }
            if (!open(c[0], c[1] - 1, c[2])) {
                floor++;
                int wy = this.y0 + c[1];
                floorsAt.merge(wy, 1, Integer::sum);
                if (this.cells.light(this.x0 + c[0], wy, this.z0 + c[2]) < DARK) {
                    dark++;
                    if (darkExample == null) {
                        darkExample = world(c);
                    }
                }
            }
        }
        int[] wmin = world(min);
        int[] wmax = world(max);
        out.append(String.format(Locale.ROOT,
            "Room %d: inside air spans (%d, %d, %d) to (%d, %d, %d), %d x %d x %d (x by y by z), %d blocks of air.%n",
            id, wmin[0], wmin[1], wmin[2], wmax[0], wmax[1], wmax[2],
            wmax[0] - wmin[0] + 1, wmax[1] - wmin[1] + 1, wmax[2] - wmin[2] + 1, cellsOfRoom.size()));
        StringBuilder floors = new StringBuilder();
        for (Map.Entry<Integer, Integer> e : floorsAt.entrySet()) {
            if (floors.length() > 0) {
                floors.append(", ");
            }
            floors.append("y=").append(e.getKey()).append(" (").append(e.getValue()).append(")");
        }
        out.append("  Standing space (air with a floor under it) by level: ").append(floors).append(".\n");
        if (dark > 0) {
            out.append(String.format(Locale.ROOT,
                "  %d of %d floor spots are dark (block light under %d), e.g. (%d, %d, %d): it needs light.%n",
                dark, floor, DARK, darkExample[0], darkExample[1], darkExample[2]));
        } else if (floor > 0) {
            out.append("  Every floor spot is lit.\n");
        }
        for (Opening o : openings) {
            if (o.room() == id) {
                out.append("  ").append(describe(o)).append('\n');
            }
        }
    }

    private void describeFacades(StringBuilder out, List<Opening> openings) {
        // A wall face: a solid cell with outside air beyond it in that direction.
        for (int d = 0; d < 4; d++) {
            int[] min = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE};
            int[] max = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
            int count = 0;
            Map<Integer, Integer> planes = new HashMap<>();
            for (int x = 1; x < this.sx - 1; x++) {
                for (int y = 1; y < this.sy - 1; y++) {
                    for (int z = 1; z < this.sz - 1; z++) {
                        if (open(x, y, z) || this.natural[index(x, y, z)]) {
                            continue;
                        }
                        int ox = x + HORIZONTAL[d][0], oz = z + HORIZONTAL[d][1];
                        // Outside air within the box (not the padding), facing a wall at
                        // least three high: not the ground at the box's edge or a step.
                        if (ox < 1 || oz < 1 || ox > this.sx - 2 || oz > this.sz - 2
                            || this.side[index(ox, y, oz)] != OUTSIDE || column(x, y, z) < 3) {
                            continue;
                        }
                        count++;
                        int[] c = {x, y, z};
                        for (int a = 0; a < 3; a++) {
                            min[a] = Math.min(min[a], c[a]);
                            max[a] = Math.max(max[a], c[a]);
                        }
                        planes.merge(HORIZONTAL[d][0] != 0 ? this.x0 + x : this.z0 + z, 1, Integer::sum);
                    }
                }
            }
            if (count == 0) {
                continue;
            }
            int[] wmin = world(min);
            int[] wmax = world(max);
            String axis = HORIZONTAL[d][0] != 0 ? "x" : "z";
            int main = planes.entrySet().stream().max(Map.Entry.comparingByValue()).get().getKey();
            out.append(String.format(Locale.ROOT,
                "Outside of the %s-facing walls: %d block faces within (%d, %d, %d) to (%d, %d, %d), mostly at %s=%d",
                FACING[d], count, wmin[0], wmin[1], wmin[2], wmax[0], wmax[1], wmax[2], axis, main));
            int doors = 0;
            int windows = 0;
            for (Opening o : openings) {
                if (o.facing() == d) {
                    if (o.door()) {
                        doors++;
                    } else {
                        windows++;
                    }
                }
            }
            out.append(String.format(Locale.ROOT, "; %d door(s), %d window(s) open this way.%n", doors, windows));
            describeDepth(out, d);
        }
    }

    // --- depth --------------------------------------------------------------

    private static final int NONE = Integer.MIN_VALUE;

    /**
     * The build as seen from one side, straight on: for each column and row of
     * that view, how far out the first surface is. A wall whose surface is
     * all one plane reads as flat however good its materials, so this says
     * how much of the side stands out from or sits back from its main plane,
     * and lists the largest flat rectangles: one plane, no door or window in
     * them. The land (natural blocks) is looked past.
     */
    private void describeDepth(StringBuilder out, int d) {
        boolean alongX = HORIZONTAL[d][0] != 0;
        int sign = alongX ? HORIZONTAL[d][0] : HORIZONTAL[d][1];
        int across = (alongX ? this.sz : this.sx) - 2;
        int deep = (alongX ? this.sx : this.sz) - 2;
        int high = this.sy - 2;
        // Outward distance of the first surface (sign * world coordinate, so
        // larger is further out), or NONE; and whether it is a door or window.
        int[][] depth = new int[across][high];
        boolean[][] feature = new boolean[across][high];
        Map<Integer, Integer> planes = new HashMap<>();
        int surface = 0;
        for (int u = 0; u < across; u++) {
            for (int v = 0; v < high; v++) {
                depth[u][v] = NONE;
                for (int step = 0; step < deep; step++) {
                    int a = sign > 0 ? deep - step : 1 + step;
                    int x = alongX ? a : u + 1;
                    int z = alongX ? u + 1 : a;
                    int i = index(x, v + 1, z);
                    if (this.kind[i] == Kind.OPEN) {
                        continue;
                    }
                    if (!this.natural[i]) {
                        depth[u][v] = sign * ((alongX ? this.x0 : this.z0) + a);
                        feature[u][v] = this.kind[i] != Kind.SOLID;
                        surface++;
                        if (!feature[u][v]) {
                            planes.merge(depth[u][v], 1, Integer::sum);
                        }
                    }
                    break;
                }
            }
        }
        if (planes.isEmpty()) {
            return;
        }
        int main = planes.entrySet().stream().max(Map.Entry.comparingByValue()).get().getKey();
        String axis = alongX ? "x" : "z";

        // How the surface spreads out in front of and behind the main plane.
        Map<Integer, Integer> byOffset = new TreeMap<>(java.util.Comparator.reverseOrder());
        // "Wall" is everything but the far-back surfaces (roof slopes, deep
        // recesses), so a big roof does not make the walls look deeper or flatter.
        int standingOut = 0;
        int features = surface - planes.values().stream().mapToInt(Integer::intValue).sum();
        int wall = features;
        for (Map.Entry<Integer, Integer> e : planes.entrySet()) {
            int offset = Math.max(-4, Math.min(4, e.getKey() - main));
            byOffset.merge(offset, e.getValue(), Integer::sum);
            if (offset > 0) {
                standingOut += e.getValue();
            }
            if (offset > -4) {
                wall += e.getValue();
            }
        }
        StringBuilder spread = new StringBuilder();
        for (Map.Entry<Integer, Integer> e : byOffset.entrySet()) {
            int share = Math.round(100f * e.getValue() / surface);
            int o = e.getKey();
            if (share < 3 || o == 0) {
                continue;
            }
            spread.append(", ").append(share).append("% ")
                .append(o == 4 ? "4+ out" : o == -4 ? "4+ back (roof slopes, deep recesses)" : o > 0 ? o + " out" : -o + " back");
        }
        out.append(String.format(Locale.ROOT,
            "  Depth seen from the %s: %d%% of the surface is the main plane %s=%d%s%s.",
            FACING[d], Math.round(100f * planes.get(main) / surface), axis, sign * main, spread,
            features > 0 ? String.format(Locale.ROOT, ", %d%% doors and windows",
                Math.round(100f * features / surface)) : ""));
        if (standingOut * 10 < wall) {
            out.append(" Under 10% of the wall stands out from its main plane, so this side will look flat.");
        }
        out.append('\n');

        // The largest flat rectangles, biggest first, each taken out before the next.
        List<int[]> patches = new ArrayList<>();
        Map<Integer, boolean[][]> masks = new HashMap<>();
        for (int plane : planes.keySet()) {
            if (planes.get(plane) < FLAT_AREA) {
                continue;
            }
            boolean[][] mask = new boolean[across][high];
            for (int u = 0; u < across; u++) {
                for (int v = 0; v < high; v++) {
                    mask[u][v] = depth[u][v] == plane && !feature[u][v];
                }
            }
            masks.put(plane, mask);
        }
        while (patches.size() < FLAT_LISTED) {
            int[] best = null;
            for (Map.Entry<Integer, boolean[][]> e : masks.entrySet()) {
                int[] r = largestRectangle(e.getValue());
                if (r != null && (best == null || area(r) > area(best))) {
                    best = new int[] {r[0], r[1], r[2], r[3], e.getKey()};
                }
            }
            if (best == null) {
                break;
            }
            patches.add(best);
            boolean[][] mask = masks.get(best[4]);
            for (int u = best[0]; u <= best[1]; u++) {
                for (int v = best[2]; v <= best[3]; v++) {
                    mask[u][v] = false;
                }
            }
        }
        if (patches.isEmpty()) {
            out.append("  No flat patch of ").append(FLAT_AREA).append(" or more blocks on this side.\n");
            return;
        }
        for (int[] p : patches) {
            int wide = p[1] - p[0] + 1;
            int tall = p[3] - p[2] + 1;
            int plane = sign * p[4];
            int ua = (alongX ? this.z0 : this.x0) + 1;
            int ya = this.y0 + 1;
            int[] from = alongX ? new int[] {plane, ya + p[2], ua + p[0]} : new int[] {ua + p[0], ya + p[2], plane};
            int[] to = alongX ? new int[] {plane, ya + p[3], ua + p[1]} : new int[] {ua + p[1], ya + p[3], plane};
            out.append(String.format(Locale.ROOT,
                "  Flat patch: %d wide by %d high, all at %s=%d, from (%d, %d, %d) to (%d, %d, %d)%s.%n",
                wide, tall, axis, plane, from[0], from[1], from[2], to[0], to[1], to[2],
                material(from, to)));
        }
    }

    private static int area(int[] r) {
        return (r[1] - r[0] + 1) * (r[3] - r[2] + 1);
    }

    /**
     * The largest rectangle of true cells at least {@link #FLAT_SIDE} on each
     * side and {@link #FLAT_AREA} in area, as {u1, u2, v1, v2}, or null.
     */
    private static int[] largestRectangle(boolean[][] mask) {
        int across = mask.length;
        int high = across == 0 ? 0 : mask[0].length;
        int[] heights = new int[across];
        int[] best = null;
        int bestArea = FLAT_AREA - 1;
        for (int v = 0; v < high; v++) {
            for (int u = 0; u < across; u++) {
                heights[u] = mask[u][v] ? heights[u] + 1 : 0;
            }
            for (int u1 = 0; u1 < across; u1++) {
                int least = Integer.MAX_VALUE;
                for (int u2 = u1; u2 < across && heights[u2] >= FLAT_SIDE; u2++) {
                    least = Math.min(least, heights[u2]);
                    int wide = u2 - u1 + 1;
                    if (wide >= FLAT_SIDE && wide * least > bestArea) {
                        bestArea = wide * least;
                        best = new int[] {u1, u2, v - least + 1, v};
                    }
                }
            }
        }
        return best;
    }

    /** ", mostly spruce_planks (80%)" for a patch, or "" if the world gives no names. */
    private String material(int[] from, int[] to) {
        Map<String, Integer> blocks = new HashMap<>();
        int total = 0;
        for (int x = from[0]; x <= to[0]; x++) {
            for (int y = from[1]; y <= to[1]; y++) {
                for (int z = from[2]; z <= to[2]; z++) {
                    String name = this.cells.block(x, y, z);
                    if (!name.isEmpty()) {
                        blocks.merge(name.startsWith("minecraft:") ? name.substring(10) : name, 1, Integer::sum);
                        total++;
                    }
                }
            }
        }
        if (total == 0) {
            return "";
        }
        Map.Entry<String, Integer> top = blocks.entrySet().stream().max(Map.Entry.comparingByValue()).get();
        return String.format(Locale.ROOT, ", mostly %s (%d%%)", top.getKey(), Math.round(100f * top.getValue() / total));
    }

    // --- ground -------------------------------------------------------------

    /**
     * Whether the build stands on the land, and whether each outside door
     * can be walked out of. A build placed a few blocks too high looks fine
     * from its own coordinates; this is where it shows.
     */
    private void describeGround(StringBuilder out, List<Opening> openings) {
        int columns = 0;
        int resting = 0;
        int closest = Integer.MAX_VALUE;
        int lowest = Integer.MAX_VALUE;
        for (int x = 1; x < this.sx - 1; x++) {
            for (int z = 1; z < this.sz - 1; z++) {
                int bottom = -1;
                for (int y = 1; y < this.sy - 1; y++) {
                    int i = index(x, y, z);
                    if (this.kind[i] != Kind.OPEN && !this.natural[i]) {
                        bottom = y;
                        break;
                    }
                }
                if (bottom < 0) {
                    continue;
                }
                columns++;
                lowest = Math.min(lowest, this.y0 + bottom);
                int below = bottom - 1;
                while (below >= 1 && open(x, below, z)) {
                    below--;
                }
                if (below < 1) {
                    continue; // air down to the bottom of the box: unknown
                }
                int air = bottom - 1 - below;
                if (air == 0) {
                    resting++;
                }
                closest = Math.min(closest, air);
            }
        }
        if (columns == 0) {
            return;
        }
        if (resting == 0) {
            out.append(closest == Integer.MAX_VALUE
                ? String.format(Locale.ROOT, "Ground: no part of the build rests on anything in this box; "
                    + "its lowest block is at y=%d. Take the box lower to see the ground.%n", lowest)
                : String.format(Locale.ROOT, "Ground: no part of the build rests on the ground; at the closest "
                    + "there are %d block(s) of air under it (lowest block y=%d). Lower it, or build a "
                    + "foundation down to the ground.%n", closest, lowest));
        } else {
            out.append(String.format(Locale.ROOT, "Ground: %d%% of the build's footprint rests on the ground.%n",
                Math.round(100f * resting / columns)));
        }
        for (Opening o : openings) {
            if (!o.door()) {
                continue;
            }
            int fx = o.min()[0] - this.x0 + HORIZONTAL[o.facing()][0];
            int fy = o.min()[1] - this.y0;
            int fz = o.min()[2] - this.z0 + HORIZONTAL[o.facing()][1];
            int below = fy - 1;
            while (below >= 1 && open(fx, below, fz)) {
                below--;
            }
            int drop = fy - 1 - below;
            if (drop > DOOR_DROP) {
                out.append(String.format(Locale.ROOT,
                    "Door facing %s at (%d, %d, %d): %s outside it. Add steps, or lower the build.%n",
                    FACING[o.facing()], o.min()[0], o.min()[1], o.min()[2],
                    below < 1 ? "the ground is below the box" : "a " + drop + "-block drop"));
            }
        }
    }

    /** How many solid cells stand in an unbroken column through this one. */
    private int column(int x, int y, int z) {
        int n = 1;
        for (int up = y + 1; !open(x, up, z); up++) {
            n++;
        }
        for (int down = y - 1; !open(x, down, z); down--) {
            n++;
        }
        return n;
    }

    /** Doors between two rooms: a door block with a different room on each side. */
    private void describeInnerDoors(StringBuilder out) {
        boolean[] seen = new boolean[this.kind.length];
        for (int x = 1; x < this.sx - 1; x++) {
            for (int y = 1; y < this.sy - 1; y++) {
                for (int z = 1; z < this.sz - 1; z++) {
                    int i = index(x, y, z);
                    if (this.kind[i] != Kind.DOOR || seen[i]) {
                        continue;
                    }
                    for (int d = 0; d < 2; d++) {
                        int[] h = HORIZONTAL[d * 2];
                        int a = this.room[index(x + h[0], y, z + h[1])];
                        int b = this.room[index(x - h[0], y, z - h[1])];
                        if (a > 0 && b > 0 && a != b) {
                            seen[i] = true;
                            if (this.kind[index(x, y + 1, z)] == Kind.DOOR) {
                                seen[index(x, y + 1, z)] = true;
                            }
                            int[] w = world(new int[] {x, y, z});
                            out.append(String.format(Locale.ROOT,
                                "Door between room %d and room %d at (%d, %d, %d).%n",
                                Math.min(a, b), Math.max(a, b), w[0], w[1], w[2]));
                        }
                    }
                }
            }
        }
    }

    private String describe(Opening o) {
        int width = Math.max(o.max()[0] - o.min()[0], o.max()[2] - o.min()[2]) + 1;
        int height = o.max()[1] - o.min()[1] + 1;
        return String.format(Locale.ROOT, "%s facing %s at (%d, %d, %d) to (%d, %d, %d), %d wide and %d high.",
            o.door() ? "Door" : "Window", FACING[o.facing()], o.min()[0], o.min()[1], o.min()[2],
            o.max()[0], o.max()[1], o.max()[2], width, height);
    }

    private int[] solidBounds() {
        int[] b = null;
        for (int x = 1; x < this.sx - 1; x++) {
            for (int y = 1; y < this.sy - 1; y++) {
                for (int z = 1; z < this.sz - 1; z++) {
                    if (open(x, y, z)) {
                        continue;
                    }
                    int[] w = world(new int[] {x, y, z});
                    if (b == null) {
                        b = new int[] {w[0], w[1], w[2], w[0], w[1], w[2]};
                    }
                    for (int a = 0; a < 3; a++) {
                        b[a] = Math.min(b[a], w[a]);
                        b[a + 3] = Math.max(b[a + 3], w[a]);
                    }
                }
            }
        }
        return b;
    }

    private int[] world(int[] c) {
        return new int[] {this.x0 + c[0], this.y0 + c[1], this.z0 + c[2]};
    }
}
