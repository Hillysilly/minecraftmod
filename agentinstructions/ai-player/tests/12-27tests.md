It doesn't pick up items as soon as it drops, it goes back after **major bug** *fixed*
    - Didn't pick up the iron it mined
when it mines, instead of moving to get line of sight, it breaks inbetween, not always good *fixed*

because of how the bot works, if a  instruction fails, then it keeps failing until the next sonnet/haiku message, so it repeats the same failed motion a few times. The bot should add a failure condition, for example, if a block isn't broken which will immediately reprompt haiku,

add some sort of ray tracing so it can't see things through walls since that is a bit op, it has xray. before telling it about ores/structures, check line of sight again, or make the agent infer structure, eg, if it sees netherbrick its probably a nether fortress. While mining, the bot basically xrays to ores, it should find caves and then mine like that

got stuck on a bed, there might be an issue with half blocks and stuff

pathfinding/mining code gets stuck in water, since water pushes the player and stops mining, fix the bug at the pathfinding level

too much down time, it just waits for ingots to smelter and for night to pass, it should multitask a bit more

giving all blocks in a radius also doesn't fully work, outside the radius, give coordinates to any ores/structures in line of sight

the ai can overrite the mob forcing if it thinks its safe


it should remember where things it placed are at like crafting tables/furnraces, it looks like hte bot can't remember those


