package com.hillysilly.hillysillymod.ability;

import com.google.gson.JsonObject;

/**
 * One ability a definition asked for, exactly as the catalog settled it.
 *
 * <p>The trigger is copied in from the catalog by the generator rather than
 * looked up here, so the mod can dispatch an ability without keeping a second
 * table of which ability runs on which hook. The parameters are passed through
 * untouched - only the implementation knows what they mean.
 *
 * <p>Shared by the two kinds of definition that can carry abilities: an ore,
 * whose whole gear set carries them, and a special weapon, which is one item
 * carrying its own. The record sits here rather than in either package because
 * the moment it lived in one of them, the other had to import it and the
 * dependency read backwards.
 */
public record AbilityEntry(String id, String trigger, JsonObject params) {}
