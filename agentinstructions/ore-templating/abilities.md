# Abilities

[agentinstructions](../README.md) / [ore-templating](README.md) / abilities

What an ore's gear does beyond being gear: one catalog, checked by both sides.

The framework for "what an ore's gear does beyond being gear".

`abilities.json` is the single declaration both sides read. An ore may only name
an id it lists and only set the parameters that id declares. **Neither side can
drift from it quietly:** the generator refuses an ore naming an unknown ability,
and the mod reports at startup anything the catalog declares that
`Abilities.java` does not implement. Adding one is two edits — a catalog entry
and a factory of the same name — and nothing else changes.

| ability | trigger | does |
| --- | --- | --- |
| `set_effect` | worn | a potion effect while enough of the set is on |
| `set_attribute` | worn | an attribute modifier while enough of the set is on |
| `ignite_on_hit` | melee_hit | sets what this ore's weapon hits on fire |
| `reflect_damage` | hurt | returns a share of melee damage to whoever dealt it |
| `harpoon` | trident | the thrown trident sticks in what it hits, on a line you reel |
| `harpoon_teleport` | trident | the same line, but it pulls *you* behind the target |

Trigger = the gear an ability rides on, which decides both what the ore must
have and which hooks get called. Asking for a set bonus on an ore with no armour
is an error, not a silent no-op. Every ability puts a line on the tooltip of the
gear that carries it, with the wording coming from the catalog.

Runtime notes: `AbilityEvents` is handed the registered ores once after
registries freeze and indexes only gear that actually carries an ability, so an
ore without abilities costs nothing. Set bonuses tick server-side only, for
players. Effects are re-granted each tick so they lapse on their own; attribute
modifiers are toggled, which is why the tick fires even at zero pieces.
