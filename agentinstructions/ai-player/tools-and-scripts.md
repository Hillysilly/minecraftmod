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
| `save_note` | strategist | remembers a fact (at most 40) |
| `save_script`, `script_help` | strategist | saves a script (at most 40); explains the format |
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
| `equip` | `item`, or `armor` for the best armour it has |
| `eat` | |
| `run_script` | `name`, `args` |

A coordinate is a number, or `"~5"` for 5 from where it stands when the step begins. A target is an
id (`#123`), a player's name, a kind of mob (`zombie`) or `hostile`; `attack` works through its list.

### Mining patterns

| `pattern` | Arguments (default) | Shape |
| --- | --- | --- |
| `box` | `x1` `y1` `z1` `x2` `y2` `z2` | everything between two corners, top layer first |
| `tunnel` | `direction`, `length` (8), `width` (1), `height` (2) | straight ahead |
| `stairs` | `direction`, `to_y` | a staircase up or down |
| `strip` | `direction`, `length` (16), `branch` (6), `spacing` (3) | a corridor with side branches |
| `custom` | `offsets`: `[[x, y, z], ...]` | any shape, from the start position |

At most 4,096 blocks each. Blocks that touch lava are skipped, and the report says how many.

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
- A step that fails ends the script, unless it has `"or_continue": true`.
- Limits: 5,000 steps in a run, loops 8 deep.
- Sonnet writes scripts and Haiku runs them. To try one by hand:
  `/aiplayer do Scout {"do":"run_script","name":"gallery","args":{"depth":12}}`
