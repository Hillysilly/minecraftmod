package com.hillysilly.hillysillymod.nanotech;

import com.hillysilly.hillysillymod.HillysillyMod;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.LogicalSide;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraftforge.eventbus.api.bus.BusGroup;
import net.minecraftforge.event.network.CustomPayloadEvent;
import net.minecraftforge.network.ChannelBuilder;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.SimpleChannel;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * The nanotech suit: one chest-slot item, the arc reactor, that the whole
 * suit pours out of and back into when its key is pressed.
 *
 * <p>Worn and stowed it is the reactor alone, a little armour - the item's own
 * attribute modifiers, which never change. The full suit's stats are
 * {@link #DEPLOYED}, put on the wearer as transient modifiers scaled by how
 * far the fill has got, every tick, so the armour bar climbs as the suit
 * pours out and drains as it goes back in. That runs on both sides from the
 * shared game clock, so the client's bar moves with the animation rather
 * than a packet behind it.
 *
 * <p>Whether it is out lives on the stack as a {@link State}: deployed or not,
 * and the game time it last turned round. The client draws the flood-fill
 * from that and its own clock, as the turtle ritual's glue timer does, so the
 * key press is the only packet this adds. See
 * {@code client/NanotechShell} for the drawing.
 *
 * <p>While it is out the wearer can fly, as in creative, and hold a second
 * key to fire the unibeam - see {@link NanotechLaser}.
 *
 * <p>There is no recipe; it comes from the creative tab.
 */
public final class NanotechSuit {
    public static final String ID = "nanotech_suit";

    /** Ticks the suit takes to pour out over the whole body, or back in. */
    public static final int DEPLOY_TICKS = 36;
    /** Ticks the arm blade takes to grow out of the forearm, or back in. */
    public static final int BLADE_TICKS = 10;

    public static final DeferredRegister<Item> ITEMS =
        DeferredRegister.create(ForgeRegistries.ITEMS, HillysillyMod.MODID);
    public static final DeferredRegister<DataComponentType<?>> TYPES =
        DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, HillysillyMod.MODID);

    /**
     * Deployed or stowed, and since when. Absent on a suit that has never
     * been deployed, which reads as {@link State#STOWED}.
     */
    public static final RegistryObject<DataComponentType<State>> STATE =
        TYPES.register("nanotech_state", () -> DataComponentType.<State>builder()
            .persistent(State.CODEC)
            .networkSynchronized(State.STREAM_CODEC)
            .build());

    /**
     * The arm blade: formed or not, and since when - the same shape as
     * {@link #STATE}, timed by {@link #BLADE_TICKS}. On the suit rather than
     * the player so every client hears of it in the equipment packet, as it
     * does the suit's own state.
     */
    public static final RegistryObject<DataComponentType<State>> BLADE =
        TYPES.register("nanotech_blade", () -> DataComponentType.<State>builder()
            .persistent(State.CODEC)
            .networkSynchronized(State.STREAM_CODEC)
            .build());

    public static final RegistryObject<Item> SUIT = ITEMS.register(ID, () -> new NanotechSuitItem(
        new Item.Properties().setId(ITEMS.key(ID))
            .stacksTo(1)
            .rarity(Rarity.EPIC)
            .fireResistant()
            .attributes(attributes())
            // No asset: vanilla draws nothing for it, and the suit's own
            // layer draws everything, reactor included.
            .component(DataComponents.EQUIPPABLE, Equippable.builder(EquipmentSlot.CHEST)
                .setEquipSound(SoundEvents.ARMOR_EQUIP_NETHERITE)
                .setDamageOnHurt(false)
                .build())));

    public static final DeferredRegister<EntityType<?>> ENTITIES =
        DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, HillysillyMod.MODID);

    /** The unibeam - see {@link NanotechLaser}. Never saved: it lasts as long as a key is held. */
    public static final RegistryObject<EntityType<NanotechLaser>> LASER =
        ENTITIES.register("nanotech_laser", () -> EntityType.Builder
            .<NanotechLaser>of(NanotechLaser::new, MobCategory.MISC)
            .sized(0.2F, 0.2F)
            .noSave()
            .noSummon()
            .fireImmune()
            .clientTrackingRange(8)
            .updateInterval(1)
            .build(ResourceKey.create(Registries.ENTITY_TYPE,
                Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "nanotech_laser"))));

    /** A shoulder micro-missile - see {@link NanotechMissile}. Never saved. */
    public static final RegistryObject<EntityType<NanotechMissile>> MISSILE =
        ENTITIES.register("nanotech_missile", () -> EntityType.Builder
            .<NanotechMissile>of(NanotechMissile::new, MobCategory.MISC)
            .sized(0.25F, 0.25F)
            .noSave()
            .noSummon()
            .fireImmune()
            .clientTrackingRange(8)
            .updateInterval(2)
            .build(ResourceKey.create(Registries.ENTITY_TYPE,
                Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "nanotech_missile"))));

    /** Ticks between missiles from one player: two a second at most. */
    public static final int MISSILE_COOLDOWN = 10;

    /** When each player may fire next, and how many they have fired - for alternating shoulders. */
    private static final Map<UUID, long[]> MISSILES = new HashMap<>();

    /** Set on a player whose flight is the suit's, so taking it off takes only that away. */
    private static final String FLIGHT = HillysillyMod.MODID + ".nanotech_flight";

    /** One stat the full suit adds on top of the reactor's, at full deployment. */
    public record Bonus(Holder<Attribute> attribute, String name, double amount,
                        AttributeModifier.Operation operation) {
        /** On the wearer, not the item - see {@link #applyBonuses}. */
        Identifier id() {
            return NanotechSuit.id("deployed_" + this.name);
        }
    }

    /** The full suit, less the reactor's 3 armour: 30 armour in all. */
    public static final List<Bonus> DEPLOYED = List.of(
        new Bonus(Attributes.ARMOR, "armor", 27.0, AttributeModifier.Operation.ADD_VALUE),
        new Bonus(Attributes.ARMOR_TOUGHNESS, "toughness", 16.0, AttributeModifier.Operation.ADD_VALUE),
        new Bonus(Attributes.KNOCKBACK_RESISTANCE, "knockback", 0.4, AttributeModifier.Operation.ADD_VALUE),
        new Bonus(Attributes.ATTACK_DAMAGE, "attack", 4.0, AttributeModifier.Operation.ADD_VALUE),
        new Bonus(Attributes.MOVEMENT_SPEED, "speed", 0.15, AttributeModifier.Operation.ADD_MULTIPLIED_BASE),
        // Aqua Affinity and Respiration III, exactly as vanilla's enchantments
        // grant them - both are attributes - without the item being enchantable.
        new Bonus(Attributes.SUBMERGED_MINING_SPEED, "aqua_affinity", 4.0,
            AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL),
        new Bonus(Attributes.OXYGEN_BONUS, "respiration", 3.0, AttributeModifier.Operation.ADD_VALUE));

    /**
     * Protection IV on all four pieces, in vanilla's protection points: 4 a
     * piece. Each point takes 4% off a hit, and vanilla stops counting at 20,
     * so this is 64% off at full deployment. Protection is not an attribute,
     * so it is applied in {@link #onHurt}.
     */
    public static final int PROTECTION = 16;

    /**
     * What the arm blade adds while it is out, scaled by how far it has grown:
     * a heavy sword's hit and a sword's swing on the empty hand - +16 damage
     * on top of the suit's (it was +8; the user asked for +16), attack speed
     * down from a fist's 4 to a sword's 1.6 - and a block more reach.
     */
    public static final List<Bonus> BLADE_BONUSES = List.of(
        new Bonus(Attributes.ATTACK_DAMAGE, "blade_attack", 16.0, AttributeModifier.Operation.ADD_VALUE),
        new Bonus(Attributes.ATTACK_SPEED, "blade_speed", -2.4, AttributeModifier.Operation.ADD_VALUE),
        new Bonus(Attributes.ENTITY_INTERACTION_RANGE, "blade_reach", 1.0, AttributeModifier.Operation.ADD_VALUE));

    /** The armour slots the suit covers, besides its own. Nothing else can be worn in them while it is out. */
    private static final EquipmentSlot[] COVERED = {EquipmentSlot.HEAD, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    /** Each firing player's beams, one per emitter, server side. */
    private static final Map<UUID, Map<NanotechLaser.Emitter, NanotechLaser>> BEAMS = new HashMap<>();

    /** The deploy key, client to server. It carries nothing: the server knows who sent it. */
    public record Toggle() {}

    /** The missile key, client to server: one missile. */
    public record Missile() {}

    /** The blade key, client to server: form the blade, or retract it. */
    public record Blade() {}

    /** One of the laser keys going down or coming up, client to server. */
    public record Laser(NanotechLaser.Emitter emitter, boolean firing) {}

    private static final SimpleChannel CHANNEL = ChannelBuilder
        .named(Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "nanotech"))
        .networkProtocolVersion(5)
        .simpleChannel()
        .messageBuilder(Toggle.class, NetworkDirection.PLAY_TO_SERVER)
        .encoder((toggle, buffer) -> {})
        .decoder(buffer -> new Toggle())
        .consumerMainThread(NanotechSuit::onToggle)
        .add()
        .messageBuilder(Laser.class, NetworkDirection.PLAY_TO_SERVER)
        .encoder((laser, buffer) -> {
            buffer.writeEnum(laser.emitter());
            buffer.writeBoolean(laser.firing());
        })
        .decoder(buffer -> new Laser(buffer.readEnum(NanotechLaser.Emitter.class), buffer.readBoolean()))
        .consumerMainThread(NanotechSuit::onLaser)
        .add()
        .messageBuilder(Blade.class, NetworkDirection.PLAY_TO_SERVER)
        .encoder((blade, buffer) -> {})
        .decoder(buffer -> new Blade())
        .consumerMainThread(NanotechSuit::onBlade)
        .add()
        .messageBuilder(Missile.class, NetworkDirection.PLAY_TO_SERVER)
        .encoder((missile, buffer) -> {})
        .decoder(buffer -> new Missile())
        .consumerMainThread(NanotechSuit::onMissile)
        .add();

    private NanotechSuit() {}

    public static void register(BusGroup modBusGroup) {
        ITEMS.register(modBusGroup);
        TYPES.register(modBusGroup);
        ENTITIES.register(modBusGroup);
        TickEvent.PlayerTickEvent.Post.BUS.addListener(NanotechSuit::onPlayerTick);
        LivingHurtEvent.BUS.addListener(NanotechSuit::onHurt);
        // Creative only, since it has no recipe: at the very bottom of vanilla's
        // Colored Blocks tab, where the user wanted it, rather than in the mod's
        // own. Vanilla fills the tab before this fires, so it lands last.
        BuildCreativeModeTabContentsEvent.BUS.addListener(event -> {
            if (event.getTabKey() == CreativeModeTabs.COLORED_BLOCKS) {
                event.accept(SUIT);
            }
        });
    }

    /** Called on the client when the key is pressed. */
    public static void requestToggle() {
        CHANNEL.send(new Toggle(), PacketDistributor.SERVER.noArg());
    }

    /** Called on the client when the missile key is pressed. */
    public static void requestMissile() {
        CHANNEL.send(new Missile(), PacketDistributor.SERVER.noArg());
    }

    /**
     * One missile, if the suit is out and the cooldown has run, from the
     * right shoulder and then the left in turn. The server keeps the cooldown,
     * so a client sending faster gets nothing for it.
     */
    private static void onMissile(Missile missile, CustomPayloadEvent.Context context) {
        ServerPlayer player = context.getSender();
        if (player == null || !deployed(player)) {
            return;
        }
        long now = player.level().getGameTime();
        long[] record = MISSILES.computeIfAbsent(player.getUUID(), uuid -> new long[2]);
        if (now < record[0]) {
            return;
        }
        record[0] = now + MISSILE_COOLDOWN;
        record[1]++;
        NanotechMissile.fire(player.level(), player, record[1] % 2 == 1);
    }

    /** Called on the client when the blade key is pressed. */
    public static void requestBlade() {
        CHANNEL.send(new Blade(), PacketDistributor.SERVER.noArg());
    }

    private static void onBlade(Blade blade, CustomPayloadEvent.Context context) {
        ServerPlayer player = context.getSender();
        if (player != null) {
            toggleBlade(player);
        }
    }

    /**
     * Form the blade, or retract it. It forms only on the suit deployed and
     * the main hand empty - it is the hand - and {@link #onPlayerTick}
     * retracts it as soon as either stops being so.
     */
    public static void toggleBlade(ServerPlayer player) {
        ItemStack chest = player.getItemBySlot(EquipmentSlot.CHEST);
        if (!(chest.getItem() instanceof NanotechSuitItem)) {
            return;
        }
        boolean out = blade(chest).deployed();
        if (!out && !(deployed(player) && player.getMainHandItem().isEmpty())) {
            return;
        }
        chest.set(BLADE.get(), blade(chest).turned(player.level().getGameTime(), BLADE_TICKS));
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
            out ? SoundEvents.BEACON_DEACTIVATE : SoundEvents.BEACON_POWER_SELECT,
            SoundSource.PLAYERS, 0.6F, out ? 2.0F : 1.4F);
    }

    /** Called on the client when a laser key goes down or comes up. */
    public static void requestLaser(NanotechLaser.Emitter emitter, boolean firing) {
        CHANNEL.send(new Laser(emitter, firing), PacketDistributor.SERVER.noArg());
    }

    private static void onToggle(Toggle toggle, CustomPayloadEvent.Context context) {
        ServerPlayer player = context.getSender();
        if (player != null) {
            toggle(player);
        }
    }

    private static void onLaser(Laser laser, CustomPayloadEvent.Context context) {
        ServerPlayer player = context.getSender();
        if (player == null) {
            return;
        }
        Map<NanotechLaser.Emitter, NanotechLaser> beams =
            BEAMS.computeIfAbsent(player.getUUID(), uuid -> new EnumMap<>(NanotechLaser.Emitter.class));
        NanotechLaser beam = beams.remove(laser.emitter());
        if (beam != null) {
            beam.discard();
        }
        if (laser.firing() && canFire(player, laser.emitter())) {
            beams.put(laser.emitter(), NanotechLaser.fire(player.level(), player, laser.emitter()));
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.7F,
                laser.emitter().hand() ? 2.0F : 1.6F);
        }
    }

    /**
     * Whether this is still the player's beam and the suit is still out. A
     * beam that is not lets go of its place on the way out, so the next press
     * starts a fresh one.
     */
    static boolean isFiring(Player player, NanotechLaser beam) {
        Map<NanotechLaser.Emitter, NanotechLaser> beams = BEAMS.get(player.getUUID());
        if (beams == null) {
            return false;
        }
        if (beams.get(beam.emitter()) == beam && canFire(player, beam.emitter())) {
            return true;
        }
        beams.remove(beam.emitter(), beam);
        return false;
    }

    /**
     * Whether this beam can fire: the suit is out and, for a hand, that hand
     * is empty - a repulsor is in the palm. The physical hand: a left-handed
     * player's right hand is their off hand. Checked when the key goes down
     * and every tick after, so picking something up mid-beam stops it.
     */
    public static boolean canFire(Player player, NanotechLaser.Emitter emitter) {
        if (!deployed(player)) {
            return false;
        }
        if (!emitter.hand()) {
            return true;
        }
        HumanoidArm arm = emitter == NanotechLaser.Emitter.RIGHT_HAND ? HumanoidArm.RIGHT : HumanoidArm.LEFT;
        InteractionHand hand = arm == player.getMainArm() ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        return player.getItemInHand(hand).isEmpty();
    }

    /** Whether the player is wearing the reactor, with the suit out or not. */
    public static boolean wearing(Player player) {
        return player.getItemBySlot(EquipmentSlot.CHEST).getItem() instanceof NanotechSuitItem;
    }

    /** Whether the player is wearing the suit with it out. */
    public static boolean deployed(Player player) {
        ItemStack chest = player.getItemBySlot(EquipmentSlot.CHEST);
        return chest.getItem() instanceof NanotechSuitItem && state(chest).deployed();
    }

    /**
     * Flight while the suit is out, as in creative. Only flight the suit gave
     * is taken back: a creative or spectator player keeps theirs.
     */
    private static void onPlayerTick(TickEvent.PlayerTickEvent.Post event) {
        Player player = event.player();
        applyBonuses(player);
        if (event.side() != LogicalSide.SERVER) {
            return;
        }
        Abilities abilities = player.getAbilities();
        CompoundTag data = player.getPersistentData();
        ItemStack chest = player.getItemBySlot(EquipmentSlot.CHEST);
        if (chest.getItem() instanceof NanotechSuitItem && blade(chest).deployed()
            && !(deployed(player) && player.getMainHandItem().isEmpty())) {
            chest.set(BLADE.get(), blade(chest).turned(player.level().getGameTime(), BLADE_TICKS));
        }
        if (deployed(player)) {
            evictArmour(player);
            // Marked on every tick, not only when granting, so that if a
            // transformation gave flight first, stowing the suit after the
            // form ends still takes it back (see Transformation.flight).
            data.putBoolean(FLIGHT, true);
            if (!abilities.mayfly) {
                abilities.mayfly = true;
                player.onUpdateAbilities();
            }
        } else if (data.getBooleanOr(FLIGHT, false)) {
            data.remove(FLIGHT);
            if (!player.isCreative() && !player.isSpectator()
                && !com.hillysilly.hillysillymod.transform.Transformation.flies(player)) {
                abilities.mayfly = false;
                abilities.flying = false;
                player.onUpdateAbilities();
            }
        }
    }

    /**
     * Nothing else is worn on the head, legs or feet while the suit is out:
     * whatever is there when it deploys, or is put there after, goes back into
     * the inventory, or on the ground if that is full. Checked every tick
     * rather than at each way of equipping - the inventory screen, a
     * right-click, a dispenser, a command - since this catches all of them.
     */
    private static void evictArmour(Player player) {
        boolean moved = false;
        for (EquipmentSlot slot : COVERED) {
            ItemStack worn = player.getItemBySlot(slot);
            if (worn.isEmpty()) {
                continue;
            }
            player.setItemSlot(slot, ItemStack.EMPTY);
            if (!player.getInventory().add(worn)) {
                player.drop(worn, false);
            }
            moved = true;
        }
        if (moved) {
            player.sendOverlayMessage(Component.translatable(
                "message." + HillysillyMod.MODID + "." + ID + ".armor_blocked"));
        }
    }

    /**
     * {@link #PROTECTION}, scaled by how far the suit is out, added to
     * whatever protection the wearer already has, under vanilla's cap of 20.
     * With nothing else worn while the suit is out that is just the suit's,
     * but the sum keeps it honest for anything else that counts.
     *
     * <p>Skips what vanilla's Protection skips: damage that bypasses
     * enchantments, effects or invulnerability (the void, /kill). Runs at
     * {@code LivingHurtEvent}, ahead of armour, for the reason
     * {@code ExtendedArmor} gives: after armour, absorption hearts have already
     * taken the full hit. Vanilla applies protection after armour instead;
     * since armour lets a smaller hit through less, this order is a touch
     * kinder than an enchanted set, never harsher.
     */
    private static void onHurt(LivingHurtEvent event) {
        LivingEntity entity = event.getEntity();
        DamageSource source = event.getSource();
        if (!(entity.level() instanceof ServerLevel level)
            || source.is(DamageTypeTags.BYPASSES_ENCHANTMENTS)
            || source.is(DamageTypeTags.BYPASSES_EFFECTS)
            || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return;
        }
        ItemStack chest = entity.getItemBySlot(EquipmentSlot.CHEST);
        if (!(chest.getItem() instanceof NanotechSuitItem)) {
            return;
        }
        float ours = PROTECTION * state(chest).progress(level.getGameTime());
        if (ours <= 0.0F) {
            return;
        }
        float theirs = Mth.clamp(EnchantmentHelper.getDamageProtection(level, entity, source), 0.0F, 20.0F);
        float total = Math.min(theirs + ours, 20.0F);
        event.setAmount(event.getAmount() * (1.0F - total / 25.0F) / (1.0F - theirs / 25.0F));
    }

    /**
     * The full suit's stats, scaled by how far it is out. Run on both sides
     * every tick; a modifier is only touched when its amount changes, which is
     * only while the suit is filling or draining. Off the moment the suit
     * leaves the chest slot.
     */
    private static void applyBonuses(Player player) {
        ItemStack chest = player.getItemBySlot(EquipmentSlot.CHEST);
        boolean worn = chest.getItem() instanceof NanotechSuitItem;
        long now = player.level().getGameTime();
        applyBonuses(player, DEPLOYED, worn ? state(chest).progress(now) : 0.0F);
        applyBonuses(player, BLADE_BONUSES, worn ? blade(chest).progress(now, BLADE_TICKS) : 0.0F);
    }

    private static void applyBonuses(Player player, List<Bonus> bonuses, float progress) {
        for (Bonus bonus : bonuses) {
            AttributeInstance instance = player.getAttribute(bonus.attribute());
            if (instance == null) {
                continue;
            }
            double amount = bonus.amount() * progress;
            AttributeModifier current = instance.getModifier(bonus.id());
            if (amount <= 0.0) {
                if (current != null) {
                    instance.removeModifier(bonus.id());
                }
            } else if (current == null || current.amount() != amount) {
                instance.addOrUpdateTransientModifier(new AttributeModifier(bonus.id(), amount, bonus.operation()));
            }
        }
    }

    /** Deploy a stowed suit, or stow a deployed one, if the player is wearing it. */
    public static void toggle(ServerPlayer player) {
        ItemStack chest = player.getItemBySlot(EquipmentSlot.CHEST);
        if (!(chest.getItem() instanceof NanotechSuitItem)) {
            return;
        }
        boolean deploy = !state(chest).deployed();
        set(chest, state(chest).turned(player.level().getGameTime(), DEPLOY_TICKS));
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
            deploy ? SoundEvents.BEACON_ACTIVATE : SoundEvents.BEACON_DEACTIVATE,
            SoundSource.PLAYERS, 0.8F, deploy ? 1.9F : 1.6F);
    }

    public static State state(ItemStack stack) {
        return stack.getOrDefault(STATE.get(), State.STOWED);
    }

    public static State blade(ItemStack stack) {
        return stack.getOrDefault(BLADE.get(), State.STOWED);
    }

    static void set(ItemStack stack, State state) {
        stack.set(STATE.get(), state);
    }

    /** The reactor's own stats, on the item: 3 armour. */
    private static ItemAttributeModifiers attributes() {
        return ItemAttributeModifiers.builder()
            .add(Attributes.ARMOR, new AttributeModifier(id("armor"), 3.0, AttributeModifier.Operation.ADD_VALUE),
                EquipmentSlotGroup.CHEST)
            .build();
    }

    private static Identifier id(String name) {
        return Identifier.fromNamespaceAndPath(HillysillyMod.MODID, ID + "." + name);
    }

    /**
     * Whether the suit is out, and the game time it last turned round.
     * Progress runs on the game clock, which server and client share, so
     * every client draws the same frame of the same animation.
     */
    public record State(boolean deployed, long since) {
        /** Stowed so long ago that any animation is over. */
        public static final State STOWED = new State(false, Long.MIN_VALUE / 2);

        public static final Codec<State> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.BOOL.fieldOf("deployed").forGetter(State::deployed),
            Codec.LONG.fieldOf("since").forGetter(State::since)
        ).apply(instance, State::new));

        public static final StreamCodec<io.netty.buffer.ByteBuf, State> STREAM_CODEC =
            StreamCodec.composite(
                ByteBufCodecs.BOOL, State::deployed,
                ByteBufCodecs.VAR_LONG, State::since,
                State::new);

        /** How much of the suit is out at this game time: 0 the reactor alone, 1 all of it. */
        public float progress(double time) {
            return this.progress(time, DEPLOY_TICKS);
        }

        /** How far out, 0 to 1, for something that takes {@code ticks} to come out or go in. */
        public float progress(double time, int ticks) {
            float t = (float) Mth.clamp((time - this.since) / ticks, 0.0, 1.0);
            return this.deployed ? t : 1.0F - t;
        }

        /**
         * The other way round, from now. Turning round halfway goes back from
         * wherever it had got to, rather than jumping to the end and starting
         * over.
         */
        public State turned(long now, int ticks) {
            float progress = this.progress(now, ticks);
            boolean out = !this.deployed;
            return new State(out, now - Math.round((out ? progress : 1.0F - progress) * ticks));
        }
    }
}
