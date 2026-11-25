package com.hillysilly.hillysillymod.entity;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;

/**
 * A spine, a dragon's skull and a cage of curved ribs you can see through -
 * three times, at three sizes.
 *
 * <p>One model class rather than three because a skeleton fish, a skeleton
 * shark and a skeleton whale are genuinely the same object: strip the flesh off
 * and what distinguishes one from another is how big it is and how many ribs it
 * has. {@link Shape} is exactly those numbers, and the three layer definitions
 * differ in nothing else.
 *
 * <h2>The ribs are curved, and open at the bottom</h2>
 *
 * <p>Each side of a rib is a chain of {@link #RIB_SEGMENTS} short bars laid
 * along an ellipse: out from the spine, round the widest point at mid-height,
 * then back inward as it drops. They stop at {@link #RIB_SWEEP} degrees rather
 * than meeting underneath, so the cage hangs open along its belly the way a
 * picked-over ribcage does.
 *
 * <p>The two sides start at the spine itself - x is zero at the top of the arc -
 * so the ring closes at the top without needing a bar to bridge it.
 *
 * <h2>The cage swells and tapers along its length</h2>
 *
 * <p>The ribs are not all one size. {@link #taperOf} runs a half sine down the
 * spine, so the first rib behind the skull is {@link #RIB_TAPER_RATIO} of the
 * width of the ribs amidships, those are the full girth, and the last one
 * before the tail is back down to the ratio again. A cage of
 * identical rings is a barrel - it reads as a stack of hoops on a stick, and the
 * animal has no waist and no shoulder. The swell is what makes it a body.
 *
 * <p>Because the ribs hang downward from the spine, tapering one lifts its
 * bottom rather than shrinking it about its middle: the belly line curves up
 * towards the head and the tail on its own, and only the widest ribs reach the
 * bottom of the hitbox.
 *
 * <p>The bars are thin on purpose. A rib as thick as the gap between ribs is a
 * picket fence: from anywhere but dead abeam it closes up solid and the cage
 * stops reading as a cage. {@code rail} keeps them near a third of the pitch.
 *
 * <h2>The head is the sea dragon's, in bone</h2>
 *
 * <p>{@link #skull} is built to {@link SeaDragonModel}'s proportions rather than
 * to its own: a braincase longer than it is wide and wider than it is tall, a
 * muzzle dropped below the braincase's axis, a jaw shut against the underside of
 * that muzzle, upright horns off the crown and a pair of frills splayed back off
 * the cheeks. The dragon's numbers are written here as fractions of {@code head}
 * so that one set of them holds at all three sizes.
 *
 * <p><b>Drawn out rather than copied.</b> The dragon's own braincase is 8 wide
 * by 7 by 9, which is a cube to look at, and a cube with a nose on it reads as a
 * box whatever the nose is doing. So this one is 0.82 by 0.68 by 1.20 of a head
 * - longer, and narrower and lower than it is long - and the muzzle in front of
 * it is two boxes rather than one. A box cannot taper; a snout that tapers has
 * to be more than one box. Three steps down the length of the head, all of them
 * on top of a single flat underside, is what makes a wedge out of stacked
 * rectangles.
 *
 * <h2>Size</h2>
 *
 * <p>{@code girth} is the width of the animal <em>and</em>, through
 * {@link #CAGE_DEPTH}, very nearly its height; length follows from
 * {@code spine} and {@code head}. The widest rib amidships is the full girth, so
 * the three come out at 1.45 x 0.19 x 0.21, 4.20 x 1.50 x 1.52 and
 * 17.85 x 5.60 x 4.57 blocks, length by width by height.
 *
 * <p>The whale is the odd one and deliberately so: its spine is three times what
 * it was and its girth half again, which makes it two and a half times longer
 * overall rather than three - the skull went up with the girth, not the length.
 * The 5.60 is across the fins, which overhang the 4.50 ribcage that the hitbox
 * in {@code EntityContent} is drawn round.
 *
 * <p>{@code head} is separate from {@code girth} because it has to be. When the
 * skull was a girth-sized cube the whale was six units thick and its head was
 * proportionate; at forty-eight units it would be a five-block skull on a
 * seven-block animal.
 *
 * <h2>The sheet is 512x512</h2>
 *
 * <p>Not a choice so much as arithmetic: a cube unwraps to {@code 2*depth +
 * 2*width} by {@code depth + height} in texels that equal model units one for
 * one, so the whale's spine alone needs 283 by 141 of them - it did fit on 256
 * when the whale was a third as long, and it does not now. The UV table below is
 * laid out against the whale for that reason, and the smaller two sample less of
 * their own texture from the same offsets, which is why one table can serve all
 * three. {@code emit.py} paints all three sheets at this size; its
 * {@code BONE_SOCKET_PATCH} and {@link #UV_DARK} have to agree about where the
 * dark square is.
 */
