package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

/** Feeds grown animals of a kind two by two, so that there are more of them. */
public final class BreedTask extends Task {
    private static final double AROUND = 32.0;
    private static final int TRIES = 10;
    /** Ticks a pair gets to find each other. */
    private static final int COURTING = 200;
    /** How near each other they have to be, and the ticks it takes to lead one to the other at most. */
    private static final double NEAR = 6.0;
    private static final int LEADING = 1600;

    private final Targets kind;
    private final int pairs;
    private final List<Animal> pair = new ArrayList<>();
    private @Nullable Visit visit;
    private int fed;
    private int led;
    private boolean back = true;
    private int tries;
    private int waited;
    private int born;
    private int before;
    private @Nullable EntityType<?> type;

    public BreedTask(AiPlayer bot, Targets kind, int pairs) {
        super(bot);
        this.kind = kind;
        this.pairs = pairs;
    }

    private List<Animal> herd(boolean young) {
        List<Animal> herd = this.bot.level().getEntitiesOfClass(Animal.class, this.bot.getBoundingBox().inflate(AROUND, 10.0, AROUND),
            animal -> young ? animal.isBaby() && animal.getType() == this.type : this.kind.matches(this.bot, animal) && !animal.isBaby());
        herd.sort(Comparator.comparingDouble(this.bot::distanceToSqr));
        return herd;
    }

    @Override
    public Status tick() {
        if (this.pair.isEmpty()) {
            List<Animal> ready = this.herd(false).stream().filter(animal -> animal.getAge() == 0 && !animal.isInLove()).toList();
            if (this.born >= this.pairs || this.born > 0 && ready.size() < 2) {
                return this.done(this.born + " pair(s) fed, " + Math.max(0, this.herd(true).size() - this.before)
                    + " young born. They are grown in 20 minutes, and the parents can be fed again in 5. Leave two alive");
            }
            if (ready.size() < 2) {
                return this.failed("it takes two grown " + this.kind.name() + " that have not just had young, and there are "
                    + ready.size() + " within " + (int) AROUND + " blocks");
            }
            Animal first = ready.getFirst();
            if (Kit.count(this.bot, first::isFood) < 2) {
                return this.born > 0 ? this.done(this.born + " pair(s) fed; it has no more food for them")
                    : this.failed("it takes 2 of what they eat for each pair: " + foods(first));
            }
            if (this.type == null) {
                this.type = first.getType();
                this.before = this.herd(true).size();
            }
            this.pair.add(first);
            this.pair.add(ready.stream().skip(1).min(Comparator.comparingDouble(first::distanceToSqr)).orElseThrow());
            this.fed = 0;
            this.visit = null;
        }
        if (this.fed == 0 && !this.pair.get(0).isInLove() && this.pair.get(0).distanceTo(this.pair.get(1)) > NEAR
            && ++this.led < LEADING) {
            return this.lead(this.pair.get(0), this.pair.get(1));
        }
        if (this.fed < 2) {
            return this.feed(this.pair.get(this.fed));
        }
        this.bot.actions.stopAll();
        // Once their young is there they are in love no more.
        if (this.pair.stream().noneMatch(Animal::isInLove) || ++this.waited > COURTING) {
            this.born++;
            this.pair.clear();
            this.waited = 0;
            this.led = 0;
            this.back = true;
        }
        return Status.RUNNING;
    }

    /** They only find each other close by, but one follows whoever holds what it eats. */
    private Status lead(Animal animal, Animal to) {
        Kit.hold(this.bot, Kit.find(this.bot, animal::isFood));
        double behind = this.bot.distanceTo(animal);
        boolean before = this.back;
        this.back = behind > (this.back ? 3.0 : 7.0);
        if (this.visit == null || this.back != before) {
            this.visit = new Visit(this.bot, this.back ? animal : to);
        }
        if (this.visit.tick() == Visit.Status.FAILED) {
            return this.failed("it can't bring two of them together: " + this.visit.problem());
        }
        if (this.fed == 0 && this.pair.get(0).distanceTo(this.pair.get(1)) <= NEAR) {
            this.visit = null;
        }
        return Status.RUNNING;
    }

    private Status feed(Animal animal) {
        if (animal.isInLove()) {
            this.fed++;
            this.visit = null;
            this.tries = 0;
            return Status.RUNNING;
        }
        if (this.visit == null) {
            this.visit = new Visit(this.bot, animal);
        }
        switch (this.visit.tick()) {
            case GOING -> {
            }
            case FAILED -> {
                return this.failed("it can't get to one of them: " + this.visit.problem());
            }
            case THERE -> {
                if (++this.tries > TRIES * 4) {
                    return this.failed("the " + this.kind.name() + " won't eat");
                }
                if (this.tries % 4 == 1 && Kit.hold(this.bot, Kit.find(this.bot, animal::isFood))) {
                    this.bot.actions.clickEntity(animal);
                }
            }
        }
        return Status.RUNNING;
    }

    private static String foods(Animal animal) {
        return BuiltInRegistries.ITEM.stream().filter(item -> animal.isFood(new ItemStack(item))).limit(6)
            .map((Item item) -> ItemFilter.id(item)).collect(Collectors.joining(" or "));
    }

    @Override
    public void resume() {
        if (this.visit != null) {
            this.visit.resume();
        }
    }

    @Override
    public String describe() {
        return "breeding " + this.kind.name() + ", " + this.born + " of " + this.pairs + " pairs fed";
    }
}
