package com.hillysilly.hillysillymod.effect;

import com.hillysilly.hillysillymod.HillysillyMod;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

/**
 * The mod's own status effects.
 *
 * <p>Three of them. Worthiness does nothing at all, Electrocution does rather
 * a lot, and Heatwave is the one that had to be an effect rather than fire.
 */
public final class HillysillyEffects {
    public static final DeferredRegister<MobEffect> EFFECTS =
        DeferredRegister.create(Registries.MOB_EFFECT, HillysillyMod.MODID);

    /** Gold, to match the staff's bands. */
    private static final int WORTHINESS_COLOR = 0xFFD45A;
    /** The yellow of the hearts it paints. */
    private static final int ELECTROCUTED_COLOR = 0xFFD41A;
    /** The ember in abyssal lava's own palette. */
    private static final int HEATWAVE_COLOR = 0xD9541B;

    /** How long a heatwave lasts once you are out of what caused it. */
    public static final int HEATWAVE_DURATION = 160;
    /** Ticks between burns, and what one costs. See {@link Heatwave}. */
    private static final int BURN_INTERVAL = 20;
    private static final int BURN_FLOOR = 11;
    private static final float BURN_DAMAGE = 2.0F;

    /** How much slower a shocked thing moves, per level. */
    private static final double SHOCK_SLOW = -0.20;
    /**
     * Ticks between jolts at level one, halved by each level above it.
     *
     * <p>Floored at 11 rather than at 1, and that is not a taste call: a hit
     * sets {@code invulnerableTime} to 20, and while that is above 10 a second
     * hit of the same size is discarded outright. Anything under 11 ticks
     * would be a faster effect that did strictly less damage.
     */
    private static final int SHOCK_INTERVAL = 20;
    private static final int SHOCK_FLOOR = 11;
    /** What one jolt costs. */
    private static final float SHOCK_DAMAGE = 1.0F;

    /**
     * A mark and nothing else: it changes no attribute and ticks no
     * behaviour, and the only thing that reads it is the placed Jingu Bang
     * deciding whether to come out of the ground for you.
     *
     * <p>Nothing grants it yet. That is deliberate rather than unfinished in
     * the bad sense: the staff is meant to be found rather than crafted, and
     * whatever earns the right to pull it out is part of that encounter,
     * which does not exist. Until it does, the effect is reachable by command
     * and in creative, and the staff is immovable to everyone else - which is
     * the correct behaviour for a thing that settled the seas.
     */
    public static final RegistryObject<MobEffect> WORTHINESS =
        EFFECTS.register("worthiness", Worthiness::new);

    /**
     * What the eel rod's line does when it lands on something alive: a slow
     * burn of current rather than one hit.
     *
     * <p>Built as a poison rather than as a stun. Stunning is unpleasant to be
     * on the receiving end of and invisible to everyone else; a drain that
     * slows you and shows in your own hearts says the same thing, keeps the
     * fight moving, and is something a player can react to.
     */
    public static final RegistryObject<MobEffect> ELECTROCUTED =
        EFFECTS.register("electrocuted", Electrocuted::new);

    /**
     * Cooking, and still cooking after you have got out.
     *
     * <p>This exists because the obvious implementation does not work. Setting
     * an entity alight - {@code igniteForSeconds}, what lava does - is undone
     * by water on the very same tick, and the whole of this dimension is
     * water. A lava golem was given burning feet once and it was a visibly
     * no-op move for exactly that reason. An effect is the only thing that
     * survives being submerged, so the burn is an effect and there are no fire
     * ticks involved anywhere.
     *
     * <p>Which also makes it the more interesting mechanic: swimming out of
     * abyssal lava does not save you, it only stops it getting worse.
     */
    public static final RegistryObject<MobEffect> HEATWAVE =
        EFFECTS.register("heatwave", Heatwave::new);

    private HillysillyEffects() {}

    /**
     * Whether this entity currently carries the mark.
     *
     * <p>Compared by looking through the active effects rather than by asking
     * for a {@code Holder}: a deferred registration hands back the effect
     * itself readily and its holder awkwardly, and the list is three entries
     * long on a bad day.
     */
    public static boolean isWorthy(LivingEntity entity) {
        return has(entity, WORTHINESS.get());
    }

