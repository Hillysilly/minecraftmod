# Roadmap

[agentinstructions](../README.md) / [overview](README.md) / roadmap

Work carried over and ideas not started that do not belong to one feature.

Plans that belong to one feature are with that feature: [rings](../rings/bending-vanilla.md),
[Deep Sea](../deep-sea/todo.md), [sea-floor creatures](../mobs/sea-floor-creatures-plan.md) and
[AI players](../ai-player/testing-and-roadmap.md).

## Carried over from earlier work

- **Run the client and actually play it.** Everything in [the testing status](testing-status.md) is waiting on this.
  It is the single highest-value next step.
- **Armour synergies for the weapon classes.** The reason the three were built.
  `hillysillymod:scythes`, `daggers` and `boomerangs` (see [weapon classes](../weapons/weapon-classes/README.md)) already exist and
  hold every ore's version of each, so the question "is this a scythe?" is
  answerable without matching on item ids. What is missing is the ability that
  asks it: a `worn` ability with a weapon-class condition, so that a set can say
  *while you are holding a dagger* and mean it. That is one catalog entry and one
  factory, which is the shape the ability framework was built for - and the
  dagger in particular needs it, since its dps is deliberately a sword's and the
  synergy is what makes picking it a decision rather than a preference.
- **Abilities on special weapons.** `AbilityEvents` indexes ore gear only.
  Wiring the catalog to `weapondefs` is roughly twenty lines and would allow, say,
  an Anchor that staggers what it hits.
- **Enderite's trident.** Removed when the ocean line took over tridents; the
  item type can come back with one line if wanted. Note the items already lost
  from the existing save cannot be recovered.

## Ideas not yet started

- **A procedurally animated spider mob** (user's TODO, 2026-11-01). Make a mob
  like https://github.com/TheCymaera/minecraft-spider ("maybe try and make a
  mob like this"). That project is a Paper plugin: a big spider whose legs are
  each solved with inverse kinematics and step to footholds on the real
  terrain, built from block displays. Not looked into yet. A Forge version
  would probably be an entity with a client-side IK leg renderer, and server
  logic that picks footholds for climbing walls and ceilings.
- **Ore hardness and XP overrides** — currently impossible from data. Both
  live in block code, so this needs an access transformer or a mixin. The
  door is already open: there are three AT entries now (see [tridents](../weapons/tridents.md)), and the
  question is no longer whether to use one but whether these two are worth
  another.
- **A reason to go to the Deep Sea.** It now has twelve inhabitants and four
  depth bands (see [depth bands](../deep-sea/depth/depth-bands.md)), and no structures, no floor worth mining and nowhere to
  arrive. Population was the easy half and it is done; the bands give
  descending a meaning it did not have, which is half of the other half. What
  is still missing is something to descend *to*. A boss, a ruin, or ore that
  only generates down there would give the dimension a point — and there is now
  a specific candidate: **the placed Jingu Bang has no source** (see [the Jingu Bang](../weapons/jingu-bang.md)). It is
  built to be found standing in the world and pulled out by whoever is worthy,
  and nothing grants Worthiness either. Whatever encounter answers "why go
  down" can answer both at once.
- **Give the Deep Sea a floor.** Its flat generator is one layer of bedrock and
  water to the sky. Sea stone and sea dirt now exist (see [terrain blocks](../ore-templating/terrain-blocks.md)) and would make an
  obvious seabed — it is a two-line change to the `layers` list in
  `emit_deep_sea`. Deliberately not done yet: it changes an existing dimension's
  terrain, and only new chunks would get it, so it is worth deciding on purpose
  rather than as a side effect of adding the blocks.

- **Finish the block-to-mob pattern.** The hermit crab is most of the way there
  behaviourally — a shell sitting on the sand that turns out to be occupied — but
  its shell is modelled rather than placed. Making it an actual block that hatches
  into the mob when disturbed is [the sea-floor creatures plan](../mobs/sea-floor-creatures-plan.md) with a mob already written for it.
- **Sounds of its own.** Every mob borrows vanilla sounds (guardian, dolphin,
  turtle, copper bulb). Custom sounds are a resource-pack addition the generator
  could manage.
- **More terrain blocks.** `blockdefs/` has 22 vanilla templates available and
  three definitions using three of them. Sea sandstone, sea gravel or a
  prismarine-grained brick would cost a JSON each.
