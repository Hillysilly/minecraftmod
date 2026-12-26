package com.hillysilly.hillysillymod.fakeplayer;

/**
 * How a {@link FightBrain} fights, as opposed to how well: the choices a
 * player makes, which can be changed in the middle of a fight
 * ({@link FightBrain#setTactics}).
 *
 * <p>Reaction time, aim and timing still come from {@link #skill}. Everything
 * else starts from that difficulty's own numbers ({@link #of}), so a fight
 * started with a plain difficulty is exactly the fight it always was.
 *
 * @param skill    reactions, aim, charge, w-taps, jump resets, building speed
 * @param stance   whether it presses in, backs off between hits, or stands its ground
 * @param spacing  distance between centres it tries to hold
 * @param crit     chance (0 to 1) of going for a jump crit when one is possible
 * @param eatBelow health at or below which it eats a golden apple
 * @param strafe   circles the target
 * @param shield   raises a shield in its off hand
 * @param build    pillars and bridges to a target it can't reach
 */
public record FightTactics(FightBrain.Difficulty skill, Stance stance, double spacing, float crit, float eatBelow,
                           boolean strafe, boolean shield, boolean build) {
    public enum Stance {
        /** Closes in and stays at the edge of its reach: how every fight went before stances. */
        PRESS,
        /** Backs away while its attack charges and steps in to hit. */
        KITE,
        /** Fights what comes to it, and never follows. */
        HOLD
    }

    public static FightTactics of(FightBrain.Difficulty skill) {
        return new FightTactics(skill, Stance.PRESS, skill.spacing, skill.crit, skill.eatBelow, skill.strafes,
            skill.shields, skill.placeEvery > 0);
    }
}
