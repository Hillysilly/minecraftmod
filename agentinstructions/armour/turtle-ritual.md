# Turtle armour: a ritual instead of a recipe

[agentinstructions](../README.md) / [armour](README.md) / turtle-ritual

Three scutes, acid glue and five minutes on an armour stand: the steps, the stats and how it works.

## The ritual

Turtle Mithril is the first material in the mod that **cannot be crafted at
all**. You put one piece of drowned mithril armour on an armour stand, right
click it three times with an **ancient scute** - the Deepshell Tortoise's
trophy (see [trophies](../mobs/trophies.md)), and the piece visibly takes on shell as you go - then once with
acid glue, and five minutes later it is turtle armour.

| step | what it takes |
| --- | --- |
| 1-3 | an ancient scute each, on a stand holding exactly one drowned mithril piece |
| 4 | acid glue: a slime ball and a jellyfish's venom sac (see [trophies](../mobs/trophies.md)) |
| then | 6,000 ticks, and the piece is Turtle Mithril |

Set against drowned mithril, which is what it upgrades from: 24 points of
defence against 21, toughness 4.0 against 2.0, knockback resistance 0.2 against
0.1, durability multiplier 52 against 45 - and enchantability 15 against 18,
because shell is not mithril. It keeps Water Breathing at two pieces, which is
what keeps it in the ocean line (see [the ocean line](../ore-templating/ocean-line.md)), adds Resistance at four, and **costs
15% movement speed** at four. The shell's weight is the trade, the way the
staff's length is (see [the Jingu Bang](../weapons/jingu-bang.md)) and the dagger's single blow is (see [weapon classes](../weapons/weapon-classes/README.md)).

## The material is data

**The material itself is data and cost nothing.** `starsteel` had already
proved an ore-less material works, so this is an ore definition with
`ore.enabled: false` and an `alloy` recipe, and the whole armour pipeline -
four items, two layer textures, the equipment asset, the repair tag, the
language file - came out of it unchanged. What it needed was one new field,
`armor.crafted`, to *withhold* the four shaped recipes every other set gets:
smithing already suppresses them when it replaces them, and this is the case
where nothing generated replaces them, because the source is Java. The alloy
recipe is still there and still worth having - drowned mithril, an ancient
scute and glue make one Turtle Mithril, which is the repair material and
nothing else. A material whose armour can be repaired but not built.

## Why a scute and not a turtle shell

**The scute replaced vanilla's Turtle Shell, and it is a better answer twice
over.** Thematically it is the plate off the animal whose armour this is
becoming, and it ties the set to a mob in this mod's own dimension rather than
to overworld turtles. Mechanically it is the more useful half: see below.

**Vanilla's Turtle Shell is a helmet, and that is the mechanical reason the
scute is better.** `ArmorStand.interact` picks the slot it is about to touch
from `getEquipmentSlotForItem(itemStack)` - the *item's* own slot - and
`minecraft:turtle_helmet` is a helmet, so a turtle shell in hand pointed at the
head slot however carefully you aimed at the boots. Built that way, this had to
hand clicks *back* to vanilla whenever the ritual had no answer for one, or it
would have quietly taken away a thing a player could do with an armour stand
before the feature existed. An ancient scute is a plain item with no stand
behaviour at all, so there is nothing to fight: both ingredients can be taken
every time, and every click that is not a step forward is spent on saying why.
One branch and one special case went away with the swap.

## The part-shelled looks

**The three part-shelled looks are equipment assets, not items.** This is the
part that could have been expensive and was not. `minecraft:equippable` is a
data component, and the `asset_id` inside it is what decides which equipment
asset a worn piece is drawn from - `HumanoidArmorLayer` reads
`itemStack.get(DataComponents.EQUIPPABLE)` and nothing else. So it is per
*stack*, the client is already sent it, and advancing the look is one component
rewrite with no new items, no renderer and no packets. The alternative was
three stages times four slots: twelve items to register, name, keep out of the
creative tab and keep out of every recipe, all twelve being the same four items
in a different coat.

Rebuilding that component is done field by field from the old one rather than
through its builder, deliberately. `Equippable` is an eleven-field record
carrying the equip sound, whether the piece takes damage when its wearer is
hurt, whether it can be sheared; building a fresh one from only what is changing
would silently drop the rest, which is the mistake [vanilla overrides](../ore-templating/vanilla-overrides.md) had to be careful of
with armour's own attribute component. Written out, a field Mojang adds is a
compile error here rather than a loss in play.

## The art

**The art is two recolours of one vanilla layer, picked between by a mask.**
Painting plates a flat colour reads as a sticker: an armour layer carries all
of its form in Mojang's own light and shade, and a plate has to inherit that or
the shoulder stops being a shoulder where the plate covers it. So the shell
pixels are the *same* vanilla texture recoloured through the turtle palette,
and the mask decides which of the two each pixel comes from.

The mask is chosen **by rank, not by threshold**. Keeping every pixel whose
noise value is under some number means tuning that number per layer, because
`humanoid` has 699 opaque pixels and `humanoid_leggings` 272 and the noise does
not know that. Sorting the opaque pixels by noise and taking the first quarter,
half and three quarters gives exact coverage on any layer and makes the stages
**nested** - everything shelled at stage one is still shelled at stage two, so
shells accumulate rather than move about.

Two numbers there took a second look. The noise is coarse, nine pixels, for the
reason [meat](../mobs/meat.md) found with the meat: a fine period wraps several times across a
small texture and what survives is speckle rather than plates. And the last
stage covers **three quarters, not all of it** - drawn to full coverage the
third shell is indistinguishable from the finished armour, which is wrong twice
over, because it promises the ritual is over before the glue has gone on and it
makes the five minutes invisible. The quarter of mithril still showing at the
seams is what the glue closes.