public class BoneSwimmerModel extends EntityModel<BoneSwimmerRenderState> {
    /** How fast the whole thing flexes. Slower than a living fish, on purpose. */
    private static final float SWIM_SPEED = 0.18F;

    /**
     * Bars per side of a rib. Seven rather than four: a chord is straight, so
     * how round the arc looks is entirely a question of how short the chords
     * are. Four of them across 160 degrees turns forty degrees at every joint,
     * which reads as bent wire; seven turns twenty-three and reads as a curve.
     */
    private static final int RIB_SEGMENTS = 7;

    /**
     * How far round a rib sweeps, in degrees. Past ninety it has turned the
     * widest point and is coming back in; stopping at 160 leaves the tips about
     * a third of the width apart, which is open without looking snapped off.
     */
    private static final float RIB_SWEEP = 160.0F;

    /** How far the cage hangs below the spine, as a fraction of girth. */
    private static final float CAGE_DEPTH = 0.85F;

    /**
     * The narrowest rib as a fraction of the widest. Exactly that, whatever the
     * rib count - {@link #taperOf} fits the curve to it rather than adding it to
     * a sine and letting the animals land wherever their rib count puts them.
     */
    private static final float RIB_TAPER_RATIO = 0.80F;

    // The skull, as fractions of `head`. The sea dragon's proportions drawn out
    // long and narrow: its braincase is 8 wide by 7 by 9, which is near enough
    // a cube to read as one, and a cube with a nose on it is a box with a nose
    // on it however carefully the nose is judged.
    private static final float CRANIUM_WIDE = 0.82F;
    private static final float CRANIUM_TALL = 0.68F;
    private static final float CRANIUM_LONG = 1.20F;

    // The muzzle in two lengths rather than one. A box cannot taper, so a snout
    // that tapers has to be more than one box: the mid-muzzle steps in from the
    // braincase and the nose steps in again from that, and three steps down the
    // length of a head is what reads as a wedge instead of a snub.
    private static final float MUZZLE_WIDE = 0.56F;
    private static final float MUZZLE_TALL = 0.40F;
    private static final float MUZZLE_LONG = 0.50F;
    private static final float NOSE_WIDE = 0.34F;
    private static final float NOSE_TALL = 0.24F;
    private static final float NOSE_LONG = 0.45F;

    /**
     * Where the underside of the muzzle is, below the skull's axis.
     *
     * <p>Both lengths of muzzle share it, so the whole underside of the head is
     * one flat line and the jaw shuts against all of it. The taper is on top
     * only - which is a shark's profile from the side, and it is the reason the
     * jaw can stay a single hinge.
     */
    private static final float MUZZLE_DROP = 0.20F;

    /** How thick the jaw is under the muzzle. */
    private static final float JAW_TALL = 0.18F;

