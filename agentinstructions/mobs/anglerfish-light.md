# The anglerfish lights the abyss

[agentinstructions](../README.md) / [mobs](README.md) / anglerfish-light

A mob that places real light blocks, and the three rules that keep that safe.

The lure is now a real light source, which is what the abyss band was waiting
for: sight is cut to six blocks down there, so the light arrives before the
fish does. That is the whole ambush, and it only works because the two features
landed together.

Minecraft has no dynamic lighting, so an entity that lights its surroundings has
to put a real block in the world and take it away again. That is cheap when it
happens rarely and ruinous when it happens every tick, because each change
relights the chunk — which is why the light is tied to **lurking** rather than
to being alive. A holding fish changes block seldom; a lunging one changes every
tick and would drag a relight behind it.

Going dark during the lunge turned out to be the better mechanic anyway. You see
a light in the dark, you swim towards it, and the light goes out.

Three rules keep a block-placing mob from being a menace:

- **Only ever light empty water or air.** Anything else is someone's block.
- **Only remove a light that is still ours.** Removing whatever happens to be at
  a remembered position is how a mob ends up eating a player's chest.
- **Put it out on the way out** — `remove()` covers death, despawn, chunk
  unload and commands alike, and a lit block missed by any of them would stay
  lit for the life of the world.

The position is deliberately not saved to NBT. On reload the fish lights its
lure again on the first tick, so losing the field costs nothing.
