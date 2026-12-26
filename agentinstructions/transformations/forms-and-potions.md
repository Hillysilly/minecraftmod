# Forms and potions

[agentinstructions](../README.md) / [transformations](README.md) / forms-and-potions

The four forms, the one key, the potion chain, and a Forge brewing-stand bug.

Added 2026-10-31 (`transform/Transformation`, `transform/TransformationContent`,
`client/TransformationClient`). Four forms, lowest to highest: **Super
Saiyan**, **Super Saiyan 2**, **Super Saiyan Blue** and **Ultra Instinct**.
For now a form is only an aura; the buffs are to come, and
`Transformation.of(ServerPlayer)` is where they should read the form from.

Transforming takes a potion. Each form has an effect of the same name, which
does nothing by itself, and one key, **Transform** (Y), does the rest. The
key transforms you into the highest form whose effect you hold, or powers you
down if you are transformed. With no effect it says so on the action bar.
While you are transformed, the form follows your effects every tick. Drink a
higher potion and you go up to it. Let the highest run out and you drop to
the next one you still hold, or to base when none is left (milk does the
same). The first version had a key per form; the user asked for one key with
the highest form winning, the same day.

Each form has three potions: 10 minutes, 30 with redstone, 60 with a block
of redstone (the 30-minute one also takes the block). They brew in a chain,
and only the 10-minute potion moves up it, as with vanilla's long potions.
The ingredients were my choice, since the user named none:

| Brew | Ingredient | Makes |
|---|---|---|
| awkward potion | gold block | Super Saiyan |
| Super Saiyan | Enhanced Glowstone | Super Saiyan 2 |
| Super Saiyan 2 | diamond block | Super Saiyan Blue |
| Super Saiyan Blue | nether star | Ultra Instinct |

The potions share one display name per form, as vanilla's `long_swiftness`
is "swiftness"; their lang keys sit under `item.minecraft.potion.effect.*`
(and splash, lingering, tipped arrow), which is how vanilla builds them. The
four effect icons are painted by the same script as the aura: the flame,
small, in each form's colours, with an electric-blue bolt on Super Saiyan 2
to tell it from Super Saiyan's gold.

The key only asks. The server keeps the form per player and sends it to
everyone tracking them, and again to each player who starts tracking them
later, base included. Without the base case, someone who powered down out of
sight would still be drawn glowing when they came back. Every client then
draws the aura itself, so nothing is sent per tick.

## Verified

**Verified:** it compiles, the generator added only the four key names, and
a dedicated server boots with the channel registered and no new errors.

**Verified** on a dedicated server, by piping console commands into
`runServer`: all the potion ids resolve, with their names ("Potion of Super
Saiyan Blue"); a brewing stand turned an awkward potion and a gold block into
`super_saiyan`, then that and a redstone block into `extended_super_saiyan`.
Doing this headless has a catch: a server with no players **pauses after 60
seconds empty**, and a stand does not brew while paused, so the commands have
to go in as soon as "Done" is logged.

## A Forge bug found on the way, not fixed

In this Forge, a bottle in the
stand with no recipe for the current ingredient is **deleted** when the others
brew. `PotionBrewing.mix` was patched to return empty for "no recipe" (vanilla
returns the bottle unchanged), but `BrewingStandBlockEntity.doBrew` still
writes that result into every slot. Seen directly: a 30-minute Blue and an
SSJ2 potion sharing a stand with an awkward potion and a gold block both
vanished. It is not specific to these potions; any mixed stand loses bottles.
`ForgeEventFactory.onPotionAttemptBrew` (the Pre event, which could guard it)
exists but the stand never calls it, so the fix would be a mixin, which the mod
does not have yet. Until then, brew only bottles that the ingredient applies to.