    /** Whether this entity is currently cooking. */
    public static boolean hasHeatwave(LivingEntity entity) {
        return has(entity, HEATWAVE.get());
    }

    /** Whether this entity is currently being shocked. */
    public static boolean isElectrocuted(LivingEntity entity) {
        return has(entity, ELECTROCUTED.get());
    }

    private static boolean has(LivingEntity entity, MobEffect effect) {
        for (MobEffectInstance instance : entity.getActiveEffects()) {
            if (instance.getEffect().value() == effect) {
                return true;
            }
        }
        return false;
    }

    /** The holder the effect has to be wrapped in to be applied or asked for. */
    public static Holder<MobEffect> holderOf(RegistryObject<MobEffect> effect) {
        return effect.getHolder().orElseThrow(() -> new IllegalStateException(
            "effect " + effect.getId() + " was asked for before it was registered"));
    }

    /** Burning, in a place where being on fire is not possible. */
    private static final class Heatwave extends MobEffect {
        private Heatwave() {
            super(MobEffectCategory.HARMFUL, HEATWAVE_COLOR);
        }

        @Override
        public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
            // Every tick; the cadence is decided below, for the reason
            // Electrocuted spells out.
            return true;
        }

        /**
         * Paced off the victim's own clock rather than the effect's remaining
         * duration, which matters here more than anywhere: standing in
         * abyssal lava re-applies this every tick, so the remaining duration
         * never counts down at all and a {@code duration % interval} test
         * would burn nobody until they climbed out. The same trap
         * {@link Electrocuted} documents, reached by a different road.
         */
        @Override
        public boolean applyEffectTick(ServerLevel level, LivingEntity entity,
                                       int amplifier) {
            // Whatever is already immune to fire is immune to this. A lava
            // golem should not cook in the stuff it lives in.
            if (entity.fireImmune()) {
                return true;
            }
            int interval = Math.max(BURN_INTERVAL >> amplifier, BURN_FLOOR);
            if (entity.tickCount % interval == 0) {
                entity.hurtServer(level, level.damageSources().onFire(),
                    BURN_DAMAGE);
            }
            return true;
        }
    }

    /** A marker with no behaviour of its own; see the field note. */
    private static final class Worthiness extends MobEffect {
        private Worthiness() {
            super(MobEffectCategory.BENEFICIAL, WORTHINESS_COLOR);
        }
    }

    /** Slower, and losing health in jolts. */
    private static final class Electrocuted extends MobEffect {
        private Electrocuted() {
            super(MobEffectCategory.HARMFUL, ELECTROCUTED_COLOR);
            this.addAttributeModifier(Attributes.MOVEMENT_SPEED,
                Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "electrocuted"),
                SHOCK_SLOW, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        }

        @Override
        public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
            // Every tick, deliberately - the cadence is decided below instead.
            return true;
        }

        /**
         * The jolt, paced off the <em>victim's</em> clock rather than the
         * effect's remaining duration.
         *
         * <p>This is the whole fix for a bug worth remembering. The obvious
         * way, and vanilla's own for poison, is
         * {@code shouldApplyEffectTickThisTick} returning
         * {@code duration % interval == 0}. That works for an effect applied
         * once and starves completely for one that is refreshed: the eel rod
         * re-applies this every 15 ticks with a 70-tick duration, so the
         * remaining duration only ever walks 70 down to 56 and never reaches
         * a multiple of the interval at all. Nothing happened while the line
         * was live, and the damage only started once the rod was put away and
         * the duration was finally allowed to run out.
         *
         * <p>{@code tickCount} cannot be reset by a refresh, so pacing off it
         * is immune to how often the effect is re-applied - by this rod, by
         * two of them, or by whatever grants it later.
         */
        @Override
        public boolean applyEffectTick(ServerLevel level, LivingEntity entity,
                                       int amplifier) {
            int interval = Math.max(SHOCK_INTERVAL >> amplifier, SHOCK_FLOOR);
            if (entity.tickCount % interval == 0) {
                entity.hurtServer(level, level.damageSources().lightningBolt(),
                    SHOCK_DAMAGE);
            }
            return true;
        }
    }
}
