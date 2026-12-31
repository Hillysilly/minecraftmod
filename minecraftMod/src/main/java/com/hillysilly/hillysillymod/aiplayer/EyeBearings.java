package com.hillysilly.hillysillymod.aiplayer;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Which way every eye of ender flew, and where those lines cross: that is
 * where the stronghold is. Models follow a single line and throw again and
 * again, and are no good at the sum.
 */
public final class EyeBearings {
    /** Sine of the least angle between two lines worth crossing, about one degree. */
    private static final double APART = 0.02;
    /** How far to the side the next throw should be. */
    private static final double ASIDE = 250.0;

    private record Bearing(Vec3 from, Vec3 way) {
    }

    private final List<Bearing> bearings = new ArrayList<>();
    /** Where the lines crossed at the last throw that crossed one. Null before that. */
    private Vec3 stronghold;

    /** Adds one, and says what they all come to. */
    public String add(Vec3 from, Vec3 way) {
        Bearing now = new Bearing(from, new Vec3(way.x, 0.0, way.z).normalize());
        double widest = APART;
        Vec3 crossing = null;
        for (Bearing before : this.bearings) {
            double sine = before.way.x * now.way.z - before.way.z * now.way.x;
            if (Math.abs(sine) < widest) {
                continue;
            }
            Vec3 between = now.from.subtract(before.from);
            double ahead = (between.x * now.way.z - between.z * now.way.x) / sine;
            Vec3 at = before.from.add(before.way.scale(ahead));
            // Behind either of them, and it was a different stronghold.
            if (ahead > 0.0 && at.subtract(now.from).dot(now.way) > 0.0) {
                widest = Math.abs(sine);
                crossing = at;
            }
        }
        this.bearings.add(now);
        if (crossing != null) {
            this.stronghold = crossing;
            return String.format(Locale.ROOT, "this line and an earlier one cross at x=%.0f z=%.0f, %.0f blocks from here: "
                    + "the stronghold is right under that place, anywhere from 20 to 100 blocks down. No more throws are needed: go there, then goto the same x and z with y=0 and dig true, which digs its way down, until stone bricks show",
                crossing.x, crossing.z, Math.hypot(crossing.x - from.x, crossing.z - from.z));
        }
        return String.format(Locale.ROOT, "one line doesn't say how far. Don't throw again along it: go %.0f blocks to the "
                + "side, to x=%.0f z=%.0f or x=%.0f z=%.0f, and throw one there, and you will be told where the lines cross",
            ASIDE, from.x - ASIDE * now.way.z, from.z + ASIDE * now.way.x, from.x + ASIDE * now.way.z,
            from.z - ASIDE * now.way.x);
    }

    /** One thrown here went down instead of away: it is right below. */
    public String below(Vec3 here) {
        this.stronghold = here;
        return "it went down, so the stronghold is right below here";
    }

    /** For every update: told once, the place got lost between the two models. Empty while no lines have crossed. */
    public String describe(Vec3 from) {
        if (this.stronghold == null) {
            return "";
        }
        return String.format(Locale.ROOT, "by the way your eyes of ender flew it is under x=%.0f z=%.0f, %.0f blocks from here. Where an eye "
                + "came down says nothing: thrown from further off, they all come down after about 12 blocks",
            this.stronghold.x, this.stronghold.z, Math.hypot(this.stronghold.x - from.x, this.stronghold.z - from.z));
    }
}