**And then ranking on the noise alone turned out to be the wrong ordering, in a
way only playing it showed.** Noise decides where a plate goes and knows nothing
whatever about the armour it is going onto, so the quarter left bare came out
clumped on the helmet's face and the middle of the chest - which are the
brightest pixels Mojang drew. The leftover was therefore the *highlights*: two
light-blue blobs on a green field, which read as holes in the texture rather
than as plating not yet finished. Measured, the leftover included the single
brightest pixel in the layer.

So **brightness is now half the ordering** and noise the other half
(`SHELL_NOISE_WEIGHT`, 0.45). The shell covers what stands out first and the
last mithril showing is down in the shade, where a gap between plates would
be; the noise still decides the plates' shape. The leftover's brightest pixel
went from 1.00 of the layer's range to 0.62 on the body and 0.38 on the
leggings, and the stage stopped looking broken. **A mask derived from noise
alone is a mask that does not know what it is masking** - which is the same
lesson [terrain blocks](../ore-templating/terrain-blocks.md) learned about normalising ground textures, reached from the other
side.

## Where the state lives

**Two things about the state, and both are the same lesson twice.**

The shell count and the deadline live on the **ItemStack**, not on the armour
stand. Forge's `getPersistentData()` was the obvious home - it saves with the
entity, and the stand is where the ritual happens - and it is **not
replicated**, so a client asking a stand how many shells are on it hears
nothing. That is [what the client may know](../engineering/client-and-server.md) exactly: the server would have advanced the ritual and
no player's screen would ever have shown it. On the stack, the same packet that
already sends the stand its equipment carries both, so the worn look and the
tooltip follow for free - and the progress belongs to the *piece*, so a
two-shell chestplate is still a two-shell chestplate in a chest.

The deadline is an **absolute game time** rather than a countdown, which is
also a design choice and not just the shorter code. A countdown can only be
decremented while the stand is loaded, so a player who walked out of render
distance would be pausing their own ritual with no way of knowing it. Game time
carries on, so five minutes is five minutes wherever they are spent. It is also
what lets the tooltip name a time at all: the client subtracts the deadline from
its own clock, and nothing has to be re-sent each tick to say "3:41 left".

## Watching the stands

**There is no per-entity tick event in this Forge**, which is the one part
with no comfortable answer. `TickEvent` has Server, Client, Level, Player and
Render and nothing else, so an armour stand cannot be ticked.

The first answer was a set of stand ids per dimension, kept up to date from
`EntityJoinLevelEvent` and `EntityLeaveLevelEvent`, so that the level tick had
only a handful of UUIDs to resolve rather than a sweep - the cost [the sea-floor creatures plan](../mobs/sea-floor-creatures-plan.md)
complains about for the typhoon spirit's gale. It was cheaper and **it did not
work.** A glued piece sat on its stand past its deadline for ever; the piece
itself was perfectly correct, so breaking the stand handed back something whose
tooltip said the glue had set, which is a maddening way for it to fail. A stand
that left the set without a matching join was gone from it permanently, and
`onTrackingEnd` fires in more cases than chunk unload.

So it is a sweep after all, and the lesson is the trade rather than the bug:
**bookkeeping that can silently lose an entry is worse than the scan it was
avoiding.** An `EntityType` is its own `EntityTypeTest`, so asking a level for
its armour stands goes through the entity lookup's type index rather than
walking everything, and it happens once a second rather than once a tick. That
is a different order of thing from a per-tick box scan, and it has no state of
its own to be wrong. Three listeners and a map went away with it, and a glued
piece is now found wherever it ends up - including one carried off a broken
stand and put on another.

## Clicks, refusals and the tooltip

**The stand must still hold exactly one armour piece**, because the scute
removed the collision and not the ambiguity: a click carries no slot of its
own, only a local hit vector whose vanilla thresholds are private, so there is
still no reading "which piece did you mean" off it. It is what makes the ritual
one piece at a time anyway. An empty hand is the one thing still handed back to
vanilla, except while something on the stand is setting - off the stand nothing
is watching the deadline.

**Every refusal is a line above the hotbar**, the slot the Jingu Bang refuses
in (see [the Jingu Bang](../weapons/jingu-bang.md)) and for the same reason: a refusal is about what you just tried to
do, and chat is where lasting things are said.

**The tooltip is load-bearing rather than decorative.** Three clicks, a fourth
item and a five-minute wait is not something anyone guesses, and the one state
that looks finished and is not is a fully shelled piece with no glue on it. So
the stack says how many shells are on it, what the next step is, and how long
is left - "Turtle shells fitted: 2/3", "Shelled - apply acid glue to bond it",
"Glue setting: 3:41". Both lines come off components the client already has.

## Two decisions that are arguable

**Two decisions that are arguable and should be easy to find.** Enchantments
and a custom name cross over, because the ritual is an upgrade and vanilla's
own upgrade keeps both; **damage does not**, because the shell is new material
bonded over the old and a piece that came out of five minutes still half broken
is a strange reward. And if the stand is destroyed mid-cure the piece drops
with its deadline intact and finishes the moment it is put on a stand again -
which by then is instantly, since the five minutes have passed.

## Where the names live

The ritual is behaviour and so it is Java, but every
*name* in it is data: the generator writes `/hillysilly_shelling/index.json`
with the base material, the result, how many shells, which two items, the
bonding ticks and the three stage assets, and the mod reads it. Two sides each
writing the names down separately drift the moment one is renamed - the same
bargain the ability catalog and the trophy index make - and the startup log
prints what it found, because a ritual that quietly turned itself off is a
feature with no symptom.
