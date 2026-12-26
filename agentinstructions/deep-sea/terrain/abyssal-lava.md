# Abyssal lava and Heatwave

[agentinstructions](../../README.md) / [deep-sea](../README.md) / terrain / abyssal-lava

Dark lava that never turns to obsidian, a burn that works under water, and two textures no server could check.

The lava pools at the bottom of the abyss are now **abyssal lava**: the same
shape and place, a much darker red, and it does not skin over to obsidian when
water touches it. Standing in it gives **Heatwave**, a burn that keeps burning
after you swim out.

## Where those pools came from - this is worth knowing

Nothing in this mod put them there. `NoiseBasedChunkGenerator` hard-codes it:

```java
FluidStatus lava = new FluidStatus(-54, Blocks.LAVA.defaultBlockState());
...
y < Math.min(-54, seaLevel) ? lava : sea
```

**Every chunk generator in the game fills open space below y=-54 with lava**,
whatever `default_fluid` says and whether or not aquifers are on. Ours says
water and has `aquifers_enabled: false`, and it makes no difference. The abyss
floor is y=-50 with about ten blocks of deviation, so every dip past -54 comes
out as a pool - and deep worm caves elsewhere in the dimension find lava for
the same reason.

There is no setting for it. Doing it properly means replacing the generator's
fluid picker, which is a mixin. Swapping the blocks afterwards is one pass over
eleven layers of a chunk and cannot break anything else, so that is what
`worldgen/AbyssalLavaFeature.java` does - at `RAW_GENERATION`, in **every**
biome in the dimension, with no biome filter, because a single missed block is
a pool that still turns to obsidian.

## Why it does not turn to obsidian

The conversion lives in `LiquidBlock` and is gated on
`this.fluid.is(FluidTags.LAVA)`, routed through Forge's
`FluidInteractionRegistry`. A fluid outside that tag with no interaction
registered for it is **never asked the question**.

> **Do not put `hillysillymod:abyssal_lava` in `#minecraft:lava`.** The whole
> behaviour hangs on its absence. Adding it for convenience somewhere - to get
> lava damage, or mob avoidance, or a bucket interaction - would skin over
> every pool in the abyss on the first block update.

What the tag would have bought is supplied directly instead: `pathType(LAVA)`
keeps mobs out of it, and the damage is the effect below.

## Heatwave, and why it is an effect

Being set alight is the obvious way to burn someone and it does not work here.
Water cancels fire ticks on the same tick they are set, and this dimension is
water from the bedrock to the ceiling - a lava golem was given burning feet
once and it was a visibly no-op move for exactly that reason.

An effect is the only thing that survives being submerged. So there are no
fire ticks anywhere in this: touching abyssal lava applies Heatwave for eight
seconds, refreshed while you stay in, and the effect does the damage -
**2.0 every 20 ticks, 2 damage a second**, regardless of what you are standing
in. Which makes it the better mechanic as well as the only workable one:
swimming out does not save you, it only stops it getting worse.

Two details carried over from `Electrocuted`, both of which are traps:

* The cadence is paced off the victim's `tickCount`, not the effect's
  remaining duration. Standing in the lava re-applies the effect every tick, so
  the duration never counts down and a `duration % interval` test would burn
  nobody until they climbed out.
* The interval floors at 11 ticks. A hit sets `invulnerableTime` to 20, and
  while that is above 10 a second hit of the same size is discarded, so
  anything faster would be a shorter interval that did strictly less damage.

Anything `fireImmune()` is skipped, by the block and by the effect both.

## What it looks like

Generated, not hand-drawn: `orekit` recolours vanilla's own `lava_still` and
`lava_flow` sheets through the same three-colour ramp every terrain block
uses, and copies the `.mcmeta` beside each verbatim so the animation timing is
untouched. Measured, vanilla against ours:

| | mean luminance | commonest colour |
|---|---|---|
| vanilla lava | 118 | `#d14f0c` |
| abyssal lava | 57 | `#5f1705` |

About half as bright, still plainly molten. The runtime tint is left white on
purpose - the sprites are already the right colour, and a tint multiplies, so
anything else would darken it twice.

## The bucket

