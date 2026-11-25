package com.hillysilly.hillysillymod.sea;

import net.minecraft.util.Mth;

/**
 * What the water looks like at one exact height - which is usually one band,
 * and near a boundary is a mix of two.
 *
 * <p>A band is a range with hard edges, and switching between two of them at a
 * single y is visible as a snap: the water changes colour and reach between one
 * block and the next, in the middle of a swim. So within {@code blend} blocks
 * of a boundary the two bands are mixed, and this is the result - no longer a
 * band, because it belongs to neither.
 *
 * <p>The numbers interpolate. The two flags cannot - half way across,
 * {@code night_vision} would have to be both true and false at once, and there
 * is no sensible third answer - so they come from the band you are actually in.
 * That is always the fair one: {@code t} never exceeds a half, because past the
 * boundary the roles swap and the other band becomes the one you are in.
 *
 * <p>{@code renderDistance} is a number and still does not interpolate, for a
 * different reason: changing it rebuilds every section the client is holding.
 * Blending it across a boundary would mean doing that on every block of a swim
 * through one, which is the opposite of what it is for.
 */
public record SeaView(
    float fogStart,
    float fogEnd,
    float red,
    float green,
    float blue,
    boolean nightVision,
    boolean darkness,
    int renderDistance
) {
    /** The view inside a band, away from any boundary. */
    public static SeaView of(SeaBand band) {
        return new SeaView(band.fogStart(), band.fogEnd(),
            band.red(), band.green(), band.blue(),
            band.nightVision(), band.darkness(), band.renderDistance());
    }

    /**
     * Mix two bands.
     *
     * @param t how much of {@code other} to take, from 0 to 0.5. It never
     *          exceeds a half: at the boundary itself the two are even, and
     *          past it the roles swap and the other band becomes the one you
     *          are in. That is what keeps the blend continuous across the line
     *          rather than jumping at it.
     */
    public static SeaView lerp(SeaBand band, SeaBand other, float t) {
        return new SeaView(
            Mth.lerp(t, band.fogStart(), other.fogStart()),
            Mth.lerp(t, band.fogEnd(), other.fogEnd()),
            Mth.lerp(t, band.red(), other.red()),
            Mth.lerp(t, band.green(), other.green()),
            Mth.lerp(t, band.blue(), other.blue()),
            // never `other`: see the note above on why t <= 0.5 always
            band.nightVision(),
            band.darkness(),
            band.renderDistance());
    }
}