    /**
     * Skull length ahead of the spine, as a fraction of head - the braincase and
     * both lengths of muzzle in front of it, which is the whole of it. Derived
     * rather than written down, so reshaping the muzzle cannot leave the body
     * centred on a skull length the skull no longer has.
     */
    private static final float HEAD_REACH =
        CRANIUM_LONG + MUZZLE_LONG + NOSE_LONG;

    /** Bars per bone fin. Three is a hand rather than a paddle. */
    private static final int FIN_BARS = 3;

    /** How far apart the bars of one fin fan, in radians. */
    private static final float FIN_SPREAD = 0.32F;

    /** How far back a fin rakes, and how far out from vertical it tilts. */
    private static final float FIN_RAKE = 0.5F;
    private static final float FIN_TILT = 0.95F;

    /** Which rib the fins hang off, as a fraction of the way down the cage. */
    private static final float FIN_ALONG = 0.30F;

    /**
     * How far round that rib's arc they are hung, as a fraction of its sweep.
     *
     * <p>Not the very bottom. A fin hung off the last point of the arc starts at
     * the lowest bone in the animal and can only go down from there, which puts
     * it through the seabed; four fifths of the way round is on the lower flank,
     * with the width of the cage still to come.
     */
    private static final float FIN_SWEEP = 0.80F;

    /** Teeth per row per side. Four reads as a mouthful at every size. */
    private static final int TEETH_PER_JAW = 4;

    /** The longest tooth and the thickness of every tooth, as fractions of head. */
    private static final float TOOTH_LONG = 0.16F;
    private static final float TOOTH_WIDE = 0.07F;

    private static final float DEG = (float) (Math.PI / 180.0);

    // Where each kind of box lives on the sheet, laid out against the whale -
    // see the class note. Verified to fit 256x256 with nothing overlapping.
    private static final int[] UV_SPINE = {0, 0};
    private static final int[] UV_TAIL = {285, 0};
    private static final int[] UV_FLUKE = {285, 60};
    private static final int[] UV_HORN = {285, 130};
    private static final int[] UV_FRILL = {315, 130};
    private static final int[] UV_CRANIUM = {0, 145};
    private static final int[] UV_MUZZLE = {135, 145};
    private static final int[] UV_NOSE = {135, 178};
    private static final int[] UV_JAW = {210, 145};
    private static final int[] UV_JAW_NOSE = {210, 170};
    private static final int[] UV_TOOTH = {285, 165};
    private static final int[] UV_RIB = {0, 210};
    private static final int[] UV_NEURAL = {15, 210};
    private static final int[] UV_FIN = {30, 210};
    /**
     * Inside the solid dark square the texture reserves at (384,384)-(512,512).
     * Anything pointed here comes out dark whatever its size, which is what
     * makes an eye socket an eye socket.
     */
    private static final int[] UV_DARK = {400, 400};

    /**
     * The numbers that make one skeleton different from another.
     *
     * @param ribs    how many hang off the spine
     * @param spacing blocks between one rib and the next
     * @param girth   the width of the animal, and the basis of its height
     * @param spine   how long the spine is, before the tail
     * @param head    the width and height of the skull; its length follows
     * @param fin     how long a bone fin is as a fraction of girth; 0 is none
     */
    public record Shape(int ribs, float spacing, float girth, float spine,
                        float head, float fin) {}

    /** Small and quick: about 1.4 blocks nose to fluke. */
    public static final Shape FISH =
        new Shape(4, 2.0F, 3.0F, 10.5F, 3.0F, 0.0F);

    /** Four blocks long, a block and a half through. */
    public static final Shape SHARK =
        new Shape(7, 3.4F, 24.0F, 27.5F, 10.8F, 0.0F);

