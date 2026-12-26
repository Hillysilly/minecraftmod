# Jarvis on the network

[agentinstructions](../README.md) / [network-hub](README.md) / jarvis-strikes

The suit dock, `drone_strike`, `recall_drones` and `orbital_strike`.

## The suit dock and `drone_strike`

**Jarvis on the network: the suit dock and `drone_strike`.** The hub screen's
"Suit dock" button opens `SuitDockMenu`, the mod's first container: one slot
that takes only a nanotech suit, above the player inventory, drawn as
`client/SuitDockScreen` in the hub's colours. Its screen is bound in
`FMLClientSetupEvent`, so `HillysillyClient.register` now takes the mod bus
group. Pressing **Link** with a suit in the slot gives it the same
`hub_network` component a drone item carries, plus a "Jarvis linked to ..."
lore line. The link lives on the suit and follows it wherever it is worn.
**Unlink** takes it off. Both use vanilla's menu-button packet
(`clickMenuButton`, buttons 1 and 0). At first, placing the suit linked it
automatically and only Unlink existed; the user asked for a Link button, so
linking is now only ever explicit. The slot is not storage: the suit
returns to the player when the dock closes. Linking is optional.

`drone_strike {count?, mode?}` is a Jarvis tool (`hub/HubJarvis`). It reads
the network from the suit its player is wearing and checks they are still a
member, then takes drones out of storage and launches them in a ring around
the player: all stored drones by default, at most 16 a strike, mode
`entities` unless asked otherwise. It reports what it did, or why not (no
suit, not linked, not a member, storage empty). Against a stand-in, Claude
routed "drone strike this zombie" to `drone_strike {}`, "send in three
drones" to `{count: 3}`, "hit everything" to `{mode: all}`, and still sent
"analyze his fight pattern" to `fightassist`. A dedicated server boots with
the menu type registered and no errors.

## `recall_drones`

`recall_drones` is the other direction. Every flying drone on the linked
network goes back into its storage at once, the same as the hub's Recall all
but into storage rather than an inventory, using `HubNetworks.stow`. A loaded
drone is discarded on the spot; an unloaded one vanishes when its chunk
loads. Both tools share `HubJarvis.linked` for the checks on the suit and on
membership. Claude routed "call off the drones" and "send the drones back to
the network" to it, and still sent "drone strike this zombie" to
`drone_strike`. **Not verified in play:** the dock screen, linking, a real
strike and a real recall.

## Orbital strike

**Orbital strike** (Jarvis only, `orbital_strike {target?}`). The Network
Orbital Laser module (`OrbitalLaserBlock` + block entity) records itself on
its network (`orbital_lasers`, an optional codec field), so Jarvis knows the
network has one with the module unloaded. Every 5 s while loaded it re-finds
its network and moves its entry if that has changed, and it removes the entry
when broken.

The tool aims at a named target (the `fightassist` matcher, within 96 blocks,
no line of sight needed) or, for "this"/"that", at what the player's
crosshair is on (an entity, else the block, within 96). It refuses network
members. It then fires an `OrbitalBeam`: an unsaved entity whose foot follows
the target for 100 ticks (5 s) and deals 25 a tick (500/s) to everything in a
7-wide round column up to 256 blocks. Each hit clears the iframes; damage
type `orbital_laser` is in `no_knockback`. Members, their pets and the
network's drones are never burned, and nor are armour stands or creative or
spectator players. Blocks are left alone. It is drawn as a red beacon beam
of radius 3.5 that grows in and dies away over 6 ticks.

**Verified** on a dedicated server: a summoned beam killed a 20-HP zombie
inside it within 2 s, a zombie 6 blocks out and an armour stand inside were
untouched, and the beam was gone at 5 s. Claude routed "orbital strike this"
to `{}`, "...that zombie" to `{target: zombie}` and "...Notch" to
`{target: Notch}`, and still sent "drone strike this zombie" to
`drone_strike`. **Not verified in play:** the look, and a strike through a
real linked suit.
