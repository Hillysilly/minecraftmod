# Skeleton fish, shark and whale

[agentinstructions](../README.md) / [mobs](README.md) / skeletons

One bone model at three sizes: ribs you can see through, a real skull, and the sums behind the sizes.

Previews: [three-quarter](images/bones_threequarter.png), [side](images/bones_side.png). They are
drawn by `images/bone_preview.py`, whose import and output paths still point at the old computer.

## Ribcage and skull

The skeleton fish, shark and whale now have a ribcage you can see through and
a long-snouted skull. They are still one model class and one texture painter
at three sizes; nothing about that changed.

### What was wrong

Two things, and neither was really a texture problem.

**The ribs were solid.** Each rib was a single box the full width and height
of the body - `addBox(-half, -half, -bone/2, g, g, bone)` - so the "cage" was
a stack of filled discs. The code comment called it "one flat hoop"; it had
never been a hoop. Opaque from every angle, and nothing about it read as
bones.

**The skull was a box.** A plain `g x g x 0.85g` cuboid with a thin slab for a
jaw: no snout, no sockets, no crown.

The texture was a uniform groove grid painted across the whole sheet with no
reference to where any cube actually lands on it, so there was no face
anywhere either. That part was a texture problem, but painting a face would
not have fixed it - see below.

### What it is now

**A rib is four thin bars**, closed all the way round: two uprights, a crown
and a belly. Two decisions inside that are worth keeping:

- The bars are `rail = bone * 0.55` thick, not `bone`. At full thickness the
  ribs were about half the pitch, and a 50% picket fence is opaque from
  anywhere except dead abeam - the first render of the rebuilt cage still
  looked like a solid wedge. At just over a quarter of the pitch there is
  more gap than bone from every angle.
- The ring closes at the top with its own bar rather than leaving the top to
  the spine. The spine is `bone` wide and the cage is `g`, so the ring stayed
  open either side of it and the ribs read as a comb.

**The skull** is a braincase, a muzzle, two swept-back horns, a hinged jaw and
a pair of eye sockets, which is roughly the dragon-skull arrangement the
request asked for.

**The sockets are geometry, not paint.** This is the interesting one. A hole
in a skull wants to be painted on the braincase's side face, but where that
face lands on the sheet is a function of `girth`, and girth is the whole
difference between the fish, the shark and the whale - a socket drawn for the
whale lands on the shark's jaw. So the model insets a small cube into each
side of the skull and points it at a patch of the sheet that is solid dark
(`BONE_SOCKET_PATCH`, (50,41)-(64,55) in `emit.py`, `UV_DARK` in the model).
A uniformly dark patch is dark at every size. The cube stands about a quarter
of a unit proud of the skull's face so there is nothing coplanar to z-fight.

### Measured

- The UV table is checked arithmetically against the whale, which is the size
  that has to fit: every box's unwrap (`2*d + 2*w` by `d + h`) lands inside
  64x64, no two overlap, nothing but the sockets strays into the dark patch,
  and the socket lands inside it at all three girths. This caught two real
  faults - a first layout where the whale's braincase ran to y=38.1 under a
  jaw placed at y=38, and a later one where the enlarged snout ended 0.04
  pixels short of the rib bars.
- Generated sheets: the patch is uniform at all three sizes, summed RGB 52-71
  against a bone minimum of 267. The sockets will read as holes.
- A dev client loads the whole mod with 0 missing textures or models and no
  exception from baking the three layer definitions. (A dedicated server
  cannot check this: it loads no client assets. That is how two broken
  textures shipped earlier.)
- Model extents against the hitboxes: fish 1.4 blocks long against 0.9,
  shark 2.25 against 1.6, whale 3.2 against 3.0. The two small ones overhang
  their boxes, which is ordinary for a Minecraft mob.

### Not verified