    /**
     * Eighteen blocks long and four and a half through, with fins.
     *
     * <p>Half again the girth it had and three times the spine, which is what
     * makes it read as a whale beside the shark rather than as a big one. The
     * head goes up with the girth rather than with the length - the skull is
     * part of the animal's cross section, and tripling it would have put a
     * four-block head on a four-and-a-half-block body.
     *
     * <p>The ribs go up with the length, because they have to: eight of them
     * spread down a spine three times as long would stand a block and a half
     * apart and the cage would read as hoops on a pole. Eighteen at seven apart
     * keeps the pitch near three times the thickness of a bar, which is what the
     * class note asks of it.
     */
    public static final Shape WHALE =
        new Shape(18, 7.0F, 72.0F, 135.0F, 32.4F, 0.30F);

    private final ModelPart body;
    private final ModelPart jaw;
    private final ModelPart tail;
    private final ModelPart fluke;

    public BoneSwimmerModel(ModelPart root) {
        super(root);
        this.body = root.getChild("body");
        this.jaw = this.body.getChild("skull").getChild("jaw");
        this.tail = this.body.getChild("tail");
        this.fluke = this.tail.getChild("fluke");
    }

    /** Bone thickness. Proportional, so a bigger animal has heavier bones. */
    private static float boneOf(float girth) {
        return Math.max(1.0F, girth * 0.09F);
    }

    /** Rib bar thickness - thinner than the spine, so the cage stays open. */
    private static float railOf(float girth) {
        return Math.max(0.6F, boneOf(girth) * 0.42F);
    }

    public static LayerDefinition createBodyLayer(Shape shape) {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        float g = shape.girth();
        float bone = boneOf(g);
        float rail = railOf(g);

        // The spine runs backwards from the skull, so every rib below can be
        // placed at a positive z and the tail simply continues past the end.
        // The z offset centres the whole animal - head included - on its
        // hitbox, which half the length of the spine on its own does not.
        PartDefinition body = root.addOrReplaceChild("body",
            CubeListBuilder.create().texOffs(UV_SPINE[0], UV_SPINE[1])
                .addBox(-bone / 2.0F, -bone / 2.0F, 0.0F, bone, bone, shape.spine()),
            PartPose.offset(0.0F, 23.0F - CAGE_DEPTH * g,
                (HEAD_REACH * shape.head() - shape.spine() * 1.6F) / 2.0F));

        skull(body, g, shape.head(), bone);
        ribs(body, shape, g, bone, rail);
        fins(body, shape, g, rail);

        PartDefinition tail = body.addOrReplaceChild("tail",
            CubeListBuilder.create().texOffs(UV_TAIL[0], UV_TAIL[1])
                .addBox(-bone / 2.0F, -bone / 2.0F, 0.0F,
                    bone, bone, shape.spine() * 0.38F),
            PartPose.offset(0.0F, 0.0F, shape.spine()));

        // Hung mostly below the spine rather than straddling it. The spine is
        // the back of the animal, so a fluke centred on it would stand a whole
        // half of itself above the highest bone in the body.
        tail.addOrReplaceChild("fluke",
            CubeListBuilder.create().texOffs(UV_FLUKE[0], UV_FLUKE[1])
                .addBox(-rail / 2.0F, -g * 0.08F, 0.0F,
                    rail, g * 0.5F, shape.spine() * 0.22F),
            PartPose.offset(0.0F, 0.0F, shape.spine() * 0.38F));

        return LayerDefinition.create(mesh, 512, 512);
    }

