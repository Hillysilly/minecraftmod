# Chunks that stopped loading (20 Sep 2026)

[agentinstructions](../../README.md) / [deep-sea](../README.md) / investigations / missing-chunks

A view-distance ceiling sent from the server threw away chunks the client was still being sent.

**Mine, and a bad one.** Symptom: entering the Deep Sea is fine, then after
moving around, chunks stop arriving and leave holes that do not heal.

The draw ceiling was the cause. The first version sent
`ClientboundSetChunkCacheRadiusPacket` from the server, which looked tidy - it
touches no settings and needs nothing given back. What it actually does is
resize the **client's chunk storage**, and the server went on sending at its
own view distance. So every chunk past the ceiling arrived, failed
`ClientChunkCache`'s range check and was thrown away:

```
[Render thread/WARN] ClientChunkCache: Ignoring chunk since it is not in the
view range: -17, -4
```

**2,577 of them in one session.** The server then believed the client had
those chunks and never sent them again, so the holes only healed by travelling
far enough to be re-tracked.

## Fixed

The ceiling writes `Options.renderDistance` again, which is where it started
and where it should have stayed. The client's storage is sized from what the
*server* says, and with the option written the server only ever sends less:

* **Single-player.** `IntegratedServer.tickServer` copies the client's render
  distance onto the player list every tick, so the server follows the ceiling
  down and broadcasts the matching radius itself. Storage and sends agree.
  (This is also why the server-side `PlayerList.setViewDistance` route cannot
  work here - the integrated server overwrites it on the next tick.)
* **A real server.** The client asks for less than it is offered, which is the
  ordinary case for anyone playing below the server's view distance. Storage
  stays sized to the server's radius and nothing is dropped.

The known cost of writing the option is that it flips the graphics preset to
Custom as a side effect, so the preset is saved and restored alongside the
distance - after it, because applying a preset re-applies every value in it.
One edge remains: killing the game outright while in the dimension can persist
the clamped distance, since Minecraft saves options on shutdown. Quitting to
the title first restores it.
