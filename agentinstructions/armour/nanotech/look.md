# How the suit is drawn

[agentinstructions](../../README.md) / [armour](../README.md) / [nanotech](README.md) / look

The second skin, the flood fill that covers the body, and the thrusters.

## The flood fill: a second skin

`textures/entity/nanotech_suit.png` is a
64×64 player skin in the standard wide-arm layout, and `client/NanotechShell`
draws it exactly as vanilla draws a skin. There is one tile per pixel, 1,632 on
the base layer, on the player's own boxes. The overlay layer adds a tile for
each opaque pixel, half a pixel out on the head and a quarter elsewhere. Fully
deployed, the suit is simply the wearer's skin swapped for that file, so any
Iron Man skin can be dropped in.

Because the base tiles lie exactly on the real skin, they use a depth-biased
render type (`entityCutoutZOffset`) so the two don't flicker through each
other. The wearer's own overlay layer (hat, jacket, sleeves, trousers) would
sit a quarter pixel over the suit, so `RenderAvatarEvent.Pre` turns each part
of it off once the fill reaches that part. The chest always counts as reached,
for the reactor. In first person, once the fill reaches the arm,
`RenderArmEvent` redraws vanilla's arm without its sleeve, puts the suit's arm
over it and cancels vanilla's own draw.

Dijkstra runs over the base tiles that touch (centres within 1.5 px, diagonals
included) in the rest pose, starting from the four reactor pixels. Each overlay
tile takes the distance of the base tile beneath it. That shortest distance
across the surface is the order the suit fills in. A front sweeps outward at a
steady rate, and every tile it passes grows in from a speck, lifted off the
body and glowing pale cyan at full light, then settles and cools to its own
colour. Distances reach about 22 px: chest first, then arms and head, legs
last.

*History:* the first version was an armour-style shell inflated a pixel all
round, with 10 tiles stretched over 8 skin pixels. The user asked for the skin
to read exactly like a vanilla skin. The shipped
texture is a Mark 85-style suit painted by
`python_scripts/paint_nanotech_suit.py`, a standalone script that is not
part of the generator. Its `--preview` flag writes a front/back view. Tiles over
an opaque pixel of `nanotech_suit_glow.png` (eyes, reactor, palm repulsors,
boot jets) are drawn at full light. The arms are always drawn wide, as the
layout is, which covers a slim wearer's own arms. A transparent base pixel
leaves a hole in the suit. The texture is read
once, when the suit is first drawn, so a swapped file needs a restart, not
F3+T. Iron Man mods online (threetag's IronMan, Forged Reactor, Iron Man Neo)
are all-rights-reserved or unlicensed, so none of their art was copied. The
tiles are coloured quads over a white texture, drawn by
`submitCustomGeometry` through a layer on the player and mannequin
renderers, plus `RenderArmEvent` for the arm in first person, which vanilla
draws without layers.

Because the distances are measured in the rest pose, the fill follows the body
as it is built rather than as it is posed: a raised arm still fills from the
chest outward. Some of the first tiles to fill are hidden ones, such as the inside of
the arm, where it meets the side of the body, and the underside of the head,
and that is how the front gets across the armpit and up the neck.

## Thrusters (2026-10-02)

While a suit wearer flies, flames (and now and
then smoke) jet downward from both palms and both boot soles. Every client
spawns them for every player it can see, so nothing is sent.

- **Who counts as flying.** A client only knows its own player's abilities, so
  another wearer counts as flying when airborne, not in water and not riding.
  That also lights the jets on a fall.
- **Where the jets sit.** The palms are 0.375 blocks out and 0.75 up; the
  soles are 0.12 out at the feet. Both are turned by the body's yaw and scaled
  with the player.
- **Trails.** Each flame is placed somewhere along the tick's movement, so fast
  flight leaves a continuous trail rather than a dotted one.
- **Not followed:** walking arm swing and other poses. The jets assume
  creative flight's upright, arms-down stance.

## Bug: nothing drawn in third person

**The first version drew nothing in third person.** The layer read
`state.chestEquipment`, but vanilla fills that field only through
`HumanoidArmorLayer.shouldRender`, which requires an equippable *asset*. The
suit has none on purpose, so vanilla draws nothing over it, and the field was
therefore always empty. First person worked because it reads the player's own
slot. The layer now asks the entity (`AvatarRenderState.id` → level) for its
chest item. Any future armour piece without a vanilla asset will hit the same
trap.


Agent instructions:

Update the lasers so they aren't just beacon beams, make a gradient with solid beam in the center and a flare as you go out