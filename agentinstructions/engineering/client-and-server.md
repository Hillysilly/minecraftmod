# What the client is allowed to know

[agentinstructions](../README.md) / [engineering](README.md) / client-and-server

The rule that has cost the most time: a client-side entity does not know its AI state, and mod classes must not use `@OnlyIn`.

A renderer runs on the client and reads a client-side copy of the entity. Most
of what it needs is replicated for free — position, health, rotation, whether it
is in water — but **AI state is not**. `getTarget()` in particular exists only
on the server, and a client entity asked for one always answers "none", with no
error and no warning.

That is a trap this project walked into three separate times before it was
noticed, because it fails silently and only in a place headless testing cannot
reach:

| mob | flag | what it meant |
| --- | --- | --- |
| Sea Dragon | `jawOpen` | the jaw was shut in every frame anyone ever saw |
| Shark | `isFrenzied` | the faster tail stroke for wounded prey never played |
| Crab | `hasTarget` | the raised claws — its only warning — never came up |

All three now publish the flag through `SynchedEntityData`, set once per tick
in `customServerAiStep` - `DATA_HUNTING`, `DATA_FRENZIED` and `DATA_ANGRY` -
which is the same pattern the newer mobs were written with from the start:
`DATA_LURKING` on the anglerfish, `DATA_BOLD` on the barracuda and
`DATA_WITHDRAWN` on the hermit crab. Six synched flags, and every one of them
is a model asking a question only the server can answer.

**The rule:** if a model reads it, either derive it from something already
replicated (tick count, health, delta movement) or sync it explicitly. Never
read AI state in `extractRenderState`.

## Bug: `@OnlyIn` on a mod class

## Client crash on launch

**Showed as:** `runClient` failed; headless server always passed

**Cause and fix:** `@OnlyIn` on mod classes is forbidden in this Forge — it throws when the class is read, which only ever happens on a client
