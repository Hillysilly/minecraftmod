# Bugs fixed: mobs

[agentinstructions](../README.md) / [mobs](README.md) / bugs-fixed

Models, hitboxes, animation and sounds: how each fault showed and what caused it.

## Tortoise took damage from anywhere

**Showed as:** the shell blocked nothing

**Cause and fix:** the belly box ran from the feet up *and* inflated outward, so anyone standing on the ground within 3.25 blocks was "underneath". Slack had to be an **inset**

## Mobs swam sideways

**Showed as:** dragons and eels rotated wrongly when attacking

**Cause and fix:** `state.yRot` is **already** head-relative-to-body; subtracting `bodyRot` again applied an absolute yaw twice. Four of five models had it

## Dragon's head assembly

**Showed as:** head looked wrong

**Cause and fix:** jaw floated a pixel below the snout; horns grew out of the neck join; frills half buried in the shoulders; head rode the body's top edge

## Eel's jaw floated ahead of its face

**Showed as:** caught before shipping

**Cause and fix:** same mistake as the dragon's, hung off the head's front face instead of under it

## Water balls stalled underwater

**Showed as:** attack barely existed

**Cause and fix:** `applyInertia()` is private and hardcodes 0.8 drag in water. Fixed by restoring launch speed each tick while submerged

## UV overflow

**Showed as:** garbled texture, no error

**Cause and fix:** a box unwraps to `2 × (depth + width)`; the merfolk's fluke and the typhoon's widest band both ran past the sheet

## Dragon head had no hitbox

**Showed as:** front of the animal could not be hit

**Cause and fix:** the head hung 1.56 blocks in front of a box only 0.8 wide. Box widened to 2.2 and the model set back inside it

## Tortoise hit from too far, in every direction

**Showed as:** felt unfair

**Cause and fix:** melee range is the mob's *own* bounding box inflated by the reach, so a 5-wide animal reached 3.3 blocks all round. Now a head-sized box out front: 2.78 blocks, forward only

## Tortoise too hard to damage

**Showed as:** had to stand almost exactly under it

**Cause and fix:** the box rule allowed only 1.5 blocks from centre. Replaced with a 35-degree cone off the plastron: 2.67 blocks, i.e. anywhere under the shell

## Water ball launched people

**Showed as:** every hit became a long fall

**Cause and fix:** `PUSH` 1.15 / `LIFT` 0.45 were about double what the fight wanted. Now 0.55 / 0.18 - see [the typhoon spirit's dials](typhoon-spirit.md)

## Shark UV overflow

**Showed as:** caught before shipping

**Cause and fix:** pectorals and caudal fin both ran off a 64x64 sheet; each part now has its own row on a 64x96 one

## Animation flags read a server-only target

**Showed as:** three mobs never played an animation they had code for

**Cause and fix:** `getTarget()` is not replicated; a renderer asking a *client* entity always hears "none". Sea dragon jaw, shark frenzy and crab claws were all dead. Now synched — see [what the client may know](../engineering/client-and-server.md)

## Anglerfish lure raked backwards

**Showed as:** caught before shipping

**Cause and fix:** rotating a part that points up (-Y) by a *negative* xRot swings it towards +Z, which is behind the fish. The bulb has to hang in front of the mouth, so the sign flips

## Anglerfish was a black rectangle

**Showed as:** no visible form at all, a face floating on a void

**Cause and fix:** the hide's brightness never left 0.15-0.45, the bottom half of the ramp. On the darkest palette in the mod that is shadow to base and nothing else. **A ramp is only useful if the texture actually uses it**, and nothing in the code says whether it does

## Shark sounded like a dolphin

**Showed as:** chirping, in an ambush predator

**Cause and fix:** it borrowed `DOLPHIN_*`. Now silent when idle - a shark announces itself not at all, which suits the animal - and the guardian's for hurt and death

## Shark looked wrong

**Showed as:** fins nearly as large as the fish

**Cause and fix:** proportion, not art: an 8x9 near-square body carrying an 8-tall dorsal, a 16-tall fluke and 9-long pectorals a side, a 21-block span on a body six wide. Now 6x9 with a 6-tall dorsal, an 11-tall fluke and 6-long pectorals raked back

## Hermit crab shell pose unreadable to the checker

**Showed as:** caught before shipping

**Cause and fix:** the pose used a named constant, and `modelview.py` only parses numeric literals — it silently reported the shell at the origin. Poses now carry literals with the constant named in a comment
