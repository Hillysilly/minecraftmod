package com.hillysilly.hillysillymod.weapon;

import com.hillysilly.hillysillymod.HillysillyMod;
import com.hillysilly.hillysillymod.effect.HillysillyEffects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.registries.RegistryObject;
import org.jspecify.annotations.Nullable;

/**
 * The staff as it stands in the world: planted, immovable, and judging you.
 *
 * <p>It stands at its <em>full</em> length - twelve blocks for the Jingu Bang -
 * which is the only size worth finding one at, and it is a column of blocks
 * rather than one block in order to get there. That is not a preference: a
 * block model's elements are confined to -16..32, so nothing taller than three
 * blocks can be drawn as a single block however it is shaped. The item model
 * escapes that by scaling its transform; a block in the world has no
 * equivalent, so the staff is one block per metre with a {@link Part} saying
 * which model each one wears.
 *
 * <p>Left click any segment and one of two things happens. If you carry
 * {@link HillysillyEffects#WORTHINESS} the whole column comes out of the
 * ground and into your hand. If you do not, it throws you off it, takes ten
 * health, and says so above the hotbar - the same line the build limit uses,
 * because that is where the game already puts "no, and here is why".
 *
 * <p>It is indestructible in the ordinary sense: mining it is not a slow job,
 * it is an impossible one, so the only way it ever moves is through the
 * judgement below. Creative is the exception and is let through untouched, so
 * that whoever is building with it can pick it back up.
 */
public class PlacedJinguBang extends Block {
    /** Which slice of the column a block is, and so which model it wears. */
    public enum Part implements StringRepresentable {
        /** The bottom, with the lower flourish; the one holding the rest up. */
        BASE("base"),
        /** Plain staff, every metre in between. */
        SHAFT("shaft"),
        /** The top, with the upper flourish. */
        TIP("tip");

        private final String name;

        Part(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return this.name;
        }
    }

