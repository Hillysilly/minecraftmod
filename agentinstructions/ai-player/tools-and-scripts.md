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
| `collect_items` | `radius` (16) |
| `attack` | `targets`, `radius` (32), `count` (0: until none is left) |
| `retreat` | `distance` (24) |
| `place_block` | `block`, `x` `y` `z` |
| `use_item` | a right click, [below](#using-items) |
| `craft` | `item`, `count` (1): makes the in-between items and the crafting table too |
| `smelt` | `item` (what goes in or what comes out), `count` (all), `wait` (true in a script, false as a tool): makes a furnace, finds fuel; [cooks by itself](#no-standing-around) |
| `open_container` | `x` `y` `z`, `take`, `put` (neither: take everything) |
| `enter_portal` (or `goto` onto a portal block) | goes through the nearest lit portal, Nether or End; for the Nether it first wants gold armour, 64 blocks and 8 food, unless `anyway` |
| `explore` | `find`, `direction`, `distance` (256): one way until it sees a block, creature, structure or biome |
| `drop_items` | `item`, `keep` (0): it leaves what it threw out alone for a minute |
| `equip` | `item`, or `armor` for the best armour it has |
| `eat` | |
| `run_script` | `name`, `args` |

A coordinate is a number, or `"~5"` for 5 from where it stands when the step begins. A target is an
id (`#123`), a player's name, a kind of mob (`zombie`) or `hostile`; `attack` works through its list.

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

Water and lava that only run from a source are called `flowing_water` and `flowing_lava` everywhere,
because a bucket can't be filled from them.

An order gets a tool of its own only when a click can't express it, as with menus and walking.

### Mining patterns

| `pattern` | Arguments (default) | Shape |
| --- | --- | --- |
| `box` | `x1` `y1` `z1` `x2` `y2` `z2` | everything between two corners, top layer first |
| `tunnel` | `direction`, `length` (8), `width` (1), `height` (2) | straight ahead |
| `stairs` | `direction`, `to_y` | a staircase up or down |
| `strip` | `direction`, `length` (16), `branch` (6), `spacing` (3) | a corridor with side branches |
| `custom` | `offsets`: `[[x, y, z], ...]` | any shape, from the start position |

At most 4,096 blocks each. Blocks that touch lava are skipped, and the report says how many. Tunnels,
stairs and strip mines also take the ore they uncover in the walls.

### No standing around

- **Smelting** goes on without it (`Furnaces`). `smelt` fills the furnace and is done; the bot fetches the lot when it is ready and
  within 24 blocks of its way (64 when idle), and takes its own furnace along. `craft` fetches it first if that is what is
  missing. A furnace only cooks while somebody is within simulation distance. The update lists what is cooking.
- **Nights:** in its `shelter`, with a pickaxe, 10 health and some food, it digs a staircase down to y 16 and strip mines there
  till morning. Below 10 health it digs in again and heals.

### When something goes wrong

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
- **It mines from dry ground only.** In water it first looks for a dry spot, or leaves the block. Stone with water behind it
  is left alone, and so is such a block in a pattern; ore and wood are not.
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
  `cast_portal` builds a Nether portal from a lava pool with two buckets, so no diamonds are needed.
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

The ready-made script `dragon` is the whole dragon fight as code. `attack ["ender_dragon"]` is still the hand-written
one: [how they compare](testing-and-roadmap.md#the-dragon-fought-by-code).
