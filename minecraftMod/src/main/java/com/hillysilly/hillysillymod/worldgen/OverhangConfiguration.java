package com.hillysilly.hillysillymod.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.valueproviders.IntProvider;
import net.minecraft.util.valueproviders.IntProviders;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;

/**
 * The knobs on {@link OverhangFeature}, as they appear in the configured
 * feature's {@code config} block.
 *
 * <p>Nothing here says what the shelf is <em>made of</em>. That is deliberate:
 * the feature reads the rock it is growing out of, so one configured feature
 * serves every biome and a shelf in the graveyard comes out bone over stone
 * while the same one in the vent fields comes out scoria over basalt. Putting
 * a block in the config would mean twelve copies of this file and a thirteenth
 * the day a biome is added.
 *
 * <p>Every field is optional and the defaults are the tuned ones, so the JSON
 * only has to name what it disagrees with.
 */
public record OverhangConfiguration(IntProvider radius, IntProvider thickness,
                                    int minDrop, int reach,
                                    float tilt, float stretch)
        implements FeatureConfiguration {

    /**
     * The furthest a shelf may reach from its anchor, and the furthest along
     * a cliff face the feature may look.
     *
     * <p>These are not taste. The {@code FEATURES} generation step has a write
     * radius of one chunk, so from an origin placed anywhere in the centre
     * chunk there are <em>at least</em> sixteen blocks of room in every
     * direction - and reading a heightmap past that line warns just as loudly
     * as writing past it. {@code reach + radius} is the worst-case distance
     * from the origin, so the two caps together have to stay inside that
     * budget or the shelf gets silently cut off at a chunk line. See
     * {@link OverhangFeature} for how the leftovers are clamped at runtime.
     */
    public static final int MAX_RADIUS = 12;

    /** @see #MAX_RADIUS */
    public static final int MAX_REACH = 14;

    public static final Codec<OverhangConfiguration> CODEC = RecordCodecBuilder.create(
        instance -> instance.group(
            IntProviders.codec(2, MAX_RADIUS)
                .optionalFieldOf("radius", UniformInt.of(7, 12))
                .forGetter(OverhangConfiguration::radius),
            IntProviders.codec(1, 8)
                .optionalFieldOf("thickness", UniformInt.of(2, 4))
                .forGetter(OverhangConfiguration::thickness),
            // How far the ground has to fall over OverhangFeature.PROBE blocks
            // before a column counts as standing on a face. This is the dial:
            // the zone risers drop forty-odd blocks over that distance and the
            // rolling seabed drops two or three, so anything between them
            // selects cliffs only.
            Codec.intRange(1, 64).optionalFieldOf("min_drop", 7)
                .forGetter(OverhangConfiguration::minDrop),
            // How far down the face to look for somewhere to hang a shelf.
            // The measured risers are five to fifteen blocks wide, so a reach
            // near the cap is what spreads shelves down the whole height of
            // one instead of clustering them under the lip.
            Codec.intRange(4, MAX_REACH).optionalFieldOf("reach", MAX_REACH)
                .forGetter(OverhangConfiguration::reach),
            // Blocks of droop per block of reach. A shelf that leaves the wall
            // dead level reads as a built thing; a little sag reads as rock.
            Codec.floatRange(0.0F, 1.0F).optionalFieldOf("tilt", 0.3F)
                .forGetter(OverhangConfiguration::tilt),
            // How much longer the shelf is outward than across. One is a disc
            // pasted on the wall; above one is a tongue reaching over the drop.
            Codec.floatRange(1.0F, 4.0F).optionalFieldOf("stretch", 1.6F)
                .forGetter(OverhangConfiguration::stretch)
        ).apply(instance, OverhangConfiguration::new));
}