    public static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);

    /** What being told no costs. */
    private static final float REBUKE_DAMAGE = 10.0F;
    private static final double REBUKE_KNOCKBACK = 1.1;
    private static final double REBUKE_LIFT = 0.42;

    /** A pole, not a cube; the flourishes are wider than the shaft they cap. */
    private static final VoxelShape ROD = Block.box(6.0, 0.0, 6.0, 10.0, 16.0, 10.0);
    private static final VoxelShape FLOURISH = Block.box(4.0, 0.0, 4.0, 12.0, 16.0, 12.0);

    private final String weapon;
    private final int height;

    /**
     * @param weapon the name of the {@code weapondefs} entry this is the
     *               placed form of. Looked up when it is pulled rather than
     *               held as an item, because the block is registered before
     *               the items are and would capture nothing.
     * @param height how many blocks tall the column stands - the weapon's
     *               maximum length, so that it is found at the one size it
     *               can never be made any bigger than.
     */
    public PlacedJinguBang(Properties properties, String weapon, int height) {
        super(properties);
        this.weapon = weapon;
        this.height = Math.max(1, height);
        this.registerDefaultState(this.stateDefinition.any().setValue(PART, Part.BASE));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PART);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos,
                                  CollisionContext context) {
        return state.getValue(PART) == Part.SHAFT ? ROD : FLOURISH;
    }

    // -- standing it up ------------------------------------------------------

    /**
     * Refuse the placement outright unless the whole column has room.
     *
     * <p>Returning null here is what makes the item do nothing rather than
     * leave a stump: half a staff is worse than no staff, and checking after
     * the fact would mean undoing work already done.
     */
    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        for (int i = 1; i < this.height; i++) {
            BlockPos above = pos.above(i);
            if (level.isOutsideBuildHeight(above)
                || !level.getBlockState(above).canBeReplaced(context)) {
                return null;
            }
        }
        return this.defaultBlockState().setValue(PART, Part.BASE);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state,
                            @Nullable LivingEntity placer, ItemStack stack) {
        for (int i = 1; i < this.height; i++) {
            Part part = i == this.height - 1 ? Part.TIP : Part.SHAFT;
            level.setBlock(pos.above(i), this.defaultBlockState().setValue(PART, part), 3);
        }
    }

    /** Every segment but the base rests on the one below it. */
    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return state.getValue(PART) == Part.BASE
            || level.getBlockState(pos.below()).getBlock() == this;
    }

    /**
     * Take the support away and the rest of the staff follows.
     *
     * <p>One segment going means the ones above it go too, one neighbour
     * update at a time, the way sugar cane falls. That is what keeps a
     * creative player who breaks the middle from leaving a length of staff
     * hanging over the gap.
     */
    @Override
    protected BlockState updateShape(BlockState state, LevelReader level,
                                     ScheduledTickAccess ticks, BlockPos pos,
                                     Direction direction, BlockPos neighborPos,
                                     BlockState neighborState, RandomSource random) {
        if (!state.canSurvive(level, pos)) {
            return Blocks.AIR.defaultBlockState();
        }
        return super.updateShape(state, level, ticks, pos, direction, neighborPos,
            neighborState, random);
    }

    // -- the judgement -------------------------------------------------------

    @Override
    protected void attack(BlockState state, Level level, BlockPos pos, Player player) {
        // Creative is building, not trying. Let the ordinary break happen.
        if (player.isCreative()) {
            return;
        }
        // Both sides run this; only one of them may act, or the damage is
        // applied twice and the message arrives from a client that cannot
        // send it.
        if (!(level instanceof ServerLevel server)) {
            return;
        }

        if (HillysillyEffects.isWorthy(player)) {
            yieldStaff(server, this.base(server, pos), player);
        } else {
            rebuke(server, pos, player);
        }
    }

    /** Walk down to the segment holding the rest of the column up. */
    private BlockPos base(Level level, BlockPos pos) {
        BlockPos at = pos;
        while (level.getBlockState(at).getBlock() == this
               && level.getBlockState(at).getValue(PART) != Part.BASE
               && level.getBlockState(at.below()).getBlock() == this) {
            at = at.below();
        }
        return at;
    }

    /** Come out of the ground - all of it, from wherever it was struck. */
    private void yieldStaff(ServerLevel level, BlockPos base, Player player) {
        for (int i = 0; i < this.height; i++) {
            BlockPos at = base.above(i);
            if (level.getBlockState(at).getBlock() != this) {
                break;
            }
            level.removeBlock(at, false);
        }
        ItemStack staff = this.staff();
        if (!staff.isEmpty() && !player.getInventory().add(staff)) {
            popResource(level, base, staff);
        }
        level.playSound(null, base, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS,
            0.9F, 1.4F);
        say(player, "yielded");
    }

    /** Throw them off it. */
    private void rebuke(ServerLevel level, BlockPos pos, Player player) {
        // Away from the staff, and upward, so the answer is unmistakable even
        // to someone standing directly against it.
        double dx = player.getX() - (pos.getX() + 0.5);
        double dz = player.getZ() - (pos.getZ() + 0.5);
        double length = Math.sqrt(dx * dx + dz * dz);
        if (length < 1.0E-4) {
            // Dead centre: pick a direction rather than multiplying by
            // infinity, which is what normalising a zero vector does.
            dx = player.getDirection().getOpposite().getStepX();
            dz = player.getDirection().getOpposite().getStepZ();
            length = Math.max(1.0E-4, Math.sqrt(dx * dx + dz * dz));
        }
        player.push(dx / length * REBUKE_KNOCKBACK, REBUKE_LIFT,
            dz / length * REBUKE_KNOCKBACK);
        player.hurtMarked = true;      // or the push never reaches the client
        player.hurtServer(level, level.damageSources().magic(), REBUKE_DAMAGE);
        level.playSound(null, pos, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS,
            0.8F, 0.6F);
        say(player, "not_worthy");
    }

    /** Above the hotbar, where the game already says "no". */
    private static void say(Player player, String line) {
        if (player instanceof ServerPlayer sent) {
            sent.sendSystemMessage(Component.translatable(
                "message." + HillysillyMod.MODID + ".jingu_bang." + line), true);
        }
    }

    /**
     * The weapon this is the placed form of, at the length it stood at.
     *
     * <p>Its maximum, not its default: it comes out of the ground the size it
     * went in, and shrinking it is the player's business afterwards.
     */
    private ItemStack staff() {
        RegistryObject<Item> found = WeaponContent.byName(this.weapon);
        if (found == null) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = new ItemStack(found.get());
        if (found.get() instanceof ScalingWeaponItem scaling) {
            ScalingWeaponItem.apply(stack, scaling.definition(),
                scaling.definition().scaling().maxLength());
        }
        return stack;
    }
}