    /**
     * Braincase, a muzzle in two lengths, horns, frills, sockets, a hinged jaw
     * and two rows of teeth. See the class note for the proportions and why they
     * are not the sea dragon's own.
     */
    private static void skull(PartDefinition body, float g, float head,
                              float bone) {
        float half = head * CRANIUM_WIDE / 2.0F;

        // The underside of the muzzle: where the jaw shuts, where the upper
        // teeth hang from, and the one line every length of the muzzle shares.
        float floor = head * MUZZLE_DROP;

        // Set down into the cage rather than hung off the line of the spine -
        // that line is the top of the animal, and a skull centred on it floats
        // above the ribs. The box sits high in its own pose because a skull has
        // more brow above the eye than jowl below it.
        PartDefinition skull = body.addOrReplaceChild("skull",
            CubeListBuilder.create().texOffs(UV_CRANIUM[0], UV_CRANIUM[1])
                .addBox(-half, -head * 0.40F, -head * CRANIUM_LONG,
                    head * CRANIUM_WIDE, head * CRANIUM_TALL,
                    head * CRANIUM_LONG),
            PartPose.offset(0.0F, CAGE_DEPTH * g * 0.45F, 0.0F));

        // The mid-muzzle, stepped in from the braincase on three sides and flush
        // with it underneath.
        skull.addOrReplaceChild("muzzle",
            CubeListBuilder.create().texOffs(UV_MUZZLE[0], UV_MUZZLE[1])
                .addBox(-head * MUZZLE_WIDE / 2.0F,
                    floor - head * MUZZLE_TALL,
                    -head * (CRANIUM_LONG + MUZZLE_LONG),
                    head * MUZZLE_WIDE, head * MUZZLE_TALL,
                    head * MUZZLE_LONG),
            PartPose.ZERO);

        // The nose, stepped in again. Two thirds the width of the mid-muzzle and
        // not much over half its depth: this is the box that decides whether the
        // head comes to a point or stops at a face.
        skull.addOrReplaceChild("nose",
            CubeListBuilder.create().texOffs(UV_NOSE[0], UV_NOSE[1])
                .addBox(-head * NOSE_WIDE / 2.0F, floor - head * NOSE_TALL,
                    -head * HEAD_REACH,
                    head * NOSE_WIDE, head * NOSE_TALL, head * NOSE_LONG),
            PartPose.ZERO);

        // Horns: upright blades off the crown, swept back and outward, where the
        // old ones were long bars laid flat along the top of the head.
        for (int side = -1; side <= 1; side += 2) {
            skull.addOrReplaceChild("horn" + (side < 0 ? "_l" : "_r"),
                CubeListBuilder.create().texOffs(UV_HORN[0], UV_HORN[1])
                    .addBox(-head * 0.0625F, -head * 0.70F, 0.0F,
                        head * 0.125F, head * 0.70F, head * 0.25F),
                PartPose.offsetAndRotation(side * half * 0.75F, -head * 0.40F,
                    -head * 0.75F, -0.6F, 0.0F, side * 0.35F));
        }

        // Frills: flat plates off the cheeks, splayed wider as they run back.
        // The one part of the dragon's head that is neither muzzle nor jaw, and
        // the part that does most of the work - a bare braincase reads as a fish
        // skull however well proportioned it is. Shorter than the head is wide,
        // so they frame the skull rather than squaring it off again.
        for (int side = -1; side <= 1; side += 2) {
            skull.addOrReplaceChild("frill" + (side < 0 ? "_l" : "_r"),
                CubeListBuilder.create().texOffs(UV_FRILL[0], UV_FRILL[1])
                    .addBox(-head * 0.0625F, -head * 0.40F, 0.0F,
                        head * 0.125F, head * 0.80F, head * 0.75F),
                PartPose.offsetAndRotation(side * half, -head * 0.0625F,
                    -head * CRANIUM_LONG, 0.0F, side * -0.5F, 0.0F));
        }

        // Sockets, inset into the sides of the braincase so the dark shows as a
        // hole rather than as a patch stuck on the surface. They stand a little
        // proud of the face of the skull, so nothing is coplanar to z-fight.
        for (int side = -1; side <= 1; side += 2) {
            skull.addOrReplaceChild("socket" + (side < 0 ? "_l" : "_r"),
                CubeListBuilder.create().texOffs(UV_DARK[0], UV_DARK[1])
                    .addBox(-bone / 2.0F, -bone / 2.0F, -bone / 2.0F,
                        bone, bone, bone / 2.0F),
                PartPose.offset(side * (half - bone * 0.35F),
                    -head * 0.14F, -head * 0.8F));
        }

        // Shut against the underside of the muzzle, not a unit below it: the
        // jaw's top edge has to be exactly that line or the mouth reads as
        // hanging open even when it is closed. Hinged at the front of the
        // braincase, so it swings the length of the muzzle and no more, and cut
        // in two lengths to follow the muzzle in as it narrows - a wide jaw under
        // a narrow nose gives the head its squareness straight back.
        PartDefinition jaw = skull.addOrReplaceChild("jaw",
            CubeListBuilder.create().texOffs(UV_JAW[0], UV_JAW[1])
                .addBox(-head * MUZZLE_WIDE / 2.0F, 0.0F, -head * MUZZLE_LONG,
                    head * MUZZLE_WIDE, head * JAW_TALL, head * MUZZLE_LONG),
            PartPose.offset(0.0F, floor, -head * CRANIUM_LONG));

        jaw.addOrReplaceChild("jaw_nose",
            CubeListBuilder.create().texOffs(UV_JAW_NOSE[0], UV_JAW_NOSE[1])
                .addBox(-head * NOSE_WIDE / 2.0F, 0.0F,
                    -head * (MUZZLE_LONG + NOSE_LONG),
                    head * NOSE_WIDE, head * JAW_TALL * 0.8F,
                    head * NOSE_LONG),
            PartPose.ZERO);

        teeth(skull, jaw, head, floor);
    }

