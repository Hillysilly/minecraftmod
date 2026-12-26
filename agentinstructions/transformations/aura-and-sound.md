# Aura and sound

[agentinstructions](../README.md) / [transformations](README.md) / aura-and-sound

The flame drawn round a transformed body, its particles, and the synthesized sound.

## The flame and the particles

The aura is a flame and particles. The flame is drawn the way vanilla draws
a burning mob: upright sheets turned to face the camera, from
`RenderAvatarEvent.Post` where the pose stack is at the player's feet. One
sheet, 2.0 by 3.2 blocks, stands behind the player at full strength, and a
fainter, smaller, mirrored one stands in front on a different frame, so the
two never flicker together. Both cycle through the 8 frames of
`textures/entity/transformation_aura.png` at 1.5 ticks a frame. The sheet is
white on clear and drawn through the charged creeper's pipeline (additive,
full bright, no culling), so a vertex colour turns it into each form's
colour and it glows in the dark. Super Saiyan 2 and Blue burn 12% bigger.

The sheet is painted by `python_scripts/paint_transformation_aura.py`
(pass a path to also get a gold preview with a player-sized block in it).
Each frame is 32x64: a body that hugs the player up to their shoulders, five
tongues that lick above the head and sway, and streaks rising inside it. The
edge is bright and the inside dim, so the player shows through. Every moving
term turns a whole number of times over the 8 frames, so the loop has no
seam. A first version, two swirl shells (the player mesh inflated and drawn
with `creeper_armor.png`), was replaced the same day because the user wanted
the aura shaped like fire.

The particles are coloured dust and mob-effect swirls in the same colours,
plus an accent per form: flame at the feet for Super Saiyan, electric sparks
for Super Saiyan 2, soul flame for Blue and end-rod glimmers for Ultra
Instinct. In your own first-person view they are thinned out and kept below
the eyes.

| Form | Aura | Accent |
|---|---|---|
| Super Saiyan | gold `#FFB300` | pale gold, flame |
| Super Saiyan 2 | gold `#FFC81E` | lightning sparks |
| Super Saiyan Blue | blue `#1E90FF` | cyan, soul flame |
| Ultra Instinct | silver `#B8C6FF` | white, end rod |

The flame sheet was rendered and looked at before shipping. **Not verified
in play:** everything visible, so the flame's size, whether the front sheet
at 30% washes out the player, the flicker speed, and the particles. The
strengths are a first guess.

## The sound

**The transform sound** (`sounds/transform.ogg`, the mod's first custom
sound, registered as `hillysillymod:transform` in `TransformationContent`
and listed in a hand-made `sounds.json`). It plays to everyone nearby on
transforming and on rising to a higher form, not on powering down, a little
higher in pitch each form up. The user asked for the energy sound pulled from
a video; that was not done (the anime's audio is copyrighted and ripping from
YouTube is against its terms), so the sound is synthesized instead by
`python_scripts/make_transform_sound.py`: 2.6 s, mono, a rumble and a
climbing buzz-chord hum swelling with a rising whine and thickening crackle,
a burst of noise and a falling boom at 1.5 s, then a decaying tail. Replacing
the `.ogg` with any other mono Ogg Vorbis file changes it with no code change.
The script needs numpy and soundfile, unlike the rest of the generator, and
the `python` on PATH here is MSYS's, which has no wheels for them; it was run
from a venv made with the Windows Python 3.10
(`%LOCALAPPDATA%\Programs\Python\Python310`). Its loudness was measured (it
builds to the burst and decays as intended) but nobody has listened to it.
