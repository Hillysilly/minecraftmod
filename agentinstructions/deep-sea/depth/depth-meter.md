# Depth meter

[agentinstructions](../../README.md) / [deep-sea](../README.md) / depth / depth-meter

The instrument that reads out the sea floor's y and how far down it is.

`hillysillymod:depth_meter`. Right click and the action bar tells you how deep
the sea is under you.

```
E P E      E  redstone block
E I E      P  eye of ender
E C E      I  observer
           C  copper ingot
```

## What it says, and why two numbers

> Seafloor at y 0, 43 blocks below you

The **y** is the number that matters, because every rung of the armour ladder
is written as one - sunken silver reaches 175, drowned mithril 80, aquamarine
-30. Without a way to read a y off the world those numbers are something a
player learns by dying at them, which is why this lives in `sea/` beside
`CrushTable` rather than with the survey staff: it is the readout for the
crushing-depth mechanic, not a debug tool.

The **distance** is there because "depth" on its own is ambiguous in a
dimension three hundred blocks deep, and because it is the number that decides
whether the swim down is worth starting.

Three other cases it handles: standing on the floor, the floor being *above*
you (in a cave, or under an overhang), and no floor at all.

Said on the action bar rather than in chat, because this is a thing you check
repeatedly on the way down and chat would fill up with it.

## One thing to know about the reading

It uses the `OCEAN_FLOOR` heightmap - the highest non-fluid block - not
`OCEAN_FLOOR_WG`, which is only maintained while a chunk is being generated
and would be stale by the time anybody is holding this.

That means **it reads the top of whatever solid thing is under you**, so
standing over a slanted slab or a spike it reports the top of that rather than
the seabed beneath it. That is the right answer for "how far is the fall" and
the wrong one for "what zone am I over", and it is worth knowing which question
is being answered. Moving to the zone floor would mean sampling the density
functions, which is a much more expensive call to make on every right click.

## Verified

* Recipe loads: the server boots with zero recipe parse failures of its own.
  (One unrelated failure is pre-existing and not from this feature.)
* Sprite and model resolve: a client loads the whole mod with **0 missing**
  textures or models. Checked on a client and not only a server, because a
  server loads neither and that is how two broken textures shipped earlier.
* Recoloured from `heart_of_the_sea`, which is already a round instrument face
  that catches the light, taken to the copper and redstone it is built from.

## Not verified

Nobody has crafted one and clicked it. The arithmetic is four comparisons and
the strings are in `en_us.json`, but the readout has not been seen on screen.
