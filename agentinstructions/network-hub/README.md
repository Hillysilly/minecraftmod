# Network hub

[agentinstructions](../README.md) / network-hub

A saved device network with allies, combat drones and an orbital laser, managed from blocks or by Jarvis.

## Design

- **A network is a saved record, not a block.** `HubNetwork` holds the owner, allies, drones and
  devices, so a network works with none of its blocks loaded.
- **Devices join by touching.** A device walks through neighbouring `NetworkPart` blocks to find a
  controller. It keeps no link of its own, so nothing can go stale. Cables or a multiblock would be
  one more `NetworkPart`.
- **Items join by component.** Drones and suits carry the network's id in `hub_network`.
- **The server decides.** The screen shows a snapshot, sends one edit per button, and gets a new
  snapshot back.

| Block | Does |
| --- | --- |
| Network Controller (id `network_hub`) | owns the network: name, allies |
| Network Drone Hub | links, stores, deploys and recalls drones |
| Network Suit Station | links a nanotech suit, so that Jarvis can use the network |
| Network Orbital Laser | gives Jarvis `orbital_strike` |

## Rules

- Never aim at the network's own members, their pets or its drones.
- Do not rename the id `network_hub`: placed controllers could turn into air.
- A drone that is not loaded is marked recalled, not deleted, or it would come back twice.

## Where the code is

`hub/`, `client/HubScreen`, `client/SuitDockScreen`. The assets are made by hand.

## Pages

| Page | What is in it |
| --- | --- |
| [network-and-blocks.md](network-and-blocks.md) | The network as its own saved record, the four blocks that touch to join it, and the hub screen. |
| [drones.md](drones.md) | Targeting, modes, storage in the network, and recalling every drone at once. |
| [jarvis-strikes.md](jarvis-strikes.md) | The suit dock, `drone_strike`, `recall_drones` and `orbital_strike`. |
