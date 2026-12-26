# Transformations

[agentinstructions](../README.md) / transformations

Four forms, from Super Saiyan to Ultra Instinct: potions unlock them, one key uses them.

## Design

- **An effect allows, the key transforms.** Each form has a potion effect that does nothing by
  itself. The Transform ability takes you to the highest form you hold the effect of, and the form
  then follows your effects.
- **The server keeps the form** and tells everyone who can see the player. Each client draws the
  aura by itself, so nothing is sent per tick.
- **Powers read the form** through `Transformation.of(player)`.

| Form | Speed | Hearts | Damage | Also |
| --- | --- | --- | --- | --- |
| Super Saiyan | +10% | +5 | +3 | ki blast |
| Super Saiyan 2 | +20% | +10 | +6 | ki blast |
| Super Saiyan Blue | +30% | +15 | +9 | ki blast, flight |
| Ultra Instinct | +40% | +20 | +12 | ki blast, flight, dodge |

Every ability of the forms and of the [nanotech suit](../armour/nanotech/README.md) is used from one
place, [the ability bar](ability-bar.md).

## Rules

- Form modifiers on players are transient, so they cannot outlive the form.
- Flight is shared with the suit: each marks every tick that it wants flight, and takes it back only
  if the other does not.

## Where the code is

`transform/`, `client/TransformationClient`, `client/AbilityBar`,
`python_scripts/paint_transformation_aura.py`, `python_scripts/make_transform_sound.py`.

## Pages

| Page | What is in it |
| --- | --- |
| [forms-and-potions.md](forms-and-potions.md) | The four forms, the one key, the potion chain, and a Forge brewing-stand bug. |
| [aura-and-sound.md](aura-and-sound.md) | The flame drawn round a transformed body, its particles, and the synthesized sound. |
| [powers.md](powers.md) | Buffs and flight, the ki blast, Ultra Instinct's dodge, and what changes when a mob transforms. |
| [unlocks.md](unlocks.md) | The Saiyan advancements, the brewing lock, and Enhanced Glowstone. |
| [ability-bar.md](ability-bar.md) | One bar and five keys for every suit and form ability. |
