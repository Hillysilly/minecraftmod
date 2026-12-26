# Commands and sight

[agentinstructions](../README.md) / [jarvis](README.md) / commands-and-sight

`run_command` under `creativejarvis`, and block maps and screenshots under `jarvismax`.

## `run_command` (`creativejarvis`)

`/gamerule creativejarvis true` (off by
default) adds a third tool, `run_command {command}`, which runs one Minecraft
command through the owner's own command source. `@s` and `~ ~ ~` are the
owner, and the command has exactly the owner's permission level, so on a
server a non-op's Jarvis can do no more than that player could type. That is
this tool's boundary instead of the network: a command can name other
players, but never past what its owner could already do. Setting the rule
takes an operator. The owner sees `Jarvis ran: /...` for every command, ops
get the usual `[Player: ...]` notice, and the server log records each one.
The output is captured with a `CommandSource` that collects every line and
handed back to Claude (cut at 2,000 characters), with success taken from the
command's result callback. The tool appears in `tools/list` only while the
rule is on, and the rule is checked again on each call.

The rule is registered (`jarvis/JarvisRules`) in the **minecraft**
namespace. Gamerules are a registry in 26.x, and `/gamerule` names a rule by
`Identifier.toShortString()`: just the path for minecraft's own,
`namespace:path` for anyone else's. So under the mod's namespace it would
have to be typed `/gamerule hillysillymod:creativejarvis`. Its name and
description are in the lang file through the generator (`emit.py`, beside the
nanotech suit's).

## Seeing the world (`jarvismax`)

`/gamerule jarvismax true` (off by default,
independent of creativejarvis) adds the two tools that cost far more tokens
(`jarvis/JarvisSenses`). `where_am_i`, the owner's position, facing and
state, is always offered, since nothing else can be aimed without it.

- `get_blocks {x1..z2}` returns a box as text (`jarvis/BlockGrid`): a palette
  giving each block id one character, then one grid per y level. Rows run
  north to south and columns west to east, so the block at row r, column c is
  at `(x1 + c, y, z1 + r)`. All-air layers collapse to one line. The limits
  are 32,768 blocks, 96 along a side, every corner within 128 blocks of the
  owner, and loaded chunks only (it never loads one). A 32-cube runs about
  23,000 characters. With more block kinds than its 79 symbols it refuses
  instead of producing garbage. `BlockGrid` has no Minecraft dependency and
  was checked on its own: positions read back correctly, 100 kinds are
  refused, and a 32-cube's size was measured.
- `take_screenshot {x, y, z, look_x?, look_y?, look_z?}`. A server cannot
  render, so the owner's own client takes the picture (`jarvis/JarvisVision`
  for the packets, `client/JarvisCamera` for the capture). The server sends
  a `Shot` on the `hillysillymod:jarvis` channel. The client puts an
  invisible client-only `Marker` at the spot, makes it the camera (first
  person, HUD hidden), waits 10 ticks so the chunk sections around the new
  viewpoint get drawn, reads back `gameRenderer.mainRenderTarget()`, puts
  the view, camera mode and HUD back, scales the frame to 768 px wide, and
  sends the PNG back in 28 KB `Part`s, because serverbound payloads are
  capped near 32 KB. The server only accepts parts from the player the shot
  was asked of. The camera must be within 64 blocks of the owner (the
  client checks again at 72), since a client can only draw what it has
  loaded. The player sees their view jump there for about half a second.
  The picture goes back to Claude as an MCP image item. A stand-in MCP
  server returning a solid #FF8C00 PNG confirmed that headless Claude Code
  passes the image through: Jarvis answered "flat orange, about #FF8800".
