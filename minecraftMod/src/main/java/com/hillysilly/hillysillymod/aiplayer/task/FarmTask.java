package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import com.hillysilly.hillysillymod.aiplayer.Sight;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Sees to a field: harvests what is ripe and sows it again, and, if told how
 * big it should be, tills and sows more ground by water. Nether wart grows on
 * soul sand, without either. It does not wait for anything to grow.
 */
public final class FarmTask extends Task {
    private enum Work {
        HARVEST, SOW, TILL
    }

    private record Job(Work work, BlockPos pos) {
    }

    private static final int AROUND = 20;
    private static final int UP = 5;
    /** How far water keeps farmland wet. */
    private static final int WET = 4;
    private static final int TRIES = 40;
    private static final Map<String, Block> CROPS = Map.of("wheat", Blocks.WHEAT, "carrot", Blocks.CARROTS, "potato",
        Blocks.POTATOES, "beetroot", Blocks.BEETROOTS, "nether_wart", Blocks.NETHER_WART);
    private static final Map<Block, Item> SEEDS = Map.of(Blocks.WHEAT, Items.WHEAT_SEEDS, Blocks.CARROTS, Items.CARROT,
        Blocks.POTATOES, Items.POTATO, Blocks.BEETROOTS, Items.BEETROOT_SEEDS, Blocks.NETHER_WART, Items.NETHER_WART);

    private final Block crop;
    private final String name;
    private final int size;
    private final Set<BlockPos> given = new HashSet<>();
    private @Nullable Job job;
    private @Nullable PathFollower path;
    private @Nullable CraftTask hoe;
    private @Nullable CollectTask collecting;
    private int tries;
    private int harvested;
    private int sown;
    private int tilled;
    private String trouble = "";

    /** @param size how many blocks the field should have at least; 0 to leave it as big as it is */
    public FarmTask(AiPlayer bot, String crop, int size) {
        super(bot);
        String plain = crop.replace("minecraft:", "");
        // Carrots, wheat_seeds and the like mean the same.
        this.name = CROPS.keySet().stream().filter(plain::startsWith).findFirst().orElseThrow(() -> new BadStep("\"" + crop
            + "\" can't be farmed; wheat, carrot, potato, beetroot and nether_wart can"));
        this.crop = CROPS.get(this.name);
        this.size = size;
    }

    private static boolean ripe(BlockState state) {
        return state.getBlock() instanceof CropBlock crop ? crop.isMaxAge(state)
            : state.is(Blocks.NETHER_WART) && state.getValue(NetherWartBlock.AGE) == NetherWartBlock.MAX_AGE;
    }

    private boolean wart() {
        return this.crop == Blocks.NETHER_WART;
    }

    private Item seed() {
        return SEEDS.get(this.crop);
    }

    // ---- what there is to do -----------------------------------------------------

    private Stream<BlockPos> around() {
        BlockPos from = this.bot.blockPosition();
        return BlockPos.betweenClosedStream(from.offset(-AROUND, -UP, -AROUND), from.offset(AROUND, UP, AROUND))
            .map(BlockPos::immutable).filter(pos -> this.bot.level().isLoaded(pos) && !this.given.contains(pos));
    }

    private @Nullable BlockPos nearest(Stream<BlockPos> some) {
        return some.sorted(Comparator.comparingDouble(pos -> pos.distSqr(this.bot.blockPosition())))
            .filter(pos -> Sight.sees(this.bot, pos) || pos.closerThan(this.bot.blockPosition(), 6.0)).findFirst().orElse(null);
    }

    private @Nullable Job next() {
        ServerLevel level = this.bot.level();
        BlockPos ripe = this.nearest(this.around().filter(pos -> level.getBlockState(pos).is(this.crop)
            && ripe(level.getBlockState(pos))));
        if (ripe != null) {
            return new Job(Work.HARVEST, ripe);
        }
        if (Kit.count(this.bot, stack -> stack.is(this.seed())) == 0) {
            return null;
        }
        Block soil = this.wart() ? Blocks.SOUL_SAND : Blocks.FARMLAND;
        boolean more = this.size == 0 || this.field() < this.size;
        BlockPos bare = !more && this.wart() ? null : this.nearest(this.around().filter(pos -> level.getBlockState(pos).is(soil)
            && level.getBlockState(pos.above()).isAir()));
        if (bare != null && (!this.wart() || this.size > 0)) {
            return new Job(Work.SOW, bare);
        }
        if (this.size == 0 || !more || this.wart()) {
            return null;
        }
        BlockPos ground = this.nearest(this.around().filter(pos -> tillable(level, pos) && wet(level, pos)));
        return ground == null ? null : new Job(Work.TILL, ground);
    }

    private long field() {
        return this.around().filter(pos -> this.bot.level().getBlockState(pos).is(this.crop)).count();
    }

