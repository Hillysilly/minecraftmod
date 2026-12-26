# Drawing the three weapons

[agentinstructions](../../README.md) / [weapons](../README.md) / [weapon-classes](README.md) / sprites

How the painted sprites got to where they are, draft by draft, and what each failure taught.

## First drafts

**Three sprites, and none of the first drafts survived being looked at.** The
scythe's blade came straight off the top of the snath and was a hoe; given a
curve it was still one pixel wide and read as a walking cane, because a blade
the same width as its own handle is one bent rod and not two objects. The
boomerang's arms met at a right angle and read as a checkmark, then as a filled
triangle once they were thickened. The dagger was close on the first
try and only wanted a longer blade, which is the exception that says what the
rule is measuring: length is the only thing that says "dagger" at sixteen
pixels, and it was the one shape whose single distinguishing feature was in the
first draft.

## Drawn again from references

**Two of the three were then drawn again from reference sprites, and both were
worse than they looked.** The corrected drafts had each survived being rendered
and looked at on their own; what they had never been is compared against
something drawn by somebody who had done it before. `references/` now holds
the two, and neither correction was a matter of taste.

The scythe's blade was arcing *back over the snath* and down towards the grip.
That is a shape — it is a breaking wave. A real blade leaves the top of the
snath going away from the hand and hooks down on the far side, so all of it is
out where the swing is and its concave face is the one towards the handle,
which is where a cutting edge belongs. It was also swept at nearly three
pixels of radius, and a blade as thick as the fist holding it is a club. It is
1.5 falling to a point now, the same weight of line vanilla gives an axe head.

## The scythe's blade: `_sweep` against `_blade`

**And then the tail was still wrong, which took playing it to see.** The
correction was drawn with `_sweep`, in three pieces, with the tail's centre
line pinned to x 13.5 so it covered exactly two columns all the way down - a
real fix for a real problem, a swept disc on a drifting centre steps its edge
in and out by a pixel the whole way. What none of that addressed is that **two
columns is the width of the snath.** Nine rows of dead-straight two-pixel bar
hanging off a small hook is a bent pipe, and in the hand it is a droopy one.

Which is the first draft's fault exactly - *"a blade the same width as its own
handle is one bent rod and not two objects"* - fixed once in the curve and then
walked straight back into in the taper. The lesson it actually teaches is about
the tool: **`_sweep` cannot draw a blade at all.** It narrows evenly along its
length and puts the same width either side of its spine, so what it produces is
a tapering rod. That is right for a claw's finger and wrong for anything with
an edge, and no amount of tuning the numbers gets there.

So `shapes.py` gained a second primitive. `_blade` fills the region **between
two arcs** about one centre - a back at a fixed radius and a cutting edge that
starts closer in and closes on the back as the angle runs out. That is what a
blade is, so the width is a consequence of the shape rather than a number
dialled in, and the heel comes out three or four pixels deep against the
snath's two. The difference between them is what makes it two objects rather
than one bent one. A `taper` above 2 keeps the width most of the way and then
comes to a point, which is what makes it read as heavy at the heel.

Twelve of them were rendered and looked at, and **this time flat and turned 45
degrees** into the pose `minecraft:item/handheld` actually holds it in. The
second attempt would have been caught by that view and was not, because it was
only ever checked square-on. Three intermediate drafts are worth naming for
what they got wrong: growing the blade's thickness inward from the arc filled
the hollow and made a solid wedge; a long thin arc of even width was a rainbow;
and starting the arc well past vertical let the heel's own thickness reach back
over the snath, which reads as an axe.

## The boomerang's arc and binding

The boomerang was two tapering arms meeting at an elbow, and every fix for
that had been a fix for the *corner*. The reference does not have a corner: it
is one circular arc, radius 6.6 carrying 161 degrees, which is deeper than
anything guessing had produced and cannot break at a join because there is no
join. **What actually told it from a talon was not the curve.** Rendering it
with and without proved that — an even crescent of one colour has nothing in
it to fix the eye and reads as a claw at any curvature. What the reference does
is bind the bend: a band of a second material, a tenth of the length either
side of the crown, with a line across it every other pixel so it is cord and
not a knot of wood. That reverses the argument these docs used to make, that a
boomerang is one piece of material and a handle would be a lie. True of the
object, wrong about the sprite.

**It is the one shape here that does not lie on the tool diagonal.** An arc
that deep has an extreme on every side of itself, so turned the full 45 degrees
those extremes land on the sprite's own axes and the crescent reads as a corner
bracket. Five leans were rendered and 25 degrees is what is left: as far as it
goes before the top arm flattens onto the top edge, and far enough not to sit
in a hotbar looking like a bracket. The diagonal rule is there because a tool
drawn the other way round becomes the player's forearm, and a shape symmetric
about its own axis cannot be the wrong way round.

## The grips

**The grips were all three a shade light, and that one was measurable.** The
reference's snath is dark, and the rim light had been running these bright for
the same reason it ran the trident's handle dark (see [tridents](../tridents.md)): nearly every pixel of
a two-wide stroke has open air above it, so it lands near the top of the ramp.
Vanilla's own sword handle — the art this grip's palette is taken from — averages
0.43 of that ramp; the painted ones came out at 0.48 to 0.54. So `paint` now
drops a grip pixel by the difference, and only a grip pixel: the metal has no
vanilla version to disagree with. It is one number for all three, which is why
the dagger changed too although nothing was wrong with its shape.

**And half the ores had the wrong wood entirely, which the tone fix uncovered
rather than caused.** `_handle_palette` read its three colours once, off an
iron sword, and cached them for the whole run. Five of vanilla's six tool
templates do share that olive brown — but **netherite does not**: Mojang
redrew the grip for it in a dark maroon. Seven of the fourteen ores are
netherite-templated, so each of those had an olive scythe, dagger and
boomerang hanging beside five maroon-handled tools, which is the exact mismatch
that method exists to prevent. The fix is to cache per template instead of
once, and the split is worth stating because it is not obvious: the *mask*
still comes from the three materials whose handles are byte-identical, because
comparing them is how a handle is found at all, and only the *colours* come
from the template the ore's other five tools are actually drawn from.

It was invisible at the size these were being checked at. Rendered one sprite
at a time against a plain background the grip looks like wood either way; it
only announces itself in a row of one ore's whole tool set, which is the size
the question "does this sit beside the sword" is actually asked at.
