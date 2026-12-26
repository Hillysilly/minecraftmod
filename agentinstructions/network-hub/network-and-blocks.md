# The network and its blocks

[agentinstructions](../README.md) / [network-hub](README.md) / network-and-blocks

The network as its own saved record, the four blocks that touch to join it, and the hub screen.

## Choices the user made

Added 2026-10-04 (`hub/`). The user's choices: the player list is
**allies**; one block for now but **designed to grow into a multiblock that
other devices connect to**; drones fire **lasers**; "target entities" means
**hostile mobs**.

## The network is a record, not a block

**The network is its own record, not a block.** `HubNetwork` holds an id, the
owner, a name, `allies` (UUID → name), `drones` (drone UUID → `DroneMode`)
and `hubs` (the `GlobalPos` of each hub that runs it). All of them are saved
together as `HubNetworks`, a `SavedData` in `data/hillysillymod/hub_networks.dat`,
with no data fixer (Forge allows `null` and leaves the format to us). Devices
join a network by its id, carried as the `hillysillymod:hub_network` item
component. That is what lets it grow: a multiblock controller, cables or new
devices change only how a device finds the id, never where the network lives.
The drone's mode lives on the network rather than on the drone, so the hub can
show and change a drone that is not loaded.

**Always active** (changed the same day at the user's request; it first went
offline when its last hub was broken). Nothing about a network lives in a
block or needs a chunk loaded: hubs are only where it is managed from.

## The blocks

**Three blocks** (split on 2026-10-04 at the user's request; it began as one
"network hub" doing everything):

| Block | Does | Notes |
|---|---|---|
| Network Controller | owns the network; name, owner, allies; a drone summary | still registered as `network_hub` (see below) |
| Network Drone Hub | links drone items; drone list, modes, forget; storage (deposit, deploy one, take one); recall all | `network_drone_hub` |
| Network Suit Station | opens the suit dock directly (Link / Unlink Jarvis) | `network_suit_station` |
| Network Orbital Laser | gives the network Jarvis's `orbital_strike`; no screen | `network_orbital_laser` |

The controller kept the id `network_hub` and only its name changed.
Forge's `MissingMappingsEvent` could remap a renamed id, but whether that
reaches block states already saved in chunk palettes is uncertain here, and
getting it wrong turns placed controllers into air.

## Devices connect by touching

**Devices connect by touching** (`NetworkPart`). A device holds no link. When
it is used, a breadth-first walk through face-adjacent `NetworkPart` blocks
(loaded chunks only, at most 256 blocks) looks for a controller and takes its
network. Nothing has to be kept in step as blocks are placed and broken, and
it is the seam for growth: a cable or a multiblock casing is one more
`NetworkPart`. A connected group should hold one network's controllers; with
more than one, the nearest found wins. One screen class serves both views
(`HubSync.View`); a refresh after an edit keeps the view already open.

## The controller

**The controller** (`HubBlock`, `HubBlockEntity`):

- Placed fresh, it starts a network owned by the placer.
- Breaking it drops a hub item carrying the network id. The loot table uses
  `copy_components` from the block entity's `collectImplicitComponents`, the
  way a shulker box carries its contents. Placing that item brings the
  network back, but only for a member; anyone else gets a new network of
  their own.
- `preRemoveSideEffects` takes the hub off the network's list.
- Right-click (members only): the controller view of `client/HubScreen`.
  Linking drone items moved to the drone hub, and the suit dock to the suit
  station.

## The screen

**The screen** shows the name and state, allies on the left and drones on
the right (four rows each, then "+N more"). The owner can rename the network
and add or remove allies; adding goes by name and only works for a player who
is online. Any member can set a drone's mode or forget it. The screen shows a
`HubSync.Snapshot` and sends one `Edit` per button. The server checks every
edit (owner-only for allies and the name) and answers with a fresh snapshot,
so the screen only ever shows what the server holds.

## Assets

**Assets** are hand-made outside the generator's manifest, like Jarvis's HUD
sprites: textures, models, item definitions, the loot table, the damage type
and two recipes. The hub recipe is iron, redstone, an ender eye and a
diamond; the drone recipe is iron, redstone and a glass pane. The names and
the pickaxe tag go through `emit.py`. The hub drops for any tool, so the drop
does not depend on the generator having run.

**Generator blocked:** on 2026-10-04 the generator would not run, because the
user's new `oredefs/miassite.json` has `"shadow": "#76DE43ZA"`. The five lang
entries and the pickaxe-tag line were therefore added to the resources by
hand, exactly as `emit.py` writes them (sorted into place, nothing else
touched), so the next generator run reproduces the same files.

## Verified and not

**Verified** on a dedicated server: it boots with all of this registered and
no errors from the new data. `/summon hillysillymod:combat_drone` (unlinked)
packed itself into a `hillysillymod:combat_drone` item, which proves the AI
tick, the saved-data lookup and the item drop.

**Not verified:** anything with a player. That covers placing a hub, the
screen, linking and deploying, storage (deposit, deploy, take, stowing on
unload and on quitting), targeting and firing, the beam's look and the
model's look.
