# Longer nights

[agentinstructions](../README.md) / [rings](README.md) / longer-nights

The further out, the longer the night, without touching the world clock.

Added 2026-11-01 (`ring/RingTime`, `ring/RingNight`, one access transformer
line). The user's formula: with the day as `t` in [0, 1) and `n = ring + 1`,
the time it looks like is `t' = t^n / (t^n + (1-t)^n)`.

**`t` is measured from midnight** (vanilla tick 18000), which is my choice,
not the user's. The curve is flat at 0 and 1 and steep at 0.5, so whatever
sits at `t = 0` is where the sky lingers. From midnight, that is the dark,
and the day rushes past. From vanilla's tick 0 (sunrise) the flat parts would
sit at dawn and ring 1's nights would be *shorter* than vanilla's (31% of the
day against 42%). Midnight, noon and the length of a day are the same in
every ring, and the day count is kept, so moon phases change on the same
nights. Night here is vanilla's 13000 - 23000:

| ring | 0 | 1 | 2 | 3 | 5 | 10 |
| --- | --- | --- | --- | --- | --- | --- |
| share of the day that is night | 42% | 68% | 78% | 83% | 89% | 94% |
| sleeping wakes you at real tick | 0 | 2,785 | 3,827 | 4,362 | 4,904 | 5,401 |

**How, given one clock per dimension.** 26.2 moved time into world clocks,
timelines and environment attributes. The clock is never touched; what reads
it is:

- **The sky, per player.** Every tick, a player outside ring 0 (in a level on
  the Overworld clock) is sent their own `ClientboundSetTimePacket` with the
  Overworld clock at their ring's time and their ring's *rate* (the curve's
  slope, n at noon and 0 at midnight), so the client moves it at the right
  speed between packets. The client draws sun, moon, stars, sky colour,
  daylight and the clock item from that, with no client code. Vanilla sends
  the clock only on login, dimension change and time changes, so nothing
  overwrites it in between, and the next tick puts it back if something does.
  A player going back to ring 0 gets one packet with the real clock.
- **The world, by position, on the server.** `ServerLevel` has a public
  `setEnvironmentAttributes`, so on level load the system is rebuilt as
  vanilla builds it (dimension, biome, timelines, weather), with two
  positional layers around the timelines for every attribute an Overworld
  timeline drives. The first notes the value going in. The second, outside
  ring 0, samples the same timelines at the ring's time from that value. It
  does that through per-ring samplers that read a `ClockManager` showing the
  ring's time. Everything vanilla asks *with a position* then follows the
  ring: monsters burning, villager and baby-villager schedules, bees, cat
  gifts, eyeblossoms, creaking, turtle eggs, surface slimes, daylight
  detectors. Dimension-wide reads skip positional layers and get the real
  time, which keeps `Level.skyDarken`, `/time` and the like on the real clock.
- **Monster spawning.** `Monster.isDarkEnoughToSpawn` reads
  `Level.skyDarken`, one number per dimension. On
  `MobSpawnEvent.SpawnPlacementCheck`, for a MONSTER-category type in an
  outer ring whose ring darkness differs, the spawn rules are run again with
  `skyDarken` (now public through the access transformer) set to the ring's
  darkness and then put back. Rerunning the whole rule rather than only the
  darkness keeps every mob's own logic: slimes, drowned, this mod's mobs.
- **Beds.** `SleepingTimeCheckEvent`: in an outer ring, where the bed rule is
  `when_dark`, you may sleep if it looks dark where you are (ring darkness
  >= 4, vanilla's test). It is the same check that throws you out of bed in
  the morning. `SleepFinishedTimeEvent`: everyone wakes when it looks like
  sunrise to the sleeper furthest out; anyone further in wakes a little
  later in their morning.

Only the Overworld clock is warped, which covers the Overworld and the Deep
Sea (its dimension type uses the Overworld clock and timelines). The Nether
and End have no day. Still on the real clock, because they read
dimension-wide values: phantoms, village sieges, raids and anything else
that asks `isDarkOutside()` without a position.

**Verified headless** (fresh world, deleted afterwards): with the clock
stopped at real tick 3000 (9 am), a zombie on the surface at spawn burned
(20 -> 9) while one at x 8000 (ring 3, where 3000 looks like 20,754, night)
kept all 320 of its ring-3 health. At real 6000, noon in every ring, the
ring-3 zombie started burning (320 -> 309). The numbers in the table come
from the formulas, checked in Python. **Not verified:** everything that
needs a client or a player. That is the sky itself (whether the per-player
clock packet draws a smooth sky, and whether anything else on the client
fights it), spawning density in outer rings, and beds. Watch the sky on
walking across r = 2,500 at dusk: it should jump to ring 1's time.
