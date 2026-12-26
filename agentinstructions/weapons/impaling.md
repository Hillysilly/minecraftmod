# Impaling

[agentinstructions](../README.md) / [weapons](README.md) / impaling

All the mod's sea mobs take Impaling's extra damage, with no code.

All twelve mobs are in `minecraft:sensitive_to_impaling`, so an Impaling
trident does its bonus damage to them. This needed **no code** — the enchantment
is fully data-driven and adds its damage against anything in that entity tag.
The generator writes it from the mob definitions themselves, and tag files merge,
so vanilla's squid and guardians stay on the list.
