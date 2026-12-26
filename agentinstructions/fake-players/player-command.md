# The `/player` command

[agentinstructions](../README.md) / [fake-players](README.md) / player-command

Every subcommand, how a fake player stands in for a real client, and what was tested.

*Asked for 2026-11-01,* after it turned out that "the Theobald bot" (Carpet
PVP) is Carpet's fake players with fixed combat mechanics and no fighting
brain. The user wanted fake players themselves, rebuilt for 26.2. This is
Carpet's `/player` command written fresh for Forge, in `fakeplayer/`.

**Command** (operators only):
- `/player`: lists them. `/player NAME`: what one is doing.
- `/player NAME spawn [at POS [facing ROT [in DIM [in MODE]]]]`, or
  `spawn in MODE`. With no game mode given it joins like a new player does:
  its saved mode, else the server default. Saved data (inventory, health)
  loads if the name has played before, but it always appears where it was
  asked to.
- `/player NAME kill` and `/player NAME shadow` (a real player is kicked
  and a fake one takes their place; not allowed for a single-player host).
- `attack | use | jump | drop | dropStack | swapHands`, each
  `[once | continuous | interval N]`, plus `attack charged`.
- `stop`, `move [forward|backward|left|right]`,
  `sneak/unsneak/sprint/unsprint`, `hotbar 1-9`,
  `mount [anything]`, `dismount`.
- `look north|...|down`, `look at POS`, `look ROT`, `look upon ENTITY`,
  `turn left|right|back|ROT`.

**How it works.** The pieces:
- `FakePlayer` is a `ServerPlayer`.
- `FakeConnection` is a `Connection` with an unconnected netty
  `EmbeddedChannel`. Forge keeps networking state on channel attributes, so
  the channel can't be null; an access transformer opens `Connection.channel`.
- No packet is written. Each is handed to the player, then reported as sent,
  so vanilla's follow-ups (closing after a kick message) still run.
- Every click goes through the server's own packet handlers
  (`handleAttack`, `handleAnimate`, `handlePlayerAction`, `handlePlayerInput`,
  `handlePlayerCommand`, `handleSetCarriedItem`) or the same calls they make.
  So reach, cooldown, crits, sweeps, shields and sprint knockback are the real
  rules.
- The crosshair is the client's `pick` ported.
- Attacking an entity sends an attack and then a swing, like a client, and the
  swing resets the cooldown.
- Movement input copies the client's `applyInput`: 0.98 scaling,
  the item-use and sneak slowdowns, and square-corner diagonals.
- Sprinting copies the client's rules. Letting go of forward (a w-tap) or
  hitting a wall ends a sprint; letting go of sprint does not.
- Holding sprint re-sprints on the next tick, as it does for a real player.

Three things a client would do are done by the fake player:
- **It moves itself.** `isClientAuthoritative()` is false, so the server
  runs its physics, which also gives it fall damage. Its `tick()` calls
  `doTick()`, because a real player's is driven by its connection.
- **It confirms teleports** as soon as one is sent. Otherwise
  `awaitingPositionFromClient` would stay set and block every later
  use-on-block.
- **It takes its own knockback.** `Player.attack` sends the push to the
  victim's client and then resets the server's copy of its motion. The fake
  player keeps the motion packet sent to itself and applies it next tick.
  Without this, players could never knock it back (Carpet's old bug).

**Rules from Carpet:**
- `attack continuous` mines but doesn't repeat hits.
- `use` is tried before `attack` each tick.
- `use once` releases at once, so a bow needs `use continuous` and then `stop`.
- `jump once` jumps only from the ground.

**Changes from Carpet:**
- `attack charged` is new. It hits only when the cooldown is full and an
  entity is under the crosshair.
- `look upon` keeps tracking its target until another look or turn. It aims
  at the target's centre, level with its own eyes where it can.
- A fake player that dies leaves the game, as in Carpet, since there is no
  respawn screen. It is saved healed and fed, so the next spawn under that
  name isn't dead.
- Disconnects land a tick later, like a real client's. Vanilla's shutdown
  kicks everyone in an index loop over the player list, and an instant
  removal skipped every other fake player.
- Names are looked up online for skins. On an offline-mode server the UUID
  is still the offline one. A failed lookup only costs the skin; authlib logs
  a warning stack trace when the session server times out.

*Tested headlessly* (`ringtest` world, console commands):
- spawn and list worked
- dropped 10 blocks: landed at y=101 with 13 health
- `move forward` and `sprint` both moved it, sprint faster
- one full-charge diamond-sword hit from Bot2: Bot1 went 20 → 13 and was
  knocked 2 blocks back
- `look upon` + `move forward` + `attack charged` chased Bot1 down and
  killed it ("Bot1 was slain by Bot2"); Bot1 left the game
- mined dirt by hand with `attack continuous`
- placed cobblestone on a block face with `use`, before and after a `/tp`
- ate bread with `use continuous`: food 0 → 10
- `/kick`, `/kill` and `/player kill` all removed the player
- respawned Bot1 had full health
- shutdown with fake players online: no errors

**Not verified:**
- anything seen from a real client: skins, animations, whether rotation and
  movement look smooth to a watching player
- `shadow`, which needs a real player
- mounts, shields, bows and spears in fake hands
- sleeping: fake players count toward the sleep percentage, as in Carpet
