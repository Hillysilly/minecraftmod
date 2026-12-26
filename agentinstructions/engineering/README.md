# Engineering

[agentinstructions](../README.md) / engineering

How the project fits together, and the rules every feature has to follow.

## Design

```
python_scripts/*.json  -> generate_ore_mod.py -> minecraftMod/src/main/resources/ -> the mod reads
                                                 textures, models, data,             the definitions
                                                 definitions                         at startup
```

- **The generator** (`python_scripts/orekit/`) is plain Python with no dependencies. It writes
  files, and keeps a manifest (`orekit-manifest.json`) so that it can delete what it no longer
  makes. Files made by hand are left out of the manifest.
- **The mod** has one package per feature. `HillysillyMod` registers them all.
- **Client code** lives in `client/` and in each entity's renderer and model, reached only behind a
  dist check.

## Rules

1. **A client entity does not know its AI state.** Sync what a model needs, or derive it from
   something already replicated: [why](client-and-server.md).
2. **Never put `@OnlyIn` on a mod class.** This Forge throws when it reads one, and only a client
   ever does.
3. **A server that boots clean proves nothing about how things look.** It loads no textures and no
   models. Only `gradlew runClient` does.
4. **Static fields initialise in source order.** A list that a registration fills has to be
   declared above it.
5. **A HUD layer that fails to insert only logs a warning.** Look for `Expected layer` in
   `latest.log`.
6. **Leave the source compiling.** The user may build at any moment, and a failed build empties the
   class output.
7. **Two lists of the same thing is one too many.** Register through one call, or write names once
   in the generator and read them in the mod.

## Pages

| Page | What is in it |
| --- | --- |
| [client-and-server.md](client-and-server.md) | The rule that has cost the most time: a client-side entity does not know its AI state, and mod classes must not use `@OnlyIn`. |
| [build-and-run.md](build-and-run.md) | Class output that disappears, headless server habits, and console commands that throw. |
| [tooling.md](tooling.md) | Checks and drawing helpers that caught real faults, and where each one is useful. |
