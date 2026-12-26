# The nanotech suit

[agentinstructions](../../README.md) / [armour](../README.md) / nanotech

A suit that pours out of its arc reactor: stats, state, flight, and what is still untested.

## What it is

Creative-only, no recipe (2026-10-01), at the bottom of vanilla's Colored Blocks tab (the user's choice) rather than the mod's own tab. One chest-slot item, `nanotech_suit`,
which is the arc reactor: worn and stowed it draws as a lit 2×2 disc in a
silver ring on the chest and gives 3 armour. Press **V** (rebindable,
"Deploy/Stow Nanotech Suit" under Gameplay) and the suit floods outward
from the reactor over the whole body in 36 ticks; press again and it drains
back in. The mod's first keybind and its first packet.

| | Stowed | Deployed |
|---|---|---|
| Armour | 3 | 30 |
| Toughness | — | 16 |
| Knockback resistance | — | 0.4 |
| Attack damage | — | +4 |
| Movement speed | — | +15% |
| Protection | — | IV on every piece: 16 points, 64% less damage |
| Aqua Affinity | — | yes (`submerged_mining_speed` ×5) |
| Respiration | — | III (`oxygen_bonus` +3) |

The item is not enchantable and stays that way. The three enchantments are
built in, and like the other stats they fill in with the suit. Aqua Affinity
and Respiration are attributes in vanilla, so they are two more entries in
`DEPLOYED` with vanilla's exact amounts. Protection is not an attribute.
`onHurt` (a `LivingHurtEvent`) adds the suit's 16 points to whatever
protection the wearer already has, keeps vanilla's cap of 20, and skips what
vanilla's Protection skips: damage that bypasses enchantments, effects or
invulnerability. It runs ahead of armour for the absorption reason
`ExtendedArmor` gives. Vanilla applies protection after armour, so this order
is slightly kinder than a real enchanted set.

While the suit is deployed nothing else can be worn on the head, legs or feet.
Every server tick, whatever is in those slots goes back to the inventory (or
the ground if it is full), with an action-bar message. A tick-check catches
every way of equipping (inventory screen, right-click, dispenser, command)
without hooking each one. Deploying clears the slots the same way.

## State on the stack, stats on the wearer

The key sends one empty
serverbound message (`hillysillymod:nanotech`), and the server flips a
`nanotech_state` component holding whether the suit is deployed and the game
time it last turned round. The change reaches every nearby client in the
equipment packet the turtle ritual already relies on (see [the turtle ritual](../turtle-ritual.md)). Clients draw the
animation from that game time and their own clock, so all of them show the
same frame. Turning round halfway starts from wherever the front had got to. A
deployed suit that leaves the chest slot is stowed on its next inventory tick.

The item's own modifiers are the reactor's 3 armour and never change. The rest
of the table above (`NanotechSuit.DEPLOYED`) goes on the wearer as transient
modifiers scaled by fill progress. A player tick applies them on **both
sides** from the shared clock, so the armour bar climbs as the suit pours out
and drains as it goes back in, in step with the animation rather than a packet
behind it. A modifier is only touched when its amount changes, and all of them
come off the moment the suit leaves the chest slot. The tooltip lists them in
vanilla's modifier wording, because vanilla's own lines show only the item's.

*History:* the first version swapped the stack's whole
`attribute_modifiers` on toggle, so the stats jumped at the key press. Ramping
them that way would have changed a worn item's components every tick, and
vanilla plays the equip sound on every such change. Stacks from that version
still carry 30 armour on the item; `inventoryTick` puts the item's own
modifiers back.

## Verified and not

**Verified:** compiles; the server starts with the item, component and channel
registered; the client boots to the title screen with the key and layers
registered and no asset warnings; an offline run of `NanotechShell` builds
1,632 base tiles (exactly the skin's pixels) with every one reachable from the
reactor and a 16-pixel core that matches the painted reactor and ring. With flight and the unibeam added, a full recompile is clean, the server
loads the damage type and tag with no new errors, and the client boots. The
user saw the fill in first person, which is what led to the third-person fix
above. **Not verified:** the third-person suit after that fix, the painted
texture on the body, flight, and the beam in any respect: its look, its aim,
or 100 damage per second actually landing. Other armour worn on the head, legs
or feet is still drawn and pokes through the suit.

## Pages

| Page | What is in it |
| --- | --- |
| [look.md](look.md) | The second skin, the flood fill that covers the body, and the thrusters. |
| [weapons.md](weapons.md) | Everything the deployed suit can do, with the numbers. |
| [crafting.md](crafting.md) | The blueprint table, its five prints, the station that uses them up, and the recipes for the suit. |
