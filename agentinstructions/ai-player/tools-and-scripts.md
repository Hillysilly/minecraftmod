# Tools and scripts

[agentinstructions](../README.md) / [ai-player](README.md) / tools-and-scripts

Every tool each model has, the mining patterns, and how Claude automates a job with a script.

## Tools

| Tool | Who | Does |
| --- | --- | --- |
| `look` | both | a fresh world update |
| `find_blocks` | both | nearest blocks of a kind that have a side showing |
| `view_blocks` | both | a small map of blocks, layer by layer |
| `say` | both | speaks in chat |
| `set_goal_status` | both | marks a goal |
| `set_goals`, `set_plan` | strategist | replaces the goals or the plan |
| `save_note` | both | remembers a fact (at most 40) |
| `save_script`, `script_help` | both | saves a script (at most 40); explains the format |
| `ask_strategist` | operator | asks for a new plan |
| `set_tactics` | operator | how it fights: [fighting](fighting-and-reflexes.md) |
| `stop` | operator | drops the task and the queue |
| the orders below | operator | start a task, or add it to the queue with `queue` |

## Orders

An order is JSON, the same in a tool call, a script and `/aiplayer do`:

| `do` | Arguments (default) |
| --- | --- |
| `goto` | `x` `z`, or `x` `y` `z`, or `target`; `range` (1), `dig` (true) |
| `follow` | `target`, `distance` (3) |
| `mine_blocks` | `blocks`, `count` (1), `radius` (24, at most 48) |
| `mine_pattern` | `pattern` and its arguments, below |
| `collect_items` | `radius` (16) |
| `attack` | `targets`, `radius` (32), `count` (0: until none is left) |
| `retreat` | `distance` (24) |
| `place_block` | `block`, `x` `y` `z` |
| `use_item` | a right click, [below](#using-items) |
| `craft` | `item`, `count` (1): makes the in-between items and the crafting table too |
| `smelt` | `item` (what goes in or what comes out), `count` (all): makes a furnace, finds fuel, waits |
| `open_container` | `x` `y` `z`, `take`, `put` (neither: take everything) |
| `enter_portal` | goes through the nearest lit portal, Nether or End; for the Nether it first wants gold armour, 64 blocks and 8 food, unless `anyway` |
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

It walks to where it can click, and reports **what changed**: the block before and after, what is in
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
- Limits: 5,000 steps in a run, loops 8 deep.
- Every AI player starts with the scripts in `src/main/resources/hillysilly_aiplayer/scripts.json`,
  written in this same format. A script it saves under the same name replaces the ready-made one.
  `cast_portal` builds a Nether portal from a lava pool with two buckets, so no diamonds are needed;
  `shelter` digs a hole, closes it overhead and waits out the night, with bare hands.
- Both models write scripts, and a new one can be run at once: it is data, so nothing restarts. To try
  one by hand:
  `/aiplayer do Scout {"do":"run_script","name":"gallery","args":{"depth":12}}`
