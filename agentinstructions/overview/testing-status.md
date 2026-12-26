# What is verified, and what is not

[agentinstructions](../README.md) / [overview](README.md) / testing-status

What the automated checks reach, what only playing can answer, and what playing found the first time.

Every change has been run through: generator clean, `gradlew build` clean, and a
headless `runGameTestServer` confirming registration, data-pack load and recipe
counts. Textures have been rendered and looked at before shipping. Model
geometry has been measured.

**What that cannot reach:** a headless server has no renderer and no player. So
the following remain unexercised in play — every model in motion, every set
bonus firing, both harpoons attaching and reeling, the tortoise's belly rule, the
typhoon's gale and orbit, the eel's arc, the dragon's size roll, and every
tooltip. The `@OnlyIn` crash is proof of how wide that gap is: every server check
passed while the client was broken.

The newest work sits almost entirely inside that gap and is worth naming, since
none of it can be checked by anything already run: the twelve-block placed
staff and its four models, the flourished caps, the fog and its blend, the
anglerfish's lure light, the action-bar refusal, both effect icons, **the 3D
tridents** in the hand and in flight, and above all **the electrocuted
hearts** - a hand-copy of vanilla's heart layout drawn over vanilla's own,
where being one pixel out reads as a glitch and nothing headless can say
whether it is.

The three new weapon classes land here too, and unevenly. Their numbers are
arithmetic and their tags, recipes and smithing chains are all things a data
pack load will refuse if they are wrong - so the loading half is genuinely
checked. What is not is everything that happens after: whether a dagger at 2.0
swings a second actually feels like a dagger rather than a fast sword, whether
the scythe's reach reads as anything at all given it has none, and the entire
boomerang - the arc, the turn, the catch, the spin, whether piercing a line of
mobs is as good as it sounds, and whether the thing comes home to a player who
has kept running. Nothing headless can answer any of it.

**The client has now been run, on the ritual, and it found in minutes what
none of the checks below could.** This is the first entry in these docs written
after playing something rather than before, and it went exactly as this page has been
predicting: two faults, neither reachable by anything headless, both obvious the
moment a person looked. Acid glue was registered, craftable, textured, modelled
and **absent from the creative tab**, because the tab named its one-off items by
hand and nothing checked that list against the registrations. And the third
shelling stage left its bare mithril on the armour's brightest pixels, so it
read as a hole in the texture - a defect with no expression in any file, only in
the rendered result.

Both are fixed, and both fixes were to the *class* rather than the instance: the
one-off items now register through one call that also adds them to the tab, so
forgetting is no longer possible, and the mask is ranked on brightness as well
as noise. What is worth recording is the ratio. Every automated gate passed on
this feature - generator, build, gametest, asset references, language keys,
startup contract - and the first five minutes of play produced two bugs.

**The rest of the ritual is still almost entirely in this gap.** What is
genuinely checked is real but thin: the generator is clean,
the build is clean, the data pack loads, the recipe count went up by the two
recipes it should have, every equipment asset's texture reference resolves,
every language key the two Java classes ask for exists in the generated file,
and both halves of the runtime contract print at startup - the config found its
index and every item id in it resolved. That last one matters, because a
missing id turns the ritual off with nothing but a log line.

What none of that touches is the entire feature. Nobody has clicked an armour
stand. Not one of the three part-shelled looks has been seen on a stand, and
they are the only reason the equipment-asset trick was worth doing. The
interception has never had to share a stand with vanilla's own behaviour, which
is the part most likely to be wrong, since the rules about which clicks to take
were reasoned out from vanilla's source rather than tried. The five minutes have never elapsed. The
tooltip's clock has never been read. Whether a piece survives a chunk unload
mid-cure, whether it survives a relog, whether the stand's equipment actually
re-syncs when the component is rewritten - all of that is a `runClient` away
and unknowable until then.

The eel rod is the argument for closing this gap rather than living with it.
Every check in this list passed on it - generator clean, build clean, gametest
green, every reference resolving - while the feature did nothing whatsoever in
play.

`gradlew runClient` is the only thing that closes it.
