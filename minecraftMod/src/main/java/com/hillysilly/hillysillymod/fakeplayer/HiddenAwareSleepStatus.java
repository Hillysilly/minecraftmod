package com.hillysilly.hillysillymod.fakeplayer;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.SleepStatus;

import java.util.List;

/**
 * Vanilla's sleep counter, with {@link FakePlayer#hidden() hidden} fake
 * players left out, so an assassin out in ring 3 never keeps everyone else
 * from sleeping through the night. Each level's counter is swapped for this
 * one when the level loads (the field is opened by the access transformer).
 * Ordinary /player bots still count, as in Carpet.
 */
final class HiddenAwareSleepStatus extends SleepStatus {
    @Override
    public boolean update(List<ServerPlayer> players) {
        return super.update(visible(players));
    }

    @Override
    public boolean areEnoughDeepSleeping(int sleepPercentageNeeded, List<ServerPlayer> players) {
        return super.areEnoughDeepSleeping(sleepPercentageNeeded, visible(players));
    }

    private static List<ServerPlayer> visible(List<ServerPlayer> players) {
        for (ServerPlayer player : players) {
            if (player instanceof FakePlayer fake && fake.hidden()) {
                return players.stream().filter(p -> !(p instanceof FakePlayer f && f.hidden())).toList();
            }
        }
        return players;
    }
}
