package com.hillysilly.hillysillymod.worldgen;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.util.valueproviders.IntProvider;

import java.util.Optional;

/**
 * One ellipsoid with a second one left out of it - the shape behind both the
 * small undercuts and the boulders.
 *
 * <p>Written once because the two differ only in size, and size is exactly what
 * decides <em>how</em> the shape can be placed: an undercut fits in the sixteen
 * blocks a feature may touch and is laid down in one go by
 * {@link UndercutFeature}, while a boulder is sixty blocks across and has to be
 * a structure, built a chunk at a time by {@link BoulderPiece}. Both ask this
 * the same question for every block - {@link #solid} - so a boulder is an
 * undercut scaled up and nothing else.
 *
 * <p>All coordinates here are relative to the shape's footprint centre on the
 * seabed. Everything below the floor is inside the ground, where every write is
 * refused, and that is what keys the shape into the floor.
 *
 * <h2>Both ellipsoids are sunk, not centred on the floor</h2>
 *
 * <p>An ellipsoid's walls are vertical at its equator. When the equators sat on
 * the seabed - as they did at first - the only part of either anyone saw was the
 * half above, whose walls rise dead straight before they start to curve: a
 * cylinder with a domed roof, and at boulder size an obvious one, inside and
 * out.
 *
 * <p>So each ellipsoid's centre is dropped {@link #SINK} of its height below the
 * floor and the ellipsoid is stretched upwards by the same amount, which leaves
 * its top exactly where the rolled size puts it and cuts it well above the
 * equator instead. What shows is the cap: walls that lean in from the floor all
 * the way to the top. The extra depth is underground, where it changes nothing.
 *
 * <p>Both, and by the same fraction, so that the two surfaces stay parallel:
 * sinking only the cavity narrows it faster than the outside and thickens a
 * thin-shelled boulder's wall from three blocks to fifteen. Measured over forty
 * rolls, sinking both keeps the wall even through the height and also cuts the
 * share of rolls that come out sealed from a quarter to a twentieth.
 *
 * @param ax     the outer ellipsoid's horizontal semi-axes; {@code ay} is its
 *               vertical one after the stretch
 * @param oy     how far above the floor the outer centre is - below it
 * @param bx     the cavity's horizontal semi-axes; {@code by} is its vertical
 *               one after the stretch
 * @param offX   the cavity centre's horizontal offset from the outer's
 * @param cy     how far above the floor the cavity centre is - below it
 * @param lobes  how many bulges the wobble puts round the outline
 * @param phase  where the first of them falls
 * @param wobble how far the outline wanders off true, as a fraction of radius
 */
