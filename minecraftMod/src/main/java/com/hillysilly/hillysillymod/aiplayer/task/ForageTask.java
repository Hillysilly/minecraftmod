package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import com.hillysilly.hillysillymod.aiplayer.Risk;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.animal.sheep.Sheep;
import org.jspecify.annotations.Nullable;

import java.util.Comparator;

/**
 * Takes the cow it happens to walk past when it is short of food, or the sheep
 * when it has no bed. Nobody plans that; everybody does it.
 */
public final class ForageTask extends Task {
    private static final double NEAR = 14.0;
    private static final int LOW = 6;
    private static final int BED = 3;

    private final Animal animal;
    private final AttackTask hunt;
    private @Nullable CollectTask picking;

    private ForageTask(AiPlayer bot, Animal animal) {
        super(bot);
        this.animal = animal;
        this.hunt = AttackTask.against(bot, animal);
    }

    /** Null if it needs nothing, or there is nothing about. */
    public static @Nullable ForageTask chance(AiPlayer bot) {
        boolean hungry = Risk.meals(bot) < LOW;
        boolean bedless = Kit.find(bot, stack -> stack.is(ItemTags.BEDS)) < 0
            && Kit.count(bot, stack -> stack.is(ItemTags.WOOL)) < BED;
        if (!hungry && !bedless || bot.getInventory().getFreeSlot() < 0) {
            return null;
        }
        return bot.level().getEntitiesOfClass(Animal.class, bot.getBoundingBox().inflate(NEAR, 5.0, NEAR),
                animal -> animal.isAlive() && !animal.isBaby() && !animal.isLeashed() && !animal.hasCustomName()
                    && !animal.isInWater() && (animal instanceof Sheep || hungry && (animal instanceof Cow
                        || animal instanceof Pig || animal instanceof Chicken))
                    && !bot.ignored().has(animal) && bot.hasLineOfSight(animal))
            .stream().min(Comparator.comparingDouble(bot::distanceToSqr)).map(animal -> new ForageTask(bot, animal))
            .orElse(null);
    }

    @Override
    public Status tick() {
        if (this.picking != null) {
            return this.picking.tick() == Status.RUNNING ? Status.RUNNING : this.done("got it");
        }
        Status status = this.hunt.tick();
        if (status == Status.FAILED) {
            return this.failed(this.hunt.result());
        }
        if (status == Status.DONE) {
            this.hunt.stop();
            this.picking = new CollectTask(this.bot, 8.0, PathOptions.WALK_ONLY).atMost(200);
        }
        return Status.RUNNING;
    }

    @Override
    public void stop() {
        this.hunt.stop();
        if (this.picking != null) {
            this.picking.stop();
        }
        super.stop();
    }

    @Override
    public String describe() {
        return "taking the " + this.animal.getType().toShortString() + " it came past, being short of "
            + (Risk.meals(this.bot) < LOW ? "food" : "wool for a bed");
    }
}
