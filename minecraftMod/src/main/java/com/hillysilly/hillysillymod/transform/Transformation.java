package com.hillysilly.hillysillymod.transform;

import com.hillysilly.hillysillymod.HillysillyMod;
import com.hillysilly.hillysillymod.nanotech.NanotechSuit;
import com.mojang.logging.LogUtils;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.network.CustomPayloadEvent;
import net.minecraftforge.fml.LogicalSide;
import net.minecraftforge.network.ChannelBuilder;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.SimpleChannel;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * The transformations - Super Saiyan, Super Saiyan 2, Super Saiyan Blue and
 * Ultra Instinct - and which form each player or mob is in.
 *
 * <p>Transforming takes a potion: each form has an effect
 * ({@link TransformationContent}). A <b>player</b> transforms on a key
 * ({@code client/TransformationClient}): pressing it goes to the highest form
 * whose effect they hold, or powers down if they are transformed. A
 * <b>mob</b> transforms by itself, as soon as it has one of the effects. The
 * server decides and tells everyone who can see the entity, so every client
 * draws the same aura.
 *
 * <p>While transformed, the form follows the effects every tick: a higher
 * effect takes them up to it; when the highest runs out they drop to the next
 * one they still hold, or to base when none is left. A player's form also ends
 * on powering down, dying or logging out, and survives a dimension change.
 *
 * <p>Each level of form (Super Saiyan is 1, Ultra Instinct 4) gives +10%
 * speed and +3 damage, stacking. A player also gets +5 hearts a level and,
 * from Blue up, creative flight; a mob's health is <em>multiplied</em>
 * instead, by {@link #MOB_HEALTH}. Ultra Instinct dodges ({@link UltraInstinct}),
 * and a transformed player can fire a ki blast ({@link KiBeam}).
 */
public final class Transformation {
    private static final Logger LOGGER = LogUtils.getLogger();

    /**
     * The forms, lowest to highest. Colours are RGB: {@code aura} is
     * the flame around the body and the main particles, {@code spark} the
     * brighter accents.
     */
    public enum Form {
        SUPER_SAIYAN("super_saiyan", 0xFFB300, 0xFFE680),
        SUPER_SAIYAN_2("super_saiyan_2", 0xFFC81E, 0xFFF2A0),
        SUPER_SAIYAN_BLUE("super_saiyan_blue", 0x1E90FF, 0x8FE3FF),
        ULTRA_INSTINCT("ultra_instinct", 0xB8C6FF, 0xFFFFFF);

        public final String id;
        public final int aura;
        public final int spark;

        Form(String id, int aura, int spark) {
            this.id = id;
            this.aura = aura;
            this.spark = spark;
        }

        private static final Form[] VALUES = values();

        /** 1 for Super Saiyan, up to 4 for Ultra Instinct. */
        public int level() {
            return this.ordinal() + 1;
        }

        /** 0 for base, else the form's ordinal plus one - how a form goes over the wire. */
        static int encode(@Nullable Form form) {
            return form == null ? 0 : form.ordinal() + 1;
        }

        static @Nullable Form decode(int code) {
            return code <= 0 || code > VALUES.length ? null : VALUES[code - 1];
        }
    }

    /** Client to server: the transform key was pressed. */
    record Toggle() {}

    /** Client to server: the ki blast key went down or up. */
    record Ki(boolean firing) {}

    /** Server to client: the entity with this id is now in this form (0 is base). */
    record Sync(int entity, int form) {}

    // --- server side -----------------------------------------------------

    private static final Map<UUID, Form> FORMS = new ConcurrentHashMap<>();
    /** Each player's ki blast while its key is held. */
    private static final Map<UUID, KiBeam> KI = new ConcurrentHashMap<>();

    /** The form this entity is in, or null in base. Server side. */
    public static @Nullable Form of(LivingEntity entity) {
        return FORMS.get(entity.getUUID());
    }

    private static final SimpleChannel CHANNEL = ChannelBuilder
        .named(Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "transformation"))
        .networkProtocolVersion(2)
        .simpleChannel()
        .messageBuilder(Toggle.class, NetworkDirection.PLAY_TO_SERVER)
        .encoder((toggle, buffer) -> {})
        .decoder(buffer -> new Toggle())
        .consumerMainThread(Transformation::onToggle)
        .add()
        .messageBuilder(Ki.class, NetworkDirection.PLAY_TO_SERVER)
        .encoder((ki, buffer) -> buffer.writeBoolean(ki.firing()))
        .decoder(buffer -> new Ki(buffer.readBoolean()))
        .consumerMainThread(Transformation::onKi)
        .add()
        .messageBuilder(Sync.class, NetworkDirection.PLAY_TO_CLIENT)
        .encoder((sync, buffer) -> {
            buffer.writeVarInt(sync.entity());
            buffer.writeVarInt(sync.form());
        })
        .decoder(buffer -> new Sync(buffer.readVarInt(), buffer.readVarInt()))
        .consumerMainThread(Transformation::onSync)
        .add();

    public static void register() {
        LOGGER.debug("Transformation channel {}", CHANNEL);
        PlayerEvent.PlayerLoggedOutEvent.BUS.addListener(event -> {
            FORMS.remove(event.getEntity().getUUID());
            KiBeam beam = KI.remove(event.getEntity().getUUID());
            if (beam != null) {
                beam.discard();
            }
        });
        // Told every time, base included, so an entity that powered down while
        // out of sight is not still drawn glowing when it comes back.
        PlayerEvent.StartTracking.BUS.addListener(event -> {
            if (event.getTarget() instanceof LivingEntity target
                && event.getEntity() instanceof ServerPlayer viewer) {
                CHANNEL.send(new Sync(target.getId(), Form.encode(of(target))),
                    PacketDistributor.PLAYER.with(viewer));
            }
        });
        LivingDeathEvent.BUS.addListener((Consumer<LivingDeathEvent>) event -> {
            if (event.getEntity() instanceof ServerPlayer player && of(player) != null) {
                set(player, null);
            }
        });
        // A mob's record goes when it leaves the level (unloaded, killed,
        // changed dimension); its modifiers are saved with it, and it is
        // transformed again on its first tick back. Server side only: in a
        // single-player game the client's copy shares the mob's UUID.
        EntityLeaveLevelEvent.BUS.addListener(event -> {
            if (!event.getLevel().isClientSide() && event.getEntity() instanceof LivingEntity living
                && !(living instanceof Player)) {
                FORMS.remove(living.getUUID());
            }
        });
        TickEvent.PlayerTickEvent.Post.BUS.addListener(Transformation::onPlayerTick);
        LivingEvent.LivingTickEvent.BUS.addListener((Consumer<LivingEvent.LivingTickEvent>) Transformation::onMobTick);
        // the forms' powers
        UltraInstinct.register();
        // how the forms are unlocked, and the lock on brewing them
        if (!com.hillysilly.hillysillymod.AiOnly.ON) {
            SaiyanAwakening.register();
        }
    }

    /**
     * The highest form whose effect this entity holds, or null with none -
     * the one a player's key goes to, and the one a mob takes.
     */
    public static @Nullable Form highest(LivingEntity entity) {
        Form[] forms = Form.VALUES;
        for (int i = forms.length - 1; i >= 0; i--) {
            if (entity.hasEffect(TransformationContent.effect(forms[i]))) {
                return forms[i];
            }
        }
        return null;
    }

    private static void onToggle(Toggle toggle, CustomPayloadEvent.Context context) {
        ServerPlayer player = context.getSender();
        if (player == null || !player.isAlive()) {
            return;
        }
        if (of(player) != null) {
            set(player, null);
            return;
        }
        Form form = highest(player);
        if (form == null) {
            player.sendOverlayMessage(Component.translatable(
                "message." + HillysillyMod.MODID + ".transform.no_potion"));
            return;
        }
        set(player, form);
        surge(player, form);
    }

    /** Transform this player now, with the sound, as the key would. */
    static void transform(ServerPlayer player, Form form) {
        set(player, form);
        surge(player, form);
    }

    /**
     * The sound of powering up, heard by everyone nearby: on transforming and
     * on rising to a higher form, not on dropping back. Each form up plays it
     * a little higher.
     */
    private static void surge(LivingEntity entity, Form form) {
        entity.level().playSound(null, entity.getX(), entity.getY(), entity.getZ(),
            TransformationContent.TRANSFORM_SOUND.get(), entity.getSoundSource(), 1.0F,
            1.0F + form.ordinal() * 0.08F);
    }

    /**
     * Keep a transformed player's form on the highest effect they still hold,
     * and their flight in step with it.
     */
    private static void onPlayerTick(TickEvent.PlayerTickEvent.Post event) {
        if (event.side() != LogicalSide.SERVER || !(event.player() instanceof ServerPlayer player)) {
            return;
        }
        Form current = of(player);
        if (current != null) {
            follow(player, current, highest(player));
        }
        flight(player);
    }

    /** A mob is always in the highest form it holds: it transforms by itself. */
    private static void onMobTick(LivingEvent.LivingTickEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity instanceof Player || entity.level().isClientSide()) {
            return;
        }
        Form current = of(entity);
        Form form = highest(entity);
        if (form != current) {
            follow(entity, current, form);
        }
    }

    /** Move from one form to another, with the sound if it is a step up. */
    private static void follow(LivingEntity entity, @Nullable Form current, @Nullable Form form) {
        if (form == current) {
            return;
        }
        set(entity, form);
        if (form != null && (current == null || form.ordinal() > current.ordinal())) {
            surge(entity, form);
        }
    }

    /** Put this entity in a form, or back to base, and tell everyone who can see it. */
    public static void set(LivingEntity entity, @Nullable Form form) {
        if (form == null) {
            FORMS.remove(entity.getUUID());
        } else {
            FORMS.put(entity.getUUID(), form);
        }
        buffs(entity, form);
        if (entity instanceof ServerPlayer player) {
            flight(player);
        }
        CHANNEL.send(new Sync(entity.getId(), Form.encode(form)),
            PacketDistributor.TRACKING_ENTITY_AND_SELF.with(entity));
    }

    // --- the buffs -------------------------------------------------------

    /** Per level of form, stacking. */
    private static final double SPEED_PER_LEVEL = 0.10;     // of base walking speed
    private static final double DAMAGE_PER_LEVEL = 3.0;
    /** A player's extra health per level: five hearts. */
    private static final double HEALTH_PER_LEVEL = 10.0;
    /** What a mob's health is multiplied by, by form. */
    private static final double[] MOB_HEALTH = {5.0, 10.0, 20.0, 20.0};

    private static final Identifier SPEED_ID = id("transformation_speed");
    private static final Identifier HEALTH_ID = id("transformation_health");
    private static final Identifier DAMAGE_ID = id("transformation_damage");
    /** Set in persistent data while flight is this mod's doing, so only that flight is taken back. */
    private static final String FLIGHT = HillysillyMod.MODID + "_transformation_flight";

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(HillysillyMod.MODID, path);
    }

    /** Whether this player's form lets them fly: Super Saiyan Blue and above. Server side. */
    public static boolean flies(Player player) {
        Form form = FORMS.get(player.getUUID());
        return form != null && form.ordinal() >= Form.SUPER_SAIYAN_BLUE.ordinal();
    }

    /**
     * Speed, health and damage for this form, replacing the last form's.
     *
     * <p>A player's are transient, so never saved: logging out or crashing
     * transformed brings them back without them. Their new hearts start
     * empty, so powering down and up again heals nothing.
     *
     * <p>A mob's are permanent, so they are saved with it and an unloaded
     * transformed mob comes back with its health intact. Its health keeps the
     * same fraction of its maximum through the change: a mob at full health
     * that transforms is at full health after.
     */
    private static void buffs(LivingEntity entity, @Nullable Form form) {
        int level = form == null ? 0 : form.level();
        boolean player = entity instanceof Player;
        float fraction = entity.getHealth() / entity.getMaxHealth();
        modify(entity, Attributes.MOVEMENT_SPEED, SPEED_ID, SPEED_PER_LEVEL * level,
            AttributeModifier.Operation.ADD_MULTIPLIED_BASE, player);
        modify(entity, Attributes.ATTACK_DAMAGE, DAMAGE_ID, DAMAGE_PER_LEVEL * level,
            AttributeModifier.Operation.ADD_VALUE, player);
        if (player) {
            modify(entity, Attributes.MAX_HEALTH, HEALTH_ID, HEALTH_PER_LEVEL * level,
                AttributeModifier.Operation.ADD_VALUE, true);
            if (entity.getHealth() > entity.getMaxHealth()) {
                entity.setHealth(entity.getMaxHealth());
            }
        } else {
            // ADD_MULTIPLIED_TOTAL adds that many times the total: x5 is +4
            modify(entity, Attributes.MAX_HEALTH, HEALTH_ID, form == null ? 0.0 : MOB_HEALTH[form.ordinal()] - 1.0,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL, false);
            entity.setHealth(fraction * entity.getMaxHealth());
        }
    }

    private static void modify(LivingEntity entity, Holder<Attribute> attribute, Identifier id,
                               double amount, AttributeModifier.Operation operation, boolean transientOnly) {
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance == null) {
            return;
        }
        instance.removeModifier(id);
        if (amount == 0.0) {
            return;
        }
        AttributeModifier modifier = new AttributeModifier(id, amount, operation);
        if (transientOnly) {
            instance.addTransientModifier(modifier);
        } else {
            instance.addPermanentModifier(modifier);
        }
    }

    /**
     * Creative flight in Super Saiyan Blue and above, checked every tick. The
     * mark is set on every tick the form flies, not only when it grants, so
     * whichever of this and the nanotech suit stops wanting flight last is
     * the one that takes it back; neither takes it while the other still
     * wants it. The mark is saved with the player, so flight left over from a
     * logout or crash in the form is taken back on their first tick.
     */
    private static void flight(ServerPlayer player) {
        Abilities abilities = player.getAbilities();
        CompoundTag data = player.getPersistentData();
        if (flies(player)) {
            data.putBoolean(FLIGHT, true);
            if (!abilities.mayfly) {
                abilities.mayfly = true;
                player.onUpdateAbilities();
            }
        } else if (data.getBooleanOr(FLIGHT, false)) {
            data.remove(FLIGHT);
            if (!player.isCreative() && !player.isSpectator() && !NanotechSuit.deployed(player)) {
                abilities.mayfly = false;
                abilities.flying = false;
                player.onUpdateAbilities();
            }
        }
    }

    // --- the ki blast ----------------------------------------------------

    private static void onKi(Ki ki, CustomPayloadEvent.Context context) {
        ServerPlayer player = context.getSender();
        if (player == null) {
            return;
        }
        KiBeam beam = KI.remove(player.getUUID());
        if (beam != null) {
            beam.discard();
        }
        Form form = of(player);
        if (ki.firing() && form != null && player.isAlive() && player.level() instanceof ServerLevel level) {
            KI.put(player.getUUID(), KiBeam.fire(level, player, form));
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 1.0F, 0.7F);
        }
    }

    /**
     * Whether this is still the player's ki blast and they are still
     * transformed. A beam that is not lets go of its place, so the next press
     * starts a fresh one.
     */
    static boolean firingKi(Player owner, KiBeam beam) {
        if (KI.get(owner.getUUID()) == beam && FORMS.containsKey(owner.getUUID())) {
            return true;
        }
        KI.remove(owner.getUUID(), beam);
        return false;
    }

    // --- client side -----------------------------------------------------

    /** Every entity this client has been told about, by entity id. Base is no entry. */
    private static final Map<Integer, Form> SEEN = new ConcurrentHashMap<>();

    private static void onSync(Sync sync, CustomPayloadEvent.Context context) {
        Form form = Form.decode(sync.form());
        if (form == null) {
            SEEN.remove(sync.entity());
        } else {
            SEEN.put(sync.entity(), form);
        }
    }

    /** Client side: the form this entity is drawn in, or null in base. */
    public static @Nullable Form shown(LivingEntity entity) {
        return shown(entity.getId());
    }

    /** Client side: the same, by entity id, for a render state. */
    public static @Nullable Form shown(int entityId) {
        return SEEN.get(entityId);
    }

    /** Client side: the ids of every entity drawn transformed. */
    public static Iterable<Map.Entry<Integer, Form>> allShown() {
        return SEEN.entrySet();
    }

    /** Client side: forget everything, on leaving a world. */
    public static void clearShown() {
        SEEN.clear();
    }

    /** Client side: the transform key was pressed. */
    public static void requestToggle() {
        CHANNEL.send(new Toggle(), PacketDistributor.SERVER.noArg());
    }

    /** Client side: the ki blast key went down or up. */
    public static void requestKi(boolean firing) {
        CHANNEL.send(new Ki(firing), PacketDistributor.SERVER.noArg());
    }
}
