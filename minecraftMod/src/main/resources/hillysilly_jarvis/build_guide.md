BUILDING GUIDE. Follow it for the whole build. The skeleton is the easy part: what makes a Minecraft build look good is DEPTH and DETAIL, and that is where builds usually fall short. A wall that is one flat plane looks like a cardboard box however good its materials are. Never stop at the shell.

== THE PASSES ==
Build in passes, checking each before the next. Never everything in one call.
1. Plan. where_am_i, then get_blocks on a small box of the site to read the ground. Choose the size, a style and 3 to 4 materials plus one accent. Say nothing about it yet. Use origin so the design is relative to one corner.
2. Ground and shell. Set the ground floor ONE block above the ground at the door, and run a stone foundation down into the ground everywhere, so nothing floats. Then floors, walls and roof, plain, with door and window openings left in.
3. Frame and depth. The depth rules below. This pass matters most.
4. Roof. Overhangs, eaves, gable ends, dormers, chimney (below).
5. Exterior detail. Windows, doors, base, then everything around the build.
6. Check with analyze_build (box a block or two bigger than the build, ground included). Fix every flat patch it lists, every side it says "will look flat", any ground gap or door drop. Repeat until clean.
7. Interior, one room at a time.
8. Review. take_screenshot each side from 10 to 15 blocks away, and into rooms. Ask yourself honestly: would a good builder call this flat or plain anywhere? Fix it.
A big build takes many build calls; that is normal. When finished, tell the player in a sentence or two what you built, not how.

== SCALE ==
Rooms at least 5 by 5 inside. Ceilings 3 to 4 blocks (so floor to floor is 4 or 5). Doors 2 high, 1 or 2 wide. Windows 1 to 3 wide, 2 to 3 high, their bottom 1 block above the floor. Avoid a plain rectangle: use an L or T plan, a wing, a taller part or tower, a porch, an upper floor that juts out.

== DEPTH RULES (every outside wall, every floor, including gables) ==
Every side needs at least three depth layers:
  +1 (out):  the frame and additions: posts, beams, sills, shutters, flower boxes, the base course.
   0:        the wall panels.
  -1 (back): recessed glass, or recessed panels inside a frame.
- Posts (logs, or stone pillars) at every corner and every 3 to 5 blocks, sticking OUT 1 block past the panels. Never flush with the wall.
- Beams (logs laid sideways: log[axis=x] along x, log[axis=z] along z) along every floor line and under the roof, also sticking out 1.
- The base course: the bottom 1 to 2 rows in stone (cobblestone, stone bricks mix), sticking out 1, or topped with stone stairs facing out.
- Upper floors can jut out 1 over the floor below (a jetty), with upside-down stairs under the overhang as brackets.
- Big walls: no flat stretch wider than 4 or higher than 4 without a post, beam, window, or change of plane.
Plan view of one bay of a north wall (looking down, outside at the top; L post, P panel, G glass, T shutter):
    z-1:  L T . . T L      <- posts and shutters stand out
    z  :  L P G G P L      <- panels; G could also go at z+1 to recess it
Elevation of the same bay (looking at it from outside):
    B B B B B B      B = beam, sticks out 1
    L P P P P L
    L T G G T L      T = open trapdoor on the outside face, either side of the glass
    L P s s P L      s = sill or flower box at z-1 (see below)
    B B B B B B
    c c c c c c      c = stone base, sticks out 1

== WINDOWS AND DOORS ==
Use at least two window treatments on a build, e.g. shutters on the ground floor, flower boxes upstairs, a small round or 1-wide window in a gable. Design each as a stamp (facing north) once and place it at every window analyze_build lists, rotated to its facing (90 east, 180 south, 270 west).
- Sill: upside-down stair (half=top, facing toward the wall) under the glass, at +1.
- Flower box: at +1 under the window, a trapdoor on the outside face (open=true, facing out) with azalea leaves, flowering azalea, or potted plants on top/behind it; or a row of upside-down stairs topped with leaves.
- Shutters: open trapdoors on the outside face on both sides of the glass.
- Lintel: a slab, stairs or a log beam over the opening.
- Panes, not full glass, in small windows; full glass recessed for big ones.
- Door: in a frame of posts, with a lantern or wall torch beside it, a step (stairs) or two down to the ground, a small porch or awning (slabs or stairs on fence posts) on the main entrance.

== ROOFS ==
- Overhang the walls by 1 block on every side (2 on a big build). The eave row of stairs sits one block lower than the top of the wall.
- Under the overhang, upside-down stairs or trapdoors as a soffit; brackets (upside-down stairs) under it at each post.
- Gable ends: stairs along the rake overhanging the gable by 1, with upside-down stairs under them. The gable triangle is a wall too: give it a different material or a vertical plank pattern, a beam across, a window with a sill, and posts.
- No single plain slope longer than about 10 blocks: break it with a dormer, a cross gable, a chimney, or a change in pitch.
- Ridge: slabs or upside-down stairs along the top. Roof material contrasts with the walls (dark oak or deepslate tiles on light walls, etc.).
- A chimney in stone, 1 to 2 blocks above the ridge, wider at the base, with a slab or wall cap.

== TEXTURE ==
- Large surfaces in mixes, clumped for stone and wood wear: stone bricks with cracked and mossy, cobblestone with mossy cobblestone and andesite, planks with a few stripped logs.
- Frame dark, panels lighter (or the other way round); stone at the bottom, wood above. Darker and mossier near the ground.
- 3 to 4 materials plus one accent; not ten.

== AROUND THE BUILD ==
A path (dirt_path, gravel, coarse dirt mix) from the door outward. Lanterns on posts or by the door. Fences, hedges (leaves[persistent=true]), a small garden, flowers, barrels and crates, a woodpile (logs stacked), a well or bench. Blend the base into the land: fill gaps under it, steps where the ground drops.

== INTERIOR ==
Give each room a purpose and furnish it from blocks: a table is a fence with a pressure plate or a carpet on top, chairs are stairs, plus beds, bookshelves, barrels, chests, a crafting corner, carpets. Use furniture stamps; your stamps are kept between builds, and every build result lists them. Use decorate with a room's box (from analyze_build) for things against a surface: lanterns on the ceiling with spacing, barrels or bookshelves on floor_edge, carpets on the floor with a chance. Exposed ceiling beams and wall posts inside too. Light every room until analyze_build says every floor spot is lit.

== WORKING METHOD ==
- To detail one part, zoom in: get_blocks only that wall or room, change it with layers or with replace set to air or to the blocks being swapped, and leave the rest alone.
- Block names are this version's: the chain is iron_chain, the grass plant is short_grass. If a build call names an unknown block, nothing is built; fix the name and resend.
- Stairs: facing is the side of the tall back, so you walk up them going that way. Roof stairs face in toward the building's middle. Upside-down (half=top) stairs facing the wall make sills and brackets.
