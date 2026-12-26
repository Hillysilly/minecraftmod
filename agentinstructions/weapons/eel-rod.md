# The electric eel rod

[agentinstructions](../README.md) / [weapons](README.md) / eel-rod

A fishing rod that shocks what it hooks, the Electrocuted effect, and the yellow hearts.

## The rod

A fishing rod that bites back. Casting, reeling and catching fish are vanilla's
and untouched - `ElectricEelRod extends FishingRodItem` and overrides nothing.
What it adds is at the other end of the line: while the bobber has something
alive on it, that something is **Electrocuted**, and each jolt costs a point of
the rod's 160 durability. Every 15 ticks, 70 ticks of effect - longer than the
gap, so a held catch stays lit and letting go is not an escape.

The shock is watched for on the angler's tick rather than from inside the
bobber, and that is the interesting bit. `FishingRodItem.use` spawns vanilla's
own `FishingHook`; there is nothing of ours inside it to ask. But
`Player.fishing` is public and `FishingHook.getHookedIn()` is public, and
between them the feature needs no custom entity at all.

## Electrocuted

**Electrocuted is built as a poison, not a stun**: -20% movement speed and a
point of damage every 20 ticks. Stunning is unpleasant to be on the receiving
end of and invisible to everyone else; a drain that slows you and shows in your
hearts says the same thing, keeps the fight moving, and can be reacted to.

**The jolt is paced off the victim's tick count, and had to be.** The first
version did what vanilla's poison does - `shouldApplyEffectTickThisTick`
returning `duration % interval == 0` - and the rod did nothing at all in play.
That test works for an effect applied once and starves completely for one that
is refreshed: the rod re-applies this every 15 ticks with a 70-tick duration,
so the remaining duration only ever walked 70 down to 56 and never reached a
multiple of the interval. The damage began the moment the rod was put away and
the duration was finally allowed to run out, which is a very strange-looking
symptom for a very simple cause. `tickCount` cannot be reset by a refresh, so
pacing off it is immune to how often, and by how many sources, the effect is
re-applied.

The interval is also floored at 11 rather than at 1. A hit sets
`invulnerableTime` to 20, and while that is above 10 a second hit of the same
size is discarded outright, so a higher amplifier below that floor would be a
faster effect that did strictly less damage.

## The yellow hearts

Vanilla has exactly three heart
colours and no way to add a fourth - `Hud.HeartType` is package private,
`forPlayer` is private, and it reads a fixed list of effects. So the mod does
not replace the health bar, it draws over it: a gold heart blitted on each red
one from a layer added directly above `ForgeLayeredDraw.HEALTH_BAR`, which
leaves the ordinary HUD completely alone whenever the effect is off.

Drawing over means computing the layout twice and agreeing to the pixel, so the
loop mirrors `Hud.extractHearts` line for line. Two details there look like
noise and are not. The low-health shake comes out of a random reseeded every
frame from `Hud.tickCount` - access-transformed for this and nothing else,
because seeding differently makes the overlay shake *against* the hearts rather
than with them. And **the seed constant has to be an `int`**: vanilla
multiplies its tick count by 312871 as an int and widens only the result, so
the product wraps after about six minutes of world time, and a `long` would not
wrap and would part company for the rest of the session.

## Textures and icons

Two texture lessons, both the same lesson. The rod's sprite and the heart
sprites are vanilla's recoloured through **`recolor_terrain`, not
`recolor_all`** - five sixths of vanilla's rod sits in the bottom third of the
luminance range, so normalising against its own extremes drops the whole shaft
into shadow and leaves a black rod with one bright line; a vanilla heart is
three colours and two of them are within twenty levels of each other, so
normalising flattens it onto the dark end entirely. Both were drawn wrong
first and looked it.

The two effect icons use opposite techniques on purpose. Worthiness is a swirl
drawn as a **distance field**, because the per-pixel angle test breaks a spiral
into dashes at eighteen pixels - the arm's angular width has to shrink as the
radius grows and the rounding will not cooperate. Electrocuted is a bolt drawn
**by hand as a pixel mask**, because a distance field down a polyline rounds
every corner and a bolt is nothing but corners. Both get their dark rim
*outside* the glyph rather than inside: inside would eat a fifth of it.

One path fact worth keeping: vanilla's **gui** atlas has two directory sources,
`gui/sprites` with no prefix and `mob_effect` with the prefix `mob_effect/`,
and a directory source scans every namespace. So a mod's effect icon and its
custom HUD sprites are stitched with no atlas file of its own, as long as they
sit under those two directories.
