# Unlocks

[agentinstructions](../README.md) / [transformations](README.md) / unlocks

The Saiyan advancements, the brewing lock, and Enhanced Glowstone.

## Awakening and the brewing lock

**agent instructions** the first transofmrations can only occur after the palyer has enetered ring 3

**Unlocks** (`transform/SaiyanAwakening`). The user wants each level locked
behind an achievement, with brewing refused until it is earned; so far only
Super Saiyan's unlock is decided, and the rest are to come. The Saiyan
advancement tab (hand-made files in `data/hillysillymod/advancement/saiyan/`,
gold-block background) has a root earned by taming an animal ("Saiyan Blood")
and **Super Saiyan**, a challenge with an `impossible` criterion that only
code grants. The first time any tamed animal with an online owner dies, by
anything, the owner gets both advancements, the Super Saiyan effect for 10
minutes (a potion's worth) and is transformed on the spot with the sound.
After that, the potion is theirs to brew, and so is Super Saiyan 2's, which
the user put behind the same advancement. The lock: while a non-creative
player has a brewing stand open, a locked form's ingredient (gold block for
Super Saiyan, Enhanced Glowstone for Super Saiyan 2;
`TransformationContent.ingredient`) in its ingredient slot is
put back in their inventory with "You haven't unlocked Super Saiyan yet". It
is checked each tick, which covers every way of putting it there. It does not
cover a hopper feeding a stand, or a potion someone else brewed; a drink-time
lock would close that if wanted. Blue and Ultra Instinct are unlocked until
their advancements exist; each is one entry in `UNLOCKS`.

## Enhanced Glowstone

**Enhanced Glowstone** (`enhanced_glowstone`, uncommon): glowstone dust with a
diamond on each side (` D / DGD / D `, a hand-made recipe), the user's
replacement for the lightning rod as Super Saiyan 2's brewing ingredient.
Plain glowstone would have read as vanilla's strengthening, which these
potions do not have. Its sprite is vanilla's glowstone dust, 20% brighter,
with a few diamond glints and a small diamond gem at each side, in the
diamond sprite's own colours, painted by `paint_transformation_aura.py`.
**Verified** on a dedicated server: a brewing stand turned a Super Saiyan
potion and Enhanced Glowstone into `super_saiyan_2`, and the recipe loads. **Verified:** both
advancement files load on a dedicated server without errors. **Not verified
in play:** the awakening (it needs a player and their pet) and the lock.
