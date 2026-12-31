# Tools and scripts

[agentinstructions](../README.md) / [ai-player](README.md) / tools-and-scripts

Every tool each model has, the mining patterns, and how Claude automates a job with a script.

## Tools

| Tool | Who | Does |
| --- | --- | --- |
| `look` | both | a fresh world update |
| `find_blocks` | both | nearest blocks of a kind that it sees or has seen |
| `view_blocks` | both | a small map of blocks, layer by layer; what it has not seen says `unseen` |
| `say` | both | speaks in chat |
| `set_goal_status` | both | marks a goal |
| `set_goals`, `set_plan` | strategist | replaces the goals or the plan |
| `save_note` | both | remembers a fact (at most 40) |
| `save_script`, `script_help` | both | saves a script (at most 40); explains the format, or shows a saved one. Only the strategist is offered [code](#code) |
| `ask_strategist` | operator | asks for a new plan |
| `feel_about` | operator | what it thinks of a player, and why: [talking](models-and-sessions.md#talking-with-players) |
| `ignore_mobs` | operator | overrules the reflexes about [monsters that do no harm](fighting-and-reflexes.md#monsters-that-cant-get-here) |
| `set_tactics` | operator | how it fights: [fighting](fighting-and-reflexes.md) |
| `stop` | operator | drops the task and the queue |
| the orders below | operator | start a task, or add it to the queue with `queue` |

## Orders

An order is JSON, the same in a tool call, a script and `/aiplayer do`:

| `do` | Arguments (default) |
| --- | --- |
| `goto` | `x` `z`, or `x` `y` `z`, or `target`; `range` (1), `dig` (true) |
| `follow` | `target`, `distance` (3) |
| `mine_blocks` | `blocks`, `count` (1), `radius` (24, at most 48), `caves` (true) |
| `mine_pattern` | `pattern` and its arguments, below |
| `collect_items` | `radius` (16), `back` (an item id: something it threw away itself and wants again): what is hard to come by first, then the rest. With a full pack it throws junk out to make room for the former, and names what it left |
| `attack` | `targets`, `radius` (32), `count` (0: until none is left; the text says to order the whole number at once, since Sonnet once planned "one at a time" and had 4 pearls after 25 minutes, against 10 endermen in 5 minutes with one order) |
| `retreat` | `distance` (24) |
| `place_block` | `block`, `x` `y` `z` |
| `use_item` | a right click, [below](#using-items) |
| `craft` | `item`, `count` (1): makes the in-between items and the crafting table too |
| `smelt` | `item` (what goes in or what comes out), `count` (all), `wait` (true in a script, false as a tool): makes a furnace, finds fuel; if it is in a furnace nearby already, waits there and takes it out; [cooks by itself](#no-standing-around) |
| `open_container` | `x` `y` `z`, `take`, `put` (neither: take everything) |
| `loot` | `structure` (the nearest), `anyway`: goes through a structure it has seen, see [looting](#looting) |
| `enter_portal` (or `goto` onto a portal block) | goes through the nearest lit portal, Nether or End (`goto` walks up to one that is further off first); it looks for the portal when its turn comes, not when it is queued, and steps out first if it has only just come through; for the Nether it first wants gold armour, 64 blocks and 8 food; out of the Nether it doesn't go with food still cooking and little to eat, or hurt into the night; unless `anyway`. Checked when its turn comes, so a queued one is checked too |
| `explore` | `find`, `direction`, `distance` (256), or `x` and `z` in place of the last two: one way, or towards there, until it sees a block, creature, structure or biome. In the Nether each leg of 48 blocks ends in a cavern: `goto` may tunnel past what is looked for. A search for farm animals that finds none names the salmon or cod it passed. It takes the names Claude uses (`nether_fortress`, `desert_temple`), counts a fortress coming into view when told to look for `nether_bricks`, and refuses names the game has nothing for, such as `cave`. In the Nether with fewer than 40 blocks to build with it first digs until it has 48 |
| `drop_items` | `item`, `keep` (0), `anyway`: with several sorts of potion or book in the pack a bare `potion` drops nothing and asks which, since a potion of fire resistance once went out with the water bottle; of blocks to build with 64 always stay in the Nether and the End, 16 in the Overworld; it leaves what it threw out alone for five minutes. It refuses to part with what the way to the dragon needs (`Kit.needed`: eyes, pearls, blaze rods and powder, diamonds, arrows, the last bed, boat, bow, shield, bucket, sword and pickaxe) unless told `anyway`; an order that fails on a full pack names what is of least use in it (`Kit.full`) |
| `equip` | `item` (a piece of armour is put on, anything else held), or `armor` for the best armour it has |
| `eat` | |
| `run_script` | `name`, `args` |
| `trade`, `librarian` | [villagers](#villagers) |
| `enchant`, `anvil`, `brew` | [enchanting and brewing](#enchanting-and-brewing) |
| `farm`, `breed` | [food that doesn't run out](#farming-and-breeding) |
| `barter` | digs a hole two by two and two deep, throws gold in, and feeds the piglins that go in after it from the edge, one ingot at a time (6 seconds each); picks up what they throw back. Makes ingots of nuggets first. `count`, `until` it carries such as `fire_resistance`, `until_count`, `pit` false to leave them where they stand. `mine_blocks` leaves gold alone while a piglin is within 16 blocks. A fight with a blaze begins with drinking that potion, if it carries one |
| `sail`, `ride`, `dive` | [other ways of getting about](#boats-horses-and-diving) |

A coordinate is a number, or `"~5"` for 5 from where it stands when the step begins. A target is an
id (`#123`), a player's name, a kind of mob (`zombie`) or `hostile`; `attack` works through its list.

**A full pack** (`Kit.tidy`). When it fills up while mining, junk goes out by itself: seeds, dyes, rotten flesh and the
like, then the smallest heap of rock as long as 64 blocks to build with stay. What the order is for is never thrown out.

**Armour** (`Kit.wearBest`): every two seconds it puts on what is better than what it wears, or as good and with over 20 more uses left; in the Nether one piece of
gold stays on, or goes on.

### Using items

There is one tool for everything a right click does, instead of one for each trick. Buckets, flint and
steel, beds, levers, bows, ender eyes, bartering and filling an End portal all go through `use_item`:

| Argument | |
| --- | --- |
| `item` | what to use; left out, whatever is in hand |
| `x` `y` `z`, `face` | the block to click, or the empty space to use it into |
| `block` | instead of `x` `y` `z`: the nearest block of a kind, such as `lava` to fill a bucket at |
| `target` | a creature or `end_crystal`; a bow is aimed at it, from a perch it builds if it must |
| `look` | up, down, a compass direction or `ahead`, for things used into the air |
| `hold`, `times` | seconds to hold the button; how often |

It walks to where it can click. With `block` it goes on to the next one when it can't get at the nearest, and digs
to one only when it can walk to none. Asked to fill a bucket it already has full, it is done. It reports **what changed**: the block before and after, what is in
hand now, what the game wrote on screen, and which way something thrown flew. Claude works out the
rest, such as where a stronghold must be from two thrown eyes.

**An eye of ender on a portal frame** is refused when that frame has one already, since the click would throw it away
instead. The report says which frames are still empty.

Water and lava that only run from a source are called `flowing_water` and `flowing_lava` everywhere,
because a bucket can't be filled from them.

**A bed** takes two free blocks in a row, so with a bed in hand `use_item` and `place_block` pick the spot themselves
(`BedTask`), near the place given, and say so when there is none. In the Overworld it is used as soon as it stands, so that it is
where the player comes back to; Ben once went into the End with its new bed unused beside the portal.

An order gets a tool of its own only when a click can't express it, as with menus and walking.

### Mining patterns

| `pattern` | Arguments (default) | Shape |
| --- | --- | --- |
| `box` | `x1` `y1` `z1` `x2` `y2` `z2` | everything between two corners, top layer first |
| `tunnel` | `direction`, `length` (8), `width` (1), `height` (2) | straight ahead |
| `stairs` | `direction`, `to_y` | a staircase up or down |
| `strip` | `direction`, `length` (16), `branch` (6), `spacing` (3) | a corridor with side branches |
| `custom` | `offsets`: `[[x, y, z], ...]` | any shape, from the start position |

A pattern without `x` and `z` starts where the bot stands when its turn comes, not where it stood when it was queued. At most 4,096 blocks each. Blocks that touch lava are skipped, and the report says how many. Tunnels,
stairs and strip mines also take the ore they uncover in the walls.

### Not dropping what is getting on

A new order without `queue` is refused while the running one is still moving or digging, unless it says `because`: what has changed. So is `stop`.
Exceptions: `retreat`, `shelter`, `eat`, `equip`, an `attack` while something is after it, and the first 20 seconds after a new plan. Haiku used to
break off good walks because they led away from the goal first.

While `attack ["ender_dragon"]` or the script `dragon` is fighting the dragon, anything that takes the legs away is refused outright, whatever
the reason given: Sonnet once sent Ben to stand beside the fountain, where the dragon landed on it. `DragonFight` eats and heals out of the
dragon's way by itself. Other orders are taken again once nothing has come of it for six minutes; the script can be stopped with a reason.

### Looting

`loot` (`LootTask`) walks a structure room by room (roofed spots at least 6 blocks apart, then the open ones), opens each chest it comes to see
and breaks chest minecarts, and takes all but rubbish. When short of food it takes hay bales, and gold blocks otherwise. It never opens a chest it has used before, nor one
outside a structure, which may be somebody's. Buried and sunken chests it does not find by itself.

What each kind of structure has, where in it, and what guards it is in `loot.json`, by the start of its id. The update adds that text to a
structure within 64 blocks, so the models hear it when it matters. Whether to go is theirs to decide. What the chests hold was checked
against the game's own loot tables (26.2).

### No standing around

- **Smelting** goes on without it (`Furnaces`). `smelt` fills the furnace and is done; the bot fetches the lot when it is ready and
  within 24 blocks of its way (64 when idle), and takes its own furnace along. `craft` fetches it first if that is what is
  missing, or what was asked for. `open_container` on a furnace whose own batch still cooks waits beside it for up to 100 seconds, then
  takes everything; with longer to go it leaves it shut. A walk of more than 48 blocks with fewer than 6 meals is refused while food is cooking close by,
  unless `anyway` is true. A second thing to
  smelt gets a furnace of its own, or waits. A furnace only cooks while somebody is within simulation distance. The update lists what is cooking.
- **Nights:** in its `shelter`, with a pickaxe, 10 health and some food, it digs a staircase down to y 16 and strip mines there
  till morning, making itself a new stone pickaxe when the last one breaks. Below 10 health it digs in again and heals.

### What it put down, and what it carries

- **It keeps count of where it has looked for a fortress** (`Searched`, in the memory file, vanilla only): the Nether has one fortress or
  one bastion to every square of 432 blocks, and each update there says how much of the squares round it has been looked into and
  which parts are left. A patch of 48 blocks counts once 3 of 48 lines from its eyes, up to 80 blocks long, get into it, so a tunnel
  counts for nothing, and the update says so while it is in one. In a test it turned off 140 blocks short of a fortress, in the right square, having lost count. Which way to go
  is still the models' affair.
- **And of the parts of a fortress it has looked into** (`Halls`, same file): the update lists parts seen or walked past but not looked into, nearest first. On
  December 30 it searched the same arms for the spawner until it died; both were right above where it had stood. Where the spawner is it is not told.
- **It remembers its places** (`Places`, in the memory file): crafting tables, furnaces, chests, barrels and beds that it put down or
  used, up to 60. `craft` and `smelt` walk back to one within 32 blocks if there is none nearby and none in the pack.
  Having slept in a bed, it is told that the bed still stands there if it carries no other: it left two behind that way.
- **It tidies a full pack** (`Kit.tidy`): junk first, then gear it has better of, such as a second sword or a third pickaxe. It
  does so every two seconds with no slot free, and before it crafts or opens a container. One piece of gold armour stays.

### Villagers

- **`trade`** (`buy` or `sell`, `count`, `villager`, `max_price`) asks villagers and wandering traders within 48 blocks in turn, opens
  doors on the way, and trades until it has enough or a side runs out. With neither it reports what the nearest one offers.
- **`librarian`** (`books`, `max_price`) gets a particular enchanted book. A villager without a trade becomes a librarian when
  a lectern goes down beside it, and forgets that when the lectern goes, as long as nobody has traded with it. So: lectern down, read the
  offers, lectern away, until one of the books is there; then it buys it, and the villager sells it for good. One particular
  enchantment takes about 60 tries of 5 seconds, a list is quicker. In tests: unbreaking 3 out of a list of four after 6 tries.
- The update shows each villager's trade and level.

An item name can be an enchantment (`mending`, `protection_4`: a book with at least that) or a potion (`fire_resistance`)
in every order that takes one (`ItemFilter`), and lists show both: `enchanted_book (mending 1)`.

### Enchanting and brewing

- **`enchant`** (`item`, `most`) takes the best of the table's three offers that levels and lapis allow, worn armour included, and
  says what more bookshelves would do. **`anvil`** (`item`, `with`) puts books on one after another, or mends.
- **`brew`** (`potion`, `splash`, `count`) works out what goes in, and in which order, from the game's own recipes, so it knows any
  potion. It crafts what it can (blaze powder, bottles, the stand), fills bottles at the nearest water, and says what is missing.

### Farming and breeding

- **`farm`** (`crop`, `size`) harvests what is ripe and sows it again; with a `size` it tills more ground within 4 blocks of water.
  It makes its own hoe. Nether wart goes on soul sand. It never waits for growth, but says when to come back.
- **`breed`** (`animal`, `pairs`) feeds two grown ones, and first leads one to the other with food in hand, since animals only find each
  other within 8 blocks.

### Boats, horses and diving

- **`sail`** (`x`, `z`) crafts a boat if it has none, looks for water within 32 blocks that leads nearer, rows round what is in the way
  and takes the boat along again. **`ride`** tames a horse, donkey or mule, saddles it and rides. Both use `Chart`, a path search of their
  own for something wider than a player, and no reflex interrupts them: nothing gets away from trouble faster.
- **`dive`** (`x`, `y`, `z`) is for one block: it empties a chest or mines it. It reckons with the air that the way back takes, and goes
  down again if it has to. Up to 20 blocks, 64 with water breathing.

### When something goes wrong

- **A bug in an order fails that order** (`Task.step`), and is logged. Before, it crashed the server.
- **An operator that stands idle with a plan** is told so after 3 updates, and starts a fresh conversation after 9. Haiku had got
  into answering "ok" to everything while the plan said what to do.

- A block that takes twice as long as it should is given up, and that path is not tried the same way again.
- When something fails twice, the operator hears "HAVING TROUBLE" with the reason at once, while the body tries other ways.
- Getting nowhere new for 15 seconds, or failing to mine 5 blocks in a row, ends the task. Any failure wakes the operator.
- The same order again, in the same place, is refused for 30 seconds after it failed.

### Mining and picking up

- **It goes to where it can see the block.** `mine_blocks` walks to a spot with a clear view of some side of it (leaves
  don't count as in the way). Only if there is none within 14 steps does it mine through what is in front.
- **It finds ore the way a player does.** It takes what is in sight or was seen before. With none left, `mine_blocks` for
  an ore walks on into the nearest cave it hasn't looked round, up to 20 places, and mines what shows in the walls.
  `caves` false turns that off. It never knows of ore inside the rock.
- **It digs down to stone.** With none in sight in the Overworld, `mine_blocks` for stone digs a staircase, up to 16 deep
  and in up to 4 places, until some shows.
- **It mines from dry ground,** and dives only for ore in still water up to 3 deep. Ore that only deeper water touches
  is listed as "deep under water (leave it)", and `mine_blocks` and `explore` pass it by. Stone with water behind it
  is left alone, and so is such a block in a pattern; ore and wood are not.
- **It walls lava off** before it mines ore or obsidian with lava against it, with a block for each side, if it has at
  least 8. Anything else with lava against it is left alone.
- **It picks up as it goes.** After each block (or ore, in a pattern) it takes what it can see and walk to. After a vein,
  and at the end, it goes for the rest within 10 and 16 blocks, and digs its way to a drop it can't reach.
- **An order that is cut short** leaves at most what one vein dropped. The next `mine_blocks` nearby picks that up first.
- What it could not get to is in the report, with the place.

## Scripts

A script is a list of orders that runs without asking Claude in between. It can also use `repeat`,
`wait` and `say`.

```json
[
  { "do": "mine_pattern", "pattern": "stairs", "direction": "north", "to_y": "$depth" },
  { "do": "repeat", "times": 4, "steps": [
    { "do": "mine_pattern", "pattern": "tunnel", "direction": "north", "length": 8 },
    { "do": "goto", "x": "~", "y": "~", "z": "~-8" },
    { "do": "place_block", "block": "torch", "x": "~", "y": "~", "z": "~", "or_continue": true }
  ] }
]
```

- `"$depth"` is filled from `args` when the script is run.
- `"^3"` is 3 from where the **script** began, and `"~3"` is 3 from where it stands when the **step**
  begins. To build something, use `^`: it walks about while building.
- A step that fails ends the script, unless it has `"or_continue": true`.
- `run_script` with `"resume": true` goes on with the script that last failed or was cut short, from that step
  and with the same `^`. A few steps run without a name to put things right don't take its place.
- Placing cobblestone or the like where there is solid rock already counts as done.
- Limits: 5,000 steps in a run, loops 8 deep.
- Every AI player starts with the scripts in `src/main/resources/hillysilly_aiplayer/scripts.json`,
  written in this same format. A script it saves under the same name replaces the ready-made one.
  `cast_portal` builds a Nether portal from a lava pool with two buckets, so no diamonds are needed. Closer than 8
  blocks to the lava, its water runs into the pool and turns that to obsidian. `build_portal` builds one from 10
  obsidian it carries.
- Whenever it goes through a Nether portal, it notes where that is and where the other end is.
- Both models write scripts as steps, and a new one can be run at once: it is data, so nothing restarts. To try
  one by hand:
  `/aiplayer do Scout {"do":"run_script","name":"gallery","args":{"depth":12}}`

## Code

A script can also be code, with `while`, `if` and `else`. This is how Sonnet decides the tactics of a fight: a model
answers in seconds, and the body plays the code twenty times a second.

```
whenever (in_cloud()) leave_cloud();
whenever (threat()) fight(threat());

while (exists("ender_dragon")) {
  if (landed("ender_dragon")) hit("ender_dragon");
  else if (can_see("ender_dragon")) shoot("ender_dragon");
  else wait();
}
done("the dragon is dead");
```

- **In order.** It goes from top to bottom. An action (`shoot`, `goto`) runs to its end before the next line.
- **A `whenever` that gets nowhere rests.** If it went for something in vain (`fight`, `hit`, `shoot`), it waits 2 seconds, then twice as long
  each time, 10 at most, unless what it is after hits it. Before, a wither skeleton out of reach kept breaking into a blaze script for minutes (`futile.sh`).
- **`whenever` breaks in.** Its condition is looked at every tick, whatever is being done. Dodging can't wait for its
  turn in a loop. The first one written goes first, and what was interrupted goes on afterwards.
- **Checks and actions.** A check answers at once and goes into conditions. An action takes time: a fight move, or
  any of the orders above.
- **An action that fails ends nothing.** `let ok = shoot(...)` or `worked()` tells. After 30 seconds of nothing but
  failures the script fails by itself.
- **Mistakes are found when it is saved**, with the line and what would be right.
- **Saving code that is being run swaps it in at once**, so Sonnet can change tactics in the middle of a fight.

The language is written up in `src/main/resources/hillysilly_aiplayer/code.md`, which is what `script_help` gives
Sonnet. Change it there when a check or move changes.

| Class | Does |
| --- | --- |
| `Code` | takes the text apart, and says what is wrong with it |
| `CodeTask` | plays it, up to the next action each tick |
| `Senses` | the checks: a new one is one line |
| `Moves` | the fight moves |

**Safe by construction.** Code can only call the checks, the moves and the orders: there is no way from it to Java,
files or the network. A loop with no action in it goes round once a tick, at most 500 statements run in a tick, and
lists and text have a largest size, so no code can hang the server.

**Not there:** functions (use `run_script`), `for`, and `resume` after a failure: code always starts over.

The ready-made script `dragon` shoots the crystals, then hands the dragon itself to `attack ["ender_dragon"]`, the hand-written
`DragonFight`, which knows better where to stand and when to leave. It used to do all of it as code: [how they compare](testing-and-roadmap.md#the-dragon-fought-by-code).