**Nobody has looked at one in the game.** The shape was checked by rebuilding
the same arithmetic in a Python rasteriser and drawing it
(`images/bones_threequarter.png`, `images/bones_side.png`; the rasteriser is
`images/bone_preview.py`), which is what caught the comb and the picket fence. That proves the boxes are where the arithmetic puts
them; it does not prove Minecraft agrees, and it says nothing about how the
groove texture sits on bars this thin, or whether a cage this open reads at
the render distance of the deep.

Two things were deliberately left alone: the fluke is still a single flat
slab, and the swim animation is unchanged apart from the jaw, which used to
rest at 0.35 radians - a permanent gape - and now rests at 0.20.

## Resized, with curved ribs

The shark and the whale are now 4.00 x 1.50 x 1.52 and 7.00 x 3.00 x 3.04
blocks. The ribs curve, and the cage hangs open along the bottom instead of
closing into a rectangle. The fish is untouched in size.

### The ribs

Each side of a rib is four short bars walking an ellipse - out from the spine,
round the widest point at mid-height, then back inward as it drops - each bar
rotated to lie along its chord. That is the ordinary way to draw a curve out of
boxes, and four segments is enough to read as one.

They stop at 160 degrees rather than meeting underneath. The tips finish about
a third of the width apart - 16 units on the whale, almost exactly a block -
which is open without looking snapped off.

The crown bar from the previous pass is gone and not replaced: both sides of
the arc start at x = 0, on the spine itself, so the ring closes at the top for
free. The bar had only ever existed because the old straight uprights started
at the full half-width and left a gap either side of the spine.

### The sizes

Three things had to change together, and each one was forced by the last.

**`head` became its own field.** The skull used to be a girth-sized cube. That
was fine when the whale was six units thick; at forty-eight it would have been
a five-block skull on a seven-block animal. Head is now 0.45 of girth, set per
mob.

**Bone thickness stopped being girth/4.** At girth 48 that is a bone twelve
units thick - three quarters of a block - and the ribs would have been thicker
than the gaps between them. It is 0.09 of girth now, with rib bars at 0.42 of
that, which holds the bars near a third of the pitch at every size.

**The sheet went from 64x64 to 256x256.** Not a preference: UV texels equal
model units one for one, so a cube unwraps to `2*depth + 2*width` by
`depth + height` in *model units*. The spine of the whale alone needs 99 by 49
of them. There is no way to make a seven-block animal and keep a 64x64 sheet
without stretching the texture over it.

The hitboxes moved with the models - shark `sized(1.5, 1.5)`, whale
`sized(3.0, 3.0)`.

### Measured

- Solved arithmetically rather than eyeballed: length is
  `1.85*head + 1.6*spine` and height is `0.97*girth + bone/2`, so the shapes
  were derived from the sizes asked for rather than tuned toward them. They
  come out at 4.00 x 1.50 x 1.52 and 7.00 x 3.00 x 3.04 blocks.
- The UV table is checked against the whale: every box unwrap inside 256x256,
  no two overlapping, nothing but the sockets in the dark patch, and the
  socket inside it at all three girths. This caught a collision after the
  skull shrank - the longer spine grew to 99 texels wide and ran into where
  the snout had been sitting.
- Generated sheets: 256x256, patch uniform, summed RGB 52-71 against a bone
  minimum of 266.
- Rib bar against pitch: 30% on the fish, 27% on the shark, 34% on the whale.

### Not verified

Still nobody has seen one in the game. The renders
(`images/bones_threequarter.png`, `images/bones_side.png`) are what caught the
two faults this pass - a skull that read as a solid box bolted to an open cage,
and a fluke 36 units tall on a 48-unit-tall animal - but they are a preview of
the arithmetic, not of Minecraft.

One thing knowingly left: a hitbox is square in plan, so a seven-block whale in
a 3x3 box has most of its length hanging outside anything you can hit. Widening
the box to cover the length would make it 7x7 in plan, which is worse - it
would collide with terrain constantly. Worth revisiting only if the whale turns
out to be hard to fight.