    /**
     * Two rows of them, upper and lower, longest at the front.
     *
     * <p>The taper is not only dentition. The jaw hinges at the back of the
     * muzzle, so the gap between the two rows is widest at the nose and closes
     * to nothing at the hinge; teeth of one length would stand in each other at
     * the back of a mouth that is shut there.
     *
     * <p>The rows run in as they run forward, following the muzzle from its own
     * width at the hinge to the nose's at the tip. That convergence is most of
     * what a sleek head looks like from above, and it comes free: the rim a
     * tooth sits on is worked out from where along the muzzle it is.
     *
     * <p>The lower row hangs off the jaw rather than off the skull, so that it
     * swings with it, and it is set half a tooth further back so the two rows
     * interleave instead of meeting point to point.
     */
    private static void teeth(PartDefinition skull, PartDefinition jaw,
                              float head, float floor) {
        float wide = head * TOOTH_WIDE;
        float muzzle = head * (MUZZLE_LONG + NOSE_LONG);
        float pitch = muzzle / TEETH_PER_JAW;

        // How far inside the bone a tooth is rooted, so that no face of one is
        // coplanar with the jaw it grows out of.
        float root = wide * 0.3F;

        for (int i = 0; i < TEETH_PER_JAW; i++) {
            float front = 1.0F - (i + 0.5F) / TEETH_PER_JAW;
            float len = head * TOOTH_LONG * (0.4F + 0.6F * front);

            // Measured back from the tip of the nose, so the front tooth is at
            // the point of the head whatever the muzzle is scaled to.
            float z = -head * HEAD_REACH + pitch * i;

            // The rim at this point along the muzzle, narrowing towards the nose
            // with the boxes it follows.
            float rim = head * (NOSE_WIDE + (MUZZLE_WIDE - NOSE_WIDE)
                * (1.0F - front));
            float x = (rim - wide) / 2.0F;

            for (int side = -1; side <= 1; side += 2) {
                String name = (side < 0 ? "l" : "r") + i;

                skull.addOrReplaceChild("upper_tooth_" + name,
                    CubeListBuilder.create().texOffs(UV_TOOTH[0], UV_TOOTH[1])
                        .addBox(side * x - wide / 2.0F, floor - root, z,
                            wide, len, wide),
                    PartPose.ZERO);

                // In the jaw's own space: its pivot is at the back of the muzzle
                // and its top face - which these grow out of - is y zero there.
                jaw.addOrReplaceChild("lower_tooth_" + name,
                    CubeListBuilder.create().texOffs(UV_TOOTH[0], UV_TOOTH[1])
                        .addBox(side * x - wide / 2.0F, root - len,
                            z + head * CRANIUM_LONG + pitch / 2.0F,
                            wide, len, wide),
                    PartPose.ZERO);
            }
        }
    }

