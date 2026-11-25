package com.hillysilly.hillysillymod.ability;

import java.util.List;
import java.util.Map;

/**
 * Something whose items carry abilities.
 *
 * <p>{@link AbilityEvents} dispatches against this rather than against an ore,
 * because two quite different things can own an ability and the dispatch does
 * not care which it has: an ore owns a set - eight tools and four armour
 * pieces, all carrying the same list - and a special weapon owns exactly one
 * item. What the event hooks need from either is the same two questions, so
 * that is all this asks for.
 *
 * <p>{@code OreEntry} already answered both before this existed, which is why
 * it implements this without a line of body.
 */
public interface AbilityOwner {
    /** Every ability this owner carries, grouped by the trigger that runs it. */
    Map<String, List<Ability>> abilities();

    /** This owner's abilities for one trigger, in definition order. */
    List<Ability> abilities(String trigger);
}