record Undercut(int ax, double ay, int az, double oy,
                int bx, double by, int bz, double offX, double cy, double offZ,
                int lobes, double phase, double wobble) {

    /** The wobble, as a fraction of radius, on anything small enough to allow it. */
    private static final double WOBBLE = 0.10;

    /**
     * The most the wobble may move the outline, in blocks.
     *
     * <p>A tenth of the radius is a block on an undercut and three on a boulder,
     * and three is as deep as a thin-shelled boulder's whole wall: the dips
     * between the bulges would punch through it in a ring of holes. Two blocks
     * still breaks up the outline at that size and leaves the wall standing.
     */
    private static final double MAX_WOBBLE = 2.0;

    /**
     * How far the cavity's roof sits below its rolled height, in blocks - what
     * keeps the roof at least a block thicker than the rolls alone would.
     */
    static final int DROP = 1;

    /**
     * How much of each ellipsoid's height is sunk below the seabed - see the
     * note on the class. Two fifths leaves the walls leaning in by a twelfth at
     * the floor and by a third at half height, where a centred ellipsoid
     * managed an eighth.
     */
    private static final double SINK = 0.4;

    /**
     * How many times to roll before giving up on a shape that opens.
     *
     * <p>A sealed shape - the cavity wholly inside the shell - is worse than
     * none: it looks like a plain lump and hides a bubble of water nobody can
     * reach. About one roll in twenty comes out sealed, so eight tries leaves
     * the odds of every one failing negligible.
     */
    private static final int TRIES = 8;

    /**
     * Roll one that opens - see {@link #opens}.
     *
     * <p>Each axis of each ellipsoid is sampled on its own, so the shape is
     * triaxial rather than a sphere. The cavity comes either from its own axes
     * ({@code inner}) or as a wall thickness taken off the outer ones
     * ({@code shell}); the second is how "more similar radii" is said without
     * independent rolls handing one axis a six-block wall and the next one none.
     * Either way its visible extent is held a block inside the outer on every
     * axis.
     *
     * @return empty if no roll in {@link #TRIES} came out open
     */
    static Optional<Undercut> roll(final RandomSource random,
                                   final IntProvider outer,
                                   final Optional<IntProvider> inner,
                                   final Optional<IntProvider> shell,
                                   final IntProvider offset) {
        for (int i = 0; i < TRIES; i++) {
            Optional<Undercut> shape = rollOnce(random, outer, inner, shell, offset);
            if (shape.isPresent() && shape.get().opens()) {
                return shape;
            }
        }
        return Optional.empty();
    }

    private static Optional<Undercut> rollOnce(final RandomSource random,
                                               final IntProvider outer,
                                               final Optional<IntProvider> inner,
                                               final Optional<IntProvider> shell,
                                               final IntProvider offset) {
        int ax = outer.sample(random);
        int rolledOuterY = outer.sample(random);
        int az = outer.sample(random);

        int bx = cavity(random, ax, inner, shell);
        int rolledCavityY = cavity(random, rolledOuterY, inner, shell);
        int bz = cavity(random, az, inner, shell);
        if (bx < 1 || rolledCavityY < 1 || bz < 1) {
            return Optional.empty();
        }

        // Each top stays where its rolled height puts it; the centres sink and
        // the ellipsoids stretch to meet them.
        double ay = rolledOuterY / (1.0 - SINK);
        double oy = rolledOuterY - ay;
        double by = rolledCavityY / (1.0 - SINK);
        double cy = (rolledCavityY - DROP) - by;

        int shift = offset.sample(random);
        double bearing = random.nextDouble() * Math.PI * 2.0;
        int lobes = 3 + random.nextInt(3);
        double phase = random.nextDouble() * Math.PI * 2.0;
        double wobble = Math.min(WOBBLE,
            MAX_WOBBLE / Math.max(ax, Math.max(rolledOuterY, az)));

        return Optional.of(new Undercut(ax, ay, az, oy, bx, by, bz,
            Math.cos(bearing) * shift, cy, Math.sin(bearing) * shift,
            lobes, phase, wobble));
    }

    private static int cavity(final RandomSource random, final int outer,
                              final Optional<IntProvider> inner,
                              final Optional<IntProvider> shell) {
        int axis = shell.isPresent()
            ? outer - shell.get().sample(random)
            : inner.orElseThrow().sample(random);
        return Math.min(axis, outer - 1);
    }

    /**
     * Whether the block at this offset from the footprint centre is rock:
     * inside the outer ellipsoid, and not inside the cavity.
     */
    boolean solid(final int dx, final int dy, final int dz) {
        return this.inOuter(dx, dy, dz) && !this.inCavity(dx, dy, dz);
    }

    private boolean inOuter(final int dx, final int dy, final int dz) {
        double u = dx / (double) this.ax;
        double v = (dy - this.oy) / this.ay;
        double w = dz / (double) this.az;
        double edge = 1.0 + this.wobble
            * Math.sin(Math.atan2(w, u) * this.lobes + this.phase);
        return Math.sqrt(u * u + v * v + w * w) <= edge;
    }

    private boolean inCavity(final int dx, final int dy, final int dz) {
        double cu = (dx - this.offX) / this.bx;
        double cv = (dy - this.cy) / this.by;
        double cw = (dz - this.offZ) / this.bz;
        return cu * cu + cv * cv + cw * cw <= 1.0;
    }

    /**
     * Whether the cavity breaks the surface anywhere above the seabed: some
     * block of it, inside the outline, has open water beside it or above it.
     *
     * <p>Exact rather than estimated - it walks the cavity's box above the
     * seabed and asks {@link #solid}'s two questions of each block and its
     * neighbours - because the cheap estimates tried first either passed sealed
     * shapes or threw out four open ones for every sealed one. It stops at the
     * first opening; for a boulder it is at most some tens of thousands of
     * blocks, once, when the structure is placed.
     *
     * <p>"Above the seabed" is relative to the centre column, so on uneven
     * ground this is a close guess rather than a guarantee. It is the sealed
     * lump on flat ground that it is there to catch.
     */
    boolean opens() {
        int minX = (int) Math.floor(this.offX - this.bx);
        int maxX = (int) Math.ceil(this.offX + this.bx);
        int minZ = (int) Math.floor(this.offZ - this.bz);
        int maxZ = (int) Math.ceil(this.offZ + this.bz);
        int maxY = (int) Math.floor(this.cy + this.by);
        for (int dy = 1; dy <= maxY; dy++) {
            for (int dx = minX; dx <= maxX; dx++) {
                for (int dz = minZ; dz <= maxZ; dz++) {
                    if (!this.inCavity(dx, dy, dz) || !this.inOuter(dx, dy, dz)) {
                        continue;
                    }
                    if (!this.inOuter(dx + 1, dy, dz) || !this.inOuter(dx - 1, dy, dz)
                            || !this.inOuter(dx, dy + 1, dz)
                            || !this.inOuter(dx, dy, dz + 1)
                            || !this.inOuter(dx, dy, dz - 1)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** The furthest any rock can be from the footprint centre along x or z. */
    int reachX() {
        return (int) Math.ceil(this.ax * (1.0 + this.wobble));
    }

    int reachZ() {
        return (int) Math.ceil(this.az * (1.0 + this.wobble));
    }

    /** How far above the floor the highest rock can be. */
    int reachUp() {
        return (int) Math.ceil(this.oy + this.ay * (1.0 + this.wobble));
    }

    /**
     * How far below the floor the outer ellipsoid reaches. All of it is
     * underground and every write there is refused, but a box that stopped at
     * the floor would cut the outline wherever the seabed dips under it.
     */
    int reachDown() {
        return (int) Math.ceil(this.ay * (1.0 + this.wobble) - this.oy);
    }

    void save(final CompoundTag tag) {
        tag.putInt("ax", this.ax);
        tag.putDouble("ay", this.ay);
        tag.putInt("az", this.az);
        tag.putDouble("oy", this.oy);
        tag.putInt("bx", this.bx);
        tag.putDouble("by", this.by);
        tag.putInt("bz", this.bz);
        tag.putDouble("off_x", this.offX);
        tag.putDouble("cy", this.cy);
        tag.putDouble("off_z", this.offZ);
        tag.putInt("lobes", this.lobes);
        tag.putDouble("phase", this.phase);
        tag.putDouble("wobble", this.wobble);
    }

    /**
     * @param legacy a shape saved before either ellipsoid was sunk: both
     *               centred on the floor (the cavity {@link #DROP} under it), no
     *               {@code oy} in the tag, and {@code cy} holding something else
     *               entirely - see {@link BoulderPiece}
     */
    static Undercut load(final CompoundTag tag, final boolean legacy) {
        return new Undercut(
            tag.getIntOr("ax", 1), tag.getDoubleOr("ay", 1.0), tag.getIntOr("az", 1),
            legacy ? 0.0 : tag.getDoubleOr("oy", 0.0),
            tag.getIntOr("bx", 1), tag.getDoubleOr("by", 1.0), tag.getIntOr("bz", 1),
            tag.getDoubleOr("off_x", 0.0),
            legacy ? -DROP : tag.getDoubleOr("cy", -DROP),
            tag.getDoubleOr("off_z", 0.0),
            tag.getIntOr("lobes", 3), tag.getDoubleOr("phase", 0.0),
            tag.getDoubleOr("wobble", WOBBLE));
    }
}
