# Bugs fixed: the generator and its data

[agentinstructions](../README.md) / [ore-templating](README.md) / bugs-fixed

Faults in the generated data, each with how it showed and what caused it.

## `minecraft:chain` / `minecraft:scute`

**Showed as:** data pack failed at load

**Cause and fix:** both renamed in this version (`iron_chain`, `turtle_scute`)

## Vanilla override read-back crashed

**Showed as:** mod loading failed every launch

**Cause and fix:** `Item.components()` is not bound during common setup; moved to server start

## No material could have armour without tools

**Showed as:** `tool.enabled: false` was rejected outright

**Cause and fix:** the three weapon classes defaulted to *flatly* true rather than to `tool.enabled`, so the contradiction check fired on defaults nobody had written. Latent since [weapon classes](../weapons/weapon-classes/README.md) and impossible to hit until a material wanted armour and no tools - the turtle set was the first. **A default that ignores the switch above it turns an option into an error**

## Ore-less materials named an ore block in the language file

**Showed as:** nothing visible; an unused key

**Cause and fix:** `emit_lang` wrote `<name>_ore` unconditionally while every line beside it was guarded. Harmless - a key nothing asks for translates nothing - and wrong in the way that stops a lang file being a list of what the mod contains. Starsteel had carried it since it shipped