`hillysillymod:abyssal_lava_bucket`, in the mod's creative tab, behaving as a
lava bucket does - one to a stack, leaving an empty bucket when poured.

The sprite is generated like everything else, but not the way an item normally
is. Running vanilla's `lava_bucket` through `recolor_all` would repaint the
iron as well, which reads as a *red bucket* rather than a bucket of something
red. So the fluid is masked off by hue - the bucket is drawn in neutral greys
and what is in it is not, so a pixel whose red leads its blue by 30 or more is
fluid. That picks 37 of the 146 opaque pixels, and it is the same set that
differs between vanilla's `bucket` and `lava_bucket`, which is the check that
says the threshold is right rather than merely plausible.

## Two broken textures, and why the server could not see them

Both of these shipped, and both were invisible to every check made at the
time, because **a dedicated server never loads a texture or a model**. It has
no atlas, no model bakery and no resource pack for assets at all. `runServer`
booting clean says nothing whatsoever about whether anything is drawable. The
only thing that can answer that is `runClient`, and the answer is in its log:
`MaterialBaker` warns `Missing textures in model ...` for every one it cannot
find, so the check is `grep -ci hillysillymod` over those warnings and expect
zero.

**Heatwave had no icon.** Every `MobEffect` needs
`textures/mob_effect/<name>.png`; the HUD and the inventory blit it directly
at 18x18. The generator draws the other two and simply had not been told about
the third. It now draws a three-armed shimmer - the same spiral as Worthiness
with half the turn - in abyssal lava's ember colours.

**Abyssal lava drew as the missing texture, and the reason is a 26.2 change
worth knowing about.** Fluid rendering now goes through
`FluidStateModelSet`, whose `bake` is:

```java
return Map.of(Fluids.WATER, waterModel, Fluids.FLOWING_WATER, waterModel,
              Fluids.LAVA, lavaModel, Fluids.FLOWING_LAVA, lavaModel);
```

A hard-coded map of the four vanilla fluids. **Every other fluid in the game
resolves to `missingModel`.** `IClientFluidTypeExtensions.getStillTexture()`
and `getFlowingTexture()` - the obvious hooks, and the ones every tutorial for
older versions names - are not consulted for world rendering at all, and
Forge's `getModel` hook defaults to returning the vanilla model unchanged. So
a correctly registered fluid with correctly named textures renders black and
magenta and nothing anywhere complains.

The supported route is `ModelEvent.BakeFluidModels`, which hands over the
`MaterialBaker` the vanilla models are baked with and a map to add to - see
`client/AbyssalLavaModel.java`. **Both fluids have to be registered**: the
source and the flowing fluid are separate `Fluid` instances and the map is
keyed by instance, so doing only the source leaves every flowing edge missing.

The block model was wrong too, in a much smaller way: it was `{}`, and
vanilla's `lava.json` is `{"textures": {"particle": "block/lava_still"}}` -
the sprite the game splashes and drips with.

Confirmed in a client: `still=hillysillymod:block/abyssal_lava_still
flow=hillysillymod:block/abyssal_lava_flow`, and zero missing textures across
the whole mod.

## Measured

Over 40 abyss chunks:

| | |
|---|---|
| vanilla lava left below y=-54 | **0** |
| abyssal lava | 9,956 blocks |
| obsidian | **0** |
| water placed against it, neighbour update forced, 140 ticks | **still abyssal lava** |
| contact handed out Heatwave | **yes** |
| submerged entity lost health to it | **yes** |

**Not measured: the damage rate.** A headless server ticks no entities - no
player means no chunk is in the entity-ticking range, and forceloading did not
promote it either - so the probe drove `entityInside` and `tick()` by hand.
With `tickCount` stuck at zero the cadence check fires every tick, so the
zombie died in 140 ticks rather than taking the ~14 damage the design implies.
The mechanism is confirmed; the rate is arithmetic.

**Verified since**: the sprites resolve, the fluid model bakes against real
sprites rather than `missingno`, and the client loads the whole mod with zero
missing textures or models. **Still not verified**: whether a pool of it
actually *looks* right - the colour in situ, the fog from inside it, how the
rim reads against scoria. Nobody has stood in one.