    /**
     * A pair of bone fins under the cage, or none if the shape asks for none.
     *
     * <p>Three bars a side rather than a plate, for the same reason the ribs are
     * bars: a skeleton is a thing you can see through, and a solid fin on a bare
     * ribcage reads as the one piece of the animal that still has flesh on it.
     * They fan from a common root, so the three of them read as the bones of one
     * fin rather than as three spines that happen to be next to each other.
     *
     * <p>Hung off a rib rather than off the spine, at the point on that rib's own
     * arc that {@link #FIN_SWEEP} picks out, so a fin sits where the body is
     * actually widest below the waterline and moves with the rib it belongs to.
     */
    private static void fins(PartDefinition body, Shape shape, float g,
                             float rail) {
        float length = g * shape.fin();
        if (length <= 0.0F) {
            return;
        }

        int index = Math.max(0, Math.min(shape.ribs() - 1,
            Math.round((shape.ribs() - 1) * FIN_ALONG)));
        float taper = taperOf(index, shape.ribs());

        // The same ellipse the ribs walk, stopped short of the end of it.
        float t = RIB_SWEEP * DEG * FIN_SWEEP;
        float rootX = g * taper / 2.0F * Mth.sin(t);
        float rootY = CAGE_DEPTH * g * taper
            * (1.0F - Mth.cos(t)) / (1.0F - Mth.cos(RIB_SWEEP * DEG));

        for (int side = -1; side <= 1; side += 2) {
            PartDefinition fin = body.addOrReplaceChild(
                "fin" + (side < 0 ? "_l" : "_r"),
                CubeListBuilder.create(),
                PartPose.offset(side * rootX, rootY,
                    shape.spacing() * (index + 1)));

            for (int i = 0; i < FIN_BARS; i++) {
                // The bars are built running down their own +y, as the ribs are;
                // the tilt turns that axis outward and the rake turns it aft.
                float fan = (i - (FIN_BARS - 1) / 2.0F) * FIN_SPREAD;
                fin.addOrReplaceChild("bar" + i,
                    CubeListBuilder.create().texOffs(UV_FIN[0], UV_FIN[1])
                        .addBox(-rail / 2.0F, 0.0F, -rail / 2.0F,
                            rail, length, rail),
                    PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F,
                        FIN_RAKE + fan, 0.0F, -side * FIN_TILT));
            }
        }
    }

    /** The half sine the taper is shaped like, before it is fitted. */
    private static float swell(int i, int ribs) {
        // Sampled at the rib's own midpoint rather than at the ends of the
        // range, so the first and last rib sit inside the curve rather than at
        // the very bottom of it.
        return Mth.sin((float) Math.PI * (i + 0.5F) / ribs);
    }

    /**
     * How much of full girth the rib at {@code i} of {@code ribs} gets: small,
     * then big, then small again, down the length of the cage.
     *
     * <p>The half sine is stretched onto the range the animal actually wants -
     * widest rib at full girth, narrowest at {@link #RIB_TAPER_RATIO} of it -
     * rather than being offset by a constant. The difference matters because
     * the fish has four ribs and the whale eight: a sine sampled four times
     * never gets as near its own ends as one sampled eight times, so a fixed
     * offset gives the two animals different amounts of taper, and the ratio
     * the constant names is then true of neither.
     */
    private static float taperOf(int i, int ribs) {
        if (ribs <= 1) {
            return 1.0F;
        }
        float narrowest = swell(0, ribs);
        float widest = swell((ribs - 1) / 2, ribs);
        float scale = (1.0F - RIB_TAPER_RATIO) / (widest - narrowest);
        return 1.0F - scale * (widest - swell(i, ribs));
    }

    /**
     * One curved, open-bottomed rib per vertebra, plus its neural spine.
     *
     * <p>Each side walks an ellipse: x is half the rib's width times sin t, y is
     * {@code b} times one minus cos t, with {@code b} chosen so the last point
     * lands at the bottom of that rib. Every segment is a straight bar from one
     * point on that curve to the next, rotated to lie along the chord - the
     * standard way to draw a curve out of boxes.
     *
     * <p>Both of those are per rib, not per animal: {@link #taperOf} scales the
     * width and the depth together, so a small rib is the same arc as a big one
     * rather than a squashed one, and the cage keeps its shape as it narrows.
     */
    private static void ribs(PartDefinition body, Shape shape, float g,
                             float bone, float rail) {
        float sweep = RIB_SWEEP * DEG;
        float drop = 1.0F - Mth.cos(sweep);

        for (int i = 0; i < shape.ribs(); i++) {
            float z = shape.spacing() * (i + 1);
            float taper = taperOf(i, shape.ribs());
            float half = g * taper / 2.0F;
            float b = CAGE_DEPTH * g * taper / drop;
            PartDefinition rib = body.addOrReplaceChild("rib" + i,
                CubeListBuilder.create(), PartPose.offset(0.0F, 0.0F, z));

            for (int side = -1; side <= 1; side += 2) {
                float px = 0.0F;
                float py = 0.0F;
                for (int s = 0; s < RIB_SEGMENTS; s++) {
                    float t = sweep * (s + 1) / RIB_SEGMENTS;
                    float nx = side * half * Mth.sin(t);
                    float ny = b * (1.0F - Mth.cos(t));
                    float dx = nx - px;
                    float dy = ny - py;
                    float len = Mth.sqrt(dx * dx + dy * dy);

                    // The bar is built running down its own +y; this turns that
                    // axis onto the chord.
                    float zRot = (float) Math.atan2(-dx, dy);

                    rib.addOrReplaceChild((side < 0 ? "l" : "r") + s,
                        CubeListBuilder.create().texOffs(UV_RIB[0], UV_RIB[1])
                            .addBox(-rail / 2.0F, 0.0F, -rail / 2.0F,
                                rail, len, rail),
                        PartPose.offsetAndRotation(px, py, 0.0F,
                            0.0F, 0.0F, zRot));

                    px = nx;
                    py = ny;
                }
            }

            // A neural spine over each vertebra, which is the detail that says
            // "fish skeleton" from a distance more than the ribs do. Tapered
            // with its own rib: the row of them is the animal's back, and a row
            // of equal ones over a cage that swells would contradict it.
            float neural = g * 0.12F * taper;
            rib.addOrReplaceChild("neural",
                CubeListBuilder.create().texOffs(UV_NEURAL[0], UV_NEURAL[1])
                    .addBox(-rail / 2.0F, -bone / 2.0F - neural, -rail / 2.0F,
                        rail, neural, rail),
                PartPose.ZERO);
        }
    }

    @Override
    public void setupAnim(BoneSwimmerRenderState state) {
        super.setupAnim(state);

        // state.yRot is already relative to the body - never subtract bodyRot.
        this.body.xRot = state.xRot * DEG * 0.5F;
        this.body.yRot = state.yRot * DEG * 0.3F;

        // A wide, slow sweep. Nothing here has muscle: the stroke wants to
        // look like something being pushed through the water rather than
        // something swimming through it.
        float phase = state.ageInTicks * SWIM_SPEED;
        this.tail.yRot = Mth.sin(phase) * 0.35F;
        this.fluke.yRot = Mth.sin(phase - 0.6F) * 0.5F;

        // The jaw hangs. It opens a little as the tail comes round, which is
        // enough to say the thing is moving rather than being towed.
        this.jaw.xRot = 0.20F + Mth.sin(phase * 0.5F) * 0.10F;
    }
}
