# The Ruyi Jingu Bang

[agentinstructions](../README.md) / [weapons](README.md) / jingu-bang

A staff that grows from 1 to 12 blocks, stands in the world as a pillar, and only lets the worthy take it.

## Length, damage, reach

The Monkey King's staff, which Journey to the West has him take from the Dragon
King's undersea palace, where it had been the pillar that settled the seas. It
fits this mod better than it has any right to.

Its **length** is a whole number of blocks the player changes in the hand — one
to twelve, right click to grow and sneak to shrink — and its three numbers all
follow from it: damage and reach proportional to it, speed inverse. It comes
out of the ground at twelve and rests at four if put back to its default.

| length | damage | reach | speed | dps | |
| --- | --- | --- | --- | --- | --- |
| 1 | 4.0 | 1 | 2.50 | 10.0 | the clamp bites |
| 3 | 12.0 | 3 | **1.60** | 19.2 | a sword's swing rate |
| 4 | 16.0 | 4 | 1.20 | 19.2 | its resting length |
| 8 | 32.0 | 8 | 0.60 | 19.2 | |
| 12 | 48.0 | 12 | 0.40 | 19.2 | |

The damage is set from one calibration point: at 1.6 attacks a second - a
diamond sword's rate, which the staff reaches at length 3 - it hits for 12. A
diamond sword is 7 at that speed and a netherite one 8.

**Damage per second comes out flat, which is deliberate but worth saying out
loud.** Growing it is a *trade*, not an upgrade: long reaches what you cannot
otherwise touch and lands heavier single blows, short kills a small thing before
it kills you. Only length 1 is genuinely weaker, because the speed clamp bites
there. If growing should instead *be* an upgrade, that is one number —
`damage_per_block` — and nothing else changes.

## The staff in the world

**It also stands in the world, at full height, and judges you.**
`"placed": true` gives the staff a block form, which is how it is meant to be
met - in Journey to the West it is not crafted, it is *pulled*. It stands
twelve blocks tall, its maximum, and that forced it to be a *column* of blocks:
a block model's elements are confined to -16..32, so nothing over three blocks
tall can be drawn as one block however it is shaped. The item model escapes
that by scaling its transform; a block in the world has no equivalent. Three
models - base, shaft, tip - and a `part` property picking between them. A
fourth, the whole staff squeezed into one block with both flourishes scaled to
42% so they do not pass through each other, is what the inventory shows.

Placement is all or nothing: the twelve blocks are checked before any are
placed, so the item does nothing rather than leaving a stump, and every segment
but the base needs the same block under it, so the rest falls when one goes.
The block uses bedrock's strength numbers, so mining it is impossible rather
than slow, and the only way it ever moves is left-clicking it: carry the new
**Worthiness** effect and the whole column comes out of the ground into your
hand at its longest; do not, and it throws you back and up, takes 10 health,
and says *"You are not worthy."* above the hotbar - `sendSystemMessage(.., true)`,
the overlay slot the build limit already talks in, because a chat line is the
wrong register for a refusal. Creative is let through untouched so it can be
built with, and there is no recipe and no loot table - not for the block and
not for the staff either. The staff cannot be crafted at all: the only one that
will ever exist is the one standing in the world, and the only way to hold it
is to be worthy of it. A recipe would undo the whole design, because a staff
you can make from nine gold blocks is a good weapon and a staff you have to
find and be judged by is the one from the story. Until something generates
that encounter, the placed block is creative-only.

Worthiness is a plain marker - no attributes, no ticking - and **nothing grants
it yet**. Deliberate rather than unfinished: whatever earns the right to pull
the staff belongs to the encounter that places it, and that encounter does not
exist.

## Two traps

Two traps, both cheap to hit again. **The block atlas stitches `textures/block`
and nothing else**, so a block model pointing at an `item/` texture renders as
the missing-texture chequer - the staff's sheet is written twice, once under
each prefix. And **static fields initialise in source order**: `PLACED` sits
above `ENTRIES` because `registerAll()` fills the first while building the
second, and below it the list is still null when the first placed weapon is
reached. That one took the mod down in its own constructor with an
`ExceptionInInitializerError` naming neither field.

## Enchantments

**Sword enchantments needed one tag, and the reason they were missing is a
direction.** The staff is in `minecraft:swords`, which pulls it through
`enchantable/melee_weapon` into `sharp_weapon` (Sharpness, Smite, Bane),
`fire_aspect`, `sweeping` and `durability`. The default weapon tags had put it
directly in `enchantable/weapon` instead - but Sharpness asks for
`#enchantable/sharp_weapon`, and `weapon` *contains* `sharp_weapon` rather than
the reverse. Membership runs inward, not outward, so being in the outer tag
granted nothing from the inner one and the staff was enchantable in name only.
The anchor keeps the defaults deliberately: they are the tags vanilla puts the
mace in, and the mace takes no Sharpness either.

## How the numbers are applied

**The attributes are rewritten onto the stack**, not computed when asked.
Attributes reach the game through the `ATTRIBUTE_MODIFIERS` component, which the
client already syncs and the tooltip already reads, so rewriting it once per
click means nothing else has to know the item is unusual. Computing on demand
would mean overriding several things and then keeping the tooltip in step by
hand.

`ENTITY_INTERACTION_RANGE` has a base of 3, so the modifier is `reach - 3`.
Writing the wanted reach straight in would have added three to all of it, and
the mistake would have read as a tuning problem rather than a bug.

## The model

**It is drawn in 3D, and the model changes with the length.**
`minecraft:component` is a registered *select* property, so the client picks
one of twelve models straight off the number already on the stack - no code, no
packets, nothing to keep in step. The geometry is the same in all twelve and
only the display scale differs, because a model's elements are confined to
-16..32 - three blocks - and a twelve-block staff does not fit in that however
it is drawn; scaling the transform is the only way to be longer than the box
the model lives in. The rod is built along x and turned 45 degrees about z so
it lies on the same diagonal a sword sprite does, which is what lets vanilla's
own handheld transforms hold it correctly.

The inventory deliberately does *not* grow: an outer select on
`minecraft:display_context` keeps the flat sprite and a constant scale for
`gui`, `ground` and `fixed`, since a twelve-block staff at three times size
would overflow a slot and the tooltip already gives the number. Only the hands
grow.

**None of that is verified in game.** Item model definitions are client assets,
so `runGameTestServer` never reads them - it can say the JSON parses and
nothing more. The geometry was projected and looked at and the scales checked
against the 4.0 transform clamp, but this is squarely in the gap that [headless tests cannot reach](../overview/testing-status.md).

## What it proved about the schema

It is also the first `weapondefs` entry to prove that schema generalises past
the anchor that shaped it, which was an open question until it shipped. What
it cost the schema is three keys — `scaling`, `placed` and a `texture.shape`
— and nothing the anchor already used had to change.