    private static boolean tillable(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return (state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.DIRT)) && level.getBlockState(pos.above()).canBeReplaced()
            && level.getFluidState(pos.above()).isEmpty();
    }

    private static boolean wet(ServerLevel level, BlockPos pos) {
        return BlockPos.betweenClosedStream(pos.offset(-WET, 0, -WET), pos.offset(WET, 1, WET))
            .anyMatch(near -> level.isLoaded(near) && level.getFluidState(near).is(FluidTags.WATER));
    }

    // ---- doing it ------------------------------------------------------------------

    @Override
    public Status tick() {
        if (this.collecting != null) {
            if (this.collecting.tick() == Status.RUNNING) {
                return Status.RUNNING;
            }
            this.collecting.stop();
            this.collecting = null;
            if (this.next() == null) {
                return this.over();
            }
        }
        if (this.hoe != null) {
            Status status = this.hoe.tick();
            if (status == Status.RUNNING) {
                return status;
            }
            this.hoe.stop();
            if (status == Status.FAILED) {
                return this.failed("it takes a hoe to till with: " + this.hoe.result());
            }
            this.hoe = null;
        }
        if (this.job == null) {
            this.job = this.next();
            this.tries = 0;
            if (this.job == null) {
                if (this.harvested > 0) {
                    this.collecting = new CollectTask(this.bot, AROUND, PathOptions.WALK_ONLY);
                    return Status.RUNNING;
                }
                return this.over();
            }
            if (this.job.work() == Work.TILL && Kit.find(this.bot, stack -> stack.is(ItemTags.HOES)) < 0) {
                this.hoe = new CraftTask(this.bot, new ItemFilter(CraftTask.possible(this.bot, Items.STONE_HOE) ? "stone_hoe" : "wooden_hoe"), 1);
                this.job = null; // chosen anew once it has one
                return Status.RUNNING;
            }
            BlockPos pos = this.job.pos();
            Vec3 point = this.job.work() == Work.HARVEST ? Vec3.atBottomCenterOf(pos).add(0.0, 0.3, 0.0)
                : Vec3.atCenterOf(pos).add(0.0, 0.45, 0.0);
            Goal goal = Goal.sees(this.bot.level(), pos, point, 4.0);
            if (this.path == null) {
                this.path = new PathFollower(this.bot, goal, PathOptions.WALK_ONLY);
            } else {
                this.path.redirect(goal);
            }
        }
        switch (this.path.tick()) {
            case MOVING -> {
            }
            case FAILED -> {
                this.trouble = this.path.problem();
                this.given.add(this.job.pos());
                this.job = null;
                this.path = null;
            }
            case ARRIVED -> {
                if (this.work(this.job)) {
                    this.job = null;
                } else if (++this.tries > TRIES) {
                    this.given.add(this.job.pos());
                    this.job = null;
                }
            }
        }
        return Status.RUNNING;
    }

    /** True once it is done. */
    private boolean work(Job job) {
        ServerLevel level = this.bot.level();
        BlockPos pos = job.pos();
        switch (job.work()) {
            case HARVEST -> {
                if (level.getBlockState(pos).is(this.crop)) {
                    this.bot.dig(pos);
                    if (level.getBlockState(pos).is(this.crop)) {
                        return false;
                    }
                }
                this.harvested++;
                this.sow(pos.below()); // right away, with what it carries
                return true;
            }
            case SOW -> {
                return this.sow(pos);
            }
            case TILL -> {
                if (level.getBlockState(pos).is(Blocks.FARMLAND)) {
                    this.tilled++;
                    return this.sow(pos);
                }
                if (!level.getBlockState(pos.above()).isAir()) {
                    this.bot.dig(pos.above()); // grass and flowers
                    return false;
                }
                this.bot.actions.stopAll();
                if (this.tries % 4 == 0 && Kit.hold(this.bot, Kit.find(this.bot, stack -> stack.is(ItemTags.HOES)))) {
                    this.bot.actions.click(pos, Direction.UP, Vec3.atCenterOf(pos).add(0.0, 0.5, 0.0));
                }
                return false;
            }
        }
        return true;
    }

    private boolean sow(BlockPos soil) {
        this.bot.actions.stopAll();
        if (!Kit.hold(this.bot, Kit.find(this.bot, stack -> stack.is(this.seed())))
            || !this.bot.actions.click(soil, Direction.UP, Vec3.atCenterOf(soil).add(0.0, this.wart() ? 0.5 : 0.4375, 0.0))
            || !this.bot.level().getBlockState(soil.above()).is(this.crop)) {
            return false;
        }
        this.sown++;
        this.bot.agent().places().field(this.bot, soil);
        return true;
    }

    private Status over() {
        if (this.harvested + this.sown + this.tilled == 0) {
            boolean seeds = Kit.count(this.bot, stack -> stack.is(this.seed())) > 0;
            long growing = this.field();
            return this.failed(growing > 0 ? growing + " " + this.name + " are growing here and none is ripe yet; that takes 20 minutes "
                + "or more, while you are within 100 blocks" : !seeds ? "it has no " + ItemFilter.id(this.seed()) + " to sow"
                + (this.crop == Blocks.WHEAT ? ": mine_blocks short_grass drops some" : ", and there is none growing here")
                : this.wart() ? "there is no soul sand here to sow it on" + (this.size == 0 ? ", or say how big (size)" : "")
                : this.size == 0 ? "there is no farmland here: say how big the field should be (size) and it tills some by water"
                : "there is no grass or dirt within " + WET + " blocks of water here" + (this.trouble.isEmpty() ? "" : "; " + this.trouble));
        }
        return this.done("harvested " + this.harvested + ", sowed " + this.sown + (this.tilled > 0 ? ", tilled " + this.tilled : "")
            + "; " + this.field() + " " + this.name + " growing here now, ripe in 20 minutes or more while you are within 100 blocks. "
            + "It has " + Kit.count(this.bot, stack -> stack.is(this.seed())) + " " + ItemFilter.id(this.seed()) + " left"
            + (this.crop == Blocks.WHEAT ? "; 3 wheat make a bread" : ""));
    }

    @Override
    public void stop() {
        if (this.hoe != null) {
            this.hoe.stop();
        }
        if (this.collecting != null) {
            this.collecting.stop();
        }
        super.stop();
    }

    @Override
    public void resume() {
        if (this.hoe != null) {
            this.hoe.resume();
        }
        if (this.collecting != null) {
            this.collecting.resume();
        }
        if (this.path != null) {
            this.path.replan();
        }
    }

    @Override
    public String describe() {
        return "farming " + this.name + ": " + this.harvested + " harvested, " + this.sown + " sown";
    }
}
